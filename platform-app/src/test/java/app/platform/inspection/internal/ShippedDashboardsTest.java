package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.inspection.internal.ReportDashboardViews.ReportDashboardFilter;
import app.platform.inspection.internal.ShippedDashboards.ShippedDashboard;
import app.platform.sharedkernel.solution.ShippedDashboardDeclarations;
import app.platform.sharedkernel.solution.ShippedDashboardFile;
import app.platform.sheets.MeasureFormulas;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * The shipped dashboards (R4, ADR-0318) without a database: the file Management Core brings passes the very stages a
 * saved report and a saved dashboard pass, every tile and report has a permanent identifier made from its keys, an
 * organization without the application has none of it, and a file that is wrong stops the start with the file's name
 * and never a typed text.
 */
class ShippedDashboardsTest {

    private static final ReportProperties LIMITS = ReportProperties.standard();
    private static final DashboardProperties DASHBOARDS = DashboardProperties.standard();
    private static final MeasureFormulas FORMULAS = MeasureFormulas.create();
    private static final String CORE = "management-core";
    private static final String FILE = "/solutions/management-core/dashboards/plant-comparison.json";

    private static ShippedDashboardFile file(String json) {
        return new ShippedDashboardFile("management-core", CORE, "plant-comparison", json);
    }

