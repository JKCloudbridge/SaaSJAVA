-- Several sheets (tabs) in one template (sheet engine SH7, ADR-0264). Expand only; nothing is removed, renamed or
-- rewritten, and the release before this one runs on this schema.
-- long-lock-reviewed: sheet_fill_value is a derived copy of the reportable cells and the new unique index builds in one pass over it; sheet_version_tab is made and filled before anything can read it.
--
--   sheet_version_tab           One row for each tab of a version: its permanent key, its place in the list, and its
--                               shape (dimension and rows mode). It is a copy of facts of the grid, written by the
--                               application in the transaction that writes the version, so that "a tab keeps the shape
--                               it had in the first version" is a rule the database can hold in plain SQL without
--                               reading the grid (V064 says a list never selects the grid).
--   sheet_version.dimension,    Stay, as the shape of the FIRST tab of the version. They are no longer compared with
--   rows_mode                   the first version: the comparison moves to the tabs, because a later Revision may put
--                               another tab first or leave the first one out.
--   sheet_fill_value.sheet_key  The tab a reportable value belongs to. Two tabs may both have a row r1 and a column c1,
--                               so the unique key of a value gains the tab. Every fill-in saved before this release
--                               has one tab, and every upload and blank sheet has named it main since SH1B, so the
--                               default says what the rows already are; a fill-in saved from now on writes its own
--                               key (a save replaces the copy of its fill-in as a whole).
--   inspection_change_comment.sheet_key
--                               The tab a comment's place is on. Null means the first tab (every comment before this
--                               release, and every place that names none).
--
-- What must hold even if the application had a bug (proved by direct statements in SheetVersionTabGuardIT):
--   * the table is tenant-scoped with forced row level security; there is no system scope on it;
--   * the tabs of a version are written only while the version is a DRAFT, and are replaced as a whole (a row is never
--     updated); once the version leaves DRAFT its tabs are kept for good;
--   * a tab whose key was in the first version of the sheet keeps the shape it had there; a key that was not in the
--     first version is free, and a key may be left out of a later one;
--   * a key and a place appear once in a version.
-- The key is a name the application generated and the shape is two small facts, so a row holds no text of the
-- organization; it is still never written to a log, an audit record or an event.

create table sheet_version_tab (
    id            uuid        primary key default uuidv7(),
    tenant_id     uuid        not null default platform_current_tenant() references tenant (id),
    owner_object  text        not null,
    owner_id      uuid        not null,
    version_no    integer     not null,
    sheet_key     text        not null,
    tab_no        smallint    not null,
    dimension     smallint    not null,
    rows_mode     text        not null,
    version       bigint      not null default 0,
    created_at    timestamptz not null default now(),
    created_by    uuid        not null,
    updated_at    timestamptz not null default now(),
    updated_by    uuid        not null,
    deleted_at    timestamptz,
    deleted_by    uuid,
    constraint sheet_version_tab_owner_shape check (owner_object ~ '^[A-Z][A-Za-z0-9_]{0,59}$'),
    constraint sheet_version_tab_number_range check (version_no between 1 and 100000),
    constraint sheet_version_tab_key_shape check (sheet_key ~ '^[a-z0-9][a-z0-9_-]{0,39}$'),
    constraint sheet_version_tab_place_range check (tab_no between 1 and 8),
    constraint sheet_version_tab_shape_known check (
        (dimension = 1 and rows_mode = 'REPEATABLE')
        or (dimension = 2 and rows_mode in ('FIXED', 'FIXED_AND_REPEATABLE')))
);

-- A key and a place appear once in a version. The key's index is also how the first version's tab is found.
create unique index sheet_version_tab_key
    on sheet_version_tab (tenant_id, owner_object, owner_id, version_no, sheet_key) where deleted_at is null;
create unique index sheet_version_tab_place
    on sheet_version_tab (tenant_id, owner_object, owner_id, version_no, tab_no) where deleted_at is null;

-- The versions that exist already hold one tab each (the setting was 1 until now): the key, the shape and the place
-- are read from the stored grid, which is the only place the key is. A row of a retired format (RV1) has no tab and
-- gets none; the application does not read such a version. This runs before the guard and the row level security are
-- put on the table, so it needs neither the tenant setting nor the draft status.
insert into sheet_version_tab (tenant_id, owner_object, owner_id, version_no, sheet_key, tab_no, dimension, rows_mode,
                               created_by, updated_by)
select v.tenant_id, v.owner_object, v.owner_id, v.version_no, v.grid #>> '{sheets,0,key}', 1, v.dimension,
       v.rows_mode, v.created_by, v.updated_by
