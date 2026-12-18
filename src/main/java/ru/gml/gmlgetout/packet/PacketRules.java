package ru.gml.gmlgetout.packet;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import ru.gml.gmlgetout.GmlBridgeMod;
import ru.gml.gmlgetout.util.IO;
import ru.gml.gmlgetout.util.Json;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * User/preset supplied packet rules: a custom login body, templated headers and query parameters, HMAC request
 * signatures (for example X-Client-Signature), and optional response field mapping.
 *
 * <p>The rules are stored as JSON so a preset can carry a complete, server-specific packet profile without adding
 * hundreds of individual config keys. Secrets in this file (signature salt) are never logged.</p>
 */
public final class PacketRules {
    public static final String FILE_NAME = "packets.json";

    private static final Pattern VARIABLE = Pattern.compile("\\{([A-Za-z][A-Za-z0-9_]*)}");
    private static final Set<String> METHOD_NAMES = Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS");

    public record TemplateEntry(String name, String value) {
    }

    public record Rule(
            boolean enabled,
            String name,
            List<String> methods,
            String pathPattern,
            List<TemplateEntry> headers,
            List<TemplateEntry> query,
            Boolean signature
    ) {
    }

    public record Login(
            String bodyTemplate,
            JsonObject mergeBody,
            List<String> removeBodyFields,
            Map<String, String> responseMap
    ) {
    }

    /** Optional custom session/check-token request (for example a POST instead of the default GET). */
    public record Session(
            boolean enabled,
            String method,
            String bodyTemplate,
            Map<String, String> responseMap
    ) {
    }

    public record Signature(
            boolean enabled,
            String algorithm,
            String salt,
            String saltEncoding,
            String encoding,
            String input,
            String header,
            String value,
            String timestampHeader,
            String timestampFormat,
            String nonceHeader,
            List<String> pathPatterns
    ) {
    }

    public record Decoration(URI uri, Map<String, String> headers) {
    }

    public record TestResult(String input, String signature, Map<String, String> headers) {
    }

    private final boolean enabled;
    private final Login login;
    private final Session session;
    private final Signature signature;
    private final List<TemplateEntry> headers;
    private final List<TemplateEntry> query;
    private final List<Rule> rules;

    private PacketRules(boolean enabled, Login login, Session session, Signature signature,
                        List<TemplateEntry> headers, List<TemplateEntry> query, List<Rule> rules) {
        this.enabled = enabled;
        this.login = login;
        this.session = session;
        this.signature = signature;
        this.headers = List.copyOf(headers);
        this.query = List.copyOf(query);
        this.rules = List.copyOf(rules);
    }

    public boolean enabled() {
        return enabled;
    }

    public Login login() {
        return login;
    }

    public Session session() {
        return session;
    }

    public Signature signature() {
        return signature;
    }

    public List<TemplateEntry> headers() {
        return headers;
    }

    public List<TemplateEntry> query() {
        return query;
    }

    public List<Rule> rules() {
        return rules;
    }

    public boolean hasLoginCustomization() {
        return !login.bodyTemplate().isBlank() || !login.mergeBody().isEmpty()
                || !login.removeBodyFields().isEmpty();
    }

    public boolean hasResponseMapping() {
        return !login.responseMap().isEmpty();
    }

    public static PacketRules defaults() {
        return new PacketRules(true,
                new Login("", new JsonObject(), List.of(), Map.of()),
                new Session(false, "GET", "", Map.of()),
                new Signature(false, "hmac-sha256", "", "utf8", "hex",
                        "{method}\n{path}\n{timestamp}\n{nonce}\n{bodySha256}",
                        "X-Client-Signature", "{signature}", "", "unix_millis", "", List.of()),
                List.of(), List.of(), List.of());
    }

