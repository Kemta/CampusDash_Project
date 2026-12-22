package com.example.campusdashcommon;

import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.time.temporal.TemporalAccessor;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Turns parameters and results into short, safe log text for {@link LoggingAspect}.
 *
 * <p>Values whose name contains password, token, secret, hash or similar are printed as {@code ***}. Records
 * (our request and response classes) are printed field by field. Any other object, such as a JPA entity, is
 * printed as its class name only, because its {@code toString()} could reveal secrets or load data.
 */
final class LogFormatter {

    private static final String HIDDEN = "***";
    private static final int MAX_LENGTH = 200;
    private static final int MAX_DEPTH = 3;
    private static final Pattern SENSITIVE = Pattern.compile(
            "password|passwd|passcode|token|jwt|secret|credential|hash|authorization", Pattern.CASE_INSENSITIVE);

    private LogFormatter() {
    }

    /** @param names the parameter names, or {@code null} when they are not known */
    static String arguments(String[] names, Object[] values) {
        StringJoiner joined = new StringJoiner(", ");
        for (int i = 0; i < values.length; i++) {
            if (names != null && i < names.length) {
                joined.add(names[i] + "=" + value(names[i], values[i]));
            } else {
                // Unknown name: plain text could be a password, so it is hidden.
                joined.add(values[i] instanceof CharSequence ? HIDDEN : value(null, values[i]));
            }
        }
        return joined.toString();
    }

    static String value(String name, Object value) {
        return value(name, value, 0);
    }

    private static String value(String name, Object value, int depth) {
        if (value == null) {
            return "null";
        }
        if (name != null && SENSITIVE.matcher(name).find()) {
            return HIDDEN;
        }
        if (value instanceof CharSequence || value instanceof Number || value instanceof Boolean
                || value instanceof Character || value instanceof Enum<?> || value instanceof UUID
                || value instanceof TemporalAccessor) {
            return text(value.toString());
        }
        if (value instanceof Optional<?> optional) {
            return optional.isEmpty() ? "empty" : value(name, optional.get(), depth);
        }
        if (value instanceof Collection<?> collection) {
            return "[" + collection.size() + " items]";
        }
        if (value instanceof Map<?, ?> map) {
            return "{" + map.size() + " entries}";
        }
        if (value instanceof Record && depth < MAX_DEPTH) {
            return fields(value, depth);
        }
        return value.getClass().getSimpleName();
    }

    private static String fields(Object value, int depth) {
        StringJoiner joined = new StringJoiner(", ", value.getClass().getSimpleName() + "[", "]");
        for (RecordComponent component : value.getClass().getRecordComponents()) {
            String shown;
            try {
                Method accessor = component.getAccessor();
                accessor.setAccessible(true);
                shown = value(component.getName(), accessor.invoke(value), depth + 1);
            } catch (ReflectiveOperationException | RuntimeException unreadable) {
                shown = "?"; // logging must never make the business call fail
            }
            joined.add(component.getName() + "=" + shown);
        }
        return joined.toString();
    }

    /** One line, limited length: user input cannot add fake log lines or flood the log. */
    static String text(String text) {
        if (text == null) {
            return "null";
        }
        String oneLine = text.replaceAll("\\p{Cntrl}", " ");
        return oneLine.length() <= MAX_LENGTH ? oneLine : oneLine.substring(0, MAX_LENGTH) + "...";
    }
}
