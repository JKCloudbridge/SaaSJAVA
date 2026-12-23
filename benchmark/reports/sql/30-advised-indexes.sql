-- Scratch only (never in db/migration): the two indexes the measurement may ask R1 to add (see THRESHOLDS.md).
-- I1 serves "all labels of one plant and period of one template" (query b); I2 serves the points list in order (query d).
create index if not exists r0_value_plant_period on sheet_fill_value
    (tenant_id, owner_object, owner_id, context_dimension, context_period, label_id, period) where label_id is not null;
create index if not exists r0_value_points on sheet_fill_value
    (tenant_id, owner_object, owner_id, period, id) where label_id is not null and part = 'VALUE';
analyze sheet_fill_value;
