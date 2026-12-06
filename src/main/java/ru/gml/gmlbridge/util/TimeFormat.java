package ru.gml.gmlbridge.util;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** ISO-8601 parsing tolerant of offset-less timestamps returned by older GML deployments. */
public final class TimeFormat {
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'UTC'")
            .withZone(ZoneOffset.UTC);

    private TimeFormat() {
    }

    public static Instant parseInstant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        try {
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ignored) {
        }
        try {
            return OffsetDateTime.parse(trimmed).toInstant();
        } catch (DateTimeParseException ignored) {
        }
        try {
            return java.time.LocalDateTime.parse(trimmed).toInstant(ZoneOffset.UTC);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    public static boolean isExpired(String value, Duration skew) {
        Instant instant = parseInstant(value);
        if (instant == null) {
            return false;
        }
        return instant.isBefore(Instant.now().plus(skew == null ? Duration.ZERO : skew));
    }

    public static String remaining(String value) {
        Instant instant = parseInstant(value);
        if (instant == null) {
            return "?";
        }
        Duration duration = Duration.between(Instant.now(), instant);
        if (duration.isNegative()) {
            return "expired";
        }
        return IO.formatDuration(duration.toSeconds());
    }

    public static String display(String value) {
        Instant instant = parseInstant(value);
        return instant == null ? String.valueOf(value) : DISPLAY.format(instant);
    }

    public static String nowIso() {
        return Instant.now().toString();
    }
}
