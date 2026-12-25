package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.inspection.internal.DashboardFilters.ForObject;
import app.platform.inspection.internal.DashboardFilters.ForTemplate;
import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowing;
import app.platform.inspection.internal.ReportQuery.ReportFilters;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platformapi.QueryFilterNode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;

/**
 * How a dashboard's filters combine with what a report counts (R3, ADR-0316), as pure rules: a filter adds a condition
 * and never replaces one, and "nothing in common" is "no data", never "every plant". The properties are held to a plain
 * reference (a set intersection and an interval intersection) over random reports and filters. No database.
 */
class DashboardFiltersTest {

    private static final List<String> POOL = List.of("PLANT1", "PLANT2", "PLANT3", "PLANT4", "PLANT5");
    private static final YearMonth START = YearMonth.of(2025, 1);

    @Provide
    Arbitrary<List<String>> somePlants() {
        return Arbitraries.of(POOL).list().ofMaxSize(5).map(list -> list.stream().distinct().toList());
    }

    @Provide
    Arbitrary<List<String>> askedPlants() {
        return Arbitraries.of(POOL).list().ofMinSize(1).ofMaxSize(5).map(list -> list.stream().distinct().toList());
    }

    @Provide
    Arbitrary<Integer> aMonth() {
        return Arbitraries.integers().between(0, 23);
    }

    private static String text(int month) {
        return START.plusMonths(month).toString();
    }

    private static ReportFilters base(List<String> plants, String from, String to) {
        return new ReportFilters(plants, from, to, null, null, null, null, null, null, null);
    }

    @Property
    void aPlantFilterIsTheIntersectionWithTheReportsPlantsAndNothingInCommonIsNoData(
            @ForAll("somePlants") List<String> own, @ForAll("askedPlants") List<String> asked) {
        ReportFilters report = base(own, null, null);

        ForTemplate combined = DashboardFilters.forTemplate(report, new ReportNarrowing(asked, null, null), true,
                true);

        List<String> expected = own.isEmpty() ? asked : own.stream().filter(asked::contains).toList();
        assertThat(combined.narrowed().applied()).containsExactly("PLANT");
        assertThat(combined.narrowed().noData()).isEqualTo(expected.isEmpty());
        if (expected.isEmpty()) {
            // Kept as it was and not run: an empty list of plants would mean "every plant" to the engine.
            assertThat(combined.filters()).isEqualTo(report);
        } else {
            assertThat(combined.filters().plants()).containsExactlyInAnyOrderElementsOf(expected);
        }
    }

    @Property
    void aPeriodFilterIsTheIntersectionOfTheReportsMonthsWithTheFiltersMonths(
            @ForAll("aMonth") int ownA, @ForAll("aMonth") int ownB, @ForAll boolean ownFrom, @ForAll boolean ownTo,
            @ForAll("aMonth") int askedA, @ForAll("aMonth") int askedB) {
        int ownFirst = Math.min(ownA, ownB);
        int ownLast = Math.max(ownA, ownB);
        int askedFirst = Math.min(askedA, askedB);
        int askedLast = Math.max(askedA, askedB);
        ReportFilters report = base(null, ownFrom ? text(ownFirst) : null, ownTo ? text(ownLast) : null);

        ForTemplate combined = DashboardFilters.forTemplate(report,
                new ReportNarrowing(null, text(askedFirst), text(askedLast)), true, true);

        int first = ownFrom ? Math.max(ownFirst, askedFirst) : askedFirst;
        int last = ownTo ? Math.min(ownLast, askedLast) : askedLast;
        assertThat(combined.narrowed().applied()).containsExactly("PERIOD");
        assertThat(combined.narrowed().noData()).isEqualTo(first > last);
        if (first > last) {
            assertThat(combined.filters()).isEqualTo(report);
        } else {
            assertThat(combined.filters().fromMonth()).isEqualTo(text(first));
            assertThat(combined.filters().toMonth()).isEqualTo(text(last));
        }
    }