    private static String shipped() {
        try (InputStream stream = ShippedDashboardsTest.class.getResourceAsStream(FILE)) {
            assertThat(stream).as("the file of Management Core").isNotNull();
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** What the contract answers: these files are there for the application, or for none. */
    private static ShippedDashboardDeclarations has(boolean available, ShippedDashboardFile... files) {
        return new ShippedDashboardDeclarations() {
            @Override
            public List<ShippedDashboardFile> declared() {
                return List.of(files);
            }

            @Override
            public List<ShippedDashboardFile> available(String application) {
                return available && CORE.equals(application) ? List.of(files) : List.of();
            }
        };
    }

    private static ShippedDashboards of(String json) {
        return new ShippedDashboards(has(true, file(json)), LIMITS, DASHBOARDS, FORMULAS);
    }

    @Test
    void theFileManagementCoreBringsPassesTheStagesOfASavedReportAndASavedDashboard() {
        ShippedDashboards shipped = of(shipped());

        List<ShippedDashboard> found = shipped.of(CORE);

        assertThat(found).hasSize(1);
        ShippedDashboard dashboard = found.get(0);
        assertThat(dashboard.name()).isEqualTo("Plant comparison");
        assertThat(dashboard.reports()).hasSize(10);
        assertThat(dashboard.body().tiles().stream().map(tile -> tile.key()).toList())
                .containsExactly("t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8", "t9", "t10");
        assertThat(dashboard.body().filters().stream().map(ReportDashboardFilter::dimension).toList())
                .containsExactly("PERIOD", "PLANT", "FORM");
        for (ShippedDashboards.ShippedReport report : dashboard.reports()) {
            assertThat(ReportDefinitionStages.shape(report.name(), "SHARED", report.definition(), LIMITS,
                    FORMULAS)).as(report.key()).isEmpty();
            assertThat(ManagementDataset.has(report.definition().systemQuestion().table())).as(report.key()).isTrue();
        }
    }

    @Test
    void theFileTheQualityApplicationBringsPassesTheSameStagesAndShowsEveryTableOnce() throws IOException {
        String json;
        try (InputStream stream = ShippedDashboardsTest.class.getResourceAsStream(
                "/solutions/inspection/dashboards/quality-overview.json")) {
            assertThat(stream).as("the file of the Quality application").isNotNull();
            json = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        ShippedDashboardFile quality = new ShippedDashboardFile("inspection", "inspection", "quality-overview", json);
        ShippedDashboards shipped = new ShippedDashboards(new ShippedDashboardDeclarations() {
            @Override
            public List<ShippedDashboardFile> declared() {
                return List.of(quality);
            }

            @Override
            public List<ShippedDashboardFile> available(String application) {
                return "inspection".equals(application) ? List.of(quality) : List.of();
            }
        }, LIMITS, DASHBOARDS, FORMULAS);

        ShippedDashboard dashboard = shipped.of("inspection").get(0);

        assertThat(dashboard.name()).isEqualTo("Quality overview");
        assertThat(dashboard.reports()).hasSize(17);
        assertThat(dashboard.body().filters().stream().map(ReportDashboardFilter::dimension).toList())
                .containsExactly("WINDOW", "LOCATION", "DEPARTMENT");
        List<String> tables = new java.util.ArrayList<>();
        for (ShippedDashboards.ShippedReport report : dashboard.reports()) {
            assertThat(ReportDefinitionStages.shape(report.name(), "SHARED", report.definition(), LIMITS,
                    FORMULAS)).as(report.key()).isEmpty();
            assertThat(report.definition().dataset().object()).isEqualTo(QualityDataset.NAME);
            tables.add(report.definition().systemQuestion().table());
        }
        assertThat(tables).as("every table of the dataset is shown once").containsExactlyInAnyOrderElementsOf(
                QualityDataset.TABLES);
        assertThat(dashboard.body().tiles()).hasSize(17);
    }

    @Test
    void everyTableOfTheDatasetIsShownByOneReportAndEveryTableOfAReportExists() {
        ShippedDashboard dashboard = of(shipped()).of(CORE).get(0);

        Set<String> shown = dashboard.reports().stream().map(report -> report.definition().systemQuestion().table())
                .collect(Collectors.toSet());

        assertThat(shown).containsExactlyInAnyOrderElementsOf(ManagementDataset.TABLES);
    }

    @Test
    void theIdentifiersAreMadeFromTheKeysSoTheyNeverChangeBetweenStartsAndNothingSharesOne() {
        ShippedDashboard first = of(shipped()).of(CORE).get(0);
        ShippedDashboard second = of(shipped()).of(CORE).get(0);

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.reports().stream().map(ShippedDashboards.ShippedReport::id).toList())
                .isEqualTo(first.reports().stream().map(ShippedDashboards.ShippedReport::id).toList());
        Set<UUID> all = first.reports().stream().map(ShippedDashboards.ShippedReport::id)
                .collect(Collectors.toCollection(java.util.HashSet::new));
        assertThat(all).hasSize(10).doesNotContain(first.id());
        assertThat(first.body().tiles().stream().map(tile -> UUID.fromString(tile.reportId())).toList())
                .containsExactlyInAnyOrderElementsOf(all);
    }

    @Test
    void anOrganizationWithoutTheApplicationHasNoShippedDashboardAndNoShippedReport() {
        ShippedDashboards none = new ShippedDashboards(has(false, file(shipped())), LIMITS, DASHBOARDS, FORMULAS);
        ShippedDashboard there = of(shipped()).of(CORE).get(0);

        assertThat(none.of(CORE)).isEmpty();
        assertThat(none.dashboard(CORE, there.id())).isEmpty();
        assertThat(none.report(CORE, there.reports().get(0).id())).isEmpty();
        assertThat(of(shipped()).of("no-such-application")).isEmpty();
        assertThat(of(shipped()).dashboard(CORE, there.id())).isPresent();
        assertThat(of(shipped()).report(CORE, there.reports().get(0).id())).isPresent();
    }

    @Test
    void aShippedReportIsTheRowTheSavedReportCodeReadsAndHasNoMaker() {
        ShippedDashboards shipped = of(shipped());
        ShippedDashboards.ShippedReport report = shipped.of(CORE).get(0).reports().get(0);

        ReportDefinitionStore.Row row = shipped.row(report);

        assertThat(ShippedDashboards.shipped(row)).isTrue();
        assertThat(row.datasetKind()).isEqualTo("SYSTEM");
        assertThat(row.datasetKey()).isEqualTo("MANAGEMENT");
        assertThat(row.scope()).isEqualTo("SHARED");
        assertThat(row.templateId()).isNull();
        assertThat(row.id()).isEqualTo(report.id());
    }

    @Test
    void thePeriodStartsAsTheSixMonthsEndingWithThisMonthAndOtherFiltersAreLeftAsTheyAre() {
        YearMonth now = YearMonth.of(2026, 12);
        List<ReportDashboardFilter> started = ShippedDashboards.startingFilters(List.of(
                new ReportDashboardFilter("PERIOD", null, null, null), new ReportDashboardFilter("PLANT", null, null,
                        null), new ReportDashboardFilter("FORM", null, null, null)), now);

        assertThat(started.get(0).fromMonth()).isEqualTo("2026-07");
        assertThat(started.get(0).toMonth()).isEqualTo("2026-12");
        assertThat(started.get(1).dimension()).isEqualTo("PLANT");
        assertThat(started.get(1).fromMonth()).isNull();
        assertThat(started.get(2).dimension()).isEqualTo("FORM");
    }

    // ---- a file that is wrong stops the start ----

    private static String with(String from, String to) {
        String text = shipped();
        assertThat(text).as("the text to change is in the file").contains(from);
        return text.replace(from, to);
    }

    @Test
    void aFileThatIsWrongStopsTheStartNamingTheFileAndRepeatingNothingOfIt() {
        List<String> wrong = List.of(
                with("\"table\": \"PLANTS_SENT\"", "\"table\": \"NO_SUCH_TABLE\""),
                with("\"report\": \"plants-sent\"", "\"report\": \"no-such-report\""),
                with("\"object\": \"MANAGEMENT\"", "\"object\": \"ELSEWHERE\""),
                with("\"value\": \"SENT\"", "\"value\": \"NOT_A_COLUMN\""),
                with("\"key\": \"plant-comparison\"", "\"key\": \"another\""),
                with("\"dimension\": \"FORM\"", "\"dimension\": \"NOTHING\""),
                with("\"x\": 3, \"y\": 0, \"w\": 3, \"h\": 2", "\"x\": 0, \"y\": 0, \"w\": 3, \"h\": 2"),
                with("\"kind\": \"SYSTEM\"", "\"kind\": \"OBJECT\""),
                with("\"formatVersion\": 1,", "\"formatVersion\": 1, \"surprise\": 1,"),
                "{ not json at all");
        for (String json : wrong) {
            assertThatThrownBy(() -> of(json)).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("plant-comparison").hasMessageNotContaining("NO_SUCH_TABLE")
                    .hasMessageNotContaining("surprise").hasMessageNotContaining("not json at all");
        }
    }

    @Test
    void aReportOfTheFileThatIsOnNoTileIsRefused() {
        String json = shipped();
        int tile = json.indexOf("{ \"key\": \"t10\"");
        int end = json.indexOf("}", tile) + 1;
        String without = json.substring(0, tile).replaceAll(",\\s*$", "") + json.substring(end);

        assertThatThrownBy(() -> of(without)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("is on no tile");
    }

    @Test
    void aSystemTableIsChosenByNameFromTheClosedRegistryForAShippedReportAndAPersonsOwnAlike() {
        ShippedDashboards.ShippedReport report = of(shipped()).of(CORE).get(0).reports().get(0);

        assertThat(ReportDefinitionStages.shape(report.name(), "SHARED", report.definition(), LIMITS, FORMULAS))
                .as("the same stages judge a shipped report").isEmpty();
        assertThat(ReportDefinitionStages.shape(report.name(), "PERSONAL", report.definition(), LIMITS, FORMULAS))
                .as("and one a person builds").isEmpty();
        assertThat(ReportDefinitionStages.shape(report.name(), "PERSONAL", asTable(report, "NOT_A_TABLE"), LIMITS,
                FORMULAS))
                .extracting(ReportStages.Refusal::code).as("a table that is not one").contains("dataset_kind");
    }

    private static ReportDefinitionViews.ReportDefinitionBody asTable(ShippedDashboards.ShippedReport report,
            String table) {
        ReportDefinitionViews.ReportDefinitionBody body = report.definition();
        return new ReportDefinitionViews.ReportDefinitionBody(body.formatVersion(), body.dimensions(),
                body.measures(), body.calculated(), body.conditions(), body.sort(), body.dataset(),
                body.objectQuestion(), body.approvalQuestion(), null,
                new ReportDefinitionViews.ReportDefinitionSystemQuestion(table));
    }
}
