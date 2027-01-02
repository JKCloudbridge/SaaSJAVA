package app.platform.metadata.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.platform.metadata.ApprovalProcessDefinition.Approver;
import app.platform.metadata.ApprovalProcessDefinition.ApproverKind;
import app.platform.metadata.DefinitionKind;
import app.platform.metadata.FieldConfiguration.FormulaConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.ObjectDefinition;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Which fields a step may open to its approver (AP4, ADR-0335), without a database. */
class ApprovalOpenFieldsTest {

    private static FieldDefinition field(String name, DefinitionKind kind, FieldType type, boolean retired) {
        return new FieldDefinition("Claim__c", name, name, "", kind, type, false, false, null, null, retired, 0);
    }

    private static FieldDefinition plain(String name, FieldType type) {
        return field(name, DefinitionKind.CUSTOM, type, false);
    }

    @Test
    void aFieldAPersonWritesMayBeOpened() {
        assertThat(ApprovalOpenFields.refusal(plain("note__c", FieldType.LONG_TEXT), Set.of())).isNull();
        assertThat(ApprovalOpenFields.refusal(plain("ok__c", FieldType.BOOLEAN), Set.of())).isNull();
    }

    @Test
    void whatOnlyThePlatformWritesTheMasterLinkARemovedFieldAndAFieldTheProcessReadsMayNot() {
        assertThat(ApprovalOpenFields.refusal(field("ownerId", DefinitionKind.SYSTEM, FieldType.LOOKUP, false),
                Set.of())).contains("platform");
        assertThat(ApprovalOpenFields.refusal(plain("total__c", FieldType.FORMULA), Set.of())).contains("platform");
        assertThat(ApprovalOpenFields.refusal(plain("number__c", FieldType.AUTO_NUMBER), Set.of()))
                .contains("platform");
        assertThat(ApprovalOpenFields.refusal(plain("claim__c", FieldType.MASTER_DETAIL), Set.of()))
                .contains("master-detail");
        assertThat(ApprovalOpenFields.refusal(field("old__c", DefinitionKind.CUSTOM, FieldType.TEXT, true), Set.of()))
                .isNotNull();
        assertThat(ApprovalOpenFields.refusal(plain("amount__c", FieldType.NUMBER), Set.of("amount__c")))
                .contains("reads this field");
    }

    @Test
    void theProcessReadsWhatItsCriteriaReadThroughFormulasAndTheUserFieldsOfItsApprovers() {
        FieldDefinition total = mock(FieldDefinition.class);
        when(total.configuration()).thenReturn(new FormulaConfiguration("net__c + tax__c", FieldType.NUMBER));
        ObjectDefinition object = mock(ObjectDefinition.class);
        when(object.field("total__c")).thenReturn(Optional.of(total));
        Map<String, List<String>> names = Map.of("net__c + tax__c", List.of("net__c", "tax__c"));

        Set<String> read = ApprovalOpenFields.readByProcess(object, List.of("total__c"),
                List.of(new Approver(ApproverKind.RECORD_USER, "manager__c"),
                        new Approver(ApproverKind.OWNER, null)),
                expression -> names.getOrDefault(expression, List.of()));

        assertThat(read).containsExactlyInAnyOrder("total__c", "net__c", "tax__c", "manager__c");
    }
}
