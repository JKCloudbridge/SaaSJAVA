package app.platform.data.internal;

import static app.platform.data.internal.QueryTestSupport.SETTINGS;
import static app.platform.data.internal.QueryTestSupport.access;
import static app.platform.data.internal.QueryTestSupport.thing;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import app.platform.data.QueryFilter;
import app.platform.data.QueryFilter.Op;
import app.platform.data.QueryPlan.Compare;
import app.platform.data.RecordQuery;
import app.platformapi.ApiException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** "Current user" and "today" in a filter (ADR-0328): ordinary comparisons, and only for a member who is asking. */
class RelativeComparisonsTest {

    private static final UUID ASKING = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Viewer VIEWER = new Viewer(ASKING, LocalDate.parse("2026-03-02"));

    private final QueryAnalyzer analyzer = new QueryAnalyzer(SETTINGS);

    private static RecordQuery filtered(QueryFilter filter) {
        return new RecordQuery(filter, List.of(), null, List.of(), 0, null);
    }

    private QueryAnalyzer.Analyzed asked(QueryFilter filter, Viewer viewer) {
        return analyzer.analyze(thing(), access(), filtered(filter), () -> true, viewer);
    }

    private QueryAnalyzer.Cond condition(String field, Op op) {
        return (QueryAnalyzer.Cond) asked(QueryFilter.on(field, op), VIEWER).where();
    }

    private Map<String, List<String>> refused(QueryFilter filter, Viewer viewer) {
        return catchThrowableOfType(ApiException.class, () -> asked(filter, viewer)).fields();
    }

    @Test
    void theCurrentUserBecomesEqualsOrNotEqualsThePersonAsking() {
        QueryAnalyzer.Cond mine = condition("ownerId", Op.IS_CURRENT_USER);
        QueryAnalyzer.Cond others = condition("ownerId", Op.IS_NOT_CURRENT_USER);

        assertThat(mine.compare()).isEqualTo(Compare.EQ);
        assertThat(mine.values()).containsExactly(ASKING.toString());
        assertThat(others.compare()).isEqualTo(Compare.NE);
        assertThat(others.values()).containsExactly(ASKING.toString());
    }

    @Test
    void todayBecomesAComparisonWithTheViewersDay() {
        assertThat(condition("due__c", Op.BEFORE_TODAY).compare()).isEqualTo(Compare.LT);
        assertThat(condition("due__c", Op.IS_TODAY).compare()).isEqualTo(Compare.EQ);
        assertThat(condition("due__c", Op.AFTER_TODAY).compare()).isEqualTo(Compare.GT);
        assertThat(condition("due__c", Op.AFTER_TODAY).values()).containsExactly("2026-03-02");
    }

    @Test
    void theNextPageOfAnotherPersonIsNotTheSameQuestion() {
        QueryFilter mine = QueryFilter.on("ownerId", Op.IS_CURRENT_USER);
        Viewer other = new Viewer(UUID.fromString("00000000-0000-0000-0000-000000000002"), VIEWER.today());

        assertThat(asked(mine, VIEWER).signature()).isNotEqualTo(asked(mine, other).signature());
    }

    @Test
    void withoutAPersonAskingTheyFitNoField() {
        assertThat(refused(QueryFilter.on("ownerId", Op.IS_CURRENT_USER), null)).containsOnlyKeys("filter.op");
        assertThat(refused(QueryFilter.on("due__c", Op.BEFORE_TODAY), null)).containsOnlyKeys("filter.op");
    }

    @Test
    void theyFitOnlyALinkToAUserAndADay() {
        assertThat(refused(QueryFilter.on("owner__c", Op.IS_CURRENT_USER), VIEWER)).containsOnlyKeys("filter.op");
        assertThat(refused(QueryFilter.on("name__c", Op.IS_CURRENT_USER), VIEWER)).containsOnlyKeys("filter.op");
        assertThat(refused(QueryFilter.on("seen__c", Op.BEFORE_TODAY), VIEWER)).containsOnlyKeys("filter.op");
        assertThat(refused(QueryFilter.on("ownerId", Op.IS_TODAY), VIEWER)).containsOnlyKeys("filter.op");
    }

    @Test
    void theyTakeNoValueSoTypedTextIsNeverReadAsOne() {
        assertThat(refused(QueryFilter.on("ownerId", Op.IS_CURRENT_USER, "x"), VIEWER))
                .containsOnlyKeys("filter.values");
    }

    @Test
    void aFieldTheMemberMayNotReadStaysAFieldThatDoesNotExist() {
        assertThat(refused(QueryFilter.on("secret__c", Op.IS_CURRENT_USER), VIEWER).get("filter.field"))
                .containsExactly(QueryAnalyzer.NOT_A_FIELD);
    }
}
