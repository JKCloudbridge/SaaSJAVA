package app.platform.sharedkernel.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** A fragment is closed: only the fixed fragments of the record store and its own numbered parameters (R1). */
class RecordFragmentTest {

    private static final String GOOD = "select r.id from object_record r where r.tenant_id = :q1 "
            + "and r.object_api_name = :q2 and r.deleted_at is null and (id = any(cast(string_to_array(:q3, ',') "
            + "as uuid[])) and (case when pg_input_is_valid(x, 'numeric') then 1 end) = 1)";

    private static Map<String, Object> parameters() {
        return Map.of("q1", UUID.randomUUID(), "q2", "Fill", "q3", UUID.randomUUID().toString());
    }

    @Test
    void aFragmentOfTheFixedFragmentsAndItsOwnParametersIsAccepted() {
        RecordFragment fragment = new RecordFragment("Fill", GOOD, parameters());

        assertThat(fragment.parameters()).containsKeys("q1", "q2", "q3");
        assertThat(fragment.toString()).doesNotContain(fragment.parameters().get("q3").toString());
    }

    @Test
    void anythingThatCouldBeTypedTextIsRefused() {
        for (String hostile : List.of(
                GOOD + "; drop table object_record",
                GOOD.replace("x, 'numeric'", "x, 'numeric'; --"),
                GOOD + " -- comment",
                GOOD + " /* comment */",
                GOOD.replace("','", "'a'"),
                GOOD + " and name = 'abc'",
                GOOD.replace("select r.id", "delete r.id"),
                GOOD + " and 1 = $1",
                GOOD + " and 1 = :name")) {
            assertThatThrownBy(() -> new RecordFragment("Fill", hostile, parameters()))
                    .as(hostile).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void everyParameterIsDeclaredAndUsed() {
        Map<String, Object> missing = Map.of("q1", UUID.randomUUID(), "q2", "Fill");
        assertThatThrownBy(() -> new RecordFragment("Fill", GOOD, missing))
                .isInstanceOf(IllegalArgumentException.class);

        Map<String, Object> extra = new java.util.HashMap<>(parameters());
        extra.put("q9", "x");
        assertThatThrownBy(() -> new RecordFragment("Fill", GOOD, extra))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theObjectAndTheKindOfValueAreChecked() {
        assertThatThrownBy(() -> new RecordFragment("fill; drop", GOOD, parameters()))
                .isInstanceOf(IllegalArgumentException.class);
        Map<String, Object> odd = new java.util.HashMap<>(parameters());
        odd.put("q2", new Object());
        assertThatThrownBy(() -> new RecordFragment("Fill", GOOD, odd)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aConditionNamesAFieldAndAFewValues() {
        assertThat(new HeaderCondition("status", List.of("APPROVED")).toString()).isEqualTo("HeaderCondition[status]");
        assertThatThrownBy(() -> new HeaderCondition("status; x", List.of("A")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new HeaderCondition("status", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
