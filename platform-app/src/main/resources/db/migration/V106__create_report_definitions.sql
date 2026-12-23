-- Saved dataset definitions of the report engine (Functional track, sheet engine and reporting, R1C, ADR-0309).
-- Expand only; one table is added, nothing is removed or renamed.
--
--   inspection_report_definition   A person's saved choices over the dataset of one template: which labels are
--                                  measures and how each is totalled, the scale of a measure, the standard conditions,
--                                  the starting grouping and the order, and later the calculated measures. One row for
--                                  each definition. The definition is the closed shape of a report question (a JSON
--                                  object of bounded size): data, never code and never SQL. Labels are named by their
--                                  permanent identifier, never by their name. A definition is NOT metadata: it is not
--                                  published, not part of a change set or a release, and it raises no version of the
--                                  metadata or the security cache. It is PERSONAL (its maker) or SHARED (everyone
--                                  who may read the template), and it grants nothing: running it counts only what the
--                                  person who runs it may read.
--
-- What must hold even if the application had a bug:
--   * a definition belongs to one organization (tenant_id, row level security forced), to one template and to one
--     application, and none of the three ever changes; the maker (created_by) never changes either;
--   * the scope is PERSONAL or SHARED and nothing else;
--   * two definitions a person sees cannot have the same name for one template (a shared name is unique in the
--     template; a personal name is unique among the maker's own personal definitions of the template);
--   * the definition is a JSON object of bounded size.
--
-- Who may see or change a definition is decided by the application (the maker, the ability to build reports and the
-- ability to share them), on top of the row level security that keeps every row inside its organization. The name and
-- the definition are the organization's text: they never reach a log, an audit record, an event or a metric.

create table inspection_report_definition (
    id              uuid        primary key default uuidv7(),
    tenant_id       uuid        not null default platform_current_tenant() references tenant (id),
    application     text        not null,
    template_id     uuid        not null,
    name            text        not null,
    scope           text        not null,
    definition      jsonb       not null,
    version         bigint      not null default 0,
    created_at      timestamptz not null default now(),
    created_by      uuid        not null,
    updated_at      timestamptz not null default now(),
    updated_by      uuid        not null,
    deleted_at      timestamptz,
    deleted_by      uuid,
    constraint inspection_report_definition_application_shape check (application ~ '^[a-z][a-z0-9-]{0,59}$'),
    constraint inspection_report_definition_name_length check (name = btrim(name)
        and char_length(name) between 1 and 80),
    constraint inspection_report_definition_scope_known check (scope in ('PERSONAL', 'SHARED')),
    constraint inspection_report_definition_is_object check (jsonb_typeof(definition) = 'object'),
    constraint inspection_report_definition_size check (octet_length(definition::text) <= 20000)
);

-- A shared name is unique in its template; a personal name is unique among its maker's own.
create unique index inspection_report_definition_shared_name
    on inspection_report_definition (tenant_id, template_id, lower(name))
    where deleted_at is null and scope = 'SHARED';
create unique index inspection_report_definition_personal_name
    on inspection_report_definition (tenant_id, template_id, created_by, lower(name))
    where deleted_at is null and scope = 'PERSONAL';

-- "The definitions of this template that this person sees": the shared ones and the person's own.
create index inspection_report_definition_template
    on inspection_report_definition (tenant_id, template_id, scope, created_by) where deleted_at is null;

create function platform_report_definition_guard() returns trigger
    language plpgsql
as $guard$
begin
    if tg_op = 'UPDATE' and (new.template_id is distinct from old.template_id
            or new.application is distinct from old.application) then
        raise exception 'report definition guard: a definition stays with the template it was made for'
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

comment on function platform_report_definition_guard() is
    'A saved report definition stays with the template and the application it was made for (ADR-0309).';

create trigger inspection_report_definition_row_guard before insert or update on inspection_report_definition
    for each row execute function platform_row_guard();
create trigger inspection_report_definition_tenant_guard before update on inspection_report_definition
    for each row execute function platform_tenant_guard();
create trigger inspection_report_definition_use_guard before update on inspection_report_definition
    for each row execute function platform_report_definition_guard();

alter table inspection_report_definition enable row level security;
alter table inspection_report_definition force row level security;
create policy inspection_report_definition_insert on inspection_report_definition for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_report_definition_select on inspection_report_definition for select
    using (tenant_id = (select platform_current_tenant()));
create policy inspection_report_definition_update on inspection_report_definition for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_report_definition_delete on inspection_report_definition for delete
    using (tenant_id = (select platform_current_tenant()));

comment on table inspection_report_definition is
    'A saved dataset definition of one template for the report engine: PERSONAL (its maker) or SHARED (everyone who may read the template). Tenant-scoped, row level security forced (ADR-0309).';
