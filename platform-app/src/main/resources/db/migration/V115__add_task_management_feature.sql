-- The plan feature behind the Task management application (Sprint TM1, ADR-0327). Like the other application features it
-- is in no plan by default: a platform administrator adds it to a plan, or gives one organization an override.
--
-- Expand only: one new row. An older release does not ask for the key.

insert into feature (key, name, created_by, updated_by)
values ('task-management', 'Task Management', '00000000-0000-0000-0000-000000000000',
        '00000000-0000-0000-0000-000000000000');
