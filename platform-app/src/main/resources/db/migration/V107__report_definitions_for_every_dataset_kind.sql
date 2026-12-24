-- A saved report can stand on any dataset of the report engine, not only on one template (Functional track, sheet engine
-- and reporting, R2, ADR-0315). Expand only: two columns are added, one is allowed to be empty, nothing is removed.
--
--   inspection_report_definition.dataset_kind   TEMPLATE (the values the labels of one template keep: what every row
--                                               before this migration is), OBJECT (the records of one object) or
--                                               APPROVAL (the approval requests of one object).
--   inspection_report_definition.dataset_key    The API name of the object of an OBJECT or APPROVAL report; empty for a
--                                               TEMPLATE report, which names its template in template_id as before.
--
-- What must hold even if the application had a bug:
--   * a TEMPLATE report names a template and no object, an OBJECT or APPROVAL report names an object and no template;
--   * the kind and the object never change, like the template and the application they sit beside;
--   * two reports a person sees cannot have the same name for one object of one application (the template reports keep
--     their own unique indexes of V106).
--
-- The old release writes only TEMPLATE rows (it always names a template) and reads only the rows of the template it is
-- asked about, so it runs unchanged beside this schema. The check is added not valid and then validated, so the table is
-- never held while it is read twice.
--
-- long-lock-reviewed: the table was made one release ago, holds only a handful of saved reports and is not yet in use in a deployment; the two indexes build in milliseconds.

alter table inspection_report_definition add column dataset_kind text not null default 'TEMPLATE';
alter table inspection_report_definition add column dataset_key text;
alter table inspection_report_definition alter column template_id drop not null;

alter table inspection_report_definition add constraint inspection_report_definition_dataset_shape check (
    (dataset_kind = 'TEMPLATE' and template_id is not null and dataset_key is null)
    or (dataset_kind in ('OBJECT', 'APPROVAL') and template_id is null
        and dataset_key ~ '^[A-Za-z][A-Za-z0-9_]{0,99}$')) not valid;
alter table inspection_report_definition validate constraint inspection_report_definition_dataset_shape;

-- A shared name is unique in its object of its application; a personal name among its maker's own.
create unique index inspection_report_definition_dataset_shared_name
    on inspection_report_definition (tenant_id, application, dataset_kind, dataset_key, lower(name))
    where deleted_at is null and scope = 'SHARED' and dataset_kind <> 'TEMPLATE';
create unique index inspection_report_definition_dataset_personal_name
    on inspection_report_definition (tenant_id, application, dataset_kind, dataset_key, created_by, lower(name))
    where deleted_at is null and scope = 'PERSONAL' and dataset_kind <> 'TEMPLATE';

-- "The reports of this application that this person sees", across every dataset.
create index inspection_report_definition_application
    on inspection_report_definition (tenant_id, application, scope, created_by) where deleted_at is null;

create or replace function platform_report_definition_guard() returns trigger
    language plpgsql
as $guard$
begin
    if tg_op = 'UPDATE' and (new.template_id is distinct from old.template_id
            or new.application is distinct from old.application
            or new.dataset_kind is distinct from old.dataset_kind
            or new.dataset_key is distinct from old.dataset_key) then
        raise exception 'report definition guard: a definition stays with the dataset it was made for'
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

comment on function platform_report_definition_guard() is
    'A saved report definition stays with the dataset (a template, or an object) and the application it was made for (ADR-0309, ADR-0315).';
