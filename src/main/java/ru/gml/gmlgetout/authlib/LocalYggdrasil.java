package ru.gml.gmlgetout.authlib;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import ru.gml.gmlgetout.util.Json;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Offline/local Yggdrasil implementation for the signed-in GML player. It never accepts arbitrary credentials. */
public final class LocalYggdrasil {
    private final BridgeTokens tokens;
    private final SkinService skins;
    private final Map<String, Joined> joined = new ConcurrentHashMap<>();

    public LocalYggdrasil(BridgeTokens tokens, SkinService skins) {
        this.tokens = tokens;
        this.skins = skins;
    }

    private record Joined(String username, UUID uuid, long at) {
    }

    public void handle(HttpExchange exchange, String method, String path) throws IOException {
        try {
            if (path.endsWith("/authenticate") || path.endsWith("/refresh")) {
                if (!method.equals("POST")) {
                    Exchange.writeEmpty(exchange, 405);
                    return;
                }
                JsonObject request = parse(Exchange.bodyString(exchange, 2 * 1024 * 1024));
                String accessToken = Json.optString(request, "accessToken", "");
                if (!tokenMatches(accessToken)) {
                    Exchange.yggdrasilError(exchange, 403, "ForbiddenOperationException",
                            "Use the GML: Get Out! sign-in screen; local mode only accepts the current GML session.");
                    return;
                }
                BridgeTokens.PlayerInfo player = tokens.player();
                if (player == null || player.uuid() == null) {
                    Exchange.yggdrasilError(exchange, 403, "ForbiddenOperationException",
                            "No GML player profile is available.");
                    return;
                }
                JsonObject response = new JsonObject();
                response.addProperty("accessToken", tokens.accessToken() == null ? accessToken : tokens.accessToken());
                response.addProperty("tokenType", "Bearer");
                response.addProperty("expiresIn", 86400);
                response.add("selectedProfile", profileBody(player.uuid(), player.name(), false));
                Exchange.writeJson(exchange, 200, response);
                return;
            }
            if (path.endsWith("/validate")) {
                String token = tokenFromBody(Exchange.bodyString(exchange, 1024 * 1024));
                if (tokenMatches(token)) {
                    Exchange.writeEmpty(exchange, 204);
                } else {
                    Exchange.yggdrasilError(exchange, 403, "ForbiddenOperationException", "Invalid token");
                }
                return;
            }
            if (path.endsWith("/invalidate") || path.endsWith("/signout")) {
                Exchange.writeEmpty(exchange, 204);
                return;
            }
            if (path.endsWith("/session/minecraft/join")) {
                if (!method.equals("POST")) {
                    Exchange.writeEmpty(exchange, 405);
                    return;
                }
                JsonObject request = parse(Exchange.bodyString(exchange, 2 * 1024 * 1024));
                String accessToken = Json.optString(request, "accessToken", "");
                String serverId = Json.optString(request, "serverId", "");
                if (!tokenMatches(accessToken) || serverId.isBlank()) {
                    Exchange.yggdrasilError(exchange, 403, "ForbiddenOperationException", "Invalid session");
                    return;
                }
                BridgeTokens.PlayerInfo player = tokens.player();
                if (player == null || player.uuid() == null) {
                    Exchange.yggdrasilError(exchange, 403, "ForbiddenOperationException", "No selected profile");
                    return;
                }
                if (joined.size() > 1024) {
                    joined.clear();
                }
                joined.put(serverId, new Joined(player.name(), player.uuid(), System.currentTimeMillis()));
                Exchange.writeEmpty(exchange, 204);
                return;
            }
            if (path.contains("/session/minecraft/hasJoined")) {
                Map<String, String> query = Exchange.query(exchange);
                String serverId = query.getOrDefault("serverId", "");
                String username = query.getOrDefault("username", "");
                Joined session = joined.get(serverId);
                if (session == null || !session.username().equalsIgnoreCase(username)) {
                    Exchange.writeEmpty(exchange, 204);
                    return;
                }
                Exchange.writeJson(exchange, 200, profileBody(session.uuid(), session.username(), true));
                return;
            }
            if (path.contains("/session/minecraft/profile/")) {
                String id = path.substring(path.lastIndexOf('/') + 1);
                UUID uuid = parseUuid(id);
                BridgeTokens.PlayerInfo player = tokens.player();
                if (uuid == null || player == null || !uuid.equals(player.uuid())) {
                    Exchange.writeEmpty(exchange, 204);
                    return;
                }
                Exchange.writeJson(exchange, 200, profileBody(player.uuid(), player.name(), true));
                return;
            }
            if (path.equals("/api/profiles/minecraft") || path.endsWith("/api/profiles/minecraft")) {
                JsonArray requested = JsonParser.parseString(Exchange.bodyString(exchange, 1024 * 1024)).getAsJsonArray();
                BridgeTokens.PlayerInfo player = tokens.player();
                JsonArray result = new JsonArray();
                if (player != null) {
                    for (JsonElement element : requested) {
                        if (element.isJsonPrimitive() && element.getAsString().equalsIgnoreCase(player.name())) {
                            JsonObject profile = new JsonObject();
                            profile.addProperty("id", player.uuid().toString().replace("-", ""));
                            profile.addProperty("name", player.name());
                            result.add(profile);
                            break;
                        }
                    }
                }
                Exchange.writeText(exchange, 200, "application/json; charset=utf-8", Json.COMPACT.toJson(result));
                return;
            }
            Exchange.writeEmpty(exchange, 404);
        } catch (Exception e) {
            Exchange.yggdrasilError(exchange, 400, "IllegalArgumentException", "Malformed Yggdrasil request");
        }
    }

    private JsonObject profileBody(UUID uuid, String name, boolean textures) {
        JsonObject profile = new JsonObject();
        profile.addProperty("id", uuid.toString().replace("-", ""));
        profile.addProperty("name", name == null ? "" : name);
        if (textures && skins != null) {
            JsonObject property = skins.textureProperty(uuid, name, tokens.profileSlug());
            if (property != null) {
                JsonArray properties = new JsonArray();
                properties.add(property);
                profile.add("properties", properties);
            }
        }
        return profile;
    }

    private static JsonObject wrapArray(JsonArray array) {
        JsonObject wrapper = new JsonObject();
        wrapper.add("result", array);
        return wrapper;
    }

    private boolean tokenMatches(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        String access = tokens.accessToken();
        String game = tokens.gameSessionToken();
        return token.equals(access) || token.equals(game);
    }

    private static String tokenFromBody(String body) {
        try {
            JsonObject object = JsonParser.parseString(body).getAsJsonObject();
            return Json.optString(object, "accessToken", "");
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static JsonObject parse(String body) {
        return JsonParser.parseString(body).getAsJsonObject();
    }

    private static UUID parseUuid(String value) {
        if (value == null) {
            return null;
        }
        String clean = value.replace("-", "");
        if (clean.length() != 32) {
            return null;
        }
        try {
            return new UUID(Long.parseUnsignedLong(clean.substring(0, 16), 16),
                    Long.parseUnsignedLong(clean.substring(16), 16));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
