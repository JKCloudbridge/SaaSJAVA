package app.platform.metadata.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.platform.expression.ExpressionEngine;
import app.platform.expression.Limits;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.internal.ApprovalGrouping.Overlap;
import app.platform.sharedkernel.solution.ShippedObjectApplications.ObjectApplication;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Which application a process belongs to and whether two processes can fit one record (AP4, ADR-0336). */
class ApprovalGroupingTest {

    private static final List<ObjectApplication> APPLICATIONS = List.of(
            new ObjectApplication("documents", "Documents", List.of("Fill"), false),
            new ObjectApplication("plans", "Plans", List.of("Plan"), false),
            new ObjectApplication("core", "Core", List.of("Fill"), true));

    private final ExpressionEngine engine = new ExpressionEngine(Limits.standard());

    private String applicationOf(String object, String criteria) {
        return ApprovalGrouping.applicationOf(object,
                criteria == null ? app.platform.expression.Conditions.NONE : engine.conditions(criteria),
                APPLICATIONS);
    }

    private static Optional<FieldDefinition> fields(String name) {
        FieldDefinition field = mock(FieldDefinition.class);
        when(field.type()).thenReturn(name.equals("amount") ? FieldType.NUMBER : FieldType.TEXT);
        return Optional.of(field);
    }

    private Overlap overlap(String first, String second) {
        return ApprovalGrouping.overlap(
                first == null ? app.platform.expression.Conditions.NONE : engine.conditions(first),
                second == null ? app.platform.expression.Conditions.NONE : engine.conditions(second),
                ApprovalGroupingTest::fields);
    }

    @Test
    void anObjectOfOneApplicationBelongsToItAndOneOfNoneToOther() {
        assertThat(applicationOf("Plan", null)).isEqualTo("plans");
        assertThat(applicationOf("Own__c", null)).isEqualTo("other");
    }

    @Test
    void aSharedObjectFollowsTheOneApplicationItsCriteriaName() {
        assertThat(applicationOf("Fill", "application = 'core'")).isEqualTo("core");
        assertThat(applicationOf("Fill", "ISBLANK(application)")).isEqualTo("documents");
        assertThat(applicationOf("Fill", null)).isEqualTo("several");
        assertThat(applicationOf("Fill", "application != 'core'")).isEqualTo("several");
        assertThat(applicationOf("Fill", "application = 'core' AND application = 'documents'")).isEqualTo("several");
        assertThat(applicationOf("Fill", "application = 'unknown'")).isEqualTo("several");
    }

    @Test
    void processesWhoseCriteriaExcludeEachOtherAreNotWarnedAbout() {
        assertThat(overlap("kind = 'a'", "kind = 'b'")).isEqualTo(Overlap.NONE);
        assertThat(overlap("kind = 'a'", "kind != 'a'")).isEqualTo(Overlap.NONE);
        assertThat(overlap("ISBLANK(kind)", "kind = 'a'")).isEqualTo(Overlap.NONE);
        assertThat(overlap("ISBLANK(parent)", "NOT(ISBLANK(parent))")).isEqualTo(Overlap.NONE);
        // Excluded by what was compared, whatever else the criteria say.
        assertThat(overlap("kind = 'a' AND amount > 1", "kind = 'b'")).isEqualTo(Overlap.NONE);
    }

    @Test
    void processesThatCanFitTheSameRecordAreWarnedAbout() {
        assertThat(overlap(null, null)).isEqualTo(Overlap.BOTH);
        assertThat(overlap(null, "kind = 'a'")).isEqualTo(Overlap.BOTH);
        assertThat(overlap("kind = 'a'", "kind != 'b'")).isEqualTo(Overlap.BOTH);
        assertThat(overlap("kind = 'a'", "ISBLANK(parent)")).isEqualTo(Overlap.BOTH);
    }

    @Test
    void whatCannotBeComparedIsSaidToBeUnknown() {
        assertThat(overlap("amount > 100", null)).isEqualTo(Overlap.UNKNOWN);
        assertThat(overlap("amount = 'x'", "amount = 'y'")).isEqualTo(Overlap.UNKNOWN);
        assertThat(overlap("kind = 'a' OR kind = 'b'", "kind = 'c'")).isEqualTo(Overlap.UNKNOWN);
    }
}
