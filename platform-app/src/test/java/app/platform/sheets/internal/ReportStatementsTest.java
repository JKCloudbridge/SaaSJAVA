package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sheets.FillValueReports.Aggregate;
import app.platform.sheets.FillValueReports.Dimension;
import app.platform.sheets.FillValueReports.LabelRef;
import app.platform.sheets.FillValueReports.Measure;
import app.platform.sheets.FillValueReports.Order;
import app.platform.sheets.FillValueReports.Part;
import app.platform.sheets.FillValueReports.Rows;
import app.platform.sheets.FillValueReports.Scope;
import app.platform.sheets.FillValueReports.Totals;
import app.platform.sheets.internal.ReportStatements.Built;
import app.platform.sheets.internal.ReportStatements.Phase;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The statements of the report engine are made of fixed fragments (R1, ADR-0308). No database: what is checked is the
 * text, and that everything a person could type is a parameter and never part of it.
 */
class ReportStatementsTest {

    private static final UUID TENANT = UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final String HOSTILE = "x'; drop table sheet_fill_value; --";
    private static final RecordFragment VISIBLE = new RecordFragment("Fill",
            "select r.id from object_record r where r.tenant_id = :q1 and r.object_api_name = :q2 "
                    + "and r.deleted_at is null and (s_text_2 in (cast(:q3 as text)))",
            Map.of("q1", TENANT, "q2", "Fill", "q3", "APPROVED"));

