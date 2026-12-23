-- Sprint R0 data load (generated names only: tenant-a, plant-01 ...). Run as the owner role in the scratch database
-- that holds the repository's real migrations. Triggers are bypassed on purpose (session_replication_role = replica):
-- the loader supplies correct values itself; what is measured later runs with every trigger and policy on.
--
-- Organization 1 (tenant-a, full size):
--   monthly shape  18 templates x 40 plants x 100 months, kept with a chance of 1.0 (plant-01) down to 0.4 (plant-40):
--                  about 50,000 fill-ins, each with 40 labelled cells (5 percent blank): about 1.9 million values
--   yearly shape   5 templates x 40 plants x 10 financial years = 2,000 fill-ins, each 60 KPIs x 12 months x (value,
--                  target) = 1,440 rows (a month after the data of a not-yet-approved fill-in is blank for 10 percent)
--   list shape     3 templates x 10 plants x 10 months = 300 fill-ins, each 2,000 rows x 3 labelled columns
-- Organization 2 (tenant-b, half): monthly templates 1..9, yearly 5 templates x 20 plants x 10 years
-- Statuses 70 percent APPROVED, 10 SUBMITTED, 15 DRAFT, 5 RETURNED. Other records of tenant-a: 300,000.

\set ON_ERROR_STOP on
\timing on
set session_replication_role = replica;
set synchronous_commit = off;

create function r0_tenant(k integer) returns uuid language sql immutable parallel safe
as $$ select ('00000000-0000-4000-8000-' || lpad(k::text, 12, '0'))::uuid $$;
create function r0_id(seq bigint) returns uuid language sql immutable parallel safe
as $$ select (lpad(to_hex(1760000000000 + seq), 12, '0') || '7' || substr(md5(seq::text), 1, 3) || '8'
              || substr(md5(seq::text), 4, 3) || substr(md5(seq::text), 7, 12))::uuid $$;
-- people, groups, roles, templates of organization k
create function r0_user(k integer, n integer) returns uuid language sql immutable parallel safe
as $$ select r0_id(900000000::bigint + k * 100000 + n) $$;
create function r0_group(k integer, n integer) returns uuid language sql immutable parallel safe
as $$ select r0_id(800000000::bigint + k * 1000 + n) $$;
create function r0_role(k integer, n integer) returns uuid language sql immutable parallel safe
as $$ select r0_id(700000000::bigint + k * 1000 + n) $$;
create function r0_template(k integer, n integer) returns uuid language sql immutable parallel safe
as $$ select r0_id(600000000::bigint + k * 1000 + n) $$;
create function r0_unit(k integer, a text, b integer) returns double precision language sql immutable parallel safe
as $$ select (abs(hashtextextended(k::text || a || b::text, 7)) % 100000) / 100000.0 $$;

-- remember the indexes, drop them for the load
create table r0_index_defs as
select indexname, indexdef from pg_indexes
 where tablename in ('object_record', 'sheet_fill_value', 'record_share') and indexname not like '%\_pkey';
do $b$ declare r record; begin
  for r in select indexname from r0_index_defs loop execute 'drop index ' || quote_ident(r.indexname); end loop;
end $b$;

insert into tenant (id, slug, display_name, status, created_by, updated_by)
select r0_tenant(k), 'tenant-' || chr(96 + k), 'Organization ' || k, 'ACTIVE', r0_tenant(0), r0_tenant(0)
  from generate_series(1, 2) k;
insert into security_version (tenant_id, version, created_by, updated_by)
select r0_tenant(k), 0, r0_tenant(0), r0_tenant(0) from generate_series(1, 2) k;

