-- The page service of an organization and the check of the page behind a script's token (CP1, ADR-0323). Expand only: two
-- tables and one column are added, nothing is removed or renamed.
--
--   page_service        The one https address of the organization's own software that its custom pages may call through the
--                       platform (at most one live row for each organization). It holds the address, its state, the number
--                       of its signing secret, the list of pages that may use it, and the circuit breaker and token bucket
--                       of the address (runtime state, kept here so that every instance agrees). It never holds a secret:
--                       the signing secrets are sealed in the secrets store under names made from the row.
--   page_service_call   One row for each call that was admitted and its end: who (an identifier), when it started and
--                       whether it has ended. It exists only to count calls in progress and calls a person made in the last
--                       minute on every instance; it holds no path, no input, no answer and no address, and a row older than
--                       a few minutes is removed.
--   embedded_token      Gains page_checked: true only for a token that was issued after the platform asked whether the member
--                       may open the page it names. A token that is not checked cannot call the page service.
--
-- What must hold even if the application had a bug:
--   * both tables are tenant-scoped with forced row level security;
--   * the service moves only along DISABLED, ACTIVE, FAILING as the pure machine says and is switched on only when its
--     address was verified exactly as it stands; its address changes only while it is switched off; the number of a signing
--     secret never goes back; a removed service stays removed;
--   * the reasons stored are stable keys, never free text.
-- It feeds no answer of the permission module and no metadata, so it needs no security-version or metadata-version trigger.
-- Nothing in it is ever written to a log, an audit record or an event.

-- ------------------------------------------------------------------------------------------------ page service
create table page_service (
    id                     uuid        primary key default uuidv7(),
    tenant_id              uuid        not null default platform_current_tenant() references tenant (id),
    address                text        not null,
    state                  text        not null default 'DISABLED',
    disabled_reason        text        default 'new',
    fingerprint            text        not null,
    verified_fingerprint   text,
    verified_at            timestamptz,
    pages_mode             text        not null default 'ALL',
    pages                  text[]      not null default '{}',
    secret_number          integer     not null default 1,
    secret_made_at         timestamptz not null default now(),
    previous_secret_number integer,
    previous_secret_until  timestamptz,
    circuit_state          text        not null default 'CLOSED',
    consecutive_failures   integer     not null default 0,
    opened_at              timestamptz,
    open_until             timestamptz,
    probes_in_flight       integer     not null default 0,
    probe_started_at       timestamptz,
    tokens                 double precision not null default 0,
    tokens_at              timestamptz not null default now(),
    last_success_at        timestamptz,
    last_failure_at        timestamptz,
    last_failure_reason    text,
    version                bigint      not null default 0,
    created_at             timestamptz not null default now(),
    created_by             uuid        not null,
    updated_at             timestamptz not null default now(),
    updated_by             uuid        not null,
    deleted_at             timestamptz,
    deleted_by             uuid,
    constraint page_service_address_size check (char_length(address) between 1 and 2048),
    constraint page_service_state check (state in ('DISABLED', 'ACTIVE', 'FAILING')),
    constraint page_service_disabled_reason
        check (disabled_reason is null or disabled_reason in ('new', 'switched_off', 'changed')),
    constraint page_service_on_has_no_reason check ((state = 'DISABLED') = (disabled_reason is not null)),
    constraint page_service_fingerprint_shape check (fingerprint ~ '^[0-9a-f]{64}$'),
    constraint page_service_verified_pair check ((verified_fingerprint is null) = (verified_at is null)),
    constraint page_service_pages_mode check (pages_mode in ('ALL', 'LISTED')),
    constraint page_service_pages_shape check (cardinality(pages) <= 50
        and (pages_mode = 'LISTED' or cardinality(pages) = 0)
        and (cardinality(pages) = 0 or array_to_string(pages, ',') ~ '^[A-Z][A-Za-z0-9_]{0,55}__c(,[A-Z][A-Za-z0-9_]{0,55}__c)*$')),
    constraint page_service_secret check (secret_number >= 1
        and (previous_secret_number is null) = (previous_secret_until is null)
        and (previous_secret_number is null or previous_secret_number < secret_number)),
    constraint page_service_circuit check (circuit_state in ('CLOSED', 'OPEN', 'HALF_OPEN')),
    constraint page_service_circuit_open check ((circuit_state = 'CLOSED') = (open_until is null)),
    constraint page_service_counts check (consecutive_failures >= 0 and probes_in_flight >= 0),
    constraint page_service_reason_shape check (last_failure_reason is null
        or last_failure_reason ~ '^[a-z_]{1,40}$')
);

-- One service for each organization.
create unique index page_service_tenant on page_service (tenant_id) where deleted_at is null;

