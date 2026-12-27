-- Which cells of other templates the Revision in use of a template reads (Functional track X1, ADR-0322). Expand only;
-- nothing is removed or renamed.
--
-- A formula may read one cell of another template. Templates read each other only along these rows, and a template that
-- reads itself, directly or through other templates, can never be published. The rows are made when a Revision becomes
-- the Revision in use (publish) and end when it stops being in use (unpublish, retire, or a new Revision that replaces
-- them), so the graph is exactly the Revisions in use. The cell level lets a publish say "N templates read this cell"
-- before a Revision removes it.
--
-- What must hold even if the application had a bug (proved by direct statements in TemplateReadGuardIT, as the
-- application role and as the owner):
--   * a row is written only inside the window the store raises (platform.template_read_write);
--   * a row never changes except to end (a soft delete), and is never deleted for real;
--   * a template does not read itself.
-- The table holds identifiers only: no value, number, name or plant.
--
--   inspection_template_read  One row for each cell of another template that a Revision in use reads.

create table inspection_template_read (
    id                uuid        primary key default uuidv7(),
    tenant_id         uuid        not null default platform_current_tenant() references tenant (id),
    reader_id         uuid        not null,
    reader_version_no integer     not null,
    source_id         uuid        not null,
    sheet_key         text        not null,
    row_id            text        not null,
    column_id         text        not null,
    version           bigint      not null default 0,
    created_at        timestamptz not null default now(),
    created_by        uuid        not null,
    updated_at        timestamptz not null default now(),
    updated_by        uuid        not null,
    deleted_at        timestamptz,
    deleted_by        uuid,
    constraint inspection_template_read_not_itself check (reader_id <> source_id),
    constraint inspection_template_read_version_range check (reader_version_no between 1 and 100000)
);

-- One live row for each cell a reader reads.
create unique index inspection_template_read_cell
    on inspection_template_read (tenant_id, reader_id, source_id, sheet_key, row_id, column_id)
    where deleted_at is null;
-- The templates that read a source, and the cells of it they read: the publish warning and the walk of the graph.
create index inspection_template_read_by_source
    on inspection_template_read (tenant_id, source_id, sheet_key, row_id, column_id) where deleted_at is null;

create function platform_inspection_template_read_guard() returns trigger
    language plpgsql
as $guard$
begin
    -- Messages name the table only, never a value.
    if coalesce(current_setting('platform.template_read_write', true), '') <> 'on' then
        raise exception 'read graph guard: the reads of % are written by a publish only', tg_table_name
            using errcode = 'check_violation';
    end if;
    if tg_op = 'UPDATE' then
        if new.tenant_id is distinct from old.tenant_id or new.reader_id is distinct from old.reader_id
                or new.reader_version_no is distinct from old.reader_version_no
                or new.source_id is distinct from old.source_id or new.sheet_key is distinct from old.sheet_key
                or new.row_id is distinct from old.row_id or new.column_id is distinct from old.column_id then
            raise exception 'read graph guard: a read of % never changes, it only ends', tg_table_name
                using errcode = 'check_violation';
        end if;
    end if;
    return new;
end;
$guard$;

create function platform_inspection_template_read_no_delete() returns trigger
    language plpgsql
as $guard$
begin
    raise exception 'read graph guard: the reads of % are ended, never removed', tg_table_name
        using errcode = 'check_violation';
end;
$guard$;

create trigger inspection_template_read_guard before insert or update on inspection_template_read
    for each row execute function platform_inspection_template_read_guard();
create trigger inspection_template_read_no_delete before delete on inspection_template_read
    for each row execute function platform_inspection_template_read_no_delete();
create trigger inspection_template_read_row_guard before insert or update on inspection_template_read
    for each row execute function platform_row_guard();
create trigger inspection_template_read_tenant_guard before update on inspection_template_read
    for each row execute function platform_tenant_guard();

alter table inspection_template_read enable row level security;
alter table inspection_template_read force row level security;
create policy inspection_template_read_insert on inspection_template_read for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_template_read_select on inspection_template_read for select
    using (tenant_id = (select platform_current_tenant()));
create policy inspection_template_read_update on inspection_template_read for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_template_read_delete on inspection_template_read for delete
    using (tenant_id = (select platform_current_tenant()));

comment on table inspection_template_read is
    'The cells of other templates that the Revision in use of a template reads. Written by publish, ended by unpublish, retire or a new Revision, never deleted (ADR-0322).';
comment on function platform_inspection_template_read_guard() is
    'Enforces the rules of the read graph: written only inside the window a publish raises, a row never changes except to end.';
