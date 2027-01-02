-- Starting record types that come with a shipped object (ADR-0331). Expand only.
--
--   record_type.starting_key   set on a row written from the starting record types of an object's file, so that a type
--                              an administrator removed is never written or offered again.
-- long-lock-reviewed: record_type holds a few rows per organization and the new column is empty, so the check
-- and the index are done at once.

alter table record_type add column starting_key text;
alter table record_type add constraint record_type_starting_key_shape
    check (starting_key is null or starting_key ~ '^[A-Z][A-Za-z0-9]{0,39}__c$');

-- One live row for each declared type of an object. A removed row keeps its key and is not in the index.
create unique index record_type_tenant_starting on record_type (tenant_id, lower(object_api_name), starting_key)
    where starting_key is not null and deleted_at is null;