    @Test
    void aFilterThePersonCannotReadOnTheTemplateIsNotAppliedAndIsSaidSo() {
        ReportFilters report = base(List.of("PLANT1"), null, null);

        ForTemplate combined = DashboardFilters.forTemplate(report,
                new ReportNarrowing(List.of("PLANT2"), "2026-01", "2026-03"), false, true);

        assertThat(combined.narrowed().applied()).containsExactly("PERIOD");
        assertThat(combined.narrowed().notApplied()).containsExactly("PLANT");
        assertThat(combined.narrowed().noData()).isFalse();
        assertThat(combined.filters().plants()).as("the report's own plants stay").containsExactly("PLANT1");
        assertThat(combined.filters().fromMonth()).isEqualTo("2026-01");
    }

    @Test
    void theReportsOtherConditionsAreNeverTouched() {
        ReportFilters report = new ReportFilters(List.of("PLANT1"), null, null, List.of("FY2026"), List.of("label"),
                List.of(2), List.of("point"), List.of("APPROVED"), "0", "100");

        ForTemplate combined = DashboardFilters.forTemplate(report,
                new ReportNarrowing(List.of("PLANT1"), "2026-04", "2026-06"), true, true);

        assertThat(combined.filters().financialYears()).containsExactly("FY2026");
        assertThat(combined.filters().labels()).containsExactly("label");
        assertThat(combined.filters().revisions()).containsExactly(2);
        assertThat(combined.filters().points()).containsExactly("point");
        assertThat(combined.filters().statuses()).containsExactly("APPROVED");
        assertThat(combined.filters().valueFrom()).isEqualTo("0");
        assertThat(combined.filters().valueTo()).isEqualTo("100");
    }

    @Test
    void anObjectReportGetsTheReportsOwnFilterAndTheDashboardsAsOneAnd() {
        QueryFilterNode own = new QueryFilterNode("IS_EMPTY", null, "parentFill", null);

        ForObject combined = DashboardFilters.forObject(own, new ReportNarrowing(List.of("PLANT1", "PLANT1", "PLANT2"),
                "2026-01", "2026-03"), true, true);

        assertThat(combined.narrowed().applied()).containsExactly("PLANT", "PERIOD");
        QueryFilterNode filter = combined.filter();
        assertThat(filter.op()).isEqualTo("AND");
        assertThat(filter.items()).hasSize(3);
        assertThat(filter.items().get(0)).isEqualTo(own);
        assertThat(filter.items().get(1).field()).isEqualTo("plant");
        assertThat(filter.items().get(1).values()).containsExactly("PLANT1", "PLANT2");
        assertThat(filter.items().get(2).field()).isEqualTo("period");
        assertThat(filter.items().get(2).values()).containsExactly("2026-01", "2026-02", "2026-03");
    }

    @Test
    void anObjectWithoutTheFieldsIsLeftAloneAndTheFiltersAreNamedAsNotApplied() {
        QueryFilterNode own = new QueryFilterNode("IS_EMPTY", null, "parentFill", null);

        ForObject combined = DashboardFilters.forObject(own, new ReportNarrowing(List.of("PLANT1"), "2026-01",
                "2026-01"), false, false);

        assertThat(combined.filter()).isEqualTo(own);
        assertThat(combined.narrowed().applied()).isEmpty();
        assertThat(combined.narrowed().notApplied()).containsExactly("PLANT", "PERIOD");
    }

    @Test
    void anObjectReportWithNoFilterOfItsOwnBecomesTheDashboardsFilterAlone() {
        ForObject combined = DashboardFilters.forObject(null, new ReportNarrowing(List.of("PLANT1"), null, null),
                true, true);

        assertThat(combined.filter().op()).isEqualTo("IN");
        assertThat(combined.filter().field()).isEqualTo("plant");
    }

    @Test
    void approvalRequestsHaveNeitherDimensionSoEveryFilterAskedIsNotApplied() {
        assertThat(DashboardFilters.notNarrowable(new ReportNarrowing(List.of("PLANT1"), "2026-01", "2026-02"))
                .notApplied()).containsExactly("PLANT", "PERIOD");
        assertThat(DashboardFilters.notNarrowable(new ReportNarrowing(null, null, null)).notApplied()).isEmpty();
    }

