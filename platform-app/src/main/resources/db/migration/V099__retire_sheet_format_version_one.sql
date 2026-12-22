-- One sheet format (sheet engine RV1, ADR-0304). Expand only; nothing is removed and no row is touched.
--
-- Since RV1 every sheet the platform makes, stores, reads or sends is a document of format version 2 and the cells of
-- every fill-in are a document of fill format 3. Format version 1 and fill formats 1 and 2 were retired before
-- anything was in production; the application refuses them when they are offered and when a stored one is read, and
-- nothing converts them (a version that has left DRAFT never changes, V064, and fill-ins pin it).
--
-- This migration is the backstop at the database, so that no bug of the application can store a retired format again:
--   * a new version of a sheet, and a new grid of a draft, states format version 2 (a copy of a stored version of the
--     retired format, which the database makes itself, is refused here too);
--   * a new fill-in, and new cells of a fill-in, state fill format 3; the archive move, which leaves the empty object
--     in the row and the document in the object store (V071), is not a change of format and is let through.
-- A row that already exists is left as it is and keeps every other move its guard allows: these are triggers on a
-- new or a changed document, not check constraints, which would also judge the status moves of an old row. A laptop
-- or a test database that still holds rows of the retired formats starts and runs; the application does not read
-- them (Sprint RV1 manual steps: reset local data).
--
-- Messages name the table only, never a value.

create or replace function platform_sheet_version_format_guard() returns trigger
    language plpgsql
as $guard$
begin
    if (tg_op = 'INSERT' or new.grid is distinct from old.grid)
            and coalesce(new.grid ->> 'formatVersion', '') <> '2' then
        raise exception 'sheet guard: a sheet of % is stored in format version 2', tg_table_name
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

create trigger sheet_version_format_guard before insert or update of grid on sheet_version
    for each row execute function platform_sheet_version_format_guard();

create or replace function platform_sheet_fill_format_guard() returns trigger
    language plpgsql
as $guard$
begin
    if (tg_op = 'INSERT' or new.cells is distinct from old.cells) and new.archived_at is null
            and coalesce(new.cells ->> 'formatVersion', '') <> '3' then
        raise exception 'fill guard: the cells of a fill-in of % are stored in fill format 3', tg_table_name
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

create trigger sheet_fill_format_guard before insert or update of cells on sheet_fill
    for each row execute function platform_sheet_fill_format_guard();

comment on function platform_sheet_version_format_guard() is
    'A new version of a sheet, and a new grid of a draft, is a document of format version 2 (RV1, ADR-0304).';
comment on function platform_sheet_fill_format_guard() is
    'New cells of a fill-in are a document of fill format 3; the archive move is let through (RV1, ADR-0304).';