    private static Scope scope(String context) {
        return new Scope("Fill", "Template", UUID.fromString("00000000-0000-7000-8000-000000000002"),
                List.of(new LabelRef("label0001", "label0001"), new LabelRef("label0002", "label0001")),
                context == null ? List.of() : List.of(context), LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1),
                List.of(2026), List.of(1, 2), List.of(HOSTILE), new BigDecimal("0"), new BigDecimal("100"));
    }

    private static Totals totals(Aggregate aggregate, List<String> after) {
        return new Totals(scope(HOSTILE), List.of(Dimension.CONTEXT, Dimension.MONTH),
                List.of(new Measure("label0001", Part.VALUE, aggregate), new Measure(null, Part.TARGET,
                        Aggregate.COUNT)),
                aggregate.ordered() ? List.of(new Order(null, 0, true)) : List.of(), 50, after);
    }

    @Test
    void everyStatementRepeatsTheConditionOfThePartialIndexAndEmbedsTheFillInsThePersonMayRead() {
        for (Aggregate aggregate : Aggregate.values()) {
            Built built = ReportStatements.totals(totals(aggregate, null), VISIBLE, TENANT, 51);
            assertThat(built.sql()).contains(FillValueStore.LABELLED_ROWS)
                    .contains("v.fill_id in (select r.id from object_record r").contains("limit 51");
            assertThat(built.parameters()).containsKeys("q1", "q2", "q3");
        }
        Built rows = ReportStatements.rows(new Rows(scope(null), Part.VALUE, 50, null, null, false), VISIBLE, TENANT,
                Phase.DATED, 51);
        assertThat(rows.sql()).contains(FillValueStore.LABELLED_ROWS).contains("v.part = 'VALUE'")
                .contains("order by v.period, v.id");
    }

    @Test
    void nothingTypedIsEverPartOfTheTextOfAStatement() {
        List<Built> all = new ArrayList<>();
        for (Aggregate aggregate : Aggregate.values()) {
            all.add(ReportStatements.totals(totals(aggregate, null), VISIBLE, TENANT, 51));
            List<String> values = aggregate.ordered() ? List.of("12.5", HOSTILE, "2026-05-01")
                    : List.of(HOSTILE, "2026-05-01");
            all.add(ReportStatements.totals(totals(aggregate, values), VISIBLE, TENANT, 51));
        }
        all.add(ReportStatements.rows(new Rows(scope(HOSTILE), Part.TARGET, 10, LocalDate.of(2026, 5, 1),
                UUID.randomUUID(), false), VISIBLE, TENANT, Phase.DATED, 11));
        for (Built built : all) {
            assertThat(built.sql()).doesNotContain("drop").doesNotContain(";").doesNotContain("--")
                    .doesNotContain("label0001");
            // Every name in the text is a parameter that was given.
            Matcher names = Pattern.compile(":([A-Za-z][A-Za-z0-9_]*)").matcher(built.sql());
            while (names.find()) {
                assertThat(built.parameters()).containsKey(names.group(1));
            }
            // And the quotes are the fixed literals only: the part, the kinds, the separator.
            String unquoted = built.sql().replace("'VALUE'", "").replace("'TARGET'", "").replace("','", "");
            assertThat(unquoted).doesNotContain("'");
        }
        assertThat(all.get(0).parameters().values().stream().anyMatch(value -> value.toString().contains(HOSTILE)))
                .as("the typed text travels as a parameter").isTrue();
    }

    @Test
    void theMeasuresAreCountedOverTheirOwnPartAndLabel() {
        String sql = ReportStatements.totals(totals(Aggregate.SUM, null), VISIBLE, TENANT, 51).sql();

        assertThat(sql).contains("sum(v.number_value) filter (where v.part = 'VALUE' and m.root = :ml0)")
                .contains("count(v.id) filter (where v.part = 'TARGET')");
        assertThat(ReportStatements.totals(totals(Aggregate.AVERAGE, null), VISIBLE, TENANT, 51).sql())
                .contains("round(sum(v.number_value)").contains(", 10)");
        assertThat(ReportStatements.totals(totals(Aggregate.LATEST, null), VISIBLE, TENANT, 51).sql())
                .contains("order by v.period desc nulls last, v.id desc");
    }

    @Test
    void theOrderPutsAMissingValueLastInBothDirectionsAndTheNextPageContinuesFromTheLastGroup() {
        Built first = ReportStatements.totals(totals(Aggregate.SUM, null), VISIBLE, TENANT, 51);
        assertThat(first.sql()).doesNotContain(" having ").contains(" nulls last");

        Built next = ReportStatements.totals(totals(Aggregate.SUM, Arrays3.of("12.5", "plant-01", "2026-05-01")),
                VISIBLE, TENANT, 51);
        assertThat(next.sql()).contains(" having ")
                .doesNotContain("offset");
        assertThat(next.parameters()).containsEntry("c0", "12.5").containsEntry("c1", "plant-01")
                .containsEntry("c2", "2026-05-01");
    }

    @Test
    void aGroupWithNoValueInAKeyHasNothingAfterItOnThatKey() {
        Built next = ReportStatements.totals(totals(Aggregate.SUM, Arrays3.of("12.5", null, "2026-05-01")), VISIBLE,
                TENANT, 51);

        assertThat(next.parameters()).doesNotContainKey("c1");
        assertThat(next.sql()).contains("is null");
    }

    @Test
    void theFillInsOfAnotherObjectAreNotEmbedded() {
        RecordFragment other = new RecordFragment("Other", VISIBLE.sql(), VISIBLE.parameters());
        assertThatThrownBy(() -> ReportStatements.totals(totals(Aggregate.SUM, null), other, TENANT, 51))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rowsOfAQuestionThatReadsEveryLabelAreNotRestrictedByLabelSoTheDatabaseCanStopAtThePage() {
        Scope every = new Scope("Fill", "Template", UUID.fromString("00000000-0000-7000-8000-000000000002"),
                List.of(new LabelRef("label0001", "label0001")), List.of(), null, null, List.of(), List.of(),
                List.of(), null, null, true);

        String all = ReportStatements.rows(new Rows(every, Part.VALUE, 50, null, null, false), VISIBLE, TENANT,
                Phase.DATED, 51).sql();
        String some = ReportStatements.rows(new Rows(scope(null), Part.VALUE, 50, null, null, false), VISIBLE,
                TENANT, Phase.DATED, 51).sql();

        assertThat(all).doesNotContain("v.label_id = any(").doesNotContain("join unnest")
                .contains(FillValueStore.LABELLED_ROWS).contains("coalesce((select m.root from unnest(");
        assertThat(some).contains("v.label_id = any(").contains("join unnest");
        assertThat(ReportStatements.totals(totals(Aggregate.SUM, null), VISIBLE, TENANT, 51).sql())
                .as("totals always restrict by label").contains("v.label_id = any(");
    }

    @Test
    void theRowsOfAPageContinueByMonthThenIdentifierAndTheUndatedComeAfterTheDated() {
        UUID after = UUID.randomUUID();
        Rows dated = new Rows(scope(null), Part.VALUE, 10, LocalDate.of(2026, 5, 1), after, false);
        Rows undated = new Rows(scope(null), Part.VALUE, 10, null, after, true);

        assertThat(ReportStatements.rows(dated, VISIBLE, TENANT, Phase.DATED, 11).sql())
                .contains("(v.period, v.id) > (cast(:ap as date), cast(:aid as uuid))")
                .contains("v.period is not null");
        assertThat(ReportStatements.rows(undated, VISIBLE, TENANT, Phase.UNDATED, 11).sql())
                .contains("v.period is null").contains("v.id > cast(:aid as uuid)");
    }

    /** A list that may hold a null, which {@code List.of} may not. */
    private static final class Arrays3 {
        static List<String> of(String a, String b, String c) {
            return java.util.Arrays.asList(a, b, c);
        }
    }
}
