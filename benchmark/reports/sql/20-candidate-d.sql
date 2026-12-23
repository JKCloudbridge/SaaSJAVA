-- Sprint R0, candidate D: a rolled-up table. SCRATCH ONLY (never in db/migration). Totals kept by (template, label, part,
-- status, plant, month) and a count by (plant, status), refreshed by statement-level triggers in the transaction of a
-- save or of a status change. Security can only be applied by plant at read time: the harness reads it for viewers that
-- are expressible by plant (V1, V2, V4) and reports V3 (shares and hierarchy) and the points list (d) as not answerable.
create table r0_rollup (
    tenant_id   uuid    not null references tenant (id),
    template_id uuid    not null,
    label_id    text    not null,
    part        text    not null,
    status      text    not null,
    plant       text    not null,
    period      date    not null,
    n           bigint  not null,
    total       numeric not null,
    primary key (tenant_id, template_id, label_id, part, status, plant, period)
);
create index r0_rollup_plant on r0_rollup (tenant_id, template_id, plant, status, period);
create table r0_rollup_count (
    tenant_id uuid   not null references tenant (id),
    plant     text   not null,
    status    text   not null,
    n         bigint not null,
    primary key (tenant_id, plant, status)
);
do $b$ declare t text; begin
  foreach t in array array['r0_rollup', 'r0_rollup_count'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy %I on %I using (tenant_id = (select platform_current_tenant())) with check (tenant_id = (select platform_current_tenant()))', t || '_p', t);
    execute format('grant select, insert, update, delete on %I to platform_app', t);
  end loop;
end $b$;

insert into r0_rollup
select v.tenant_id, v.owner_id, v.label_id, v.part, r.s_text_2, v.context_dimension, v.period, count(*), sum(v.number_value)
  from sheet_fill_value v join object_record r on r.id = v.fill_id
 where v.number_value is not null and v.label_id is not null and v.period is not null and v.context_dimension is not null
 group by 1, 2, 3, 4, 5, 6, 7;
insert into r0_rollup_count
select tenant_id, s_text_1, s_text_2, count(*) from object_record where object_api_name = 'InspectionFill' and deleted_at is null group by 1, 2, 3;

create function r0_roll_values_insert() returns trigger language plpgsql as $f$
begin
  insert into r0_rollup
  select v.tenant_id, v.owner_id, v.label_id, v.part, r.s_text_2, v.context_dimension, v.period, count(*), sum(v.number_value)
    from new_rows v join object_record r on r.id = v.fill_id and r.tenant_id = v.tenant_id
   where v.number_value is not null and v.label_id is not null and v.period is not null and v.context_dimension is not null
   group by 1, 2, 3, 4, 5, 6, 7
  on conflict (tenant_id, template_id, label_id, part, status, plant, period)
  do update set n = r0_rollup.n + excluded.n, total = r0_rollup.total + excluded.total;
  return null;
end $f$;
create function r0_roll_values_delete() returns trigger language plpgsql as $f$
begin
  insert into r0_rollup
  select v.tenant_id, v.owner_id, v.label_id, v.part, r.s_text_2, v.context_dimension, v.period, -count(*), -sum(v.number_value)
    from old_rows v join object_record r on r.id = v.fill_id
   where v.number_value is not null and v.label_id is not null and v.period is not null and v.context_dimension is not null
   group by 1, 2, 3, 4, 5, 6, 7
  on conflict (tenant_id, template_id, label_id, part, status, plant, period)
  do update set n = r0_rollup.n + excluded.n, total = r0_rollup.total + excluded.total;
  return null;
end $f$;
-- a header whose status changed moves its values from one status to the other, and its count with it
create function r0_roll_header_update() returns trigger language plpgsql as $f$
begin
  with changed as (
    select n.id, n.tenant_id, n.s_text_1 as plant, o.s_text_2 as old_s, n.s_text_2 as new_s
      from new_rows n join old_rows o on o.id = n.id
     where n.object_api_name = 'InspectionFill' and n.s_text_2 is distinct from o.s_text_2),
  moved as (
    select v.tenant_id, v.owner_id, v.label_id, v.part, c.old_s, c.new_s, v.context_dimension, v.period,
           count(*) as n, sum(v.number_value) as total
      from sheet_fill_value v join changed c on c.id = v.fill_id and v.tenant_id = c.tenant_id
      and v.fill_object = 'InspectionFill' and v.deleted_at is null
     where v.number_value is not null and v.label_id is not null and v.period is not null and v.context_dimension is not null
     group by 1, 2, 3, 4, 5, 6, 7, 8),
  minus as (
    insert into r0_rollup select tenant_id, owner_id, label_id, part, old_s, context_dimension, period, -n, -total from moved
    on conflict (tenant_id, template_id, label_id, part, status, plant, period)
    do update set n = r0_rollup.n + excluded.n, total = r0_rollup.total + excluded.total returning 1)
  insert into r0_rollup select tenant_id, owner_id, label_id, part, new_s, context_dimension, period, n, total from moved
  on conflict (tenant_id, template_id, label_id, part, status, plant, period)
  do update set n = r0_rollup.n + excluded.n, total = r0_rollup.total + excluded.total;

  insert into r0_rollup_count
  select n.tenant_id, n.s_text_1, o.s_text_2, -count(*) from new_rows n join old_rows o on o.id = n.id
   where n.object_api_name = 'InspectionFill' and n.s_text_2 is distinct from o.s_text_2 group by 1, 2, 3
  on conflict (tenant_id, plant, status) do update set n = r0_rollup_count.n + excluded.n;
  insert into r0_rollup_count
  select n.tenant_id, n.s_text_1, n.s_text_2, count(*) from new_rows n join old_rows o on o.id = n.id
   where n.object_api_name = 'InspectionFill' and n.s_text_2 is distinct from o.s_text_2 group by 1, 2, 3
  on conflict (tenant_id, plant, status) do update set n = r0_rollup_count.n + excluded.n;
  return null;
end $f$;

create trigger r0_roll_ins after insert on sheet_fill_value referencing new table as new_rows
    for each statement execute function r0_roll_values_insert();
create trigger r0_roll_del after delete on sheet_fill_value referencing old table as old_rows
    for each statement execute function r0_roll_values_delete();
create trigger r0_roll_hdr after update on object_record referencing old table as old_rows new table as new_rows
    for each statement execute function r0_roll_header_update();
analyze r0_rollup;
analyze r0_rollup_count;
