-- The notices of the follow-up phase (AP6, ADR-0338). Expand only: the list is widened; nothing is removed or renamed.
--
--   kind RECORD_CLOSED       A record the recipient is part of was closed.
--   kind RECORD_CHECKS_DUE   Records of a month are waiting for the recipient.
--
-- An earlier release shows a stored notice of these kinds as "A notice" and cannot read a mail of them still waiting in
-- the queue (as for V121).

alter table notification drop constraint notification_kind_known;
alter table notification add constraint notification_kind_known check (kind in (
    'APPROVAL_TASK', 'APPROVAL_REMINDER', 'APPROVAL_DECIDED', 'WORKFLOW_NOTICE', 'TRIAL_NOTICE', 'CHANGE_REQUEST',
    'DOCUMENT_PUBLISHED', 'DOCUMENT_AT_PLANT', 'ACTION_PLAN_NEEDED', 'WEBHOOK_STOPPED', 'RECORD_ASSIGNED',
    'RECORDS_ASSIGNED', 'RECORD_SCHEDULED', 'RECORD_SCHEDULE_CHANGED', 'RECORD_TAKEN_OFF',
    'RECORD_UNSCHEDULED', 'RECORD_WORK_DONE', 'RECORD_GIVEN', 'RECORD_REPORTED', 'RECORD_CLOSED',
    'RECORD_CHECKS_DUE')) not valid;
alter table notification validate constraint notification_kind_known;
