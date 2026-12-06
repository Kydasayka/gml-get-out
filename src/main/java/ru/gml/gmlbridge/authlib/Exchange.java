package ru.gml.gmlbridge.authlib;

import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import ru.gml.gmlbridge.util.Json;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Small helpers shared by the local authlib handlers. */
public final class Exchange {
    private Exchange() {
    }

    public static byte[] readBody(HttpExchange exchange, int maxBytes) throws IOException {
        try (InputStream input = exchange.getRequestBody()) {
            return input.readNBytes(maxBytes + 1);
        }
    }

    public static String bodyString(HttpExchange exchange, int maxBytes) throws IOException {
        byte[] bytes = readBody(exchange, maxBytes);
        if (bytes.length > maxBytes) {
            throw new IOException("Request body is too large");
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    public static Map<String, String> query(HttpExchange exchange) {
        Map<String, String> result = new LinkedHashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        for (String part : raw.split("&")) {
            int equals = part.indexOf('=');
            String key = equals < 0 ? part : part.substring(0, equals);
            String value = equals < 0 ? "" : part.substring(equals + 1);
            try {
                result.put(URLDecoder.decode(key, StandardCharsets.UTF_8),
                        URLDecoder.decode(value, StandardCharsets.UTF_8));
            } catch (RuntimeException ignored) {
            }
        }
        return result;
    }

    public static void writeJson(HttpExchange exchange, int status, JsonObject body) throws IOException {
        write(exchange, status, "application/json; charset=utf-8", Json.COMPACT.toJson(body));
    }

    public static void writeText(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        write(exchange, status, contentType, body);
    }

    public static void writeBytes(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        } finally {
            exchange.close();
        }
    }

    public static void writeEmpty(HttpExchange exchange, int status) throws IOException {
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, -1);
        exchange.close();
    }

    public static void yggdrasilError(HttpExchange exchange, int status, String error, String message) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("error", error == null ? "ForbiddenOperationException" : error);
        body.addProperty("errorMessage", message == null ? "Request failed" : message);
        writeJson(exchange, status, body);
    }

    private static void write(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        writeBytes(exchange, status, contentType, body.getBytes(StandardCharsets.UTF_8));
    }
}
