package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.QueryPlan;
import app.platform.data.QueryPlan.Compare;
import app.platform.data.QueryPlan.Group;
import app.platform.data.QueryPlan.OwnedByAny;
import app.platform.data.QueryPlan.ShareGrantee;
import app.platform.data.QueryPlan.SharedWithAny;
import app.platform.data.QueryPlan.Slot;
import app.platform.data.QueryPlan.ValueKind;
import app.platform.sharedkernel.reporting.RecordFragment;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The fragment of the records a person may read is made by the builder the lists use (R1, ADR-0307 decision 2), and
 * what it holds is the list's own condition with its parameters renamed and nothing else. No database: the builder is
 * pure; the answer of the fragment for real viewers is held to the lists in {@code VisibleRecordsIT}.
 */
class VisibleFragmentTest {

    private static final UUID TENANT = UUID.fromString("00000000-0000-7000-8000-0000000000aa");

    private static QueryPlan.Node status() {
        return new QueryPlan.Test(new Slot("s_text_2", "status", ValueKind.TEXT), Compare.IN, List.of("APPROVED"));
    }

    private static QueryPlan.Node admission() {
        return new Group(false, List.of(new OwnedByAny(List.of(UUID.randomUUID(), UUID.randomUUID())),
                new SharedWithAny(List.of(new ShareGrantee("USER", UUID.randomUUID()),
                        new ShareGrantee("GROUP", UUID.randomUUID())), 1)));
    }

    @Test
    void theConditionIsTheListsOwnConditionForTheSamePlan() {
        QueryPlan.Node where = new Group(true, List.of(status(), admission()));
        JsonbQuerySql.Built list = JsonbQuerySql.build(new QueryPlan("Fill", where, List.of(), null, 50));

        RecordFragment fragment = DefaultVisibleRecords.fragment("Fill", TENANT, List.of(status(), admission()));

        // The list's filter, with its parameters renamed in the order they appear, is inside the fragment.
        String renamed = renamed(list.filter(), fragment);
        assertThat(fragment.sql()).contains(renamed);
        assertThat(fragment.sql()).startsWith("select r.id from object_record r where r.tenant_id = :q1 "
                + "and r.object_api_name = :q2 and r.deleted_at is null and (");
    }

    @Test
    void everyValueTravelsAsANumberedParameter() {
        RecordFragment fragment = DefaultVisibleRecords.fragment("Fill", TENANT, List.of(status(), admission()));

        assertThat(fragment.parameters().get("q1")).isEqualTo(TENANT);
        assertThat(fragment.parameters().get("q2")).isEqualTo("Fill");
        assertThat(fragment.parameters().values()).contains("APPROVED");
        Matcher names = Pattern.compile(":(q[0-9]+)").matcher(fragment.sql());
        int found = 0;
        while (names.find()) {
            assertThat(fragment.parameters()).containsKey(names.group(1));
            found++;
        }
        assertThat(found).isGreaterThan(5);
        assertThat(fragment.sql()).doesNotContain(":tenant").doesNotContain(":object").doesNotContain("APPROVED");
    }

    @Test
    void aPersonWhoReadsEveryRecordGetsTheBareSelectOfTheObject() {
        RecordFragment fragment = DefaultVisibleRecords.fragment("Fill", TENANT, List.of());

        assertThat(fragment.sql()).isEqualTo("select r.id from object_record r where r.tenant_id = :q1 "
                + "and r.object_api_name = :q2 and r.deleted_at is null");
        assertThat(fragment.parameters()).hasSize(2);
    }

    @Test
    void aPersonWhoReadsNothingGetsAConditionThatIsFalse() {
        RecordFragment fragment = DefaultVisibleRecords.fragment("Fill", TENANT, List.of(new QueryPlan.NoRecords()));

        assertThat(fragment.sql()).endsWith("and (false)");
    }

    /** The list's text with its parameters renamed the way the fragment names them, to be found inside it. */
    private static String renamed(String filter, RecordFragment fragment) {
        // The fragment numbers q1 and q2 for the organization and the object; the filter's own names follow.
        Matcher matcher = Pattern.compile(":([A-Za-z][A-Za-z0-9_]*)").matcher(filter);
        java.util.Map<String, String> names = new java.util.LinkedHashMap<>();
        names.put("tenant", "q1");
        names.put("object", "q2");
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String renamed = names.computeIfAbsent(matcher.group(1), key -> "q" + (names.size() + 1));
            matcher.appendReplacement(out, ":" + renamed);
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
