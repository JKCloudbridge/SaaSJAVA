-- The values a fill-in kept from a cell of another template (Functional track X1, ADR-0322). Expand only; nothing is
-- removed or renamed.
--
-- A formula may read one cell of another template. The value is read when the person who fills the fill-in saves it,
-- when it is sent and when the filler asks for a refresh, and it is kept here with where it came from: the source
-- fill-in, the version it was pinned to, its status and period at that moment. The calculation of the fill-in uses
-- these rows, never the other fill-in, so a figure the filler saw does not move by itself.
--
-- What must hold even if the application had a bug (proved by direct statements in FillReadGuardIT, as the application
-- role and as the owner):
--   * a row is written only while its fill-in is a draft or was returned, and is not archived, and only inside the
--     window a save raises (platform.fill_reads): from the moment the fill-in is sent the values are frozen, and the
--     counted correction, the reviewer's edit and the archive move never touch them;
--   * a row is never deleted and never soft-deleted, and what names it (the fill-in, the sheet, the formula, the
--     position of the reference and the owner it reads) never changes;
--   * a kept value has exactly the one column of its kind; a row that holds no value says why in its state.
-- No existing guard changes. The table holds values of the organization, so it is never written to a log, an audit
-- record or an event.
--
--   sheet_fill_read  One row for each reference to a cell of another template that the pinned version of a fill-in
--                    holds: the key is (fill-in, sheet, formula, ordinal). A reference that was never read has no row.

create table sheet_fill_read (
    id                 uuid        primary key default uuidv7(),
    tenant_id          uuid        not null default platform_current_tenant() references tenant (id),
    fill_object        text        not null,
    fill_id            uuid        not null,
    sheet_key          text        not null,
    node               text        not null,
    ordinal            smallint    not null,
    source_owner_id    uuid        not null,
    state              text        not null,
    source_fill_object text,
    source_fill_id     uuid,
    source_version_no  integer,
    source_status      text,
    source_period      text,
    source_count       smallint,
    kind               text,
    text_value         text collate "C",
    number_value       numeric,
    boolean_value      boolean,
    error_code         text,
    read_at            timestamptz not null default now(),
    read_by            uuid        not null,
    version            bigint      not null default 0,
    created_at         timestamptz not null default now(),
    created_by         uuid        not null,
    updated_at         timestamptz not null default now(),
    updated_by         uuid        not null,
    deleted_at         timestamptz,
    deleted_by         uuid,
    constraint sheet_fill_read_object_shape check (fill_object ~ '^[A-Z][A-Za-z0-9_]{0,59}$'
        and (source_fill_object is null or source_fill_object ~ '^[A-Z][A-Za-z0-9_]{0,59}$')),
    constraint sheet_fill_read_state_known check (state in ('KEPT', 'EMPTY', 'CANNOT_READ', 'GONE', 'YEAR_MISMATCH')),
    constraint sheet_fill_read_ordinal_range check (ordinal between 0 and 999),
    constraint sheet_fill_read_count_range check (source_count is null or source_count between 0 and 12),
    constraint sheet_fill_read_kind_known check (kind is null or kind in ('TEXT', 'NUMBER', 'BOOLEAN', 'ERROR')),
    -- Exactly the column of the kind holds the value, and only a kept value has a kind.
    constraint sheet_fill_read_one_value check (
        (state <> 'KEPT' and kind is null and text_value is null and number_value is null
            and boolean_value is null and error_code is null)
        or (state = 'KEPT' and kind = 'TEXT' and text_value is not null and number_value is null
            and boolean_value is null and error_code is null)
        or (state = 'KEPT' and kind = 'NUMBER' and number_value is not null and text_value is null
            and boolean_value is null and error_code is null)
        or (state = 'KEPT' and kind = 'BOOLEAN' and boolean_value is not null and text_value is null
            and number_value is null and error_code is null)
        or (state = 'KEPT' and kind = 'ERROR' and error_code is not null and text_value is null
            and number_value is null and boolean_value is null)),
    constraint sheet_fill_read_text_length check (text_value is null or char_length(text_value) <= 10000)
);

-- The key of a reference of a fill-in, and the way to read all of them at once.
create unique index sheet_fill_read_key
    on sheet_fill_read (tenant_id, fill_object, fill_id, sheet_key, node, ordinal) where deleted_at is null;

create function platform_sheet_fill_read_guard() returns trigger
    language plpgsql
as $guard$
declare
    parent_status text;
    parent_archived timestamptz;
begin
    -- Messages name the table only, never a value.
    if new.deleted_at is not null then
        raise exception 'read guard: the kept values of % are never removed', tg_table_name
            using errcode = 'check_violation';
    end if;
    if tg_op = 'UPDATE' then
        if new.tenant_id is distinct from old.tenant_id or new.fill_object is distinct from old.fill_object
                or new.fill_id is distinct from old.fill_id or new.sheet_key is distinct from old.sheet_key
                or new.node is distinct from old.node or new.ordinal is distinct from old.ordinal
                or new.source_owner_id is distinct from old.source_owner_id then
            raise exception 'read guard: what names a kept value of % never changes', tg_table_name
                using errcode = 'check_violation';
        end if;
    end if;
    select f.status, f.archived_at into parent_status, parent_archived from sheet_fill f
        where f.tenant_id = new.tenant_id and f.fill_object = new.fill_object and f.fill_id = new.fill_id
            and f.deleted_at is null;
    if not found then
        raise exception 'read guard: a kept value of % belongs to a fill-in', tg_table_name
            using errcode = 'check_violation';
    end if;
    if parent_status not in ('DRAFT', 'RETURNED') or parent_archived is not null then
        raise exception 'read guard: the values kept by a fill-in of % are frozen once it is sent', tg_table_name
            using errcode = 'check_violation';
    end if;
    if coalesce(current_setting('platform.fill_reads', true), '') <> 'on' then
        raise exception 'read guard: the values kept by a fill-in of % are written by its save only', tg_table_name
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

create function platform_sheet_fill_read_no_delete() returns trigger
    language plpgsql
as $guard$
begin
    raise exception 'read guard: the kept values of % are never removed', tg_table_name
        using errcode = 'check_violation';
end;
$guard$;

create trigger sheet_fill_read_guard before insert or update on sheet_fill_read
    for each row execute function platform_sheet_fill_read_guard();
create trigger sheet_fill_read_no_delete before delete on sheet_fill_read
    for each row execute function platform_sheet_fill_read_no_delete();
create trigger sheet_fill_read_row_guard before insert or update on sheet_fill_read
    for each row execute function platform_row_guard();
create trigger sheet_fill_read_tenant_guard before update on sheet_fill_read
    for each row execute function platform_tenant_guard();

alter table sheet_fill_read enable row level security;
alter table sheet_fill_read force row level security;
create policy sheet_fill_read_insert on sheet_fill_read for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy sheet_fill_read_select on sheet_fill_read for select
    using (tenant_id = (select platform_current_tenant()));
create policy sheet_fill_read_update on sheet_fill_read for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy sheet_fill_read_delete on sheet_fill_read for delete
    using (tenant_id = (select platform_current_tenant()));

comment on table sheet_fill_read is
    'The values a fill-in kept from a cell of another template, with the fill-in they came from. Written only by the save, send or refresh of the filler; frozen from the moment the fill-in is sent; never deleted (ADR-0322).';
comment on function platform_sheet_fill_read_guard() is
    'Enforces the rules of a kept value: written only while its fill-in is a draft or returned and not archived, inside the window a save raises, with a name that never changes.';
