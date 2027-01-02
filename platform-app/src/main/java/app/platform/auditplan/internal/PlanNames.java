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
    static final String DRAFT = "Draft";
    static final String REPORTED = "Reported";
    static final String FOLLOW_UP = "FollowUp";
    /** The key of the tab of an audit that holds the summary report, as the object's file declares it. */
    static final String SUMMARY_TAB = "summary";
    static final String PLAN_TAB = "plan";
    static final String NCR_NUMBER = "ncrNumber";
    /** The statuses of an audit in which its auditors create NCRs. */
    static final java.util.Set<String> TAKES_NCRS = java.util.Set.of(IN_PROGRESS, REPORTED, FOLLOW_UP);
    static final String SENT = "Sent";
    static final String SENT_BACK = "SentBack";
    static final String ANSWERED = "Answered";
    static final String STATEMENT = "statement";
    static final String EVIDENCE = "objectiveEvidence";
    static final String CLAUSE = "clause";
    static final String TARGET_DATE = "targetDate";
    static final String ROOT_CAUSE = "rootCause";
    static final String DISPOSITION = "disposition";
    static final String CORRECTIVE_ACTION = "correctiveAction";
    static final String CHANGES = "changes";
    static final String CLOSED = "Closed";
    static final String CLOSED_ON = "closedOn";
    static final String SENT_ON = "sentOn";
    static final String EFFECTIVE = "effective";
    static final String NOT_EFFECTIVE = "NotEffective";
    static final String CHECK_MONTHS = "checkMonths";
    /** The key of the application's setting, as {@code solution.yml} declares it. */
    static final String CHECK_MONTHS_SETTING = "monthlyCheckMonths";
    static final String MONTH_OF = "period";
    static final String REOPEN_REASON = "reopenReason";
    static final String DUE = "Due";
    static final String SUBMITTED = "Submitted";
    static final String ACCEPTED = "Accepted";
    static final String SUBMITTED_ON = "submittedOn";
    static final String RESULT = "result";
    static final String DOES_NOT_HOLD = "DoesNotHold";
    static final String MONTH = "month";
    static final String DUE_DATE = "dueDate";
    static final String PREVIOUS_NCR = "previousNcrId";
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
