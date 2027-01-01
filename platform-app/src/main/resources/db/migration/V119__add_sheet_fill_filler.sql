-- Handing over a draft fill-in (AP2, ADR-0333). Expand only.
--
--   sheet_fill.filler_id   who fills it in, when it was handed to somebody else; empty means the person who started it
--                          (created_by, which never changes). It changes only while the fill-in is a draft or was
--                          returned.
--
-- An earlier release neither reads nor writes the column: after a rollback the person who started a fill-in types in
-- it again.
alter table sheet_fill add column filler_id uuid;

create function platform_sheet_fill_filler_guard() returns trigger
    language plpgsql
as $guard$
begin
    -- Messages name the table only, never a value.
    if tg_op = 'INSERT' then
        if new.filler_id is not null then
            raise exception 'fill guard: a fill-in of % is started without a handover', tg_table_name
                using errcode = 'check_violation';
        end if;
    elsif new.filler_id is distinct from old.filler_id
            and (old.status not in ('DRAFT', 'RETURNED') or new.status is distinct from old.status) then
        raise exception 'fill guard: a fill-in of % is handed over only while it is a draft', tg_table_name
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

create trigger sheet_fill_filler_guard before insert or update on sheet_fill
    for each row execute function platform_sheet_fill_filler_guard();

comment on column sheet_fill.filler_id is
    'Who fills the fill-in in after it was handed over; empty means the person who started it (ADR-0333).';
