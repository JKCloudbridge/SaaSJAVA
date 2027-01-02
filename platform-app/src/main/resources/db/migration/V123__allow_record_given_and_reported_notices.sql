-- The notices of the report phase (AP5, ADR-0337). Expand only: the list is widened; nothing is removed or renamed.
--
--   kind RECORD_GIVEN      A record was given to the recipient to answer or to verify.
--   kind RECORD_REPORTED   The report of a record the recipient is part of is ready.
--
-- An earlier release shows a stored notice of these kinds as "A notice" and cannot read a mail of them still waiting in
-- the queue (as for V121).

alter table notification drop constraint notification_kind_known;
alter table notification add constraint notification_kind_known check (kind in (
    'APPROVAL_TASK', 'APPROVAL_REMINDER', 'APPROVAL_DECIDED', 'WORKFLOW_NOTICE', 'TRIAL_NOTICE', 'CHANGE_REQUEST',
    'DOCUMENT_PUBLISHED', 'DOCUMENT_AT_PLANT', 'ACTION_PLAN_NEEDED', 'WEBHOOK_STOPPED', 'RECORD_ASSIGNED',
    'RECORDS_ASSIGNED', 'RECORD_SCHEDULED', 'RECORD_SCHEDULE_CHANGED', 'RECORD_TAKEN_OFF',
    'RECORD_UNSCHEDULED', 'RECORD_WORK_DONE', 'RECORD_GIVEN', 'RECORD_REPORTED')) not valid;
alter table notification validate constraint notification_kind_known;
