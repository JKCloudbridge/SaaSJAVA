package app.platform.data.internal;

import static app.platform.data.internal.QueryTestSupport.SETTINGS;
import static app.platform.data.internal.QueryTestSupport.access;
import static app.platform.data.internal.QueryTestSupport.thing;
import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.QueryFilter;
import app.platform.data.QueryFilter.Op;
import app.platform.data.RecordGrouping;
import app.platform.data.RecordGrouping.Aggregate;
import app.platform.data.RecordGrouping.Grain;
import app.platformapi.ApiException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The first three stages of a grouping question (R1D, ADR-0311): every refusal of the corpus
 * {@code data/hostile-groupings.txt} answers with the code of its line, in fixed words and at a place, and repeats
 * nothing that was typed; every code the source can answer with has a line; a good question passes and is completed.
 */
class GroupAnalyzerTest {

    private static final Path CORPUS = Path.of("src/test/resources/data/hostile-groupings.txt");
    private static final String TYPED = "zz-typed-zz";

    private final GroupAnalyzer analyzer = new GroupAnalyzer(new QueryAnalyzer(SETTINGS), SETTINGS);

    /** One line of the corpus. */
    private record Line(String code, String reason, String spec) {
    }

    private static List<Line> corpus() throws IOException {
        List<Line> lines = new ArrayList<>();
        for (String text : Files.readAllLines(CORPUS)) {
            if (text.isBlank() || text.startsWith("#")) {
                continue;
            }
            String[] parts = text.split("\\|", 3);
            lines.add(new Line(parts[0].trim(), parts[1].trim(), parts[2].trim()));
        }
        return lines;
    }

    private static Map<String, String> spec(String text) {
        Map<String, String> parts = new java.util.LinkedHashMap<>();
        for (String piece : text.split(";")) {
            String[] pair = piece.trim().split("=", 2);
            parts.put(pair[0].trim(), pair.length > 1 ? pair[1].trim() : "");
        }
        return parts;
    }

    private static String field(String name) {
        return "~blank".equals(name) ? "" : name;
    }

