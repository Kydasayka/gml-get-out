package ru.gml.gmlgetout.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Metadata for one editable configuration value. Used by the settings screen and JSON import/export. */
public record ConfigEntry(
        String section,
        String key,
        ModConfigSpec.ConfigValue<?> value,
        Object defaultValue,
        Kind kind,
        String comment,
        boolean secret,
        int min,
        int max
) {
    public enum Kind {
        BOOLEAN,
        INTEGER,
        STRING,
        LIST,
        SECRET
    }

    public String fullKey() {
        return section + "." + key;
    }

    @SuppressWarnings("unchecked")
    public Object get() {
        try {
            return value.get();
        } catch (RuntimeException e) {
            return defaultValue;
        }
    }

    public String asText() {
        Object value = get();
        if (kind == Kind.LIST) {
            if (value instanceof List<?> list) {
                return String.join(", ", list.stream().map(String::valueOf).toList());
            }
            return "";
        }
        return value == null ? "" : String.valueOf(value);
    }

    public boolean asBoolean() {
        Object value = get();
        return value instanceof Boolean bool && bool;
    }

    public int asInt() {
        Object value = get();
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return min;
        }
    }

    public List<String> asList() {
        Object value = get();
        if (value instanceof List<?> list) {
            List<String> result = new ArrayList<>();
            for (Object item : list) {
                result.add(String.valueOf(item));
            }
            return result;
        }
        return List.of();
    }

    public void setText(String text) {
        String safe = text == null ? "" : text;
        switch (kind) {
            case BOOLEAN -> setBoolean(Boolean.parseBoolean(safe));
            case INTEGER -> {
                try {
                    int parsed = Integer.parseInt(safe.trim());
                    setInteger(Math.max(min, Math.min(max, parsed)));
                } catch (NumberFormatException ignored) {
                    // Invalid input is rejected instead of silently replacing the value.
                }
            }
            case LIST -> {
                List<String> items = new ArrayList<>();
                for (String part : safe.split("[,\\n]")) {
                    String trimmed = part.trim();
                    if (!trimmed.isEmpty()) {
                        items.add(trimmed);
                    }
                }
                setRaw(items);
            }
            case SECRET, STRING -> setRaw(safe);
        }
    }

    public void setBoolean(boolean value) {
        setRaw(value);
    }

    public void setInteger(int value) {
        setRaw(Math.max(min, Math.min(max, value)));
    }

    @SuppressWarnings("unchecked")
    public void setRaw(Object value) {
        ((ModConfigSpec.ConfigValue<Object>) this.value).set(value);
    }

    public void reset() {
        if (defaultValue instanceof List<?> list) {
            setRaw(new ArrayList<>(list));
        } else {
            setRaw(defaultValue);
        }
    }

    public boolean differsFromDefault() {
        Object current = get();
        if (current instanceof List<?> a && defaultValue instanceof List<?> b) {
            return !a.equals(b);
        }
        return !Objects.equals(String.valueOf(current), String.valueOf(defaultValue));
    }

    public String labelKey() {
        return "gmlgetout.config." + section + "." + key;
    }
}
