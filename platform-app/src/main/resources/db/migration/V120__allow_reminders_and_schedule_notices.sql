-- The reminder before a date and the notices about a scheduled record (AP2, ADR-0334). Expand only: lists are widened;
-- nothing is removed or renamed.
--
--   trigger DAYS_BEFORE_DATE      A workflow starts a number of days before the date in a field of a record.
--   kind RECORD_SCHEDULED         The recipient was named on something that is scheduled.
--   kind RECORD_SCHEDULE_CHANGED  The day or time of their part changed.
--   kind RECORD_TAKEN_OFF         The recipient was taken off it.
--   kind RECORD_UNSCHEDULED       It was cancelled.
--   category SCHEDULES            What a person switches on or off, per channel, for these notices and their mail.
--
-- An earlier release leaves a workflow with the new trigger out of its catalogue with a warning, shows a stored notice
-- of the new kinds as "A notice", and cannot read a mail of these kinds still waiting in the queue (as for V116).

alter table workflow_version drop constraint workflow_version_trigger_known;
alter table workflow_version add constraint workflow_version_trigger_known check (trigger_kind in (
    'RECORD_CREATED', 'RECORD_UPDATED', 'RECORD_DELETED', 'FIELD_CHANGED',
    'EVERY_DAY', 'EVERY_WEEK', 'DATE_TIME', 'DAYS_AFTER_DATE', 'DAYS_BEFORE_DATE', 'APPROVAL_OUTCOME',
    'BEFORE_CREATE', 'BEFORE_UPDATE')) not valid;
alter table workflow_version validate constraint workflow_version_trigger_known;

alter table workflow_execution drop constraint workflow_execution_trigger_known;
alter table workflow_execution add constraint workflow_execution_trigger_known check (trigger_kind in (
    'RECORD_CREATED', 'RECORD_UPDATED', 'RECORD_DELETED', 'FIELD_CHANGED',
    'EVERY_DAY', 'EVERY_WEEK', 'DATE_TIME', 'DAYS_AFTER_DATE', 'DAYS_BEFORE_DATE', 'APPROVAL_OUTCOME')) not valid;
alter table workflow_execution validate constraint workflow_execution_trigger_known;

alter table workflow_schedule drop constraint workflow_schedule_trigger_known;
alter table workflow_schedule add constraint workflow_schedule_trigger_known check (trigger_kind in (
    'EVERY_DAY', 'EVERY_WEEK', 'DATE_TIME', 'DAYS_AFTER_DATE', 'DAYS_BEFORE_DATE')) not valid;
alter table workflow_schedule validate constraint workflow_schedule_trigger_known;

alter table notification drop constraint notification_kind_known;
alter table notification add constraint notification_kind_known check (kind in (
    'APPROVAL_TASK', 'APPROVAL_REMINDER', 'APPROVAL_DECIDED', 'WORKFLOW_NOTICE', 'TRIAL_NOTICE', 'CHANGE_REQUEST',
    'DOCUMENT_PUBLISHED', 'DOCUMENT_AT_PLANT', 'ACTION_PLAN_NEEDED', 'WEBHOOK_STOPPED', 'RECORD_ASSIGNED',
    'RECORDS_ASSIGNED', 'RECORD_SCHEDULED', 'RECORD_SCHEDULE_CHANGED', 'RECORD_TAKEN_OFF',
    'RECORD_UNSCHEDULED')) not valid;
alter table notification validate constraint notification_kind_known;

alter table notification_preference drop constraint notification_preference_category_known;
alter table notification_preference add constraint notification_preference_category_known check (
    category in ('APPROVALS', 'WORKFLOWS', 'ACCOUNT', 'REQUESTS', 'DOCUMENTS', 'ASSIGNMENTS', 'SCHEDULES')) not valid;
alter table notification_preference validate constraint notification_preference_category_known;

-- A step that mails several people counts each mail in the organization's hourly limit. Empty for a step of one mail
-- and for every step of an earlier release.
alter table workflow_step add column mails integer;