-- The plan of every fill-in: the harness reads it to choose parameters; the product never sees this table.
create table r0_fill as
with plan as (
    select 1 as k, 'M' as shape, t, p, m as mth, 0 as fy from generate_series(1, 18) t, generate_series(1, 40) p, generate_series(0, 99) m
    union all
    select 2, 'M', t, p, m, 0 from generate_series(1, 9) t, generate_series(1, 40) p, generate_series(0, 99) m
    union all
    select 1, 'Y', 100 + t, p, 0, 2017 + y from generate_series(1, 5) t, generate_series(1, 40) p, generate_series(0, 9) y
    union all
    select 2, 'Y', 100 + t, p, 0, 2017 + y from generate_series(1, 5) t, generate_series(1, 20) p, generate_series(0, 9) y
    union all
    select 1, 'L', 200 + t, p, m, 0 from generate_series(1, 3) t, generate_series(1, 10) p, generate_series(0, 9) m
)
select row_number() over (order by k, shape, t, p, mth, fy) as seq, k, shape, t, p,
       'plant-' || lpad(p::text, 2, '0') as plant_code,
       case when shape = 'Y' then make_date(fy, 4, 1) else date '2018-09-01' + (mth || ' months')::interval end::date as period_start,
       fy,
       case when shape = 'Y' then 'FY' || fy
            else to_char(date '2018-09-01' + (mth || ' months')::interval, 'YYYY-MM') end as ctx_period,
       case when r0_unit(k, shape || t || '-' || p, mth + fy) < 0.70 then 'APPROVED'
            when r0_unit(k, shape || t || '-' || p, mth + fy) < 0.80 then 'SUBMITTED'
            when r0_unit(k, shape || t || '-' || p, mth + fy) < 0.95 then 'DRAFT'
            else 'RETURNED' end as status
  from plan
 where shape <> 'M' or r0_unit(k, 'keep' || t, p * 1000 + mth) < 1.0 - 0.6 * (p - 1) / 39.0;

alter table r0_fill add column id uuid, add column template_id uuid, add column owner_id uuid;
update r0_fill set id = r0_id(1000000000::bigint + seq), template_id = r0_template(k, t),
                   owner_id = r0_user(k, (p - 1) * 3 + 1 + (seq % 3)::integer);
alter table r0_fill add primary key (seq);
create index on r0_fill (k, shape, t, p);

-- header records
insert into object_record (id, tenant_id, object_api_name, owner_id, payload, s_text_1, s_text_2, s_text_3, s_ref_1,
                           created_by, updated_by)
select id, r0_tenant(k), 'InspectionFill', owner_id,
       jsonb_build_object('plant', plant_code, 'status', status, 'period', ctx_period),
       plant_code, status, ctx_period, template_id, r0_tenant(0), r0_tenant(0)
  from r0_fill;

-- other records of tenant-a (other objects: the table is not only headers)
insert into object_record (id, tenant_id, object_api_name, owner_id, payload, s_text_1, created_by, updated_by)
select r0_id(2000000000::bigint + g), r0_tenant(1), 'Other__c', r0_user(1, 1 + g % 5000), '{}'::jsonb,
       'o' || (g % 50), r0_tenant(0), r0_tenant(0)
  from generate_series(1, 300000) g;

-- the sheet_fill rows (the status copy and the pin; the cells are not read by any measured statement)
insert into sheet_fill (tenant_id, fill_object, fill_id, owner_object, owner_id, version_no, status, cells, cells_hash,
                        cells_bytes, row_count, created_by, updated_by, context_dimension, context_period, period_start_month)
select r0_tenant(k), 'InspectionFill', id, 'InspectionTemplate', template_id, 1, status, '{}'::jsonb,
       decode(repeat('00', 32), 'hex'), 2, 0, r0_tenant(0), r0_tenant(0), plant_code, ctx_period, 4
  from r0_fill;

-- values: monthly shape (a cell label each, 40 of them, 5 percent blank)
insert into sheet_fill_value (tenant_id, fill_object, fill_id, owner_object, owner_id, version_no, sheet_key, row_id,
                              column_id, kind, number_value, label_id, part, period, context_dimension, context_period,
                              created_by, updated_by)
select r0_tenant(f.k), 'InspectionFill', f.id, 'InspectionTemplate', f.template_id, 1, 'main', 'r1', 'c' || l,
       'NUMBER', round((100 * r0_unit(f.k, f.id::text, l))::numeric, 2),
       'm' || lpad(f.t::text, 2, '0') || lpad(l::text, 5, '0'), 'VALUE', f.period_start, f.plant_code, f.ctx_period,
       r0_tenant(0), r0_tenant(0)
  from r0_fill f cross join generate_series(1, 40) l
 where f.shape = 'M' and r0_unit(f.k, f.id::text || 'b', l) >= 0.05;

-- values: yearly shape (60 KPIs x 12 months x value and target)
insert into sheet_fill_value (tenant_id, fill_object, fill_id, owner_object, owner_id, version_no, sheet_key, row_id,
                              column_id, kind, number_value, label_id, part, period, context_dimension, context_period,
                              created_by, updated_by)
