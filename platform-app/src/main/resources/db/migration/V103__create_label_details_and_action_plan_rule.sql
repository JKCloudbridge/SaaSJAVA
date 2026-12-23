-- The reporting details of a template's labels and its Action plan rule (Functional track, labels and the template
-- context, L1 slice 4, ADR-0306). Expand only; two tables are added, nothing is removed or renamed.
--
--   inspection_label_detail     What a report will need to know about a label, kept outside the Revision so that it can
--                               change without a new approval: the unit (a short text), how to total the values of
--                               the label (SUM, AVERAGE, MIN, MAX, LATEST), which way is better (UP or DOWN), a target
--                               label (another label of the same template) and two thresholds for the colours of a
--                               chart. One row for each template and label; every part is optional.
--   inspection_action_plan_rule The Action plan rule of a template: "when a fill-in is approved, if the label is below
--                               the limit, an Action plan is needed". One row for each template that chose its rule or
--                               switched it off; a template with no row keeps what it always had (the sheet's score
--                               marker and the application's limit). enabled false is an explicit off. label_id empty
--                               means the sheet's score marker; limit_value empty means the application's limit. The
--                               Action plan form stays where it was (inspection_action_plan_link, V094): the rule is
--                               read together with it.
--
-- What must hold even if the application had a bug:
--   * both tables are tenant-scoped with forced row level security and no system scope;
--   * a template has at most one live row of each (a label has at most one detail row);
--   * the closed words (how to total, which way is better) and the shapes (a label identifier, the limit from 0 to
--     100, a unit of at most 20 characters, the low threshold not above the high) are checked by the database;
--   * the rows are written only by the acts of the template cluster (the transaction setting the store raises);
--   * a row never moves to another template or label, and is never deleted or soft-deleted: clearing a detail writes
--     empty parts, switching a rule off writes enabled false.
-- A unit, a label and a number here are the organization's data: they never reach a log, an audit record or an event
-- (the audit names the template and the label by identifier and counts the parts that are set). Neither table feeds an
-- answer of the permission module or the metadata, so neither needs a security-version or metadata-version trigger.

create table inspection_label_detail (
    id                uuid           primary key default uuidv7(),
    tenant_id         uuid           not null default platform_current_tenant() references tenant (id),
    template_id       uuid           not null,
    label_id          text           not null,
    unit              text,
    total_by          text,
    better            text,
    target_label_id   text,
    threshold_low     numeric(20, 6),
    threshold_high    numeric(20, 6),
    version           bigint         not null default 0,
    created_at        timestamptz    not null default now(),
    created_by        uuid           not null,
    updated_at        timestamptz    not null default now(),
    updated_by        uuid           not null,
    deleted_at        timestamptz,
    deleted_by        uuid,
    constraint inspection_label_detail_label_shape check (label_id ~ '^[a-z][a-z0-9]{7,19}$'),
    constraint inspection_label_detail_target_shape check (target_label_id is null
        or (target_label_id ~ '^[a-z][a-z0-9]{7,19}$' and target_label_id <> label_id)),
    constraint inspection_label_detail_unit_shape check (unit is null or char_length(unit) between 1 and 20),
    constraint inspection_label_detail_total_known check (total_by is null
        or total_by in ('SUM', 'AVERAGE', 'MIN', 'MAX', 'LATEST')),
    constraint inspection_label_detail_better_known check (better is null or better in ('UP', 'DOWN')),
    constraint inspection_label_detail_thresholds_ordered check (threshold_low is null or threshold_high is null
        or threshold_low <= threshold_high)
);

create unique index inspection_label_detail_one_per_label
    on inspection_label_detail (tenant_id, template_id, label_id) where deleted_at is null;

create table inspection_action_plan_rule (
    id             uuid           primary key default uuidv7(),
    tenant_id      uuid           not null default platform_current_tenant() references tenant (id),
    template_id    uuid           not null,
    enabled        boolean        not null,
    label_id       text,
    limit_value    numeric(5, 2),
    version        bigint         not null default 0,
    created_at     timestamptz    not null default now(),
    created_by     uuid           not null,
    updated_at     timestamptz    not null default now(),
    updated_by     uuid           not null,
    deleted_at     timestamptz,
    deleted_by     uuid,
    constraint inspection_action_plan_rule_label_shape check (label_id is null or label_id ~ '^[a-z][a-z0-9]{7,19}$'),
    constraint inspection_action_plan_rule_limit_range check (limit_value is null
        or limit_value between 0 and 100)
);

create unique index inspection_action_plan_rule_one_per_template
    on inspection_action_plan_rule (tenant_id, template_id) where deleted_at is null;

create function platform_inspection_label_detail_guard() returns trigger
    language plpgsql
as $guard$
begin
    -- Messages name the table only, never a value.
    if coalesce(current_setting('platform.label_detail_write', true), '') <> 'on' then
        raise exception 'detail guard: the details of % are written only by the acts of the template cluster',
            tg_table_name using errcode = 'check_violation';
    end if;
    if tg_op = 'UPDATE' then
        if new.template_id is distinct from old.template_id or new.label_id is distinct from old.label_id then
            raise exception 'detail guard: a row of % never moves to another template or label', tg_table_name
                using errcode = 'check_violation';
        end if;
        if new.deleted_at is distinct from old.deleted_at or new.deleted_by is distinct from old.deleted_by then
            raise exception 'detail guard: the rows of % are kept', tg_table_name using errcode = 'check_violation';
        end if;
    end if;
    return new;
end;
$guard$;

create function platform_inspection_action_plan_rule_guard() returns trigger
    language plpgsql
as $guard$
begin
    if coalesce(current_setting('platform.action_plan_rule_write', true), '') <> 'on' then
        raise exception 'rule guard: the rule of % is written only by the acts of the template cluster',
            tg_table_name using errcode = 'check_violation';
    end if;
    if tg_op = 'UPDATE' then
        if new.template_id is distinct from old.template_id then
            raise exception 'rule guard: a row of % never moves to another template', tg_table_name
                using errcode = 'check_violation';
        end if;
        if new.deleted_at is distinct from old.deleted_at or new.deleted_by is distinct from old.deleted_by then
            raise exception 'rule guard: the rows of % are kept', tg_table_name using errcode = 'check_violation';
        end if;
    end if;
    return new;
end;
$guard$;

create function platform_inspection_label_tables_no_delete() returns trigger
    language plpgsql
as $guard$
begin
    raise exception 'guard: the rows of % are kept', tg_table_name using errcode = 'check_violation';
end;
$guard$;

create trigger inspection_label_detail_guard before insert or update on inspection_label_detail
    for each row execute function platform_inspection_label_detail_guard();
create trigger inspection_label_detail_no_delete before delete on inspection_label_detail
    for each row execute function platform_inspection_label_tables_no_delete();
create trigger inspection_label_detail_row_guard before insert or update on inspection_label_detail
    for each row execute function platform_row_guard();
create trigger inspection_label_detail_tenant_guard before update on inspection_label_detail
    for each row execute function platform_tenant_guard();

create trigger inspection_action_plan_rule_guard before insert or update on inspection_action_plan_rule
    for each row execute function platform_inspection_action_plan_rule_guard();
create trigger inspection_action_plan_rule_no_delete before delete on inspection_action_plan_rule
    for each row execute function platform_inspection_label_tables_no_delete();
create trigger inspection_action_plan_rule_row_guard before insert or update on inspection_action_plan_rule
    for each row execute function platform_row_guard();
create trigger inspection_action_plan_rule_tenant_guard before update on inspection_action_plan_rule
    for each row execute function platform_tenant_guard();

alter table inspection_label_detail enable row level security;
alter table inspection_label_detail force row level security;
create policy inspection_label_detail_insert on inspection_label_detail for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_label_detail_select on inspection_label_detail for select
    using (tenant_id = (select platform_current_tenant()));
create policy inspection_label_detail_update on inspection_label_detail for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_label_detail_delete on inspection_label_detail for delete
    using (tenant_id = (select platform_current_tenant()));

alter table inspection_action_plan_rule enable row level security;
alter table inspection_action_plan_rule force row level security;
create policy inspection_action_plan_rule_insert on inspection_action_plan_rule for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_action_plan_rule_select on inspection_action_plan_rule for select
    using (tenant_id = (select platform_current_tenant()));
create policy inspection_action_plan_rule_update on inspection_action_plan_rule for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy inspection_action_plan_rule_delete on inspection_action_plan_rule for delete
    using (tenant_id = (select platform_current_tenant()));

comment on table inspection_label_detail is
    'Unit, how to total, which way is better, target label and thresholds of a label, outside the Revision. ADR-0306.';
comment on table inspection_action_plan_rule is
    'The Action plan rule of a template: label, limit, on or off. No row keeps the score marker. ADR-0261, ADR-0306.';