create trigger page_service_row_guard before insert or update on page_service
    for each row execute function platform_row_guard();
create trigger page_service_tenant_guard before update on page_service
    for each row execute function platform_tenant_guard();

create function platform_page_service_guard() returns trigger
    language plpgsql
as $guard$
begin
    if tg_op = 'DELETE' then
        raise exception 'page service guard: a service is removed by marking it, never deleted'
            using errcode = 'check_violation';
    end if;
    if tg_op = 'INSERT' then
        if new.state <> 'DISABLED' then
            raise exception 'page service guard: a service starts switched off' using errcode = 'check_violation';
        end if;
        return new;
    end if;
    if old.deleted_at is not null then
        raise exception 'page service guard: a removed service is kept as it is' using errcode = 'check_violation';
    end if;
    if new.secret_number < old.secret_number then
        raise exception 'page service guard: the number of a signing secret never goes back'
            using errcode = 'check_violation';
    end if;
    -- The address changes only while the service is switched off; the list of pages may change at any time.
    if (new.address is distinct from old.address or new.fingerprint is distinct from old.fingerprint)
            and not (old.state = 'DISABLED' and new.state = 'DISABLED') then
        raise exception 'page service guard: the address is changed only while the service is switched off'
            using errcode = 'check_violation';
    end if;
    if new.state is distinct from old.state then
        if not ((old.state = 'DISABLED' and new.state = 'ACTIVE')
                or (old.state = 'ACTIVE' and new.state in ('FAILING', 'DISABLED'))
                or (old.state = 'FAILING' and new.state in ('ACTIVE', 'DISABLED'))) then
            raise exception 'page service guard: this move of a service is not allowed'
                using errcode = 'check_violation';
        end if;
    end if;
    -- A service is on only for an address that answered a verification as it stands now.
    if new.state in ('ACTIVE', 'FAILING') and new.verified_fingerprint is distinct from new.fingerprint then
        raise exception 'page service guard: a service is switched on only after its address was verified'
            using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

create trigger page_service_life_guard before insert or update or delete on page_service
    for each row execute function platform_page_service_guard();

-- ------------------------------------------------------------------------------------------- page service call
create table page_service_call (
    id          uuid        primary key default uuidv7(),
    tenant_id   uuid        not null default platform_current_tenant() references tenant (id),
    service_id  uuid        not null references page_service (id),
    user_id     uuid        not null,
    started_at  timestamptz not null default now(),
    ended_at    timestamptz,
    version     bigint      not null default 0,
    created_at  timestamptz not null default now(),
    created_by  uuid        not null,
    updated_at  timestamptz not null default now(),
    updated_by  uuid        not null,
    deleted_at  timestamptz,
    deleted_by  uuid
);

-- Calls in progress of one service, and the calls one person made lately.
create index page_service_call_open on page_service_call (tenant_id, service_id, started_at)
    where ended_at is null and deleted_at is null;
create index page_service_call_person on page_service_call (tenant_id, service_id, user_id, started_at desc)
    where deleted_at is null;
create index page_service_call_age on page_service_call (tenant_id, started_at) where deleted_at is null;

create trigger page_service_call_row_guard before insert or update on page_service_call
    for each row execute function platform_row_guard();
create trigger page_service_call_tenant_guard before update on page_service_call
    for each row execute function platform_tenant_guard();

-- ---------------------------------------------------------------------------------------------- the token
alter table embedded_token add column page_checked boolean not null default false;

comment on column embedded_token.page_checked is
    'True only when the platform asked, before issuing the token, whether the member may open the page it names (CP1, ADR-0323). Only a checked token may call the page service.';

-- ---------------------------------------------------------------------------------- row level security
alter table page_service enable row level security;
alter table page_service force row level security;
create policy page_service_insert on page_service for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy page_service_select on page_service for select
    using (tenant_id = (select platform_current_tenant()));
create policy page_service_update on page_service for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
-- There is no delete policy: a service is marked removed, never deleted.

alter table page_service_call enable row level security;
alter table page_service_call force row level security;
create policy page_service_call_insert on page_service_call for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy page_service_call_select on page_service_call for select
    using (tenant_id = (select platform_current_tenant()));
create policy page_service_call_update on page_service_call for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
create policy page_service_call_delete on page_service_call for delete
    using (tenant_id = (select platform_current_tenant()));

comment on table page_service is
    'The one https address of the organization''s own software that its custom pages call through the platform, with its state, signing secret numbers, list of pages and the breaker and bucket of the address. Never a secret (ADR-0323).';
comment on table page_service_call is
    'A call that was admitted: who, when, and whether it ended. Only to count calls in progress and per person; no path, input, answer or address (ADR-0323).';