select r0_tenant(f.k), 'InspectionFill', f.id, 'InspectionTemplate', f.template_id, 1, 'main',
       'k' || kpi || case part when 'TARGET' then 't' else '' end, 'm' || mo, 'NUMBER',
       round((100 * r0_unit(f.k, f.id::text || part, kpi * 100 + mo))::numeric, 2),
       'y' || lpad(f.t::text, 3, '0') || lpad(kpi::text, 4, '0'), part,
       (f.period_start + (mo || ' months')::interval)::date, f.plant_code, f.ctx_period, r0_tenant(0), r0_tenant(0)
  from r0_fill f cross join generate_series(1, 60) kpi cross join generate_series(0, 11) mo
       cross join (values ('VALUE'), ('TARGET')) p(part)
 where f.shape = 'Y' and (f.status = 'APPROVED' or r0_unit(f.k, f.id::text || 'b', kpi * 100 + mo) >= 0.10);

-- values: list shape (2,000 rows x 3 labelled columns)
insert into sheet_fill_value (tenant_id, fill_object, fill_id, owner_object, owner_id, version_no, sheet_key, row_id,
                              column_id, kind, number_value, text_value, label_id, part, period, context_dimension,
                              context_period, created_by, updated_by)
select r0_tenant(f.k), 'InspectionFill', f.id, 'InspectionTemplate', f.template_id, 1, 'main', 'r' || n, 'c' || col,
       case when col = 3 then 'TEXT' else 'NUMBER' end,
       case when col = 3 then null else round((1000 * r0_unit(f.k, f.id::text, n * 10 + col))::numeric, 2) end,
       case when col = 3 then 'item-' || (n % 200) else null end,
       'l' || lpad(f.t::text, 3, '0') || lpad(col::text, 4, '0'), 'VALUE', f.period_start, f.plant_code, f.ctx_period,
       r0_tenant(0), r0_tenant(0)
  from r0_fill f cross join generate_series(1, 2000) n cross join generate_series(1, 3) col
 where f.shape = 'L';

-- shares: every header goes to its plant's group (read); viewer 3 gets about 330 more by user, by role and by owner
insert into record_share (tenant_id, object_api_name, record_id, grantee_type, grantee_id, access_level, created_by, updated_by)
select r0_tenant(k), 'InspectionFill', id, 'GROUP', r0_group(k, p), 1, r0_tenant(0), r0_tenant(0) from r0_fill;
-- viewer 3 of tenant-a: user r0_user(1, 90001); role chain contains r0_role(1, 3); two "subordinates" own 40 headers each
insert into record_share (tenant_id, object_api_name, record_id, grantee_type, grantee_id, access_level, created_by, updated_by)
select r0_tenant(1), 'InspectionFill', id, 'USER', r0_user(1, 90001), 1, r0_tenant(0), r0_tenant(0)
  from (select id from r0_fill where k = 1 and shape = 'M' order by r0_unit(1, id::text, 1) limit 150) s;
insert into record_share (tenant_id, object_api_name, record_id, grantee_type, grantee_id, access_level, created_by, updated_by)
select r0_tenant(1), 'InspectionFill', id, 'ROLE_AND_SUBORDINATES', r0_role(1, 3), 1, r0_tenant(0), r0_tenant(0)
  from (select id from r0_fill where k = 1 and shape = 'M' order by r0_unit(1, id::text, 2) limit 100) s;
update object_record set owner_id = r0_user(1, 90002 + (abs(hashtextextended(id::text, 3)) % 2)::integer)
 where id in (select id from r0_fill where k = 1 and shape = 'M' order by r0_unit(1, id::text, 3) limit 80);
-- noise shares on other records (people other than the viewers)
insert into record_share (tenant_id, object_api_name, record_id, grantee_type, grantee_id, access_level, created_by, updated_by)
select r0_tenant(1), 'Other__c', r0_id(2000000000::bigint + g), 'USER', r0_user(1, 100 + g % 4000), 1, r0_tenant(0), r0_tenant(0)
  from generate_series(1, 100000) g;

-- indexes again, then statistics
do $b$ declare r record; begin
  for r in select indexdef from r0_index_defs order by indexname loop execute r.indexdef; end loop;
end $b$;
vacuum (analyze);
checkpoint;