from sheet_version v
where v.deleted_at is null
  and v.grid ->> 'formatVersion' = '2'
  and jsonb_typeof(v.grid -> 'sheets') = 'array'
  and (v.grid #>> '{sheets,0,key}') ~ '^[a-z0-9][a-z0-9_-]{0,39}$';

create function platform_sheet_version_tab_guard() returns trigger
    language plpgsql
as $guard$
declare
    parent_status text;
    first_no integer;
    first_dimension smallint;
    first_rows_mode text;
begin
    -- Messages name the table only, never a value.
    if tg_op = 'UPDATE' then
        raise exception 'sheet tab guard: the tabs of a version of % are replaced as a whole, never changed',
            tg_table_name using errcode = 'check_violation';
    end if;

    if tg_op = 'DELETE' then
        select s.status into parent_status from sheet_version s
            where s.tenant_id = old.tenant_id and s.owner_object = old.owner_object and s.owner_id = old.owner_id
                and s.version_no = old.version_no and s.deleted_at is null;
        if parent_status is distinct from 'DRAFT' then
            raise exception 'sheet tab guard: the tabs of a version of % that is not a draft are kept', tg_table_name
                using errcode = 'check_violation';
        end if;
        return old;
    end if;

    -- tg_op = 'INSERT': the version must exist and still be a draft.
    select s.status into parent_status from sheet_version s
        where s.tenant_id = new.tenant_id and s.owner_object = new.owner_object and s.owner_id = new.owner_id
            and s.version_no = new.version_no and s.deleted_at is null;
    if parent_status is distinct from 'DRAFT' then
        raise exception 'sheet tab guard: a tab of % belongs to a version that is a draft', tg_table_name
            using errcode = 'check_violation';
    end if;
    if new.deleted_at is not null then
        raise exception 'sheet tab guard: the tabs of a version of % are kept', tg_table_name
            using errcode = 'check_violation';
    end if;

    -- A tab that the first version had keeps its shape. The first version itself is free, and so is a new key.
    select min(s.version_no) into first_no from sheet_version s
        where s.tenant_id = new.tenant_id and s.owner_object = new.owner_object and s.owner_id = new.owner_id
            and s.deleted_at is null;
    if first_no is not null and first_no < new.version_no then
        select t.dimension, t.rows_mode into first_dimension, first_rows_mode
            from sheet_version_tab t
            where t.tenant_id = new.tenant_id and t.owner_object = new.owner_object and t.owner_id = new.owner_id
                and t.version_no = first_no and t.sheet_key = new.sheet_key and t.deleted_at is null;
        if found and (first_dimension <> new.dimension or first_rows_mode <> new.rows_mode) then
            raise exception 'sheet tab guard: a tab of % keeps the shape it had in the first version', tg_table_name
                using errcode = 'check_violation';
        end if;
    end if;
    return new;
end;
$guard$;

create trigger sheet_version_tab_guard before insert or update or delete on sheet_version_tab
    for each row execute function platform_sheet_version_tab_guard();
create trigger sheet_version_tab_row_guard before insert or update on sheet_version_tab
    for each row execute function platform_row_guard();
create trigger sheet_version_tab_tenant_guard before update on sheet_version_tab
    for each row execute function platform_tenant_guard();

alter table sheet_version_tab enable row level security;
alter table sheet_version_tab force row level security;
create policy sheet_version_tab_insert on sheet_version_tab for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy sheet_version_tab_select on sheet_version_tab for select
    using (tenant_id = (select platform_current_tenant()));
create policy sheet_version_tab_update on sheet_version_tab for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy sheet_version_tab_delete on sheet_version_tab for delete
    using (tenant_id = (select platform_current_tenant()));

comment on table sheet_version_tab is
    'One tab of a version of a sheet: its key, its place and its shape, a copy of facts of the grid. Written with the version while it is a draft, kept for good after (SH7, ADR-0264).';

-- The guard of a version no longer compares the first tab with the first version's: a later Revision may put another
-- tab first or leave the first one out, and each tab is judged by key in sheet_version_tab. Everything else is as V080
-- left it: the first status, the allowed moves, the revision number, an immutable grid after draft, the counted
-- review edit (which still may not change the shape of the version's first tab).
create or replace function platform_sheet_version_guard() returns trigger
    language plpgsql
as $guard$
declare
    grid_changed boolean;
    shape_changed boolean;
begin
    -- Messages name the table only, never a value.
    if tg_op = 'INSERT' then
        if new.status <> 'DRAFT' then
            raise exception 'sheet guard: a version of % starts as a draft', tg_table_name
                using errcode = 'check_violation';
        end if;
        if new.revision_no is not null then
            raise exception 'sheet guard: the revision number of % is set when a version first becomes the one in use',
                tg_table_name using errcode = 'check_violation';
        end if;
        return new;
    end if;

    -- tg_op = 'UPDATE'
    if new.tenant_id is distinct from old.tenant_id or new.owner_object is distinct from old.owner_object
            or new.owner_id is distinct from old.owner_id or new.version_no is distinct from old.version_no then
        raise exception 'sheet guard: the owner and the number of a version of % are immutable', tg_table_name
            using errcode = 'check_violation';
    end if;
    if new.deleted_at is not null then
        raise exception 'sheet guard: the versions of % are kept', tg_table_name using errcode = 'check_violation';
    end if;

    if new.status is distinct from old.status and (old.status, new.status) not in (
            ('DRAFT', 'IN_REVIEW'),
            ('IN_REVIEW', 'APPROVED'), ('IN_REVIEW', 'REJECTED'), ('IN_REVIEW', 'WITHDRAWN'),
            ('APPROVED', 'ACTIVE'),
            ('ACTIVE', 'APPROVED'), ('ACTIVE', 'SUPERSEDED'), ('ACTIVE', 'RETIRED')) then
        raise exception 'sheet guard: this change of status of % is not part of the lifecycle', tg_table_name
            using errcode = 'check_violation';
    end if;

    -- The revision number: set once, by the move to the one in use, as one more than the highest set before it (or, for
    -- a sheet whose earlier versions were in use before numbers were stored, the count of those versions).
    if old.revision_no is not null and new.revision_no is distinct from old.revision_no then
        raise exception 'sheet guard: the revision number of a version of % never changes', tg_table_name
            using errcode = 'check_violation';
    end if;
    if new.status = 'ACTIVE' and old.status <> 'ACTIVE' and new.revision_no is null then
        new.revision_no := coalesce(
            (select max(s.revision_no) + 1 from sheet_version s
                where s.tenant_id = new.tenant_id and s.owner_object = new.owner_object
                    and s.owner_id = new.owner_id and s.id <> new.id and s.revision_no is not null
                    and s.deleted_at is null),
            (select count(*) from sheet_version s
                where s.tenant_id = new.tenant_id and s.owner_object = new.owner_object
                    and s.owner_id = new.owner_id and s.version_no < new.version_no
                    and s.status in ('ACTIVE', 'SUPERSEDED', 'RETIRED') and s.deleted_at is null));
    elsif old.revision_no is null and new.revision_no is not null then
        raise exception 'sheet guard: the revision number of a version of % is set only when it becomes the one in use',
            tg_table_name using errcode = 'check_violation';
    end if;

    grid_changed := new.grid is distinct from old.grid or new.grid_hash is distinct from old.grid_hash
        or new.grid_bytes is distinct from old.grid_bytes;
    shape_changed := new.dimension is distinct from old.dimension or new.rows_mode is distinct from old.rows_mode;

    if grid_changed or shape_changed then
        if old.status = 'DRAFT' and new.status = 'DRAFT' then
            null; -- the shape of each tab is judged by the guard of sheet_version_tab
        elsif old.status = 'IN_REVIEW' and new.status = 'IN_REVIEW' and not shape_changed
                and coalesce(current_setting('platform.review_edit', true), '') = 'on'
                and new.review_edits = old.review_edits + 1 then
            null; -- the counted edit of an approver, see the header of V064
        else
            raise exception 'sheet guard: the grid of a version of % that is not a draft cannot change', tg_table_name
                using errcode = 'check_violation';
        end if;
    elsif new.review_edits is distinct from old.review_edits then
        raise exception 'sheet guard: only an edit of the grid counts as a review edit in %', tg_table_name
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

comment on function platform_sheet_version_guard() is
    'Enforces the lifecycle of a sheet version: the first status, the allowed moves, an immutable grid after draft. The shape of each tab is kept by platform_sheet_version_tab_guard (V100).';

-- The reportable values of a fill-in are keyed by the tab as well.
alter table sheet_fill_value add column sheet_key text not null default 'main'
    constraint sheet_fill_value_sheet_key_shape check (sheet_key ~ '^[a-z0-9][a-z0-9_-]{0,39}$');

create unique index sheet_fill_value_tab_cell
    on sheet_fill_value (tenant_id, fill_object, fill_id, sheet_key, row_id, column_id) where deleted_at is null;
-- The release before this one never writes a second tab, and it deletes and inserts a fill-in's copy as a whole
-- without naming the key, so the narrower key is safe to drop at once: it would stop two tabs sharing a row r1.
drop index sheet_fill_value_cell;

-- The four report indexes of V070 are left as they are: a report names the tab as one more condition on the rows the
-- column's index already finds (a column has few tabs to tell apart), so a second set would only double the cost of
-- every save. An index that names the tab is added only if a measurement asks for it.

-- The place of a comment of a change request names its tab; none means the first tab, as before.
alter table inspection_change_comment add column sheet_key text
    constraint inspection_change_comment_sheet_key_shape check (sheet_key is null or sheet_key ~ '^[a-z0-9][a-z0-9_-]{0,39}$');
