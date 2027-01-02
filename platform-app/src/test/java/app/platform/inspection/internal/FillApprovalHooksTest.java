package app.platform.inspection.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.platform.data.BackgroundRecords;
import app.platform.data.BackgroundWriteException;
import app.platform.data.DataRecord;
import app.platform.sharedkernel.approval.ApprovalHookRefusal;
import app.platform.sharedkernel.approval.ApprovalHookWriter;
import app.platform.sharedkernel.approval.ApprovalHooks.DecisionContext;
import app.platform.sharedkernel.solution.ApplicationSettings;
import java.math.BigDecimal;
import java.util.List;
import java.util.OptionalInt;
import org.mockito.ArgumentCaptor;
import app.platform.sharedkernel.approval.ApprovalHooks.EndContext;
import app.platform.sharedkernel.approval.ApprovalHooks.SubmitContext;
import app.platform.sharedkernel.approval.ApprovalOutcome;
import app.platform.sheets.FillLifecycle;
import app.platform.sheets.FillRefusal;
import app.platform.sheets.FillStatus;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The hook of the approval engine for a fill-in (FF1, ADR-0192), with no database: the records, the cell table's
 * lifecycle and the writer of the header are fakes that remember what they were asked. What it must do: refuse a sent
 * fill-in of a retired template, turn the cell table's refusals into the engine's with fixed words, move the fill-in
 * and
 * the copy of its status together, map each way a review ends to the status it leaves, and make the whole decision fail
 * when the header cannot follow.
 */
class FillApprovalHooksTest {

    private static final String FILL_OBJECT = RecordSetsFixture.QMS.fill();
    private static final String TEMPLATE_OBJECT = RecordSetsFixture.QMS.template();
    private static final UUID FILL = UUID.randomUUID();
    private static final UUID TEMPLATE = UUID.randomUUID();
    private static final UUID REQUEST = UUID.randomUUID();
    private static final UUID PERSON = UUID.randomUUID();

    private final BackgroundRecords records = mock(BackgroundRecords.class);
    private final FillLifecycle fills = mock(FillLifecycle.class);
    private final FillHeaders headers = mock(FillHeaders.class);
    private final ApplicationSettings settings = mock(ApplicationSettings.class);
    private final ActionPlanNotices notices = mock(ActionPlanNotices.class);
    private final ApprovalHookWriter writer = mock(ApprovalHookWriter.class);
    private final ReviewerShares reviewerShares = mock(ReviewerShares.class);
    private final FillApprovalHooks hook = new FillApprovalHooks(records, fills, headers, RecordSetsFixture.both(),
            new FillScores(RecordSetsFixture.both(), records, fills, settings, headers), notices, reviewerShares,
            new FillPeriods(Clock.fixed(Instant.parse("2026-11-20T10:00:00Z"), ZoneOffset.UTC)),
            mock(RecordFillLinks.class));

    private static DataRecord record(String object, UUID id, Map<String, Object> fields) {
        Instant now = Instant.now();
        return new DataRecord(id, object, null, PERSON, fields, 1, now, PERSON, now, PERSON, null, null);
    }

    private void headerOf(Object templateId) {
        when(records.find(FILL_OBJECT, FILL)).thenReturn(Optional.of(record(FILL_OBJECT, FILL,
                templateId == null ? Map.of() : Map.of(Fills.TEMPLATE_ID, templateId))));
    }

    private void template(boolean retired) {
        when(records.find(TEMPLATE_OBJECT, TEMPLATE)).thenReturn(Optional.of(record(TEMPLATE_OBJECT, TEMPLATE,
                Map.of(Templates.RETIRED, retired))));
    }

    private static SubmitContext submit() {
        return new SubmitContext(REQUEST, FILL_OBJECT, FILL, "FillReview", 1, PERSON);
    }

    private static EndContext ended(ApprovalOutcome outcome) {
        return new EndContext(REQUEST, FILL_OBJECT, FILL, "FillReview", 1, 3, outcome, PERSON);
    }

    // ---- on submit ----

    @Test
    void itServesTheFillInObjectAndMayWriteOnlyTheScoreAndItsResultThroughTheEnginesWriter() {
        assertThat(hook.object()).isEqualTo("InspectionFill");
        assertThat(hook.writes()).containsExactlyInAnyOrder("score", "result", "scoredOn");
    }

