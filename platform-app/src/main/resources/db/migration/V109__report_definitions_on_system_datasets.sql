-- A saved report can stand on a table of a system dataset (Functional track, reporting, R4 follow-up, ADR-0318). Expand
-- only: one more kind is allowed, nothing is removed and no row changes.
--
--   inspection_report_definition.dataset_kind   gains SYSTEM: a table that the platform's own code works out of the
--                                               records the person may read (the plant comparison, the Quality page).
--   inspection_report_definition.dataset_key    for a SYSTEM report is the name of the system dataset in capitals
--                                               (the table is part of the definition, like the question of the other
--                                               kinds); like an object's name it never changes.
--
-- What must hold even if the application had a bug: a SYSTEM report names a dataset and no template, exactly as an
-- OBJECT or APPROVAL report names an object and no template. A shared or personal name is unique per dataset of an
-- application by the two indexes of V107, which already cover every kind but TEMPLATE.
--
-- The old release writes and reads only TEMPLATE, OBJECT and APPROVAL rows, so it runs unchanged beside this schema. The
-- new check is added not valid and then validated, so the table is never held while it is read twice.
--
-- long-lock-reviewed: the table holds a handful of saved reports and the constraint is replaced inside one transaction in milliseconds.

alter table inspection_report_definition drop constraint inspection_report_definition_dataset_shape;
alter table inspection_report_definition add constraint inspection_report_definition_dataset_shape check (
    (dataset_kind = 'TEMPLATE' and template_id is not null and dataset_key is null)
    or (dataset_kind in ('OBJECT', 'APPROVAL') and template_id is null
        and dataset_key ~ '^[A-Za-z][A-Za-z0-9_]{0,99}$')
    or (dataset_kind = 'SYSTEM' and template_id is null and dataset_key ~ '^[A-Z][A-Z_]{0,49}$')) not valid;
alter table inspection_report_definition validate constraint inspection_report_definition_dataset_shape;
