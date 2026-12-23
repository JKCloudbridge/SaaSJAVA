package app.platform.data.internal;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * Where a page of groups ended (R1D, ADR-0311), as text a client hands back: a fingerprint of the question (a cursor is
 * good only for the question that made it), how many groups the earlier pages returned (the bound of one question
 * counts over its pages) and the values of the terms of the order in the last group, a missing value as null. Like
 * every cursor of the platform it is not a secret and not signed (ADR-0011): a made-up cursor can only move the caller
 * within what they may already read, because every page is judged again from the start. It carries values of fields the
 * caller can read (the keys and totals passed the field check), so it is never logged.
 *
 * @param signature the fingerprint of the question
 * @param returned how many groups the earlier pages returned
 * @param values the values of the order terms of the last group
 */
record GroupCursor(String signature, int returned, List<String> values) {

    private static final int MAX_CHARS = 8_000;

    GroupCursor {
        values = java.util.Collections.unmodifiableList(new ArrayList<>(values));
    }

    /** The text of the cursor: fields with their length in front, so no character of a value can break it. */
    String encode() {
        StringBuilder text = new StringBuilder();
        field(text, signature);
        field(text, Integer.toString(returned));
        values.forEach(value -> field(text, value));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void field(StringBuilder text, String value) {
        if (value == null) {
            text.append("~;");
        } else {
            text.append(value.length()).append(':').append(value).append(';');
        }
    }

    /** The cursor a text holds, or empty when the text is not one this class made. */
    static Optional<GroupCursor> decode(String cursor) {
        if (cursor == null || cursor.isEmpty() || cursor.length() > MAX_CHARS) {
            return Optional.empty();
        }
        String text;
        try {
            text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        List<String> fields = new ArrayList<>();
        int at = 0;
        while (at < text.length()) {
            if (text.startsWith("~;", at)) {
                fields.add(null);
                at += 2;
                continue;
            }
            int colon = text.indexOf(':', at);
            if (colon < 0 || colon == at || colon - at > 5) {
                return Optional.empty();
            }
            int length;
            try {
                length = Integer.parseInt(text.substring(at, colon));
            } catch (NumberFormatException e) {
                return Optional.empty();
            }
            int end = colon + 1 + length;
            if (length < 0 || end >= text.length() || text.charAt(end) != ';') {
                return Optional.empty();
            }
            fields.add(text.substring(colon + 1, end));
            at = end + 1;
        }
        if (fields.size() < 2 || fields.get(0) == null || fields.get(1) == null) {
            return Optional.empty();
        }
        try {
            int returned = Integer.parseInt(fields.get(1));
            return returned < 0 ? Optional.empty()
                    : Optional.of(new GroupCursor(fields.get(0), returned, fields.subList(2, fields.size())));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** Prints a marker: the values are the organization's data. */
    @Override
    public String toString() {
        return "GroupCursor[redacted]";
    }
}