    @Test
    void itServesTheFillInObjectOfEverySetAndWorksOnTheSetTheCallNames() {
        assertThat(hook.objects()).containsExactly("InspectionFill", "EnvironmentFill");
        String fillObject = RecordSetsFixture.ENVIRONMENT.fill();
        String templateObject = RecordSetsFixture.ENVIRONMENT.template();
        when(records.find(fillObject, FILL)).thenReturn(Optional.of(record(fillObject, FILL,
                Map.of(Fills.TEMPLATE_ID, TEMPLATE.toString()))));
        when(records.find(templateObject, TEMPLATE)).thenReturn(Optional.of(record(templateObject, TEMPLATE,
                Map.of(Templates.RETIRED, false))));

        hook.onSubmit(new SubmitContext(REQUEST, fillObject, FILL, "FillReview", 1, PERSON));

        verify(fills).submit(fillObject, FILL, REQUEST, PERSON);
        verify(headers).status(fillObject, FILL, FillStatus.SUBMITTED);
        verify(records, never()).find(TEMPLATE_OBJECT, TEMPLATE);
    }

    @Test
    void aFillInOfAnObjectNoSetKnowsIsRefused() {
        assertThatThrownBy(() -> hook.onSubmit(new SubmitContext(REQUEST, "Other__c", FILL, "FillReview", 1, PERSON)))
                .isInstanceOfSatisfying(ApprovalHookRefusal.class,
                        refusal -> assertThat(refusal.reason()).isEqualTo("fill_missing"));
    }

    @Test
    void aSubmitMovesTheFillInToReviewAndTheCopyOnTheHeaderFollows() {
        headerOf(TEMPLATE.toString());
        template(false);

        hook.onSubmit(submit());

        verify(fills).submit(FILL_OBJECT, FILL, REQUEST, PERSON);
        verify(headers).status(FILL_OBJECT, FILL, FillStatus.SUBMITTED);
        verify(reviewerShares).shareWithReviewers(FILL_OBJECT, FILL, PERSON);
    }

    @Test
    void aSubmitOfAFillInOfARetiredTemplateIsRefusedInFixedWordsAndMovesNothing() {
        headerOf(TEMPLATE.toString());
        template(true);

        assertThatThrownBy(() -> hook.onSubmit(submit())).isInstanceOfSatisfying(ApprovalHookRefusal.class,
                refusal -> {
                    assertThat(refusal.reason()).isEqualTo("template_retired");
                    assertThat(refusal.words()).contains("retired");
                });
        verify(fills, never()).submit(any(), any(), any(), any());
        verify(headers, never()).status(any(), any(), any());
    }

