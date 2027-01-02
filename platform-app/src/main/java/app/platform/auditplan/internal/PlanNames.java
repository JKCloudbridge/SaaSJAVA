package app.platform.auditplan.internal;

import java.util.List;

/** The API names of the application's objects and of the fields its rules read or write. */
final class PlanNames {

    static final String PLAN = "Audit";
    static final String ROW = "AuditProcess";
    static final String NCR = "NonConformity";
    static final String CHECK = "MonthlyCheck";
    static final String ENTRY = "AuditProcessEntry";

    static final String STANDARD = "standard";
    static final String START = "startDate";
    static final String END = "endDate";
    static final String PROCESS = "process";
    static final String SCOPE = "scope";
    static final String PROCESS_DATE = "processDate";
    static final String PROCESS_TIME = "processTime";
    static final String CHECK_FORM = "checkTemplateId";
    static final String ORDER = "sortOrder";

    static final String PLAN_ID = "auditId";
    static final String ROW_ID = "auditProcessId";
    static final String NCR_ID = "nonConformityId";

    /** The record type of a First party audit, as the object's file makes it. */
    static final String FIRST_PARTY = "FirstParty__c";
    static final String KIND = "kind";

    static final String STATUS = "status";
    static final String SCHEDULED = "Scheduled";
    static final String CANCELLED = "Cancelled";
    static final String IN_PROGRESS = "InProgress";
    static final String DONE = "Done";
    static final String NUMBER = "auditNumber";
    static final String PLAN_FILL = "planFillId";
    static final String SUMMARY_FILL = "summaryFillId";
    static final String CANCEL_REASON = "cancelReason";
    static final String APPLICATION = "audit-management";
    static final String PLANT = "plant";
    static final String DEPARTMENT = "department";
    static final String AUDITOR = "auditorId";
    static final String AUDITEE = "auditeeId";
    static final String PLAN_CREATOR = "planCreatorId";
    static final String NCR_DATE = "ncrDate";
    /** The key of the tab of an audit that holds the check sheets, as the object's file declares it. */
    static final String CHECK_TAB = "check";
    static final String FIRST_AUDITOR = "auditor1Id";
    static final String FIRST_AUDITEE = "auditee1Id";
    static final List<String> AUDITORS = List.of(FIRST_AUDITOR, "auditor2Id", "auditor3Id", "auditor4Id");
    static final List<String> AUDITEES = List.of(FIRST_AUDITEE, "auditee2Id", "auditee3Id", "auditee4Id");
    static final List<String> OBSERVERS = List.of("observer1Id", "observer2Id");

    private PlanNames() {
    }
}
