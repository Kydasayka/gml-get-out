package ru.gml.gmlgetout.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import java.lang.reflect.Type;

/** Central Gson instances. Request bodies must serialize nulls because the GML API is strict about nullable fields. */
public final class Json {
    public static final Gson REQUEST = new GsonBuilder()
            .serializeNulls()
            .disableHtmlEscaping()
            .create();
    public static final Gson PRETTY = new GsonBuilder()
            .serializeNulls()
            .disableHtmlEscaping()
            .setPrettyPrinting()
            .create();
    public static final Gson COMPACT = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    private Json() {
    }

    public static String toJson(Object value) {
        return REQUEST.toJson(value);
    }

    public static String toPretty(Object value) {
        return PRETTY.toJson(value);
    }

    public static <T> T fromJson(String json, Class<T> type) {
        return COMPACT.fromJson(json, type);
    }

    public static <T> T fromJson(String json, Type type) {
        return COMPACT.fromJson(json, type);
    }

    public static JsonObject object(String json) {
        JsonElement element = JsonParser.parseString(json);
        if (!element.isJsonObject()) {
            throw new JsonSyntaxException("Expected a JSON object");
        }
        return element.getAsJsonObject();
    }

    public static JsonObject objectOrNull(String json) {
        try {
            JsonElement element = JsonParser.parseString(json);
            return element.isJsonObject() ? element.getAsJsonObject() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static boolean isObject(String json) {
        try {
            return JsonParser.parseString(json).isJsonObject();
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static String optString(JsonObject object, String key, String fallback) {
        JsonElement value = object == null ? null : object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
    }

    public static long optLong(JsonObject object, String key, long fallback) {
        JsonElement value = object == null ? null : object.get(key);
        try {
            return value != null && value.isJsonPrimitive() ? value.getAsLong() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    public static boolean optBoolean(JsonObject object, String key, boolean fallback) {
        JsonElement value = object == null ? null : object.get(key);
        try {
            return value != null && value.isJsonPrimitive() ? value.getAsBoolean() : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }
}
