-- The values of a template in the order of their month (report engine R1, ADR-0308). Expand only: one index; the
-- release before this one never reads it and its saves cost one more entry.
-- long-lock-reviewed: sheet_fill_value is a derived copy that a save rewrites and the table is small before production; the index builds in one pass over it.
--
-- The list of values one by one (ROWS) is paged by month then identifier. Without this index PostgreSQL read every
-- labelled value of the template and sorted it (121 to 414 ms for the administrator, 3 s for a plant head on the R0
-- data, which is 8.9 million rows); with it the database walks the values in order and stops at the page (4 to 5 ms
-- and 61 to 134 ms), measured through the engine's own statement (benchmark/reports, Phase Engine). The conditions of
-- the index are the ones the statement repeats: a value of a label, and its own part (not the target line).

create index sheet_fill_value_points on sheet_fill_value
    (tenant_id, owner_object, owner_id, period, id) where label_id is not null and part = 'VALUE';