    @Test
    void aSinglePickIsAskedIsCheckedAndIsNotAppliedToAReportThatCannotTakeIt() {
        ReportNarrowing window = new ReportNarrowing(null, null, null, null, java.util.Map.of("WINDOW",
                List.of("90d")));

        assertThat(DashboardFilters.asked(window)).isTrue();
        assertThat(DashboardFilters.picked(window)).containsExactly("WINDOW");
        assertThat(window.choice("WINDOW")).isEqualTo("90d");
        assertThat(window.choice("LOCATION")).isNull();
        assertThat(DashboardFilters.check(window, 36)).isEmpty();
        assertThat(DashboardFilters.notNarrowable(window).notApplied()).containsExactly("WINDOW");
        assertThat(DashboardFilters.allApplied(window).applied()).containsExactly("WINDOW");
        assertThat(DashboardFilters.forTemplate(ReportFilters.NONE, window, true, true).narrowed().notApplied())
                .containsExactly("WINDOW");
        assertThat(DashboardFilters.forObject(null, window, true, true).narrowed().notApplied())
                .containsExactly("WINDOW");
        assertThat(DashboardFilters.asked(new ReportNarrowing(null, null, null, null, java.util.Map.of("WINDOW",
                List.of())))).as("an empty pick asks nothing").isFalse();
    }

    @Test
    void aPickThatIsNotOfferedOrTakesManyOrIsWrittenOddlyIsRefusedWithFixedWords() {
        List<String> codes = new ArrayList<>();
        for (java.util.Map<String, List<String>> choices : List.of(java.util.Map.of("OTHER", List.of("x")),
                java.util.Map.of("WINDOW", List.of("7d", "30d")), java.util.Map.of("WINDOW", List.of("7 d")))) {
            DashboardFilters.check(new ReportNarrowing(null, null, null, null, choices), 36)
                    .forEach(problem -> codes.add(problem.code()));
        }

        assertThat(codes).containsExactly("narrow_choice", "narrow_choice_many", "narrow_choice_code");
    }

    @Test
    void whatIsAskedIsOnlyWhatNamesSomething() {
        assertThat(DashboardFilters.asked(null)).isFalse();
        assertThat(DashboardFilters.asked(new ReportNarrowing(null, null, null))).isFalse();
        assertThat(DashboardFilters.asked(new ReportNarrowing(List.of("PLANT1"), null, null))).isTrue();
        assertThat(DashboardFilters.asked(new ReportNarrowing(null, "2026-01", "2026-02"))).isTrue();
    }

    @Test
    void theShapeOfAFilterIsJudgedWithFixedWordsThatRepeatNothingTyped() {
        List<String> many = new ArrayList<>();
        for (int at = 0; at <= DashboardFilters.MAX_PLANTS; at++) {
            many.add("p" + at);
        }
        String typed = "secret plant";
        List<Refusal> problems = new ArrayList<>();
        problems.addAll(DashboardFilters.check(new ReportNarrowing(List.of(typed), "2026-05", "2026-01"), 36));
        problems.addAll(DashboardFilters.check(new ReportNarrowing(many, "2025-01", "2030-01"), 36));
        problems.addAll(DashboardFilters.check(new ReportNarrowing(null, "2026-01", null), 36));

        assertThat(problems).extracting(Refusal::code).contains("narrow_plant", "narrow_range", "narrow_plants",
                "narrow_span", "narrow_period_both");
        assertThat(problems).allSatisfy(problem -> assertThat(problem.words()).doesNotContain("secret"));
        assertThat(DashboardFilters.check(new ReportNarrowing(List.of("PLANT1"), "2026-01", "2026-12"), 12)).isEmpty();
        assertThat(DashboardFilters.check(new ReportNarrowing(null, "2026-01", "2027-01"), 12))
                .extracting(Refusal::code).containsExactly("narrow_span");
    }
}