    @Test
    void aHeaderThatNamesNoTemplateThatExistsIsRefusedLikeARetiredOne() {
        headerOf("not-an-identifier");

        assertThatThrownBy(() -> hook.onSubmit(submit())).isInstanceOfSatisfying(ApprovalHookRefusal.class,
                refusal -> assertThat(refusal.reason()).isEqualTo("template_retired"));

        headerOf(TEMPLATE.toString());
        when(records.find(TEMPLATE_OBJECT, TEMPLATE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> hook.onSubmit(submit())).isInstanceOf(ApprovalHookRefusal.class);
        verify(fills, never()).submit(any(), any(), any(), any());
    }

    @Test
    void aHeaderThatIsGoneIsRefused() {
        when(records.find(FILL_OBJECT, FILL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> hook.onSubmit(submit())).isInstanceOfSatisfying(ApprovalHookRefusal.class,
                refusal -> assertThat(refusal.reason()).isEqualTo("fill_missing"));
    }

    @ParameterizedTest
    @CsvSource({"NO_ROWS,fill_no_rows", "INCOMPLETE,fill_incomplete", "NOT_FILLABLE,fill_not_fillable",
        "NOT_THE_FILLER,fill_not_the_filler", "VERSION_RETIRED,fill_version_retired"})
    void theCellTablesRefusalBecomesTheEnginesWithAStableKeyAndTheSameWords(String reason, String key) {
        headerOf(TEMPLATE.toString());
        template(false);
        FillRefusal.Reason found = FillRefusal.Reason.valueOf(reason);
        FillRefusal refusal = reason.equals("INCOMPLETE") ? new FillRefusal(found, "cells.rows.r2.cells.t")
                : new FillRefusal(found);
        doThrow(refusal).when(fills).submit(any(), any(), any(), any());

        assertThatThrownBy(() -> hook.onSubmit(submit())).isInstanceOfSatisfying(ApprovalHookRefusal.class, thrown -> {
            assertThat(thrown.reason()).isEqualTo(key);
            assertThat(thrown.words()).isEqualTo(refusal.getMessage());
        });
        verify(headers, never()).status(any(), any(), any());
    }

    @Test
    void aSubmitByThePlatformPassesNoPerson() {
        headerOf(TEMPLATE.toString());
        template(false);

        hook.onSubmit(new SubmitContext(REQUEST, FILL_OBJECT, FILL, "FillReview", 1, null));

        verify(fills).submit(FILL_OBJECT, FILL, REQUEST, null);
    }

    // ---- when the request ends ----

    @ParameterizedTest
    @CsvSource({"APPROVED,APPROVED", "REJECTED,RETURNED", "RECALLED,DRAFT", "CANCELLED,DRAFT"})
    void eachWayAReviewEndsLeavesTheStatusItShould(ApprovalOutcome outcome, FillStatus status) {
        when(fills.ended(FILL_OBJECT, FILL, REQUEST, status, PERSON)).thenReturn(true);

        hook.onEnded(ended(outcome));

        verify(fills).ended(FILL_OBJECT, FILL, REQUEST, status, PERSON);
        verify(headers).status(FILL_OBJECT, FILL, status);
    }

    @Test
    void aRequestThatReviewedNoFillInLeavesTheHeaderAlone() {
        when(fills.ended(eq(FILL_OBJECT), eq(FILL), eq(REQUEST), any(), any())).thenReturn(false);

        hook.onEnded(ended(ApprovalOutcome.APPROVED));

        verify(headers, never()).status(any(), any(), any());
    }

    @Test
    void whenTheHeaderCannotFollowTheWholeDecisionFailsWithoutAValue() {
        when(fills.ended(any(), any(), any(), any(), any())).thenReturn(true);
        doThrow(new BackgroundWriteException(BackgroundWriteException.Reason.RECORD_LOCKED)).when(headers)
                .status(any(), any(), any());

        assertThatThrownBy(() -> hook.onEnded(ended(ApprovalOutcome.REJECTED)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("record_locked")
                .isNotInstanceOf(ApprovalHookRefusal.class);
    }

    // ---- the score at every approval (MC2B, ADR-0261) ----

    private static DecisionContext deciding(boolean last) {
        return new DecisionContext(REQUEST, FILL_OBJECT, FILL, "FillReview", 1, 3, 1, "Step", PERSON, false,
                List.of(), last);
    }

    private void headerWithApplication(String application) {
        when(records.find(FILL_OBJECT, FILL)).thenReturn(Optional.of(record(FILL_OBJECT, FILL,
                application == null ? Map.of() : Map.of(RecordSets.APPLICATION_FIELD, application))));
    }

    private void scoreIs(FillLifecycle.Score score, Integer limit) {
        when(fills.scoreOf(FILL_OBJECT, FILL)).thenReturn(score);
        when(settings.value("management-core", FillScores.LIMIT)).thenReturn(
                limit == null ? OptionalInt.empty() : OptionalInt.of(limit));
    }

    private static FillLifecycle.Score calculated(String percent) {
        return new FillLifecycle.Score(FillLifecycle.Score.State.CALCULATED, new BigDecimal(percent));
    }

    @SuppressWarnings("unchecked") // the writer takes a map of text to text; the captor is the only place that needs it
    private Map<String, String> written() {
        ArgumentCaptor<Map<String, String>> captured = ArgumentCaptor.forClass(Map.class);
        verify(writer).set(captured.capture());
        return captured.getValue();
    }

    @Test
    void aSheetThatMarksNoScoreIsLeftAloneAtEveryApproval() {
        headerWithApplication("management-core");
        when(fills.scoreOf(FILL_OBJECT, FILL)).thenReturn(FillLifecycle.Score.notMarked());

        hook.beforeApprove(deciding(true), writer);

        verify(writer, never()).set(any());
        verify(notices, never()).tell(any(), any());
    }

    @Test
    void aScoreThatCannotBeCalculatedRefusesTheApprovalInFixedWordsAndWritesNothing() {
        headerWithApplication("management-core");
        scoreIs(FillLifecycle.Score.notCalculated(), 85);

        assertThatThrownBy(() -> hook.beforeApprove(deciding(false), writer)).isInstanceOfSatisfying(
                ApprovalHookRefusal.class, refusal -> {
                    assertThat(refusal.reason()).isEqualTo("score_not_calculated");
                    assertThat(refusal.words()).contains("score");
                });
        verify(writer, never()).set(any());
    }

    @Test
    void aScoreEqualToTheLimitPassesAndTellsNobody() {
        headerWithApplication("management-core");
        scoreIs(calculated("85.00"), 85);

        hook.beforeApprove(deciding(true), writer);

        assertThat(written()).containsEntry("score", "85.00").containsEntry("result", "PASS");
        verify(notices, never()).tell(any(), any());
    }

    @Test
    void theFirstApprovalStampsTheDayFromTheClockAndALaterOneNeverMovesIt() {
        headerWithApplication("management-core");
        scoreIs(calculated("84.00"), 85);

        hook.beforeApprove(deciding(true), writer);

        assertThat(written()).containsEntry("scoredOn", "2026-11-20");

        when(records.find(FILL_OBJECT, FILL)).thenReturn(Optional.of(record(FILL_OBJECT, FILL,
                Map.of(RecordSets.APPLICATION_FIELD, "management-core", Fills.SCORED_ON, "2026-07-06"))));
        org.mockito.Mockito.clearInvocations(writer);
        hook.beforeApprove(deciding(true), writer);

        assertThat(written()).doesNotContainKey("scoredOn");
    }

    @Test
    void theFirstSendOfAnActionPlanStampsItsDayAndAFillInThatIsNotOneIsNotStamped() {
        when(records.find(FILL_OBJECT, FILL)).thenReturn(Optional.of(record(FILL_OBJECT, FILL,
                Map.of(Fills.TEMPLATE_ID, TEMPLATE.toString(), Fills.PARENT_FILL, UUID.randomUUID().toString()))));
        template(false);

        hook.onSubmit(submit());

        verify(headers).planSent(FILL_OBJECT, FILL, "2026-11-20");
    }

    @Test
    void aSecondSendOfAnActionPlanKeepsItsFirstDayAndAMonthlyFillInIsNotStamped() {
        when(records.find(FILL_OBJECT, FILL)).thenReturn(Optional.of(record(FILL_OBJECT, FILL,
                Map.of(Fills.TEMPLATE_ID, TEMPLATE.toString(), Fills.PARENT_FILL, UUID.randomUUID().toString(),
                        Fills.PLAN_SENT_ON, "2026-07-06"))));
        template(false);
        hook.onSubmit(submit());
        headerOf(TEMPLATE.toString());
        hook.onSubmit(submit());

        verify(headers, never()).planSent(any(), any(), any());
    }

    @Test
    void aScoreBelowTheLimitNeedsAnActionPlanAndTellsTheFillerButDoesNotBlockAnEarlierStep() {
        headerWithApplication("management-core");
        scoreIs(calculated("84.99"), 85);

        hook.beforeApprove(deciding(false), writer);

        assertThat(written()).containsEntry("score", "84.99").containsEntry("result", "ACTION_PLAN");
        verify(notices).tell(any(), any());
    }

    @Test
    void theLastApprovalOfAFillInBelowTheLimitFinishesItWithoutAnActionPlanAndTellsTheFiller() {
        headerWithApplication("management-core");
        scoreIs(calculated("40.00"), 85);

        hook.beforeApprove(deciding(true), writer);

        assertThat(written()).containsEntry("score", "40.00").containsEntry("result", "ACTION_PLAN");
        verify(notices).tell(any(), any());
        verify(records, never()).scan(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void anApplicationThatDeclaresNoLimitGetsTheScoreAndNoResultAndNoNotice() {
        headerWithApplication("management-core");
        scoreIs(calculated("10.00"), null);

        hook.beforeApprove(deciding(true), writer);

        assertThat(written()).containsOnlyKeys("score", "scoredOn");
        verify(notices, never()).tell(any(), any());
    }

    @Test
    void aWriterThatRefusesTheValuesRefusesTheApprovalWithoutTheirWords() {
        headerWithApplication("management-core");
        scoreIs(calculated("90.00"), 85);
        doThrow(new app.platform.sharedkernel.approval.ApprovalHookWriteException("x")).when(writer).set(any());

        assertThatThrownBy(() -> hook.beforeApprove(deciding(false), writer)).isInstanceOfSatisfying(
                ApprovalHookRefusal.class, refusal -> assertThat(refusal.words()).doesNotContain("90"));
    }
}
