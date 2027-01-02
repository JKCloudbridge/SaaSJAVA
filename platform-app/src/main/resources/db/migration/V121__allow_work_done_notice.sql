-- The notice that tells the lead of a record that every one of its forms was sent (AP3). Expand only: the list is
-- widened; nothing is removed or renamed.
--
--   kind RECORD_WORK_DONE   Every form of a record the recipient leads is done.
--
-- An earlier release shows a stored notice of this kind as "A notice" and cannot read a mail of it still waiting in the
-- queue (as for V120).

alter table notification drop constraint notification_kind_known;
alter table notification add constraint notification_kind_known check (kind in (
    'APPROVAL_TASK', 'APPROVAL_REMINDER', 'APPROVAL_DECIDED', 'WORKFLOW_NOTICE', 'TRIAL_NOTICE', 'CHANGE_REQUEST',
    'DOCUMENT_PUBLISHED', 'DOCUMENT_AT_PLANT', 'ACTION_PLAN_NEEDED', 'WEBHOOK_STOPPED', 'RECORD_ASSIGNED',
    'RECORDS_ASSIGNED', 'RECORD_SCHEDULED', 'RECORD_SCHEDULE_CHANGED', 'RECORD_TAKEN_OFF',
    'RECORD_UNSCHEDULED', 'RECORD_WORK_DONE')) not valid;
alter table notification validate constraint notification_kind_known;
