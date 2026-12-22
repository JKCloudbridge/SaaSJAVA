-- The context of a template: which dimensions identify one fill-in of it and at which grain its period is kept (Functional
-- track, labels and the template context, L1 slice 3, ADR-0306). Expand only; nothing is removed or renamed.
--
--   inspection_template_context  One row for each template that has a context of its own, either chosen by its author or
--                                fixed when its first fill-in was started. A template with no row has the default of its
--                                application (a monthly application: Plant and month; any other: none). The row is the
--                                memory of the choice, apart from the template's own record, which is locked while a
--                                revision is in review. dimension says what identifies a fill-in besides the template
--                                (NONE or PLANT), grain how its period is kept (NONE, MONTH or YEAR: a financial year).
--                                locked_at is set when the first fill-in is started on the template; from then on the
--                                row never changes, so a template's fill-ins always mean the same thing.
--   inspection_fill_period       Generalised: the claim of one fill-in for a document and its context. The plant and the
--                                period may each be empty (a context with no plant, or with no period), not both; a year
--                                is written FY<year> (the calendar year the financial year starts in). The old unique
--                                index stays (it still holds for a plant and a month); a second one covers every shape.
--
-- What must hold even if the application had a bug:
--   * the context table is tenant-scoped with forced row level security and no system scope;
--   * a template has at most one live context row; its dimension and grain are one of the closed words;
--   * the rows are written only by the acts of the template cluster (the transaction setting the store raises);
--   * a row never moves to another template, is never deleted or soft-deleted, and once locked never changes at all;
--   * locking a row changes nothing else about it;
--   * a document, a plant and a period (each possibly empty) have at most one fill-in, whatever the context.
-- Nothing a row holds is the organization's text: the words are closed. The audit names the template by identifier and
-- the two closed words. The table feeds no answer of the permission module or the metadata, so it needs neither a
-- security-version nor a metadata-version trigger.
--
-- long-lock-reviewed: inspection_fill_period holds one small row for each monthly fill-in and is read and written only
-- when a fill-in is started; the statements below run in well under a second and the new unique index builds over a few
-- thousand rows at most. The new check constraint is true of every existing row (each has a plant and a month).

create table inspection_template_context (
    id            uuid        primary key default uuidv7(),
    tenant_id     uuid        not null default platform_current_tenant() references tenant (id),
    template_id   uuid        not null,
    dimension     text        not null,
    grain         text        not null,
    locked_at     timestamptz,
    version       bigint      not null default 0,
    created_at    timestamptz not null default now(),
    created_by    uuid        not null,
    updated_at    timestamptz not null default now(),
    updated_by    uuid        not null,
    deleted_at    timestamptz,
    deleted_by    uuid,
    constraint inspection_template_context_dimension_known check (dimension in ('NONE', 'PLANT')),
    constraint inspection_template_context_grain_known check (grain in ('NONE', 'MONTH', 'YEAR'))
);

create unique index inspection_template_context_template
    on inspection_template_context (tenant_id, template_id)
    where deleted_at is null;

create function platform_inspection_template_context_guard() returns trigger
    language plpgsql
as $guard$
begin
    -- Messages name the table only, never a value.
    if coalesce(current_setting('platform.template_context_write', true), '') <> 'on' then
        raise exception 'context guard: the context of % is written only by the acts of the template cluster',
            tg_table_name using errcode = 'check_violation';
    end if;
    if tg_op = 'UPDATE' then
        if old.locked_at is not null then
            raise exception 'context guard: the context of % is fixed once the first fill-in exists', tg_table_name
                using errcode = 'check_violation';
        end if;
        if new.template_id is distinct from old.template_id then
            raise exception 'context guard: the context of % never moves to another template', tg_table_name
                using errcode = 'check_violation';
        end if;
        if new.deleted_at is distinct from old.deleted_at or new.deleted_by is distinct from old.deleted_by then
            raise exception 'context guard: the context of % is kept', tg_table_name
                using errcode = 'check_violation';
        end if;
        if new.locked_at is not null and (new.dimension is distinct from old.dimension
                or new.grain is distinct from old.grain) then
            raise exception 'context guard: locking the context of % changes nothing else', tg_table_name
                using errcode = 'check_violation';
        end if;
    end if;
    return new;
end;
$guard$;

create function platform_inspection_template_context_no_delete() returns trigger
    language plpgsql
as $guard$
begin
    raise exception 'context guard: the context of % is kept', tg_table_name using errcode = 'check_violation';
end;
$guard$;

create trigger inspection_template_context_guard before insert or update on inspection_template_context
    for each row execute function platform_inspection_template_context_guard();
create trigger inspection_template_context_no_delete before delete on inspection_template_context
    for each row execute function platform_inspection_template_context_no_delete();
create trigger inspection_template_context_row_guard before insert or update on inspection_template_context
    for each row execute function platform_row_guard();
create trigger inspection_template_context_tenant_guard before update on inspection_template_context
    for each row execute function platform_tenant_guard();

alter table inspection_template_context enable row level security;
alter table inspection_template_context force row level security;
create policy inspection_template_context_insert on inspection_template_context for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_template_context_select on inspection_template_context for select
    using (tenant_id = (select platform_current_tenant()));
create policy inspection_template_context_update on inspection_template_context for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_template_context_delete on inspection_template_context for delete
    using (tenant_id = (select platform_current_tenant()));

comment on table inspection_template_context is
    'Which dimensions identify a fill-in of a template and the grain of its period; fixed by the first fill-in. ADR-0306.';

-- The claim of a fill-in for a document and its context: the plant and the period may each be empty, not both.
alter table inspection_fill_period alter column plant drop not null;
alter table inspection_fill_period alter column period drop not null;
alter table inspection_fill_period drop constraint inspection_fill_period_period_shape;
alter table inspection_fill_period add constraint inspection_fill_period_period_shape
    check (period ~ '^([0-9]{4}-(0[1-9]|1[0-2])|FY[0-9]{4})$');
alter table inspection_fill_period add constraint inspection_fill_period_has_key
    check (plant is not null or period is not null);

create unique index inspection_fill_period_one_per_context
    on inspection_fill_period (tenant_id, template_id, coalesce(plant, ''), coalesce(period, ''))
    where deleted_at is null;

comment on table inspection_fill_period is
    'The claim of one fill-in for a document and its context: a plant, a period or both. ADR-0260, ADR-0306.';
