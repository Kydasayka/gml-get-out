package ru.gml.gmlbridge.api;

import ru.gml.gmlbridge.util.Redactor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Bounded in-memory request log. Sensitive headers are redacted before they are stored. */
public final class RequestLog {
    public static final int CAPACITY = 250;

    public static final class Entry {
        public final long timestampMs;
        public final String method;
        public final String url;
        public final int attempt;
        public final int status;
        public final long durationMs;
        public final long bytes;
        public final Map<String, String> requestHeaders;
        public final Map<String, List<String>> responseHeaders;
        public final String error;
        public final String responsePreview;
        public final ru.gml.gmlbridge.util.Http.Request originalRequest;

        Entry(long timestampMs, String method, String url, int attempt, int status, long durationMs, long bytes,
              Map<String, String> requestHeaders, Map<String, List<String>> responseHeaders, String error,
              String responsePreview, ru.gml.gmlbridge.util.Http.Request originalRequest) {
            this.timestampMs = timestampMs;
            this.method = method;
            this.url = url;
            this.attempt = attempt;
            this.status = status;
            this.durationMs = durationMs;
            this.bytes = bytes;
            this.requestHeaders = requestHeaders;
            this.responseHeaders = responseHeaders;
            this.error = error;
            this.responsePreview = responsePreview;
            this.originalRequest = originalRequest;
        }

        public String curl() {
            StringBuilder builder = new StringBuilder("curl -X ").append(method)
                    .append(" '").append(url).append("'");
            requestHeaders.forEach((key, value) ->
                    builder.append(" \\\n  -H '").append(key).append(": ").append(value).append("'"));
            if (originalRequest != null && originalRequest.body() != null && originalRequest.body().length > 0) {
                String body = Redactor.bytes(originalRequest.body());
                if (!body.contains("***")) {
                    builder.append(" \\\n  --data-raw '").append(body.replace("'", "'\\''")).append("'");
                }
            }
            return builder.toString();
        }
    }

    private final ArrayList<Entry> entries = new ArrayList<>();
    private final int capacity;
    private volatile boolean enabled = true;

    public RequestLog() {
        this(CAPACITY);
    }

    public RequestLog(int capacity) {
        this.capacity = Math.max(10, capacity);
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public synchronized void add(ru.gml.gmlbridge.util.Http.Request request, int attempt, Integer status,
                                 long durationMs, long bytes, Map<String, List<String>> responseHeaders,
                                 String error, String responsePreview) {
        if (!enabled) {
            return;
        }
        String method = request == null ? "?" : request.method();
        String url = request == null ? "?" : Redactor.url(request.uri());
        Map<String, String> requestHeaders = request == null ? Map.of() : Redactor.headers(request.headers());
        Map<String, List<String>> safeResponse = Redactor.multiHeaders(responseHeaders);
        String safeError = Redactor.text(error);
        String safePreview = responsePreview == null ? null : Redactor.text(responsePreview);
        entries.add(new Entry(System.currentTimeMillis(), method, url, attempt, status == null ? -1 : status,
                durationMs, bytes, requestHeaders, safeResponse, safeError, safePreview,
                sensitiveSafeOriginal(request)));
        while (entries.size() > capacity) {
            entries.remove(0);
        }
    }

    private ru.gml.gmlbridge.util.Http.Request sensitiveSafeOriginal(ru.gml.gmlbridge.util.Http.Request request) {
        // The original request is kept in memory only so the debug screen can retry it. It is never serialized.
        return request;
    }

    public synchronized List<Entry> entries() {
        return List.copyOf(entries);
    }

    public synchronized Entry last() {
        return entries.isEmpty() ? null : entries.get(entries.size() - 1);
    }

    public synchronized void clear() {
        entries.clear();
    }

    public static Map<String, String> redact(Map<String, String> headers) {
        return Redactor.headers(headers);
    }

    public static Map<String, String> emptyHeaders() {
        return new LinkedHashMap<>();
    }
}
