package app.platform.integration.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The signed message of a call (CP1, ADR-0323): every fact is inside the signed bytes, and nothing else is. */
class PageServiceMessageTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final UUID CALL = UUID.fromString("0190c1f4-8a2b-7c3d-9e4f-0123456789ab");
    private static final UUID ORGANIZATION = UUID.fromString("0190c1f4-8a2b-7c3d-9e4f-0123456789ac");
    private static final UUID USER = UUID.fromString("0190c1f4-8a2b-7c3d-9e4f-0123456789ad");
    private static final Instant TIME = Instant.parse("2026-12-29T09:30:00.789Z");

    @Test
    void theMessageHoldsEveryFactTheServiceActsOn() throws Exception {
        byte[] bytes = PageServiceMessage.call(MAPPER, CALL, "req-7", TIME, ORGANIZATION, USER, "Quotes__c",
                "/quotes/calculate", Map.of("lines", List.of(Map.of("sku", "A", "count", 3))));

        JsonNode message = MAPPER.readTree(new String(bytes, StandardCharsets.UTF_8));

        assertThat(message.get("version").asInt()).isEqualTo(PageServiceMessage.VERSION);
        assertThat(message.get("type").asString()).isEqualTo("call");
        assertThat(message.get("callId").asString()).isEqualTo(CALL.toString());
        assertThat(message.get("requestId").asString()).isEqualTo("req-7");
        assertThat(message.get("time").asString()).isEqualTo("2026-12-29T09:30:00Z");
        assertThat(message.get("organization").asString()).isEqualTo(ORGANIZATION.toString());
        assertThat(message.get("user").asString()).isEqualTo(USER.toString());
        assertThat(message.get("page").asString()).isEqualTo("Quotes__c");
        assertThat(message.get("path").asString()).isEqualTo("/quotes/calculate");
        assertThat(message.get("input").get("lines").get(0).get("count").asInt()).isEqualTo(3);
        assertThat(message.propertyNames()).containsExactlyInAnyOrder("version", "type", "callId", "requestId",
                "time", "organization", "user", "page", "path", "input");
    }

    @Test
    void aTestMessageHasTheHeadAndNoPageNoPathAndNoInput() throws Exception {
        byte[] bytes = PageServiceMessage.ping(MAPPER, CALL, TIME, ORGANIZATION, USER);

        JsonNode message = MAPPER.readTree(new String(bytes, StandardCharsets.UTF_8));

        assertThat(message.get("type").asString()).isEqualTo("ping");
        assertThat(message.has("page")).isFalse();
        assertThat(message.has("path")).isFalse();
        assertThat(message.has("input")).isFalse();
    }

    @Test
    void theSameCallAlwaysHasTheSameBytes() {
        byte[] first = PageServiceMessage.call(MAPPER, CALL, "r", TIME, ORGANIZATION, USER, "P__c", "/a", Map.of());
        byte[] second = PageServiceMessage.call(MAPPER, CALL, "r", TIME, ORGANIZATION, USER, "P__c", "/a", Map.of());

        assertThat(first).isEqualTo(second);
    }

    @Test
    void textInTheInputStaysDataAndCannotAddAFactToTheHead() throws Exception {
        String hostile = "\",\"page\":\"Other__c\",\"user\":\"x\"";
        byte[] bytes = PageServiceMessage.call(MAPPER, CALL, "r", TIME, ORGANIZATION, USER, "P__c", "/a",
                Map.of("text", hostile));

        JsonNode message = MAPPER.readTree(new String(bytes, StandardCharsets.UTF_8));

        assertThat(message.get("page").asString()).isEqualTo("P__c");
        assertThat(message.get("user").asString()).isEqualTo(USER.toString());
        assertThat(message.get("input").get("text").asString()).isEqualTo(hostile);
    }

    @Test
    void whatTheServiceAnswersMustBeExactlyOneJsonDocument() {
        assertThat(PageServiceMessage.parse(MAPPER, "{\"a\":1}".getBytes(StandardCharsets.UTF_8))).isNotNull();
        assertThat(PageServiceMessage.parse(MAPPER, "[1,2]".getBytes(StandardCharsets.UTF_8))).isNotNull();
        assertThat(PageServiceMessage.parse(MAPPER, "<html>".getBytes(StandardCharsets.UTF_8))).isNull();
        assertThat(PageServiceMessage.parse(MAPPER, "{\"a\":".getBytes(StandardCharsets.UTF_8))).isNull();
    }
}
