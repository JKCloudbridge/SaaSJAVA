-- AP1: the cost of reading a child through its parent (ADR-0330). A scratch database with a reduced schema and the
-- indexes of object_record, record_share and record_link (no row level security: it adds the same tenant test to both
-- shapes). One organization: 200,000 audits and 2,000,000 NCRs, ten NCRs an audit; the person is named on 50 audits,
-- shared with one of them and auditor or auditee of a few NCRs.
\set ON_ERROR_STOP on
drop database if exists scratch_ap1;
create database scratch_ap1;
\c scratch_ap1

create table object_record (
    id uuid primary key default uuidv7(),
    tenant_id uuid not null,
    object_api_name text not null,
    owner_id uuid not null,
    s_text_01 text,
    deleted_at timestamptz
);

create table record_share (
    id uuid primary key default uuidv7(),
    tenant_id uuid not null,
    object_api_name text not null,
    record_id uuid not null,
    grantee_type text not null,
    grantee_id uuid not null,
    access_level smallint not null,
    deleted_at timestamptz
);

create table record_link (
    id uuid primary key default uuidv7(),
    tenant_id uuid not null,
    source_object text not null,
    source_record uuid not null,
    field_api_name text not null,
    target_record uuid not null,
    deleted_at timestamptz
);

create table fixed (name text primary key, id uuid);
insert into fixed values ('tenant', uuidv7()), ('me', uuidv7()), ('other', uuidv7());

create table audits (n int primary key, id uuid default uuidv7());
insert into audits select g from generate_series(1, 200000) g;
create table ncrs (n int primary key, id uuid default uuidv7());
insert into ncrs select g from generate_series(1, 2000000) g;

insert into object_record (id, tenant_id, object_api_name, owner_id)
select a.id, f.id, 'Audit', o.id from audits a, fixed f, fixed o where f.name = 'tenant' and o.name = 'other';
-- The status stands in its slot: one NCR in five is still a draft.
insert into object_record (id, tenant_id, object_api_name, owner_id, s_text_01)
select n.id, f.id, 'NonConformity', o.id, case when n.n % 5 = 0 then 'Draft' else 'Sent' end
from ncrs n, fixed f, fixed o where f.name = 'tenant' and o.name = 'other';
insert into record_link (tenant_id, source_object, source_record, field_api_name, target_record)
select f.id, 'NonConformity', n.id, 'auditId', a.id
from ncrs n join audits a on a.n = 1 + n.n % 200000, fixed f where f.name = 'tenant';

-- The ten people of an audit: me on 50 audits, someone else everywhere else.
insert into record_link (tenant_id, source_object, source_record, field_api_name, target_record)
select f.id, 'Audit', a.id, p.field,
       case when a.n % 4000 = 0 and p.field = 'auditor2Id' then m.id else gen_random_uuid() end
from audits a, fixed f, fixed m,
     (values ('auditor1Id'), ('auditee1Id'), ('auditor2Id'), ('observer1Id')) p(field)
where f.name = 'tenant' and m.name = 'me';
insert into record_share (tenant_id, object_api_name, record_id, grantee_type, grantee_id, access_level)
select f.id, 'Audit', a.id, 'USER', m.id, 1 from audits a, fixed f, fixed m
where f.name = 'tenant' and m.name = 'me' and a.n = 7;
-- Auditor of 100 NCRs and auditee of 100 others.
insert into record_link (tenant_id, source_object, source_record, field_api_name, target_record)
select f.id, 'NonConformity', n.id, case when n.n % 20000 = 1 then 'auditorId' else 'auditeeId' end, m.id
from ncrs n, fixed f, fixed m where f.name = 'tenant' and m.name = 'me' and n.n % 10000 = 1;

create index object_record_live on object_record (tenant_id, object_api_name, id) where deleted_at is null;
create index object_record_owner on object_record (tenant_id, object_api_name, owner_id, id) where deleted_at is null;
create index object_record_text_01 on object_record (tenant_id, object_api_name, s_text_01, id)
    where deleted_at is null and s_text_01 is not null;
