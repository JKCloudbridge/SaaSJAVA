package app.platform.auditplan.internal;

import java.util.List;

/** The API names of the application's objects and of the fields its rules read or write. */
final class PlanNames {

    static final String PLAN = "Audit";
    static final String ROW = "AuditProcess";
    static final String NCR = "NonConformity";
    static final String CHECK = "MonthlyCheck";

    static final String PLAN_ID = "auditId";
    static final String ROW_ID = "auditProcessId";
    static final String NCR_ID = "nonConformityId";

    /** The record type of a First party audit, as the object's file makes it. */
    static final String FIRST_PARTY = "FirstParty__c";
    static final String KIND = "kind";

    static final String STATUS = "status";
    static final String PLANT = "plant";
    static final String DEPARTMENT = "department";
    static final String AUDITOR = "auditorId";
    static final String AUDITEE = "auditeeId";
    static final String PLAN_CREATOR = "planCreatorId";
    static final String NCR_DATE = "ncrDate";
    static final String FIRST_AUDITOR = "auditor1Id";
    static final String FIRST_AUDITEE = "auditee1Id";
    static final List<String> AUDITORS = List.of(FIRST_AUDITOR, "auditor2Id", "auditor3Id", "auditor4Id");
    static final List<String> AUDITEES = List.of(FIRST_AUDITEE, "auditee2Id", "auditee3Id", "auditee4Id");
    static final List<String> OBSERVERS = List.of("observer1Id", "observer2Id");

    private PlanNames() {
    }
}
