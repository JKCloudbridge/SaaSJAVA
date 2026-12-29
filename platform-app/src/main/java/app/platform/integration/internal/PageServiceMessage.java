package app.platform.integration.internal;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The exact message of a call to the page service (CP1, ADR-0323). Every fact is a field of the one JSON document,
 * and the
 * signature covers exactly these bytes, so nothing the service acts on travels outside them: not the page, not the
 * path,
 * not the person. Fixed order of fields, so the same call always has the same bytes.
 *
 * <pre>{"version":1,"type":"call","callId":"...","requestId":"...","time":"2026-12-29T09:30:00Z",
 * "organization":"...","user":"...","page":"Inspection__c","path":"/quotes/calculate","input":{...}}</pre>
 *
 * <p>It names the person only by the identifier the platform knows them by: no name, no address, no role, no token. The
 * service must check that identifier before it returns data (the guide says so). The {@code ping} of a test has the
 * same
 * head and no page, path or input.
 */
final class PageServiceMessage {

    /** The version of this message; a change of its shape is a new number. */
    static final int VERSION = 1;

    private PageServiceMessage() {
    }

    /** The message of a call. */
    static byte[] call(JsonMapper mapper, UUID callId, String requestId, Instant time, UUID organization, UUID user,
            String page, String path, Object input) {
        ObjectNode message = head(mapper, "call", callId, requestId, time, organization, user);
        message.put("page", page);
        message.put("path", path);
        message.set("input", input == null ? mapper.nullNode() : mapper.valueToTree(input));
        return mapper.writeValueAsString(message).getBytes(StandardCharsets.UTF_8);
    }

    /** The message of a test: the head only. */
    static byte[] ping(JsonMapper mapper, UUID callId, Instant time, UUID organization, UUID user) {
        ObjectNode message = head(mapper, "ping", callId, callId.toString(), time, organization, user);
        return mapper.writeValueAsString(message).getBytes(StandardCharsets.UTF_8);
    }

    private static ObjectNode head(JsonMapper mapper, String type, UUID callId, String requestId, Instant time,
            UUID organization, UUID user) {
        ObjectNode message = mapper.createObjectNode();
        message.put("version", VERSION);
        message.put("type", type);
        message.put("callId", callId.toString());
        message.put("requestId", requestId);
        message.put("time", time.truncatedTo(ChronoUnit.SECONDS).toString());
        message.put("organization", organization.toString());
        message.put("user", user.toString());
        return message;
    }

    /** The JSON the service answered, or null when the text is not exactly one JSON document. */
    static JsonNode parse(JsonMapper mapper, byte[] body) {
        try {
            JsonNode node = mapper.readTree(new String(body, StandardCharsets.UTF_8));
            return node == null || node.isMissingNode() ? null : node;
        } catch (RuntimeException notJson) {
            return null;
        }
    }
}
