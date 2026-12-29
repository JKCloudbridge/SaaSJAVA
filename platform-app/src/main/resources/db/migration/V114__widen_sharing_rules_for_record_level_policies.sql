-- Record level policies (Sprint RS1, ADR-0324): what a sharing rule can say, and what the hierarchy can give.
--
--   sharing_rule.target_type      gains EVERYONE: every member who may read the object. It names nobody, so
--                                 target_id is empty for it and only for it.
--   sharing_rule.access_level     gains READ_WRITE_DELETE. A share of one record (record_share) does not.
--   sharing_rule.starting_key     set on a row written from the starting settings of a shipped object, so that a
--                                 policy an administrator removed is never written again.
--   object_sharing_setting        gains hierarchy_access: what a manager gets on the records owned below them when
--                                 the hierarchy is on, READ (as before) or READ_WRITE. Never delete.
--
-- Expand only: every value that was allowed still is, and every existing row keeps its meaning. A release that does
-- not know the new values gives the same access or less with them (ADR-0324, "Older release after a rollback").
--
-- The checks and the index are built while writes to the two tables wait. Both hold only what administrators set up.
--
-- long-lock-reviewed: small by construction (at most 50 rules an object, one setting row an object), so milliseconds.

alter table sharing_rule alter column target_id drop not null;

alter table sharing_rule drop constraint sharing_rule_target_known;
alter table sharing_rule add constraint sharing_rule_target_known
    check (target_type in ('ROLE', 'ROLE_AND_SUBORDINATES', 'GROUP', 'EVERYONE'));

alter table sharing_rule add constraint sharing_rule_target_named
    check ((target_type = 'EVERYONE') = (target_id is null));

alter table sharing_rule drop constraint sharing_rule_level_known;
alter table sharing_rule add constraint sharing_rule_level_known
    check (access_level in ('READ', 'READ_WRITE', 'READ_WRITE_DELETE'));

alter table sharing_rule add column starting_key text;
alter table sharing_rule add constraint sharing_rule_starting_key_shape
    check (starting_key is null or starting_key ~ '^[a-z][a-z0-9_-]{0,59}$');

-- One live row for each declared policy of an object. A removed row keeps its key and is not in the index.
create unique index sharing_rule_tenant_starting on sharing_rule (tenant_id, object_key, starting_key)
    where starting_key is not null and deleted_at is null;

create or replace function platform_sharing_rule_guard() returns trigger
    language plpgsql
as $guard$
declare
    found boolean;
begin
    if tg_op = 'UPDATE' and (new.object_key is distinct from old.object_key or new.kind is distinct from old.kind) then
        raise exception 'sharing guard: the object and the kind of a rule do not change' using errcode = 'check_violation';
    end if;
    if new.deleted_at is not null then
        return new;
    end if;
    if new.source_type is not null then
        if new.source_type = 'GROUP' then
            found := exists (select 1 from public_group g where g.id = new.source_id
                                and g.tenant_id = new.tenant_id and g.deleted_at is null);
        else
            found := exists (select 1 from security_role r where r.id = new.source_id
                                and r.tenant_id = new.tenant_id and r.deleted_at is null);
        end if;
        if not found then
            raise exception 'sharing guard: the source of a rule must be a role or group of this organization'
                using errcode = 'check_violation';
        end if;
    end if;
    if new.target_type = 'EVERYONE' then
        return new;
    end if;
    if new.target_type = 'GROUP' then
        found := exists (select 1 from public_group g where g.id = new.target_id
                            and g.tenant_id = new.tenant_id and g.deleted_at is null);
    else
        found := exists (select 1 from security_role r where r.id = new.target_id
                            and r.tenant_id = new.tenant_id and r.deleted_at is null);
    end if;
    if not found then
        raise exception 'sharing guard: the target of a rule must be a role or group of this organization'
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

alter table object_sharing_setting add column hierarchy_access text not null default 'READ';
alter table object_sharing_setting add constraint object_sharing_setting_hierarchy_known
    check (hierarchy_access in ('READ', 'READ_WRITE'));
