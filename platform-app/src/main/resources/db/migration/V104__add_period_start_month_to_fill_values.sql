-- The first month of the financial year on each value of a fill-in (report engine R1, ADR-0308). Expand only: one
-- nullable column; the release before this one never writes it and never reads it.
--
--   sheet_fill_value.period_start_month  The first month (1 to 12) of the financial year as it was when the fill-in
--                                        started, copied from sheet_fill by every save like the rest of the fill-in's
--                                        context. A report that totals by financial year needs it on the row: the
--                                        year of a month depends on it, and reading it from the organization's
--                                        setting at the time of the question would move values that were kept under
--                                        another setting (ADR-0306 decision 13). A row kept before this column is
--                                        empty until the fill-in is saved again, and is then in no financial year
--                                        (never a wrong one).

alter table sheet_fill_value
    add column period_start_month smallint
        constraint sheet_fill_value_start_month_range check (period_start_month between 1 and 12);
