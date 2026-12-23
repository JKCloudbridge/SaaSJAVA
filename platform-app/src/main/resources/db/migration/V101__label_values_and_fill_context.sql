-- Labels in the value store, and the context of a fill-in (sheet engine L1, ADR-0306). Expand only: nothing is removed,
-- renamed or rewritten, and the release before this one runs on this schema (it writes the old columns; the new ones
-- have a default or are empty).
-- long-lock-reviewed: the columns are added empty, sheet_fill_value is a derived copy that a save rewrites and sheet_fill is small before production; the index builds in one pass over the copy.
--
--   sheet_fill.context_dimension   The value of the one dimension that identifies this fill-in (today a plant code), or
--                                  empty. context_period names the period the fill-in is for: a month (2026-05) or a
--                                  financial year (FY2026, named by the calendar year it starts in), or empty.
--                                  period_start_month is the first month of the financial year as it was when the
--                                  fill-in was started, so that a later change of the setting never moves a value that
--                                  was already kept. All three are written once, at insert, and never change.
--   sheet_fill_value.label_id      The permanent identifier of the label the value belongs to; empty for the rows of
--                                  the reportable flag, which a save no longer writes.
--   sheet_fill_value.part          VALUE, or TARGET for a point of a series' target series.
--   sheet_fill_value.period        The first day of the month the value belongs to, or empty when it belongs to no
--                                  month: every value of a monthly fill-in carries its month, and a period series of a
--                                  yearly fill-in carries the month of each point.
--   sheet_fill_value.point_name    The name of a point of a dimension series, or empty. Text of the organization.
--   sheet_fill_value.context_*     The context of the fill-in, copied onto each value, so that a total by plant and
--                                  period needs no join.
--
-- Who may see a value is unchanged: only through the header of its fill-in (the record security of the lists).

alter table sheet_fill
    add column context_dimension  text
        constraint sheet_fill_context_dimension_shape check (context_dimension ~ '^[A-Za-z0-9_-]{1,40}$'),
    add column context_period     text
        constraint sheet_fill_context_period_shape
            check (context_period ~ '^([0-9]{4}-(0[1-9]|1[0-2])|FY[0-9]{4})$'),
    add column period_start_month smallint
        constraint sheet_fill_period_start_range check (period_start_month between 1 and 12);

alter table sheet_fill
    add constraint sheet_fill_period_has_start
        check (context_period is null or period_start_month is not null) not valid;
alter table sheet_fill validate constraint sheet_fill_period_has_start;

create function platform_sheet_fill_context_guard() returns trigger
    language plpgsql as
$$
begin
    if new.context_dimension is distinct from old.context_dimension
        or new.context_period is distinct from old.context_period
        or new.period_start_month is distinct from old.period_start_month then
        raise exception 'sheet fill context guard: the context of a row of % never changes', tg_table_name
            using errcode = 'check_violation';
    end if;
    return new;
end;
$$;

create trigger sheet_fill_context_guard before update on sheet_fill
    for each row execute function platform_sheet_fill_context_guard();

comment on function platform_sheet_fill_context_guard() is
    'Holds that the dimension, the period and the financial year start month of a fill-in are set when it starts and never change (ADR-0306).';

alter table sheet_fill_value
    add column label_id          text
        constraint sheet_fill_value_label_shape check (label_id ~ '^[a-z][a-z0-9]{7,19}$'),
    add column part              text not null default 'VALUE'
        constraint sheet_fill_value_part_known check (part in ('VALUE', 'TARGET')),
    add column period            date
        constraint sheet_fill_value_period_first_day check (extract(day from period) = 1),
    add column point_name        text
        constraint sheet_fill_value_point_name_length check (char_length(point_name) <= 1000),
    add column context_dimension text,
    add column context_period    text;

-- "This label, this period, this plant": what a later report asks. It leads with the organization, then the sheet that
-- owns the label.
create index sheet_fill_value_label on sheet_fill_value
    (tenant_id, owner_object, owner_id, label_id, period, context_dimension)
    where label_id is not null;
