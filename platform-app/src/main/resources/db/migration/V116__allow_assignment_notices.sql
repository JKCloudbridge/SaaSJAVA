-- The notice when a record is assigned (Sprint TM1, ADR-0327). Expand only: two lists are widened; nothing is removed
-- or renamed.
--
--   kind RECORD_ASSIGNED     A record was assigned to a person. It names the record and carries no facts.
--   kind RECORDS_ASSIGNED    An import or a bulk change assigned records to a person: one notice for the job. It names
--                            no record; its only fact is the API name of the object.
--   category ASSIGNMENTS     What a person switches on or off, per channel, for these notices and their mail.
--
-- An earlier release that meets a stored notice of these kinds shows it as "A notice" and ignores a stored switch of
-- the category. A mail of these kinds still waiting in the queue is the one thing it cannot read (ADR-0327).

alter table notification drop constraint notification_kind_known;
alter table notification add constraint notification_kind_known check (kind in (
    'APPROVAL_TASK', 'APPROVAL_REMINDER', 'APPROVAL_DECIDED', 'WORKFLOW_NOTICE', 'TRIAL_NOTICE', 'CHANGE_REQUEST',
    'DOCUMENT_PUBLISHED', 'DOCUMENT_AT_PLANT', 'ACTION_PLAN_NEEDED', 'WEBHOOK_STOPPED', 'RECORD_ASSIGNED',
    'RECORDS_ASSIGNED')) not valid;
alter table notification validate constraint notification_kind_known;

alter table notification_preference drop constraint notification_preference_category_known;
alter table notification_preference add constraint notification_preference_category_known check (
    category in ('APPROVALS', 'WORKFLOWS', 'ACCOUNT', 'REQUESTS', 'DOCUMENTS', 'ASSIGNMENTS')) not valid;
alter table notification_preference validate constraint notification_preference_category_known;
