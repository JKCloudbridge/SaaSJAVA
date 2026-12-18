package app.platform.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * When a person is asked and who may answer (Sprint 31A, ADR-0299): asked once for an application and a set of scopes,
 * remembered, asked again only for more, never skipped for lack of a first consent, and only an active member answers.
 */
class ConsentRulesTest {

    private static final List<String> READ = List.of("records.read");
    private static final List<String> READ_AND_LIST = List.of("objects.read", "records.read");
    private static final List<String> WRITE = List.of("records.write");

    @Test
    void withNoConsentThePersonIsAskedFirst() {
        assertThat(ConsentRules.need(null, READ)).isEqualTo(ConsentRules.Need.ASK_FIRST);
        assertThat(ConsentRules.need(null, READ_AND_LIST)).isEqualTo(ConsentRules.Need.ASK_FIRST);
    }

    @Test
    void aConsentThatCoversEverythingAskedNeedsNoQuestion() {
        assertThat(ConsentRules.need(READ, READ)).isEqualTo(ConsentRules.Need.NONE);
        assertThat(ConsentRules.need(READ_AND_LIST, READ)).isEqualTo(ConsentRules.Need.NONE);
        assertThat(ConsentRules.need(READ_AND_LIST, READ_AND_LIST)).isEqualTo(ConsentRules.Need.NONE);
    }

    @Test
    void anApplicationThatAsksForMoreIsAskedAgain() {
        assertThat(ConsentRules.need(READ, READ_AND_LIST)).isEqualTo(ConsentRules.Need.ASK_MORE);
        assertThat(ConsentRules.need(READ, WRITE)).isEqualTo(ConsentRules.Need.ASK_MORE);
        assertThat(ConsentRules.need(READ_AND_LIST, List.of("objects.read", "records.read", "records.write")))
                .isEqualTo(ConsentRules.Need.ASK_MORE);
    }

    @Test
    void writingDoesNotImplyReadingSoAConsentToWriteDoesNotCoverARead() {
        assertThat(ConsentRules.need(WRITE, READ)).isEqualTo(ConsentRules.Need.ASK_MORE);
        assertThat(ConsentRules.covers(WRITE, READ)).isFalse();
    }

    @Test
    void nothingAskedIsNeverCoveredSoAnEmptyRequestCanNeverSkipTheQuestion() {
        assertThat(ConsentRules.covers(READ, List.of())).isFalse();
        assertThat(ConsentRules.covers(List.of(), List.of())).isFalse();
        assertThat(ConsentRules.covers(null, READ)).isFalse();
        assertThat(ConsentRules.covers(READ, null)).isFalse();
    }

    @Test
    void thereIsNoWayToSkipTheFirstQuestion() {
        // The only inputs are the consent in force and the request: no flag, no kind of application, no organization.
        for (List<String> asked : List.of(READ, READ_AND_LIST, WRITE)) {
            assertThat(ConsentRules.need(null, asked)).isNotEqualTo(ConsentRules.Need.NONE);
        }
    }

    @Test
    void theNewConsentHoldsWhatWasAgreedBeforeAndWhatIsAgreedNow() {
        assertThat(ConsentRules.after(READ, WRITE)).containsExactly("records.read", "records.write");
        assertThat(ConsentRules.after(null, READ_AND_LIST)).containsExactly("objects.read", "records.read");
        assertThat(ConsentRules.after(READ_AND_LIST, READ)).containsExactly("objects.read", "records.read");
    }

    @Test
    void theScreenMarksOnlyTheScopesThatAreNew() {
        assertThat(ConsentRules.added(READ, READ_AND_LIST)).containsExactly("objects.read");
        assertThat(ConsentRules.added(null, READ_AND_LIST)).containsExactly("objects.read", "records.read");
        assertThat(ConsentRules.added(READ_AND_LIST, READ)).isEmpty();
    }

    @Test
    void onlyAnActiveMemberOfTheOrganizationMayAnswer() {
        assertThat(ConsentRules.mayAnswer(true, true)).isTrue();
        assertThat(ConsentRules.mayAnswer(false, true)).isFalse();
        assertThat(ConsentRules.mayAnswer(true, false)).isFalse();
        assertThat(ConsentRules.mayAnswer(false, false)).isFalse();
    }
}