create index record_share_grantee on record_share (tenant_id, object_api_name, grantee_id, access_level, record_id)
    where deleted_at is null;
create unique index record_link_source on record_link (tenant_id, source_record, field_api_name)
    where deleted_at is null;
create index record_link_target on record_link (tenant_id, target_record, source_object, field_api_name)
    where deleted_at is null;
analyze;

select id as tenant from fixed where name = 'tenant' \gset
select id as me from fixed where name = 'me' \gset

create or replace function bench(label text, sql text, runs int) returns void language plpgsql as $f$
declare t0 timestamptz; begin
  t0 := clock_timestamp();
  for i in 1..runs loop execute sql; end loop;
  raise notice '% : % ms per list (first page of 51)', label,
      round((extract(epoch from clock_timestamp() - t0) * 1000 / runs)::numeric, 3);
end $f$;

-- The statement of the NCR list of this person, as the platform writes it: before (owner, auditor, auditee, shares)
-- and after (the same, and what is read through the audit).
create or replace function ncr_sql(t uuid, me uuid, through_parent boolean) returns text language plpgsql as $f$
declare
  pointed text := 'id = any(array(select l.source_record from record_link l where l.tenant_id = ''' || t
      || ''' and l.target_record = any(array[''' || me || ''']::uuid[]) and l.source_object = ''%s'' '
      || 'and l.field_api_name = ''%s'' and l.deleted_at is null))';
  shared text := 'id = any(array(select s.record_id from record_share s where s.tenant_id = ''' || t
      || ''' and s.object_api_name = ''%s'' and s.deleted_at is null and s.grantee_id = any(array[''' || me
      || ''']::uuid[]) and s.access_level >= 1))';
  own text := 'owner_id = any(array[''' || me || ''']::uuid[])';
  mine text;
  audit text;
begin
  mine := own || ' or ' || format(pointed, 'NonConformity', 'auditorId') || ' or ('
      || format(pointed, 'NonConformity', 'auditeeId') || ' and s_text_01 <> ''Draft'') or '
      || format(shared, 'NonConformity');
  if through_parent then
    select own || ' or ' || format(shared, 'Audit') || ' or ' || string_agg(format(pointed, 'Audit', field), ' or ')
    into audit
    from unnest(array['auditor1Id', 'auditor2Id', 'auditor3Id', 'auditor4Id', 'auditee1Id', 'auditee2Id',
        'auditee3Id', 'auditee4Id', 'observer1Id', 'observer2Id']) field;
    mine := mine || ' or (s_text_01 <> ''Draft'' and id = any(array(select l.source_record from record_link l '
        || 'where l.tenant_id = ''' || t || ''' and l.source_object = ''NonConformity'' '
        || 'and l.field_api_name = ''auditId'' and l.deleted_at is null and l.target_record = any(array('
        || 'select id from object_record where tenant_id = ''' || t || ''' and object_api_name = ''Audit'' '
        || 'and deleted_at is null and (' || audit || '))))))';
  end if;
  return 'select id from object_record where tenant_id = ''' || t || ''' and object_api_name = ''NonConformity'' '
      || 'and deleted_at is null and (' || mine || ') order by id limit 51';
end $f$;

\echo === the NCR list of a person named on 50 of 200,000 audits
select bench('before (no parent)', ncr_sql(:'tenant', :'me', false), 200);
select bench('after (through the audit)', ncr_sql(:'tenant', :'me', true), 200);

\echo === the plan before
select ncr_sql(:'tenant', :'me', false) as statement \gset
explain (analyze, buffers, costs off, summary on) :statement;
\echo === the plan after
select ncr_sql(:'tenant', :'me', true) as statement \gset
explain (analyze, buffers, costs off, summary on) :statement;