    public static PacketRules load(Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            return defaults();
        }
        String text = IO.readString(file, 4L * 1024 * 1024);
        return fromJson(Json.object(text));
    }

    public void save(Path file) throws IOException {
        IO.atomicWriteString(file, Json.PRETTY.toJson(toJson()));
    }

    public static PacketRules fromJson(JsonObject root) {
        if (root == null) {
            return defaults();
        }
        boolean enabled = !root.has("enabled") || Json.optBoolean(root, "enabled", true);

        JsonObject loginObject = object(root.get("login"));
        String bodyTemplate = Json.optString(loginObject, "bodyTemplate", "");
        JsonObject mergeBody = object(loginObject.get("mergeBody"));
        List<String> removeFields = stringList(loginObject.get("removeBodyFields"));
        Map<String, String> responseMap = stringMap(loginObject.get("responseMap"));
        Login login = new Login(bodyTemplate, mergeBody, removeFields, responseMap);

        JsonObject sessionObject = object(root.get("session"));
        Session session = new Session(
                Json.optBoolean(sessionObject, "enabled", false),
                Json.optString(sessionObject, "method", "GET"),
                Json.optString(sessionObject, "bodyTemplate", ""),
                stringMap(sessionObject.get("responseMap"))
        );

        JsonObject sig = object(root.get("signature"));
        Signature signature = new Signature(
                Json.optBoolean(sig, "enabled", false),
                Json.optString(sig, "algorithm", "hmac-sha256"),
                Json.optString(sig, "salt", ""),
                Json.optString(sig, "saltEncoding", "utf8"),
                Json.optString(sig, "encoding", "hex"),
                Json.optString(sig, "input", "{method}\n{path}\n{timestamp}\n{nonce}\n{bodySha256}"),
                Json.optString(sig, "header", "X-Client-Signature"),
                Json.optString(sig, "value", "{signature}"),
                Json.optString(sig, "timestampHeader", ""),
                Json.optString(sig, "timestampFormat", "unix_millis"),
                Json.optString(sig, "nonceHeader", ""),
                stringList(sig.get("pathPatterns"))
        );

        List<TemplateEntry> headers = entries(root.get("headers"));
        List<TemplateEntry> query = entries(root.get("query"));
        List<Rule> rules = new ArrayList<>();
        JsonElement rulesElement = root.get("rules");
        if (rulesElement != null && rulesElement.isJsonArray()) {
            for (JsonElement element : rulesElement.getAsJsonArray()) {
                JsonObject ruleObject = object(element);
                if (ruleObject == null) {
                    continue;
                }
                Boolean signatureOverride = null;
                JsonElement signatureElement = ruleObject.get("signature");
                if (signatureElement != null && signatureElement.isJsonPrimitive()
                        && signatureElement.getAsJsonPrimitive().isBoolean()) {
                    signatureOverride = signatureElement.getAsBoolean();
                }
                rules.add(new Rule(
                        !ruleObject.has("enabled") || Json.optBoolean(ruleObject, "enabled", true),
                        Json.optString(ruleObject, "name", ""),
                        upperList(stringList(ruleObject.get("methods"))),
                        Json.optString(ruleObject, "pathPattern", ""),
                        entries(ruleObject.get("headers")),
                        entries(ruleObject.get("query")),
                        signatureOverride
                ));
            }
        }
        return new PacketRules(enabled, login, session, signature, headers, query, rules);
    }

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", 1);
        root.addProperty("enabled", enabled);
        root.add("login", loginJson());
        root.add("session", sessionJson());
        root.add("signature", signatureJson());
        root.add("headers", entriesJson(headers));
        root.add("query", entriesJson(query));
        JsonArray ruleArray = new JsonArray();
        for (Rule rule : rules) {
            JsonObject value = new JsonObject();
            value.addProperty("name", rule.name());
            value.addProperty("enabled", rule.enabled());
            if (!rule.methods().isEmpty()) {
                JsonArray methods = new JsonArray();
                rule.methods().forEach(methods::add);
                value.add("methods", methods);
            }
            value.addProperty("pathPattern", rule.pathPattern());
            if (!rule.headers().isEmpty()) {
                value.add("headers", entriesJson(rule.headers()));
            }
            if (!rule.query().isEmpty()) {
                value.add("query", entriesJson(rule.query()));
            }
            if (rule.signature() != null) {
                value.addProperty("signature", rule.signature());
            }
            ruleArray.add(value);
        }
        root.add("rules", ruleArray);
        return root;
    }

    private JsonObject loginJson() {
        JsonObject value = new JsonObject();
        value.addProperty("bodyTemplate", login.bodyTemplate());
        value.add("mergeBody", login.mergeBody().deepCopy());
        JsonArray remove = new JsonArray();
        login.removeBodyFields().forEach(remove::add);
        value.add("removeBodyFields", remove);
        JsonObject mapping = new JsonObject();
        login.responseMap().forEach(mapping::addProperty);
        value.add("responseMap", mapping);
        return value;
    }

    private JsonObject sessionJson() {
        JsonObject value = new JsonObject();
        value.addProperty("enabled", session.enabled());
        value.addProperty("method", session.method());
        value.addProperty("bodyTemplate", session.bodyTemplate());
        JsonObject mapping = new JsonObject();
        session.responseMap().forEach(mapping::addProperty);
        value.add("responseMap", mapping);
        return value;
    }

    private JsonObject signatureJson() {
        JsonObject value = new JsonObject();
        value.addProperty("enabled", signature.enabled());
        value.addProperty("algorithm", signature.algorithm());
        value.addProperty("salt", signature.salt());
        value.addProperty("saltEncoding", signature.saltEncoding());
        value.addProperty("encoding", signature.encoding());
        value.addProperty("input", signature.input());
        value.addProperty("header", signature.header());
        value.addProperty("value", signature.value());
        value.addProperty("timestampHeader", signature.timestampHeader());
        value.addProperty("timestampFormat", signature.timestampFormat());
        value.addProperty("nonceHeader", signature.nonceHeader());
        JsonArray patterns = new JsonArray();
        signature.pathPatterns().forEach(patterns::add);
        value.add("pathPatterns", patterns);
        return value;
    }

    // ------------------------------------------------------------------ validation

    public List<String> validate() {
        List<String> errors = new ArrayList<>();
        if (!enabled) {
            return errors;
        }
        if (login.bodyTemplate() != null && !login.bodyTemplate().isBlank()) {
            try {
                Map<String, String> vars = sampleVariables();
                String rendered = renderTemplate(login.bodyTemplate(), vars, true);
                JsonParser.parseString(rendered);
            } catch (RuntimeException e) {
                errors.add("login.bodyTemplate is not valid JSON after variable expansion: " + e.getMessage());
            }
        }
        if (!login.mergeBody().isEmpty() && login.mergeBody().isJsonNull()) {
            errors.add("login.mergeBody must be a JSON object");
        }
        if (session.enabled()) {
            String method = session.method() == null || session.method().isBlank()
                    ? "GET" : session.method().trim().toUpperCase(Locale.ROOT);
            if (!METHOD_NAMES.contains(method)) {
                errors.add("session.method must be one of " + METHOD_NAMES);
            }
            if (session.bodyTemplate() != null && !session.bodyTemplate().isBlank()) {
                try {
                    String rendered = renderTemplate(session.bodyTemplate(), sampleVariables(), true);
                    JsonElement parsed = JsonParser.parseString(rendered);
                    if (!parsed.isJsonObject()) {
                        errors.add("session.bodyTemplate must produce a JSON object");
                    }
                } catch (RuntimeException e) {
                    errors.add("session.bodyTemplate is not valid JSON after variable expansion: " + e.getMessage());
                }
            }
        }
        if (signature.enabled()) {
            String algorithm = signature.algorithm() == null ? "" : signature.algorithm().toLowerCase(Locale.ROOT);
            if (!PacketSigner.ALGORITHMS.contains(algorithm)) {
                errors.add("signature.algorithm must be one of " + PacketSigner.ALGORITHMS);
            }
            String encoding = signature.encoding() == null ? "" : signature.encoding().toLowerCase(Locale.ROOT);
            if (!PacketSigner.ENCODINGS.contains(encoding)) {
                errors.add("signature.encoding must be one of " + PacketSigner.ENCODINGS);
            }
            String format = signature.timestampFormat() == null ? ""
                    : signature.timestampFormat().toLowerCase(Locale.ROOT);
            if (!PacketSigner.TIMESTAMP_FORMATS.contains(format)) {
                errors.add("signature.timestampFormat must be one of " + PacketSigner.TIMESTAMP_FORMATS);
            }
            String saltEncoding = signature.saltEncoding() == null ? "utf8"
                    : signature.saltEncoding().trim().toLowerCase(Locale.ROOT);
            if (!saltEncoding.equals("utf8") && !saltEncoding.equals("hex")) {
                errors.add("signature.saltEncoding must be utf8 or hex");
            }
            if (signature.salt() == null || signature.salt().isEmpty()) {
                errors.add("signature.salt is empty while signature.enabled=true");
            } else if (saltEncoding.equals("hex")) {
                try {
                    java.util.HexFormat.of().parseHex(signature.salt().trim());
                } catch (RuntimeException e) {
                    errors.add("signature.salt is not valid hex while signature.saltEncoding=hex");
                }
            }
            if (signature.header() == null || signature.header().isBlank()) {
                errors.add("signature.header is empty");
            }
            if (signature.value() == null || !signature.value().contains("{signature}")) {
                errors.add("signature.value must contain the {signature} placeholder");
            }
            if (signature.input() == null || signature.input().isBlank()) {
                errors.add("signature.input is empty");
            }
            for (String pattern : signature.pathPatterns()) {
                try {
                    Pattern.compile(globToRegex(pattern));
                } catch (RuntimeException e) {
                    errors.add("signature.pathPatterns contains an invalid pattern: " + pattern);
                }
            }
        }
        for (TemplateEntry entry : headers) {
            if (entry.name() == null || entry.name().isBlank()) {
                errors.add("headers contains an empty header name");
            }
        }
        for (TemplateEntry entry : query) {
            if (entry.name() == null || entry.name().isBlank()) {
                errors.add("query contains an empty parameter name");
            }
        }
        for (Rule rule : rules) {
            if (rule.pathPattern() != null && !rule.pathPattern().isBlank()) {
                try {
                    Pattern.compile(globToRegex(rule.pathPattern()));
                } catch (RuntimeException e) {
                    errors.add("rules[" + rule.name() + "].pathPattern is invalid");
                }
            }
        }
        return errors;
    }

    // ------------------------------------------------------------------ login body / response

    /**
     * Builds the outgoing login body. When {@code bodyTemplate} is set it replaces the native GML request; otherwise
     * the native request is used and {@code mergeBody} is merged into it.
     */
    public JsonObject loginBody(JsonObject nativeBody, Map<String, String> extraVariables) {
        JsonObject base = nativeBody == null ? new JsonObject() : nativeBody.deepCopy();
        Map<String, String> vars = signatureVariables("POST",
                URI.create("https://local.invalid/api/v1/launcher/auth/login"), null, "");
        nativeVariables(base).forEach(vars::putIfAbsent);
        if (extraVariables != null) {
            extraVariables.forEach((key, value) -> vars.put(key, value == null ? "" : value));
        }
        JsonObject result;
        if (login.bodyTemplate() != null && !login.bodyTemplate().isBlank()) {
            String rendered = renderTemplate(login.bodyTemplate(), vars, true);
            JsonElement element;
            try {
                element = JsonParser.parseString(rendered);
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("login.bodyTemplate produced invalid JSON: " + e.getMessage(), e);
            }
            if (!element.isJsonObject()) {
                throw new IllegalArgumentException("login.bodyTemplate must produce a JSON object");
            }
            result = element.getAsJsonObject();
        } else {
            result = base;
        }
        if (!login.mergeBody().isEmpty()) {
            result = deepMerge(result, login.mergeBody());
        }
        for (String field : login.removeBodyFields()) {
            result.remove(field);
        }
        return result;
    }

    /**
     * Applies the optional responseMap. Target keys may be dotted (for example player.login); source values are
     * dotted paths into the raw JSON response. Missing paths are skipped.
     */
    public JsonObject mapLoginResponse(JsonObject response) {
        if (response == null || login.responseMap().isEmpty()) {
            return response;
        }
        return mapResponse(response, login.responseMap());
    }

    /**
     * Builds the optional custom session/check-token body. Variables include {@code accessToken},
     * {@code refreshCredential}, {@code sessionId} and the usual request variables.
     */
    public JsonObject sessionBody(Map<String, String> variables) {
        if (!session.enabled() || session.bodyTemplate() == null || session.bodyTemplate().isBlank()) {
            return null;
        }
        Map<String, String> vars = signatureVariables("POST",
                URI.create("https://local.invalid/api/v1/launcher/auth/session"), null, "");
        vars.put("accessToken", "");
        vars.put("refreshCredential", "");
        vars.put("sessionId", "");
        if (variables != null) {
            variables.forEach((key, value) -> vars.put(key, value == null ? "" : value));
        }
        String rendered = renderTemplate(session.bodyTemplate(), vars, true);
        JsonElement element;
        try {
            element = JsonParser.parseString(rendered);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("session.bodyTemplate produced invalid JSON: " + e.getMessage(), e);
        }
        if (!element.isJsonObject()) {
            throw new IllegalArgumentException("session.bodyTemplate must produce a JSON object");
        }
        return element.getAsJsonObject();
    }

    public JsonObject mapSessionResponse(JsonObject response) {
        if (response == null || session.responseMap().isEmpty()) {
            return response;
        }
        return mapResponse(response, session.responseMap());
    }

    private static JsonObject mapResponse(JsonObject response, Map<String, String> mapping) {
        JsonObject result = response.deepCopy();
        mapping.forEach((target, source) -> {
            JsonElement value = resolvePath(response, source);
            if (value != null) {
                putPath(result, target, value.deepCopy());
            }
        });
        return result;
    }

    // ------------------------------------------------------------------ request decoration

    public Decoration decorate(String method, URI uri, Map<String, String> requestHeaders, byte[] body, String hwid) {
        Map<String, String> outgoing = requestHeaders == null ? new LinkedHashMap<>()
                : new LinkedHashMap<>(requestHeaders);
        if (!enabled || uri == null) {
            return new Decoration(uri, outgoing);
        }
        String normalizedMethod = method == null ? "GET" : method.toUpperCase(Locale.ROOT);
        Map<String, String> vars = signatureVariables(normalizedMethod, uri, body, hwid);
        addBodyVariables(vars, body);
        URI decoratedUri = uri;

        for (TemplateEntry entry : headers) {
            String value = renderTemplate(entry.value(), vars, false);
            putHeader(outgoing, entry.name(), value);
        }
        if (!query.isEmpty()) {
            Map<String, String> values = new LinkedHashMap<>();
            for (TemplateEntry entry : query) {
                values.put(entry.name(), renderTemplate(entry.value(), vars, false));
            }
            decoratedUri = withQuery(decoratedUri, values);
        }

        Boolean signatureOverride = null;
        for (Rule rule : rules) {
            if (!rule.enabled() || !ruleMatches(rule, normalizedMethod, uri.getRawPath())) {
                continue;
            }
            for (TemplateEntry entry : rule.headers()) {
                putHeader(outgoing, entry.name(), renderTemplate(entry.value(), vars, false));
            }
            if (!rule.query().isEmpty()) {
                Map<String, String> values = new LinkedHashMap<>();
                for (TemplateEntry entry : rule.query()) {
                    values.put(entry.name(), renderTemplate(entry.value(), vars, false));
                }
                decoratedUri = withQuery(decoratedUri, values);
            }
            if (rule.signature() != null) {
                signatureOverride = rule.signature();
            }
        }

        boolean shouldSign = signature.enabled()
                && (signatureOverride != null ? signatureOverride : signaturePathMatches(uri.getRawPath()));
        if (shouldSign) {
            if (signature.salt() == null || signature.salt().isEmpty()) {
                throw new IllegalStateException("Packet signature is enabled but signature.salt is empty");
            }
            String signatureValue = PacketSigner.signEncoded(signature.algorithm(), signingKey(signature),
                    renderTemplate(PacketSigner.normalizeNewlines(signature.input()), vars, false),
                    signature.encoding());
            vars.put("signature", signatureValue);
            putHeader(outgoing, signature.header(), renderTemplate(signature.value(), vars, false));
            if (signature.timestampHeader() != null && !signature.timestampHeader().isBlank()) {
                putHeader(outgoing, signature.timestampHeader(), vars.get("timestamp"));
            }
            if (signature.nonceHeader() != null && !signature.nonceHeader().isBlank()) {
                putHeader(outgoing, signature.nonceHeader(), vars.get("nonce"));
            }
        }
        return new Decoration(decoratedUri, outgoing);
    }

    public TestResult testSignature() {
        URI uri = URI.create("https://example.invalid/api/v1/launcher/auth/login?test=1");
        byte[] body = "{\"Login\":\"demo\",\"Password\":\"secret\"}".getBytes(StandardCharsets.UTF_8);
        Map<String, String> vars = signatureVariables("POST", uri, body, "demo-hwid");
        addBodyVariables(vars, body);
        loginSampleVariables().forEach(vars::putIfAbsent);
        vars.put("signature", "signature-value");
        String input = renderTemplate(PacketSigner.normalizeNewlines(signature.input()), vars, false);
        String value = PacketSigner.signEncoded(signature.algorithm(), signingKey(signature), input,
                signature.encoding());
        vars.put("signature", value);
        Map<String, String> headers = new LinkedHashMap<>();
        if (signature.header() != null && !signature.header().isBlank()) {
            putHeader(headers, signature.header(), renderTemplate(signature.value(), vars, false));
        }
        if (signature.timestampHeader() != null && !signature.timestampHeader().isBlank()) {
            putHeader(headers, signature.timestampHeader(), vars.get("timestamp"));
        }
        if (signature.nonceHeader() != null && !signature.nonceHeader().isBlank()) {
            putHeader(headers, signature.nonceHeader(), vars.get("nonce"));
        }
        return new TestResult(input, value, headers);
    }

    private static byte[] signingKey(Signature signature) {
        String salt = signature.salt() == null ? "" : signature.salt();
        if ("hex".equalsIgnoreCase(signature.saltEncoding())) {
            return java.util.HexFormat.of().parseHex(salt.trim());
        }
        return salt.getBytes(StandardCharsets.UTF_8);
    }

    public String signatureSummary() {
        if (!signature.enabled()) {
            return "disabled";
        }
        String patterns = signature.pathPatterns().isEmpty() ? "all requests"
                : String.join(", ", signature.pathPatterns());
        return signature.algorithm().toUpperCase(Locale.ROOT) + " -> " + signature.header() + " (" + patterns + ")";
    }

    // ------------------------------------------------------------------ internals

    private boolean signaturePathMatches(String path) {
        if (signature.pathPatterns().isEmpty()) {
            return true;
        }
        for (String pattern : signature.pathPatterns()) {
            if (globMatches(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    private static boolean ruleMatches(Rule rule, String method, String path) {
        if (!rule.methods().isEmpty() && !rule.methods().contains(method)) {
            return false;
        }
        return rule.pathPattern() == null || rule.pathPattern().isBlank()
                || globMatches(rule.pathPattern(), path);
    }

    public static boolean globMatches(String pattern, String value) {
        if (pattern == null || pattern.isBlank()) {
            return true;
        }
        return value != null && Pattern.matches(globToRegex(pattern), value);
    }

    static String globToRegex(String glob) {
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') {
                if (i + 1 < glob.length() && glob.charAt(i + 1) == '*') {
                    regex.append(".*");
                    i++;
                } else {
                    regex.append("[^/]*");
                }
            } else if (c == '?') {
                regex.append("[^/]");
            } else if ("\\.[]{}()+-^$|".indexOf(c) >= 0) {
                regex.append('\\').append(c);
            } else {
                regex.append(c);
            }
        }
        return regex.append('$').toString();
    }

    private static Map<String, String> baseVariables(String method, URI uri, byte[] body, String hwid) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("method", method);
        vars.put("path", uri == null || uri.getRawPath() == null ? "" : uri.getRawPath());
        vars.put("query", uri == null || uri.getRawQuery() == null ? "" : uri.getRawQuery());
        String path = vars.get("path");
        String query = vars.get("query");
        vars.put("fullPath", query.isEmpty() ? path : path + "?" + query);
        vars.put("url", uri == null ? "" : uri.toString());
        vars.put("scheme", uri == null || uri.getScheme() == null ? "" : uri.getScheme());
        vars.put("authority", uri == null || uri.getRawAuthority() == null ? "" : uri.getRawAuthority());
        vars.put("body", body == null ? "" : new String(body, StandardCharsets.UTF_8));
        vars.put("bodySha256", PacketSigner.sha256Hex(body));
        vars.put("hwid", hwid == null ? "" : hwid);
        vars.put("version", GmlBridgeMod.VERSION);
        vars.put("random", PacketSigner.randomUuid());
        vars.put("nonce", PacketSigner.nonce());
        vars.put("timestamp", PacketSigner.timestamp("unix_millis"));
        vars.put("timestampMillis", String.valueOf(System.currentTimeMillis()));
        vars.put("timestampSeconds", String.valueOf(System.currentTimeMillis() / 1000L));
        vars.put("date", java.time.Instant.now().toString());
        return vars;
    }

    /** Timestamp variables must use the configured format before signature templates render. */
    private Map<String, String> signatureVariables(String method, URI uri, byte[] body, String hwid) {
        Map<String, String> vars = baseVariables(method, uri, body, hwid);
        String format = signature.timestampFormat() == null ? "unix_millis" : signature.timestampFormat();
        String timestamp = PacketSigner.timestamp(format);
        vars.put("timestamp", timestamp);
        vars.put("timestampMillis", String.valueOf(System.currentTimeMillis()));
        vars.put("timestampSeconds", String.valueOf(System.currentTimeMillis() / 1000L));
        return vars;
    }

    private static void addBodyVariables(Map<String, String> vars, byte[] body) {
        if (body == null || body.length == 0 || vars == null) {
            return;
        }
        try {
            JsonElement element = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
            if (!element.isJsonObject()) {
                return;
            }
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                JsonElement value = entry.getValue();
                if (value == null || !value.isJsonPrimitive()) {
                    continue;
                }
                String text = value.getAsString();
                vars.putIfAbsent(entry.getKey(), text);
                if (!entry.getKey().isEmpty()) {
                    String lowerCamel = Character.toLowerCase(entry.getKey().charAt(0)) + entry.getKey().substring(1);
                    vars.putIfAbsent(lowerCamel, text);
                }
            }
        } catch (RuntimeException ignored) {
            // Non-JSON bodies simply do not get body variables.
        }
    }

    private static Map<String, String> nativeVariables(JsonObject body) {
        Map<String, String> vars = new LinkedHashMap<>();
        if (body == null) {
            return vars;
        }
        for (String key : body.keySet()) {
            JsonElement value = body.get(key);
            if (value != null && value.isJsonPrimitive()) {
                String variable = Character.toLowerCase(key.charAt(0)) + key.substring(1);
                vars.put(variable, value.getAsString());
            }
        }
        return vars;
    }

    private Map<String, String> sampleVariables() {
        Map<String, String> vars = signatureVariables("POST",
                URI.create("https://example.invalid/api/v1/launcher/auth/login"), new byte[0], "demo-hwid");
        vars.putAll(loginSampleVariables());
        return vars;
    }

    private static Map<String, String> loginSampleVariables() {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("login", "demo");
        vars.put("password", "secret");
        vars.put("totp", "123456");
        vars.put("twoFactorCode", "123456");
        vars.put("accessToken", "token");
        vars.put("proofPublicKey", "public-key");
        vars.put("proofKeyAlgorithm", "ED25519");
        vars.put("machineClientKind", "GML_LAUNCHER");
        vars.put("protocolVersion", "1");
        vars.put("rememberDeviceRequested", "false");
        vars.put("secureStorageAvailable", "true");
        vars.put("deviceLabel", "DESKTOP");
        vars.put("platform", "windows-x64");
        vars.put("launcherVersion", "0.0.3.109");
        return vars;
    }

    public static String renderTemplate(String template, Map<String, String> variables, boolean jsonEscapeValues) {
        if (template == null || template.isEmpty()) {
            return "";
        }
        Matcher matcher = VARIABLE.matcher(template);
        StringBuilder result = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            result.append(template, last, matcher.start());
            String name = matcher.group(1);
            String value = variables.get(name);
            if (value == null) {
                result.append(matcher.group());
            } else {
                result.append(jsonEscapeValues ? PacketSigner.jsonEscape(value) : value);
            }
            last = matcher.end();
        }
        result.append(template.substring(last));
        return result.toString();
    }

    private static JsonObject deepMerge(JsonObject base, JsonObject extra) {
        JsonObject result = base == null ? new JsonObject() : base.deepCopy();
        if (extra == null) {
            return result;
        }
        for (Map.Entry<String, JsonElement> entry : extra.entrySet()) {
            JsonElement current = result.get(entry.getKey());
            if (current != null && current.isJsonObject() && entry.getValue().isJsonObject()) {
                result.add(entry.getKey(), deepMerge(current.getAsJsonObject(), entry.getValue().getAsJsonObject()));
            } else {
                result.add(entry.getKey(), entry.getValue().deepCopy());
            }
        }
        return result;
    }

    private static JsonElement resolvePath(JsonObject root, String path) {
        if (root == null || path == null || path.isBlank()) {
            return null;
        }
        JsonElement current = root;
        for (String token : path.split("\\.")) {
            if (current == null) {
                return null;
            }
            if (current.isJsonObject()) {
                current = current.getAsJsonObject().get(token);
            } else if (current.isJsonArray()) {
                try {
                    int index = Integer.parseInt(token);
                    JsonArray array = current.getAsJsonArray();
                    current = index >= 0 && index < array.size() ? array.get(index) : null;
                } catch (NumberFormatException e) {
                    return null;
                }
            } else {
                return null;
            }
        }
        return current;
    }

    private static void putPath(JsonObject target, String path, JsonElement value) {
        if (target == null || path == null || path.isBlank() || value == null) {
            return;
        }
        String[] tokens = path.split("\\.");
        JsonObject current = target;
        for (int i = 0; i < tokens.length - 1; i++) {
            JsonElement next = current.get(tokens[i]);
            if (next == null || !next.isJsonObject()) {
                JsonObject created = new JsonObject();
                current.add(tokens[i], created);
                current = created;
            } else {
                current = next.getAsJsonObject();
            }
        }
        current.add(tokens[tokens.length - 1], value);
    }

    private static void putHeader(Map<String, String> headers, String name, String value) {
        if (name == null || name.isBlank() || value == null) {
            return;
        }
        for (String existing : new ArrayList<>(headers.keySet())) {
            if (existing.equalsIgnoreCase(name)) {
                headers.remove(existing);
            }
        }
        headers.put(name, value);
    }

    private static URI withQuery(URI uri, Map<String, String> values) {
        if (uri == null || values.isEmpty()) {
            return uri;
        }
        String rawQuery = uri.getRawQuery() == null ? "" : uri.getRawQuery();
        StringBuilder query = new StringBuilder(rawQuery);
        values.forEach((name, value) -> {
            if (name == null || name.isBlank() || value == null || containsQueryKey(rawQuery, name)) {
                return;
            }
            if (!query.isEmpty()) {
                query.append('&');
            }
            query.append(URLEncoder.encode(name, StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
        });
        try {
            StringBuilder result = new StringBuilder();
            result.append(uri.getScheme()).append("://").append(uri.getRawAuthority())
                    .append(uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath());
            if (!query.isEmpty()) {
                result.append('?').append(query);
            }
            if (uri.getRawFragment() != null) {
                result.append('#').append(uri.getRawFragment());
            }
            return URI.create(result.toString());
        } catch (RuntimeException e) {
            return uri;
        }
    }

    private static boolean containsQueryKey(String rawQuery, String name) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return false;
        }
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8);
        for (String part : rawQuery.split("&")) {
            if (part.equals(encoded) || part.startsWith(encoded + "=")) {
                return true;
            }
        }
        return false;
    }

    private static JsonObject object(JsonElement element) {
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
    }

    private static List<String> stringList(JsonElement element) {
        if (element == null || !element.isJsonArray()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (JsonElement item : element.getAsJsonArray()) {
            if (item != null && item.isJsonPrimitive()) {
                String value = item.getAsString();
                if (value != null && !value.isBlank()) {
                    result.add(value);
                }
            }
        }
        return result;
    }

    private static List<String> upperList(List<String> values) {
        List<String> result = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                String method = value.toUpperCase(Locale.ROOT);
                if (METHOD_NAMES.contains(method) && !result.contains(method)) {
                    result.add(method);
                }
            }
        }
        return result;
    }

    private static List<TemplateEntry> entries(JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return List.of();
        }
        List<TemplateEntry> result = new ArrayList<>();
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
            if (entry.getValue() != null && entry.getValue().isJsonPrimitive()) {
                result.add(new TemplateEntry(entry.getKey(), entry.getValue().getAsString()));
            }
        }
        return result;
    }

    private static JsonObject entriesJson(List<TemplateEntry> entries) {
        JsonObject result = new JsonObject();
        for (TemplateEntry entry : entries) {
            result.addProperty(entry.name(), entry.value());
        }
        return result;
    }

    private static Map<String, String> stringMap(JsonElement element) {
        Map<String, String> result = new LinkedHashMap<>();
        if (element == null || !element.isJsonObject()) {
            return result;
        }
        for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
            if (entry.getValue() != null && entry.getValue().isJsonPrimitive()) {
                result.put(entry.getKey(), entry.getValue().getAsString());
            }
        }
        return result;
    }

    @Override
    public String toString() {
        return "PacketRules{enabled=" + enabled + ", signature=" + signatureSummary() + ", rules=" + rules.size() + '}';
    }
}
