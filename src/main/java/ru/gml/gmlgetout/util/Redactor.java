package ru.gml.gmlgetout.util;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Removes credentials from anything that can reach a log, the debug screen, or the clipboard. */
public final class Redactor {
    public static final String MASK = "***";

    private static final Set<String> SENSITIVE_HEADERS = Set.of(
            "authorization",
            "proxy-authorization",
            "x-hwid",
            "x-gml-machine-proof-signature",
            "x-gml-machine-trusted-device-id",
            "x-client-signature",
            "x-request-signature",
            "x-signature",
            "cookie",
            "set-cookie",
            "x-gml-launch-session-id"
    );

    private static final Set<String> SENSITIVE_KEYS = Set.of(
            "password",
            "passwd",
            "pass",
            "totp",
            "twofactorcode",
            "access_token",
            "accesstoken",
            "useraccesstoken",
            "refresh_token",
            "refreshtoken",
            "refreshcredential",
            "proofpublickey",
            "privatekeyseedbase64url",
            "privateseed",
            "gamesessiontoken",
            "token",
            "secret",
            "clientsecret",
            "codeverifier",
            "salt",
            "signaturesalt",
            "hwid"
    );

    private static final Pattern BEARER = Pattern.compile("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]+");
    private static final Pattern ED25519_SIG = Pattern.compile("(?i)(X-GML-Machine-Proof-Signature\\s*[:=]\\s*)\\S+");
    private static final Pattern HWID = Pattern.compile("(?i)(X-HWID\\s*[:=]\\s*)\\S+");
    private static final Pattern JSON_SECRET = Pattern.compile(
            "(?i)(\"(?:password|totp|twoFactorCode|accessToken|access_token|userAccessToken|refreshCredential|"
                    + "refresh_token|"
                    + "proofPublicKey|privateKeySeedBase64Url|privateSeed|gameSessionToken|token|hwid|salt|"
                    + "signatureSalt)\"\\s*:\\s*)\"(?:\\\\.|[^\"\\\\])*\"");
    private static final Pattern QUERY_SECRET = Pattern.compile(
            "(?i)([?&](?:access_token|refresh_token|token|password|totp|hwid|signature|proof)=)[^&#\\s]*");

    private Redactor() {
    }

    public static boolean isSensitiveHeader(String name) {
        return name != null && SENSITIVE_HEADERS.contains(name.toLowerCase(Locale.ROOT));
    }

    public static boolean isSensitiveKey(String key) {
        return key != null && SENSITIVE_KEYS.contains(key.toLowerCase(Locale.ROOT));
    }

    public static String headerValue(String name, String value) {
        return isSensitiveHeader(name) ? MASK : value;
    }

    public static Map<String, String> headers(Map<String, String> headers) {
        Map<String, String> result = new LinkedHashMap<>();
        if (headers == null) {
            return result;
        }
        headers.forEach((key, value) -> result.put(key, headerValue(key, value)));
        return result;
    }

    public static Map<String, java.util.List<String>> multiHeaders(Map<String, java.util.List<String>> headers) {
        Map<String, java.util.List<String>> result = new LinkedHashMap<>();
        if (headers == null) {
            return result;
        }
        headers.forEach((key, value) -> result.put(key, isSensitiveHeader(key)
                ? java.util.List.of(MASK)
                : java.util.List.copyOf(value)));
        return result;
    }

    public static String text(String value) {
        if (value == null) {
            return null;
        }
        String result = BEARER.matcher(value).replaceAll("$1" + MASK);
        result = ED25519_SIG.matcher(result).replaceAll("$1" + MASK);
        result = HWID.matcher(result).replaceAll("$1" + MASK);
        result = JSON_SECRET.matcher(result).replaceAll("$1\"" + MASK + "\"");
        result = QUERY_SECRET.matcher(result).replaceAll("$1" + MASK);
        return result;
    }

    public static String json(String json) {
        if (json == null) {
            return null;
        }
        try {
            com.google.gson.JsonElement element = com.google.gson.JsonParser.parseString(json);
            redactElement(element);
            return Json.COMPACT.toJson(element);
        } catch (RuntimeException e) {
            return text(json);
        }
    }

    private static void redactElement(com.google.gson.JsonElement element) {
        if (element == null) {
            return;
        }
        if (element.isJsonObject()) {
            com.google.gson.JsonObject object = element.getAsJsonObject();
            for (String key : new java.util.ArrayList<>(object.keySet())) {
                if (isSensitiveKey(key)) {
                    object.addProperty(key, MASK);
                } else {
                    redactElement(object.get(key));
                }
            }
        } else if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(Redactor::redactElement);
        }
    }

    public static String url(java.net.URI uri) {
        if (uri == null) {
            return null;
        }
        String value = uri.toString();
        return QUERY_SECRET.matcher(value).replaceAll("$1" + MASK);
    }

    public static String bytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return "";
        }
        try {
            return text(new String(bytes, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return "<" + bytes.length + " bytes>";
        }
    }
}
