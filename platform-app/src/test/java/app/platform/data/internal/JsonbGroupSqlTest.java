package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.GroupPlan;
import app.platform.data.GroupPlan.PlanKey;
import app.platform.data.GroupPlan.PlanOrder;
import app.platform.data.GroupPlan.PlanTotal;
import app.platform.data.QueryPlan.Column;
import app.platform.data.QueryPlan.Compare;
import app.platform.data.QueryPlan.Group;
import app.platform.data.QueryPlan.Payload;
import app.platform.data.QueryPlan.Slot;
import app.platform.data.QueryPlan.Source;
import app.platform.data.QueryPlan.SystemColumn;
import app.platform.data.QueryPlan.ValueKind;
import app.platform.data.RecordGrouping.Aggregate;
import app.platform.data.RecordGrouping.Grain;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;

/**
 * The statement of a grouping question (R1D, ADR-0311): built from fixed fragments only. No name and no value a person
 * typed is ever part of the text; every placeholder has a parameter and every parameter a placeholder (a property over
 * random plans); the keys are read by position so the database never has to match a repeated parameter; the table is
 * not named here; a missing value comes last and the cursor continues exactly after the last group.
 */
class JsonbGroupSqlTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("(?<![:\\w]):([A-Za-z_][A-Za-z0-9_]*)");
    private static final Set<String> SUPPLIED_BY_THE_STORAGE = Set.of("tenant", "object", "limit");
    private static final String HOSTILE = "x'; drop table object_record; --";

    private static String everything(JsonbQuerySql.GroupBuilt built) {
        return built.select() + " " + built.filter() + " " + built.groupBy() + " " + built.after() + " "
                + built.order();
    }

    private static Set<String> placeholders(String sql) {
        Set<String> names = new HashSet<>();
        Matcher matcher = PLACEHOLDER.matcher(sql);
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    private static GroupPlan plan(List<PlanKey> keys, List<PlanTotal> totals, List<PlanOrder> order,
            List<String> after) {
        return new GroupPlan("Thing__c", null, keys, totals, order, after, 11);
    }

    private static PlanKey text(String column) {
        return new PlanKey(new Slot(column, "name__c", ValueKind.TEXT), null);
    }

    @Test
    void aHostileFieldNameAndValueAreOnlyEverParameters() {
        GroupPlan plan = new GroupPlan("Thing__c", new Group(true, List.of(
                new app.platform.data.QueryPlan.Test(new Payload(HOSTILE, ValueKind.TEXT), Compare.EQ,
                        List.of(HOSTILE)))),
                List.of(new PlanKey(new Payload(HOSTILE, ValueKind.TEXT), null)),
                List.of(new PlanTotal(Aggregate.SUM, new Payload(HOSTILE, ValueKind.NUMBER))),
                List.of(new PlanOrder(false, 0, false)), Arrays.asList(HOSTILE), 11);

        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan);

        assertThat(everything(built)).doesNotContain("drop table").doesNotContain("x'").doesNotContain("--");
        assertThat(built.params().values()).contains(HOSTILE);
    }

    @Test
    void theTableIsNotNamedHere() {
        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan(List.of(text("s_text_1")),
                List.of(new PlanTotal(Aggregate.COUNT, null)), List.of(new PlanOrder(false, 0, false)), null));

        assertThat(everything(built)).doesNotContain("object_record");
    }

    @Test
    void theKeysAreGroupedByPositionAndTheTotalsAreNamedForTheOrder() {
        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan(
                List.of(text("s_text_1"), new PlanKey(new Payload("stage__c", ValueKind.TEXT), null)),
                List.of(new PlanTotal(Aggregate.COUNT, null)),
                List.of(new PlanOrder(true, 0, true), new PlanOrder(false, 0, false), new PlanOrder(false, 1, false)),
                null));

        assertThat(built.groupBy()).isEqualTo("1, 2");
        assertThat(built.select()).startsWith("s_text_1 as k0, (payload ->> cast(:f0 as text)) as k1, count(*) as t0");
        assertThat(built.order()).isEqualTo("g.t0 desc nulls last, g.k0 nulls last, g.k1 nulls last");
        assertThat(built.after()).isEmpty();
    }

    @Test
    void everyTotalIsAFixedFragmentAndANumberIsReadExactlyFromTheRecordsValues() {
        Source number = new Payload("qty__c", ValueKind.NUMBER);
        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan(List.of(text("s_text_1")), List.of(
                new PlanTotal(Aggregate.COUNT, null), new PlanTotal(Aggregate.SUM, number),
                new PlanTotal(Aggregate.AVERAGE, number), new PlanTotal(Aggregate.SMALLEST, number),
                new PlanTotal(Aggregate.LARGEST, number), new PlanTotal(Aggregate.COUNT_DISTINCT, number)),
                List.of(new PlanOrder(false, 0, false)), null));

        String select = built.select();
        assertThat(select).contains("count(*) as t0").contains("sum(case when pg_input_is_valid(")
                .contains("round(avg(case when").contains("), 10) as t2").contains("min(case when")
                .contains("max(case when").contains("count(distinct case when");
        assertThat(select).as("a number is never read from the double precision copy").doesNotContain("s_num");
    }

    @Test
    void aDayAndATimeAreCutByTheGrainInUtcAndAreTextThatSortsAsTime() {
        Source day = new Slot("s_date_1", "due__c", ValueKind.DATE);
        Source time = new Slot("s_ts_1", "seen__c", ValueKind.TIMESTAMP);
        String select = JsonbQuerySql.buildGroup(plan(List.of(new PlanKey(day, Grain.MONTH),
                new PlanKey(day, Grain.YEAR), new PlanKey(day, null), new PlanKey(time, Grain.DAY),
                new PlanKey(time, null)), List.of(new PlanTotal(Aggregate.COUNT, null)),
                List.of(new PlanOrder(false, 0, false)), null)).select();

        assertThat(select).contains("to_char(s_date_1, 'YYYY-MM') as k0").contains("to_char(s_date_1, 'YYYY') as k1")
                .contains("to_char(s_date_1, 'YYYY-MM-DD') as k2")
                .contains("to_char(s_ts_1 at time zone 'UTC', 'YYYY-MM-DD') as k3")
                .contains("to_char(s_ts_1 at time zone 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS.US\"Z\"') as k4");
    }

    @Test
    void aSystemColumnAndALinkAreKeysAsText() {
        String select = JsonbQuerySql.buildGroup(plan(List.of(new PlanKey(new Column(SystemColumn.OWNER),
                null), new PlanKey(new Column(SystemColumn.ID), null)), List.of(new PlanTotal(Aggregate.COUNT, null)),
                List.of(new PlanOrder(false, 0, false)), null)).select();

        assertThat(select).contains("cast(owner_id as text) as k0").contains("cast(id as text) as k1");
    }

    @Test
    void aMissingValueIsLastInBothDirections() {
        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan(List.of(text("s_text_1")),
                List.of(new PlanTotal(Aggregate.COUNT, null)),
                List.of(new PlanOrder(false, 0, true), new PlanOrder(true, 0, false)), null));

        assertThat(built.order()).isEqualTo("g.k0 desc nulls last, g.t0 nulls last");
    }

    @Test
    void theCursorContinuesAfterTheLastGroupInTheOrderOfTheTermsWithAMissingValueLast() {
        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan(List.of(text("s_text_1")),
                List.of(new PlanTotal(Aggregate.COUNT, null)),
                List.of(new PlanOrder(true, 0, true), new PlanOrder(false, 0, false)), Arrays.asList("7", "b")));

        assertThat(built.after()).isEqualTo("where (((g.t0 < cast(:c0 as numeric) or g.t0 is null)) or "
                + "(g.t0 = cast(:c0 as numeric) and (g.k0 > cast(:c1 as text) or g.k0 is null)))");
        assertThat(built.params()).containsEntry("c0", "7").containsEntry("c1", "b");
    }

    @Test
    void aTermWithNoValueInTheLastGroupHasNothingAfterItAndIsComparedAsMissingBelow() {
        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan(List.of(text("s_text_1")),
                List.of(new PlanTotal(Aggregate.SUM, new Payload("qty__c", ValueKind.NUMBER))),
                List.of(new PlanOrder(true, 0, false), new PlanOrder(false, 0, false)), Arrays.asList(null, "b")));

        assertThat(built.after()).isEqualTo("where ((g.t0 is null and (g.k0 > cast(:c1 as text) or g.k0 is null)))");
    }

    @Test
    void aNumberKeyIsComparedAsANumberAndEveryOtherKeyAsText() {
        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan(
                List.of(new PlanKey(new Payload("qty__c", ValueKind.NUMBER), null)),
                List.of(new PlanTotal(Aggregate.COUNT, null)), List.of(new PlanOrder(false, 0, false)),
                Arrays.asList("12.5")));

        assertThat(built.after()).contains("cast(:c0 as numeric)");
    }

    // ---- a property over random plans ----

    @Provide
    Arbitrary<Source> sources() {
        return Arbitraries.of(new Slot("s_text_1", "a__c", ValueKind.TEXT),
                new Slot("s_date_1", "b__c", ValueKind.DATE), new Slot("s_ts_1", "c__c", ValueKind.TIMESTAMP),
                new Slot("s_bool_1", "d__c", ValueKind.BOOLEAN), new Slot("s_ref_1", "e__c", ValueKind.UUID),
                new Payload("f__c", ValueKind.TEXT), new Payload("g__c", ValueKind.NUMBER),
                new Payload(HOSTILE, ValueKind.NUMBER), new Column(SystemColumn.OWNER),
                new Column(SystemColumn.CREATED_AT));
    }

    @Provide
    Arbitrary<Aggregate> aggregates() {
        return Arbitraries.of(Aggregate.class);
    }

    @Property(tries = 300)
    void everyPlaceholderHasAParameterAndEveryParameterAPlaceholder(@ForAll("sources") Source first,
            @ForAll("sources") Source second, @ForAll("aggregates") Aggregate aggregate,
            @ForAll boolean descending, @ForAll boolean withCursor) {
        Source total = new Payload("qty__c", ValueKind.NUMBER);
        List<PlanKey> keys = new ArrayList<>(List.of(new PlanKey(first, grain(first)), new PlanKey(second, null)));
        List<PlanTotal> totals = List.of(new PlanTotal(Aggregate.COUNT, null), new PlanTotal(aggregate,
                aggregate == Aggregate.COUNT ? null : total));
        List<PlanOrder> order = List.of(new PlanOrder(true, 1, descending), new PlanOrder(false, 0, false),
                new PlanOrder(false, 1, false));
        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan(keys, totals, order,
                withCursor ? Arrays.asList("3", null, "x") : null));

        Set<String> used = placeholders(everything(built));
        Set<String> given = new HashSet<>(built.params().keySet());
        given.addAll(SUPPLIED_BY_THE_STORAGE);
        assertThat(given).containsAll(used);
        Set<String> unused = new HashSet<>(built.params().keySet());
        unused.removeAll(used);
        assertThat(unused).as("a parameter nothing refers to").isEmpty();
        assertThat(everything(built)).doesNotContain("drop table").doesNotContain("object_record");
    }

    private static Grain grain(Source source) {
        return source.kind() == ValueKind.DATE || source.kind() == ValueKind.TIMESTAMP ? Grain.MONTH : null;
    }
}
