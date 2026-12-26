-- Which dashboard is the Home page of an application (Functional track, reporting, R4 follow-up, ADR-0318). Expand only;
-- one table is added, nothing is removed or renamed.
--
--   inspection_application_home   One row for each application of an organization that has chosen a dashboard as its
--                                 Home page: the application's name and the identifier of the dashboard (a shipped
--                                 dashboard's identifier is made from its key, a saved one's is its row). No row means
--                                 the page the application always had, or the dashboard its own file flags as Home.
--                                 It grants nothing: the dashboard is opened, and every tile run, for the person who
--                                 looks, exactly as when they open it from the list of dashboards.
--
-- What must hold even if the application had a bug:
--   * a row belongs to one organization (tenant_id, row level security forced) and to one application, and neither ever
--     changes;
--   * an application has at most one live choice (a partial unique index); choosing again changes the row, and going
--     back to the default removes it (a soft delete, so the history of who chose stays in the row).
--
-- The dashboard identifier has no foreign key: a shipped dashboard has no row, and a saved one that is removed or made
-- personal leaves a choice that the application ignores (the default page shows) rather than a broken Home.

create table inspection_application_home (
    id              uuid        primary key default uuidv7(),
    tenant_id       uuid        not null default platform_current_tenant() references tenant (id),
    application     text        not null,
    dashboard_id    uuid        not null,
    version         bigint      not null default 0,
    created_at      timestamptz not null default now(),
    created_by      uuid        not null,
    updated_at      timestamptz not null default now(),
    updated_by      uuid        not null,
    deleted_at      timestamptz,
    deleted_by      uuid,
    constraint inspection_application_home_application_shape check (application ~ '^[a-z][a-z0-9-]{0,59}$')
);

create unique index inspection_application_home_one
    on inspection_application_home (tenant_id, application) where deleted_at is null;

create function platform_application_home_guard() returns trigger
    language plpgsql
as $guard$
begin
    if tg_op = 'UPDATE' and new.application is distinct from old.application then
        raise exception 'application home guard: a choice stays with the application it was made for'
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

comment on function platform_application_home_guard() is
    'The Home choice of an application stays with that application (ADR-0318).';

create trigger inspection_application_home_row_guard before insert or update on inspection_application_home
    for each row execute function platform_row_guard();
create trigger inspection_application_home_tenant_guard before update on inspection_application_home
    for each row execute function platform_tenant_guard();
create trigger inspection_application_home_use_guard before update on inspection_application_home
    for each row execute function platform_application_home_guard();

alter table inspection_application_home enable row level security;
alter table inspection_application_home force row level security;
create policy inspection_application_home_insert on inspection_application_home for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_application_home_select on inspection_application_home for select
    using (tenant_id = (select platform_current_tenant()));
create policy inspection_application_home_update on inspection_application_home for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_application_home_delete on inspection_application_home for delete
    using (tenant_id = (select platform_current_tenant()));

comment on table inspection_application_home is
    'The dashboard an organization chose as the Home page of an application. Tenant-scoped, row level security forced (ADR-0318).';
