-- Saved dashboards of the report engine (Functional track, sheet engine and reporting, R3, ADR-0316).
-- Expand only; one table is added, nothing is removed or renamed.
--
--   inspection_report_dashboard   A grid of tiles that name saved reports by identifier (never a copy: one edit of a
--                                 report shows on every dashboard that holds it), text tiles, and the filters (plant,
--                                 period) the dashboard offers with their starting values. One row for each dashboard.
--                                 The definition is the closed shape of a dashboard (a JSON object of bounded size):
--                                 data, never code and never markup. It is NOT metadata: it is not published, not part
--                                 of a change set or a release, and it raises no version of the metadata or the
--                                 security cache. It is PERSONAL (its maker) or SHARED (everyone in the application who
--                                 may open the reports on it), and it grants nothing: every tile is run for the person
--                                 who looks, so a tile whose report that person cannot open is simply not drawn.
--
-- What must hold even if the application had a bug:
--   * a dashboard belongs to one organization (tenant_id, row level security forced) and to one application, and
--     neither ever changes; the maker (created_by) never changes either (the base row guard);
--   * the scope is PERSONAL or SHARED and nothing else;
--   * two dashboards a person sees cannot have the same name in one application (a shared name is unique in the
--     application; a personal name is unique among the maker's own personal dashboards);
--   * the definition is a JSON object of bounded size.
--
-- The tiles hold report identifiers inside the JSON and no foreign key: a report that is removed (a soft delete) leaves
-- a tile that the screen shows as unavailable to the people who may change the dashboard, and hides from everyone else.
-- Who may see or change a dashboard is decided by the application (the maker, the ability to build dashboards and the
-- ability to share them), on top of the row level security that keeps every row inside its organization. The name, the
-- titles and the texts are the organization's text: they never reach a log, an audit record, an event or a metric.

create table inspection_report_dashboard (
    id              uuid        primary key default uuidv7(),
    tenant_id       uuid        not null default platform_current_tenant() references tenant (id),
    application     text        not null,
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
    constraint inspection_report_dashboard_application_shape check (application ~ '^[a-z][a-z0-9-]{0,59}$'),
    constraint inspection_report_dashboard_name_length check (name = btrim(name)
        and char_length(name) between 1 and 80),
    constraint inspection_report_dashboard_scope_known check (scope in ('PERSONAL', 'SHARED')),
    constraint inspection_report_dashboard_is_object check (jsonb_typeof(definition) = 'object'),
    constraint inspection_report_dashboard_size check (octet_length(definition::text) <= 60000)
);

-- A shared name is unique in its application; a personal name is unique among its maker's own.
create unique index inspection_report_dashboard_shared_name
    on inspection_report_dashboard (tenant_id, application, lower(name))
    where deleted_at is null and scope = 'SHARED';
create unique index inspection_report_dashboard_personal_name
    on inspection_report_dashboard (tenant_id, application, created_by, lower(name))
    where deleted_at is null and scope = 'PERSONAL';

-- "The dashboards of this application that this person sees": the shared ones and the person's own.
create index inspection_report_dashboard_application
    on inspection_report_dashboard (tenant_id, application, scope, created_by) where deleted_at is null;

create function platform_report_dashboard_guard() returns trigger
    language plpgsql
as $guard$
begin
    if tg_op = 'UPDATE' and new.application is distinct from old.application then
        raise exception 'report dashboard guard: a dashboard stays with the application it was made for'
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

comment on function platform_report_dashboard_guard() is
    'A saved dashboard stays with the application it was made for (ADR-0316).';

create trigger inspection_report_dashboard_row_guard before insert or update on inspection_report_dashboard
    for each row execute function platform_row_guard();
create trigger inspection_report_dashboard_tenant_guard before update on inspection_report_dashboard
    for each row execute function platform_tenant_guard();
create trigger inspection_report_dashboard_use_guard before update on inspection_report_dashboard
    for each row execute function platform_report_dashboard_guard();

alter table inspection_report_dashboard enable row level security;
alter table inspection_report_dashboard force row level security;
create policy inspection_report_dashboard_insert on inspection_report_dashboard for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_report_dashboard_select on inspection_report_dashboard for select
    using (tenant_id = (select platform_current_tenant()));
create policy inspection_report_dashboard_update on inspection_report_dashboard for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_report_dashboard_delete on inspection_report_dashboard for delete
    using (tenant_id = (select platform_current_tenant()));

comment on table inspection_report_dashboard is
    'A saved dashboard of the report engine: a grid of tiles that name saved reports, PERSONAL (its maker) or SHARED. Tenant-scoped, row level security forced (ADR-0316).';
