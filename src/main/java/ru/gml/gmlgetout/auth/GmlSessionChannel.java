package ru.gml.gmlgetout.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.gml.gmlgetout.util.Json;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Reads a game-session token supplied by the official GML launcher through --gml-session-channel.
 * The token is kept in memory only and is never printed, logged or placed in a command line.
 */
public final class GmlSessionChannel {
    private static final Logger LOG = LoggerFactory.getLogger("gmlgetout/session-channel");
    private static final long MAX_TOKEN_BYTES = 64 * 1024;

    private GmlSessionChannel() {
    }

    public static Optional<String> readFromLaunch(String argumentName, boolean readStdin) {
        String channel = findArgument(argumentName);
        if (channel == null || channel.isBlank()) {
            return Optional.empty();
        }
        if (readStdin) {
            Optional<String> stdin = readStdinToken();
            if (stdin.isPresent()) {
                return stdin;
            }
        }
        Optional<String> file = readChannel(channel);
        if (file.isPresent()) {
            return file;
        }
        LOG.info("A GML session channel was supplied but no token could be read; falling back to the bridge login.");
        return Optional.empty();
    }

    public static String findArgument(String name) {
        List<String> arguments = new ArrayList<>();
        String command = System.getProperty("sun.java.command");
        if (command != null) {
            arguments.addAll(splitCommand(command));
        }
        try {
            ProcessHandle.current().info().arguments().ifPresent(values -> arguments.addAll(List.of(values)));
        } catch (RuntimeException ignored) {
        }
        arguments.addAll(ManagementFactory.getRuntimeMXBean().getInputArguments());
        for (int i = 0; i < arguments.size(); i++) {
            String argument = arguments.get(i);
            if (argument == null) {
                continue;
            }
            if (argument.equals(name) && i + 1 < arguments.size()) {
                return arguments.get(i + 1);
            }
            if (argument.startsWith(name + "=")) {
                return argument.substring(name.length() + 1);
            }
        }
        return null;
    }

    private static List<String> splitCommand(String command) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (char c : command.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
            } else if (Character.isWhitespace(c) && !quoted) {
                if (!current.isEmpty()) {
                    result.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            result.add(current.toString());
        }
        return result;
    }

    private static Optional<String> readStdinToken() {
        CompletableFuture<String> future = CompletableFuture.supplyAsync(() -> {
            try {
                BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
                char[] buffer = new char[8192];
                int read = reader.read(buffer, 0, buffer.length);
                return read <= 0 ? "" : new String(buffer, 0, read);
            } catch (Exception e) {
                return "";
            }
        });
        try {
            String value = future.get(5, TimeUnit.SECONDS);
            return parseToken(value);
        } catch (Exception e) {
            future.cancel(true);
            return Optional.empty();
        }
    }

    private static Optional<String> readChannel(String channel) {
        try {
            Path path = Path.of(channel);
            if (!Files.exists(path)) {
                Path pipe = Path.of("\\\\.\\pipe\\" + channel);
                if (Files.exists(pipe)) {
                    path = pipe;
                } else {
                    return Optional.empty();
                }
            }
            Path finalPath = path;
            CompletableFuture<String> future = CompletableFuture.supplyAsync(() -> {
                try {
                    byte[] bytes = Files.readAllBytes(finalPath);
                    if (bytes.length > MAX_TOKEN_BYTES) {
                        return "";
                    }
                    return new String(bytes, StandardCharsets.UTF_8);
                } catch (Exception e) {
                    return "";
                }
            });
            try {
                String value = future.get(5, TimeUnit.SECONDS);
                return parseToken(value);
            } catch (Exception e) {
                future.cancel(true);
                return Optional.empty();
            }
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    static Optional<String> parseToken(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String value = raw.trim();
        if (value.isEmpty() || value.length() > MAX_TOKEN_BYTES) {
            return Optional.empty();
        }
        if (value.startsWith("{")) {
            try {
                var object = Json.object(value);
                for (String key : List.of("gameSessionToken", "sessionToken", "token", "accessToken")) {
                    if (object.has(key) && object.get(key).isJsonPrimitive()) {
                        String token = object.get(key).getAsString().trim();
                        if (!token.isEmpty()) {
                            return Optional.of(token);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
            }
            return Optional.empty();
        }
        // A plain token may be JSON-quoted by a launcher.
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1);
        }
        if (value.contains("\n")) {
            value = value.lines().findFirst().orElse("");
        }
        return value.isBlank() ? Optional.empty() : Optional.of(value.trim());
    }
}
