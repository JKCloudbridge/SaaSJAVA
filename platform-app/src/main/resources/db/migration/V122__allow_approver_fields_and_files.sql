-- An approval step may open fields, and adding files, to its approver (AP4, ADR-0335). The history of a request says
-- that it happened: which fields were filled in, and which file was added. Never a value, never a file name.
-- Expand only: two nullable columns and two more kinds of history line. A release that does not know them shows the
-- new lines by their kind and keeps every record locked, because the step settings are stored in the process version
-- under keys it ignores.
--
--   kind FIELDS_FILLED   field_names: the API names, separated by commas.
--   kind FILE_ADDED      file_id: the file of the record.

alter table approval_history add column field_names text;
alter table approval_history add column file_id uuid;

alter table approval_history add constraint approval_history_field_names_shape check (
    field_names is null
    or (char_length(field_names) <= 4000 and field_names ~ '^[A-Za-z][A-Za-z0-9_]*(,[A-Za-z][A-Za-z0-9_]*)*$'))
    not valid;
alter table approval_history validate constraint approval_history_field_names_shape;

alter table approval_history drop constraint approval_history_kind_known;
alter table approval_history add constraint approval_history_kind_known check (kind in (
    'SUBMITTED', 'STEP_ACTIVATED', 'TASK_APPROVED', 'STEP_APPROVED', 'APPROVED', 'REJECTED', 'RECALLED',
    'CANCELLED',
    'ASSIGNEE_DROPPED', 'REASSIGNED', 'ASSIGNED', 'ATTENTION_RAISED', 'ATTENTION_CLEARED',
    'OUTCOME_APPLIED', 'OUTCOME_FAILED', 'OUTCOME_REAPPLIED', 'LOCK_OVERRIDDEN',
    'REMINDER_SENT', 'ESCALATED', 'OVERDUE_MARKED',
    'STEP_SKIPPED', 'FIELDS_FILLED', 'FILE_ADDED')) not valid;
alter table approval_history validate constraint approval_history_kind_known;