    private static List<RecordGrouping.Key> keys(String text) {
        List<RecordGrouping.Key> keys = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return keys;
        }
        for (String one : text.split(",")) {
            String[] part = one.split(":");
            keys.add(new RecordGrouping.Key(field(part[0]), part.length > 1 ? Grain.valueOf(part[1]) : null));
        }
        return keys;
    }

    private static List<RecordGrouping.Total> totals(String text) {
        List<RecordGrouping.Total> totals = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return totals;
        }
        for (String one : text.split(",")) {
            String[] part = one.split(":");
            Aggregate aggregate = "NONE".equals(part[0]) ? null : Aggregate.valueOf(part[0]);
            totals.add(new RecordGrouping.Total(part.length > 1 ? field(part[1]) : null, aggregate));
        }
        return totals;
    }

    private static List<RecordGrouping.Order> order(String text) {
        List<RecordGrouping.Order> order = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return order;
        }
        for (String one : text.split(",")) {
            String[] part = one.split(":");
            order.add(new RecordGrouping.Order(part[0].charAt(0) == 't', Integer.parseInt(part[0].substring(1)),
                    part.length > 1 && "desc".equals(part[1])));
        }
        return order;
    }

    private static QueryFilter filter(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        if ("EMPTYGROUP".equals(text)) {
            return QueryFilter.and(List.of());
        }
        String[] part = text.split(":", 3);
        return part.length == 3 ? QueryFilter.on(part[0], Op.valueOf(part[1]), part[2])
                : QueryFilter.on(part[0], Op.valueOf(part[1]));
    }

    private static RecordGrouping grouping(Map<String, String> spec, String cursor) {
        String limit = spec.get("limit");
        return new RecordGrouping(filter(spec.get("filter")), keys(spec.get("keys")), totals(spec.get("totals")),
                order(spec.get("order")), limit == null ? 0 : Integer.parseInt(limit), cursor);
    }

    private GroupAnalyzer.Analyzed analyze(Map<String, String> spec, String cursor) {
        boolean stale = "stale".equals(spec.get("facts"));
        return analyzer.analyze(thing(), access(), grouping(spec, cursor), () -> !stale);
    }

    private ApiException refusal(Line line) {
        Map<String, String> spec = spec(line.spec());
        try {
            GroupAnalyzer.Analyzed analyzed = analyze(spec, spec.containsKey("cursor") ? "placeholder" : null);
            if (spec.containsKey("cursor")) {
                String cursor = "other".equals(spec.get("cursor"))
                        ? new GroupCursor("0000000000000000", 1, java.util.Collections.nCopies(
                                analyzed.order().size(), "x")).encode()
                        : "garbage";
                GroupAnalyzer.Analyzed asked = analyze(spec, cursor);
                GroupingService.cursor(asked, SETTINGS.query().maxGroups());
            }
        } catch (ApiException refused) {
            return refused;
        }
        throw new AssertionError("accepted: " + line.code() + " | " + line.reason());
    }

    // ---- the corpus ----

    @Test
    void everyRefusalOfTheCorpusCarriesItsCodeAndRepeatsNothingTyped() throws IOException {
        for (Line line : corpus()) {
            ApiException refused = refusal(line);
            assertThat(refused.fields().get("code")).as(line.reason()).contains(line.code());
            assertThat(refused.fields().keySet()).as(line.reason()).doesNotContain("");
            refused.fields().forEach((place, words) -> assertThat(String.join(" ", words)).as(place)
                    .doesNotContain(TYPED).doesNotContain("secret__c").doesNotContain("nothing__c"));
        }
    }

    @Test
    void everyCodeTheSourceCanAnswerWithHasALineInTheCorpus() throws IOException {
        Set<String> inCorpus = new HashSet<>();
        for (Line line : corpus()) {
            inCorpus.add(line.code());
        }
        Set<String> expected = new HashSet<>(GroupAnalyzer.CODES);
        // The plan stage needs a real store; RecordGroupingIT holds it.
        expected.remove(GroupAnalyzer.TOO_MANY_RECORDS);
        assertThat(inCorpus).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void everyCodeInTheSourceIsInTheList() throws IOException {
        String source = Files.readString(Path.of("src/main/java/app/platform/data/internal/GroupAnalyzer.java"));
        Set<String> named = new HashSet<>();
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("static final String [A-Z_]+ = \"([a-z_]+)\";").matcher(source);
        while (matcher.find()) {
            named.add(matcher.group(1));
        }
        assertThat(named).containsExactlyInAnyOrderElementsOf(GroupAnalyzer.CODES);
    }

    @Test
    void theFirstStageWithProblemsAnswersAlone() {
        // A shape problem (no total) and a field problem (a field that is not there) are different stages.
        Map<String, List<String>> fields = ((ApiException) catchRefusal(new RecordGrouping(null,
                List.of(new RecordGrouping.Key("nothing__c")), List.of(), List.of(), 0, null))).fields();
        assertThat(fields.get("code")).containsExactly(GroupAnalyzer.NO_TOTAL);
        assertThat(fields).doesNotContainKey("keys[0].field");
    }

    @Test
    void everyProblemOfTheSameStageIsReportedTogether() {
        Map<String, List<String>> fields = ((ApiException) catchRefusal(new RecordGrouping(
                QueryFilter.on("secret__c", Op.EQ, TYPED),
                List.of(new RecordGrouping.Key("nothing__c"), new RecordGrouping.Key("secret__c")),
                List.of(new RecordGrouping.Total("secret__c", Aggregate.SUM)), List.of(), 0, null))).fields();
        assertThat(fields).containsKeys("keys[0].field", "keys[1].field", "totals[0].field", "filter.field");
        assertThat(fields.get("code")).contains(GroupAnalyzer.UNKNOWN_KEY_FIELD, GroupAnalyzer.UNKNOWN_TOTAL_FIELD,
                GroupAnalyzer.UNKNOWN_FILTER_FIELD);
        assertThat(fields.toString()).doesNotContain(TYPED);
    }

    @Test
    void aFieldTheMemberMayNotReadAnswersLikeOneThatDoesNotExist() {
        Map<String, List<String>> unreadable = ((ApiException) catchRefusal(simple("secret__c"))).fields();
        Map<String, List<String>> missing = ((ApiException) catchRefusal(simple("nothing__c"))).fields();
        assertThat(unreadable).isEqualTo(missing);
    }

    // ---- what a good question becomes ----

    @Test
    void theOrderIsMadeTotalByAddingTheKeysNotNamed() {
        GroupAnalyzer.Analyzed analyzed = analyzer.analyze(thing(), access(), new RecordGrouping(null,
                List.of(new RecordGrouping.Key("name__c"), new RecordGrouping.Key("stage__c")),
                List.of(RecordGrouping.Total.count()), List.of(new RecordGrouping.Order(true, 0, true)), 0, null),
                () -> true);
        assertThat(analyzed.order()).extracting(term -> (term.total() ? "t" : "k") + term.index()
                + (term.descending() ? "-" : "+")).containsExactly("t0-", "k0+", "k1+");
    }

    @Test
    void theDefaultPageSizeIsUsedAndTheSignatureDoesNotDependOnIt() {
        GroupAnalyzer.Analyzed small = analyzer.analyze(thing(), access(), simpleWith("name__c", 10), () -> true);
        GroupAnalyzer.Analyzed big = analyzer.analyze(thing(), access(), simpleWith("name__c", 100), () -> true);
        GroupAnalyzer.Analyzed none = analyzer.analyze(thing(), access(), simpleWith("name__c", 0), () -> true);
        assertThat(none.limit()).isEqualTo(SETTINGS.query().defaultPageSize());
        assertThat(small.signature()).isEqualTo(big.signature()).isEqualTo(none.signature());
    }

    @Test
    void theSignatureChangesWithTheQuestion() {
        String name = analyzer.analyze(thing(), access(), simple("name__c"), () -> true).signature();
        String stage = analyzer.analyze(thing(), access(), simple("stage__c"), () -> true).signature();
        String month = analyzer.analyze(thing(), access(), new RecordGrouping(null,
                List.of(new RecordGrouping.Key("due__c", Grain.MONTH)), List.of(RecordGrouping.Total.count()),
                List.of(), 0, null), () -> true).signature();
        String year = analyzer.analyze(thing(), access(), new RecordGrouping(null,
                List.of(new RecordGrouping.Key("due__c", Grain.YEAR)), List.of(RecordGrouping.Total.count()),
                List.of(), 0, null), () -> true).signature();
        String filtered = analyzer.analyze(thing(), access(), new RecordGrouping(
                QueryFilter.on("done__c", Op.EQ, true), List.of(new RecordGrouping.Key("name__c")),
                List.of(RecordGrouping.Total.count()), List.of(), 0, null), () -> true).signature();
        assertThat(Set.of(name, stage, month, year, filtered)).hasSize(5);
    }

    @Test
    void aNumberDayTimeLinkAndYesNoCanBeKeysAndEveryKindCanBeCountedByItsValues() {
        for (String name : List.of("qty__c", "due__c", "seen__c", "done__c", "owner__c", "code__c", "calc__c",
                "createdAt", "ownerId")) {
            RecordGrouping question = new RecordGrouping(null, List.of(new RecordGrouping.Key(name)),
                    List.of(new RecordGrouping.Total(name, Aggregate.COUNT_DISTINCT)), List.of(), 0, null);
            assertThat(analyzer.analyze(thing(), access(), question, () -> true).keys()).hasSize(1);
        }
    }

    @Test
    void aStaleFormulaIsOnlyAskedAboutWhenTheQuestionUsesOne() {
        boolean[] asked = {false};
        analyzer.analyze(thing(), access(), simple("name__c"), () -> {
            asked[0] = true;
            return false;
        });
        assertThat(asked[0]).isFalse();
    }

    // ---- helpers ----

    private static RecordGrouping simple(String key) {
        return simpleWith(key, 0);
    }

    private static RecordGrouping simpleWith(String key, int limit) {
        return new RecordGrouping(null, List.of(new RecordGrouping.Key(key)), List.of(RecordGrouping.Total.count()),
                List.of(), limit, null);
    }

    private Throwable catchRefusal(RecordGrouping question) {
        try {
            analyzer.analyze(thing(), access(), question, () -> true);
        } catch (ApiException refused) {
            return refused;
        }
        throw new AssertionError("the question was accepted");
    }
}
