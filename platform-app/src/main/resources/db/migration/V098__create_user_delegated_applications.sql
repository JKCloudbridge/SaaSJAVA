-- User-delegated applications (Sprint 31A, ADR-0296 to ADR-0303). Expand only: nothing is removed or renamed, and the
-- release before this one keeps working on the new schema (it never sees a row of the new kind: its own statements join
-- the member an application acts as, and a user application has none).
-- long-lock-reviewed: oauth_client and oauth2_authorization hold one row per application and per grant (small by
-- construction), every check is added not valid and validated, and the indexes build in milliseconds.
--
--   oauth_client            gets a kind. A MACHINE application is what Sprint 31 built: it acts as the member who
--                           registered it, for ever. A USER_APP acts as whoever consents, so it names no member at all.
--                           The database ties the columns to the kind, so neither kind can be used through the other's
--                           flow by a bug in the application. A confidential user application holds secrets; a public
--                           one (a mobile application, say) holds none and proves itself with PKCE.
--   oauth_client_redirect   The exact addresses a user application may be sent back to, one row each. Text as it was
--                           registered, never changed afterwards; an address is ended, never edited or deleted.
--   oauth_consent           What a person agreed to for one application: the scopes, when, and when it ended. Never
--                           changed after it is written except its end mark and "last used".
--   oauth_pending_request   One authorization request that arrived and waits for the person: platform-level like the
--                           authorization records (it is made before anybody has signed in), found only by the hash
--                           of a secret and only on the host it was made on, living minutes.
--   oauth2_authorization    gets the consent a delegated grant hangs on, and the check that tied a grant to an
--                           application is replaced by one that knows the three kinds of grant.
--
-- What must hold even if the application had a bug:
--   * a user application never names a member, a machine application always does, and the kind never changes;
--   * the redirect addresses, the consent's person, application and scopes never change; a consent ends once and the
--     end is final; nothing in these tables is deleted except an old pending request;
--   * a grant of a user application always names its consent; a grant of the client-credentials flow always names its
--     secret; a person's own sign-in grant names neither.
-- Nothing here feeds an answer of the permission module, so no security-version trigger is needed. Nothing in it is
-- ever written to a log, an audit record, a metric or an event: the addresses, the state and the challenge are the
-- text of another party.

-- ---- the kind ----

alter table oauth_client add column kind text not null default 'MACHINE';
alter table oauth_client add column confidential boolean not null default true;
alter table oauth_client add column allows_refresh boolean not null default false;
alter table oauth_client alter column membership_id drop not null;
alter table oauth_client alter column user_id drop not null;

alter table oauth_client drop constraint oauth_client_id_shape;
alter table oauth_client add constraint oauth_client_id_shape
    check (client_id ~ '^(ca|ua)_[A-Za-z0-9]{24}$') not valid;
alter table oauth_client add constraint oauth_client_kind_known check (kind in ('MACHINE', 'USER_APP')) not valid;
alter table oauth_client add constraint oauth_client_kind_shape check (
    (kind = 'MACHINE' and user_id is not null and membership_id is not null and confidential
        and not allows_refresh and client_id like 'ca\_%')
    or (kind = 'USER_APP' and user_id is null and membership_id is null and client_id like 'ua\_%')) not valid;
alter table oauth_client validate constraint oauth_client_id_shape;
alter table oauth_client validate constraint oauth_client_kind_known;
alter table oauth_client validate constraint oauth_client_kind_shape;

create or replace function platform_oauth_client_guard() returns trigger
    language plpgsql
as $guard$
begin
    if tg_op = 'DELETE' then
        if old.deleted_at is null then
            raise exception 'client guard: a connected application is removed by marking it, never deleted'
                using errcode = 'check_violation';
        end if;
        raise exception 'client guard: a removed connected application is kept' using errcode = 'check_violation';
    end if;
    if tg_op = 'UPDATE' then
        if new.client_id is distinct from old.client_id then
            raise exception 'client guard: the identifier of a connected application is immutable'
                using errcode = 'check_violation';
        end if;
        if old.deleted_at is not null and new.deleted_at is null then
            raise exception 'client guard: a removed connected application stays removed'
                using errcode = 'check_violation';
        end if;
        if new.user_id is distinct from old.user_id or new.membership_id is distinct from old.membership_id then
            raise exception 'client guard: the member a connected application acts as is immutable'
                using errcode = 'check_violation';
        end if;
        if new.kind is distinct from old.kind or new.confidential is distinct from old.confidential then
            raise exception 'client guard: the kind of a connected application is immutable'
                using errcode = 'check_violation';
        end if;
    end if;
    return new;
end;
$guard$;

-- ---- the redirect addresses of a user application ----

create table oauth_client_redirect (
    id              uuid        primary key default uuidv7(),
    tenant_id       uuid        not null default platform_current_tenant() references tenant (id),
    client_row_id   uuid        not null references oauth_client (id),
    uri             text        not null,
    ended_at        timestamptz,
    ended_reason    text,
    version         bigint      not null default 0,
    created_at      timestamptz not null default now(),
    created_by      uuid        not null,
    updated_at      timestamptz not null default now(),
    updated_by      uuid        not null,
    deleted_at      timestamptz,
    deleted_by      uuid,
    -- Belt and braces: the application states the full rule (UserAppRedirects); the database holds its core. https with
    -- a lower-case host, or an http loopback address with no port (the port is the one part allowed to vary), a path,
    -- and none of fragment, query, user information, wildcard, escape, back slash or white space.
    constraint oauth_client_redirect_shape check (char_length(uri) between 10 and 2048
        and uri ~ '^(https://[a-z0-9]([a-z0-9.-]*[a-z0-9])?(:[0-9]{1,5})?|http://(127\.0\.0\.1|\[::1\]))/[^#?*%\\[:space:]]*$'),
    constraint oauth_client_redirect_end_reason check (ended_reason in ('replaced', 'removed')),
    constraint oauth_client_redirect_end_pair check ((ended_at is null) = (ended_reason is null))
);

create unique index oauth_client_redirect_live
    on oauth_client_redirect (tenant_id, client_row_id, uri) where ended_at is null and deleted_at is null;
create index oauth_client_redirect_client
    on oauth_client_redirect (tenant_id, client_row_id) where deleted_at is null;

create trigger oauth_client_redirect_row_guard before insert or update on oauth_client_redirect
    for each row execute function platform_row_guard();
create trigger oauth_client_redirect_tenant_guard before update on oauth_client_redirect
    for each row execute function platform_tenant_guard();

create function platform_oauth_client_redirect_guard() returns trigger
    language plpgsql
as $guard$
begin
    if tg_op = 'DELETE' then
        raise exception 'redirect guard: an address is ended, never deleted' using errcode = 'check_violation';
    end if;
    if tg_op = 'INSERT' then
        if new.ended_at is not null then
            raise exception 'redirect guard: an address starts in use' using errcode = 'check_violation';
        end if;
        if (select kind from oauth_client where id = new.client_row_id) is distinct from 'USER_APP' then
            raise exception 'redirect guard: only a user application has redirect addresses'
                using errcode = 'check_violation';
        end if;
        if (select count(*) from oauth_client_redirect
                where client_row_id = new.client_row_id and ended_at is null and deleted_at is null) >= 5 then
            raise exception 'redirect guard: an application has at most five addresses'
                using errcode = 'check_violation';
        end if;
        return new;
    end if;
    if new.client_row_id is distinct from old.client_row_id or new.uri is distinct from old.uri then
        raise exception 'redirect guard: a stored address is immutable' using errcode = 'check_violation';
    end if;
    if old.ended_at is not null and (new.ended_at is distinct from old.ended_at
            or new.ended_reason is distinct from old.ended_reason) then
        raise exception 'redirect guard: the end of an address is final' using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

create trigger oauth_client_redirect_life_guard before insert or update or delete on oauth_client_redirect
    for each row execute function platform_oauth_client_redirect_guard();

-- ---- what a person agreed to ----

create table oauth_consent (
    id              uuid        primary key default uuidv7(),
    tenant_id       uuid        not null default platform_current_tenant() references tenant (id),
    client_row_id   uuid        not null references oauth_client (id),
    user_id         uuid        not null references platform_user (id),
    scopes          text[]      not null,
    granted_at      timestamptz not null default now(),
    ended_at        timestamptz,
    ended_reason    text,
    last_used_at    timestamptz,
    version         bigint      not null default 0,
    created_at      timestamptz not null default now(),
    created_by      uuid        not null,
    updated_at      timestamptz not null default now(),
    updated_by      uuid        not null,
    deleted_at      timestamptz,
    deleted_by      uuid,
    constraint oauth_consent_scopes_known
        check (cardinality(scopes) between 1 and 3 and scopes <@ array['objects.read', 'records.read', 'records.write']),
    constraint oauth_consent_end_reason check (ended_reason in ('revoked', 'superseded', 'removed')),
    constraint oauth_consent_end_pair check ((ended_at is null) = (ended_reason is null))
);

-- One live consent for a person and an application; a broader one ends the narrower one.
create unique index oauth_consent_live
    on oauth_consent (tenant_id, client_row_id, user_id) where ended_at is null and deleted_at is null;
create index oauth_consent_user on oauth_consent (tenant_id, user_id) where ended_at is null and deleted_at is null;
create index oauth_consent_client on oauth_consent (tenant_id, client_row_id) where deleted_at is null;

create trigger oauth_consent_row_guard before insert or update on oauth_consent
    for each row execute function platform_row_guard();
create trigger oauth_consent_tenant_guard before update on oauth_consent
    for each row execute function platform_tenant_guard();

create function platform_oauth_consent_guard() returns trigger
    language plpgsql
as $guard$
begin
    if tg_op = 'DELETE' then
        raise exception 'consent guard: a consent is ended, never deleted' using errcode = 'check_violation';
    end if;
    if tg_op = 'INSERT' then
        if new.ended_at is not null or new.last_used_at is not null then
            raise exception 'consent guard: a consent starts in force and unused' using errcode = 'check_violation';
        end if;
        if (select kind from oauth_client where id = new.client_row_id) is distinct from 'USER_APP' then
            raise exception 'consent guard: only a user application is consented to' using errcode = 'check_violation';
        end if;
        return new;
    end if;
    if new.client_row_id is distinct from old.client_row_id or new.user_id is distinct from old.user_id
            or new.scopes is distinct from old.scopes or new.granted_at is distinct from old.granted_at then
        raise exception 'consent guard: what was agreed is immutable' using errcode = 'check_violation';
    end if;
    if old.ended_at is not null and (new.ended_at is distinct from old.ended_at
            or new.ended_reason is distinct from old.ended_reason) then
        raise exception 'consent guard: the end of a consent is final' using errcode = 'check_violation';
    end if;
    if old.last_used_at is not null and new.last_used_at is distinct from old.last_used_at
            and (new.last_used_at is null or new.last_used_at < old.last_used_at) then
        raise exception 'consent guard: the last use only moves forward' using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

create trigger oauth_consent_life_guard before insert or update or delete on oauth_consent
    for each row execute function platform_oauth_consent_guard();

-- ---- one request that waits for the person ----

create table oauth_pending_request (
    id              uuid        primary key default uuidv7(),
    bound_tenant_id uuid        not null references tenant (id),
    request_hash    text        not null,
    client_row_id   uuid        not null references oauth_client (id),
    redirect_uri    text        not null,
    scopes          text[]      not null,
    state           text,
    code_challenge  text        not null,
    expires_at      timestamptz not null,
    decided_at      timestamptz,
    outcome         text,
    version         bigint      not null default 0,
    created_at      timestamptz not null default now(),
    created_by      uuid        not null,
    updated_at      timestamptz not null default now(),
    updated_by      uuid        not null,
    deleted_at      timestamptz,
    deleted_by      uuid,
    constraint oauth_pending_hash_shape check (request_hash ~ '^sha256:[0-9a-f]{64}$'),
    constraint oauth_pending_challenge_shape check (code_challenge ~ '^[A-Za-z0-9_-]{43}$'),
    constraint oauth_pending_redirect_size check (char_length(redirect_uri) between 10 and 2100),
    constraint oauth_pending_state_size check (state is null or char_length(state) between 1 and 512),
    constraint oauth_pending_scopes_known
        check (cardinality(scopes) between 1 and 3 and scopes <@ array['objects.read', 'records.read', 'records.write']),
    constraint oauth_pending_outcome check (outcome in ('ALLOWED', 'DENIED', 'REFUSED')),
    constraint oauth_pending_decision_pair check ((decided_at is null) = (outcome is null))
);

create unique index oauth_pending_request_hash on oauth_pending_request (request_hash) where deleted_at is null;
create index oauth_pending_request_expiry on oauth_pending_request (expires_at);

create trigger oauth_pending_request_row_guard before insert or update on oauth_pending_request
    for each row execute function platform_row_guard();

create function platform_oauth_pending_request_guard() returns trigger
    language plpgsql
as $guard$
begin
    if tg_op = 'DELETE' then
        -- Only a request that has long been over is removed, by the clean-up.
        if old.expires_at > now() - interval '1 hour' then
            raise exception 'pending request guard: a recent request is kept' using errcode = 'check_violation';
        end if;
        return old;
    end if;
    if tg_op = 'INSERT' then
        if new.decided_at is not null then
            raise exception 'pending request guard: a request starts undecided' using errcode = 'check_violation';
        end if;
        return new;
    end if;
    if new.bound_tenant_id is distinct from old.bound_tenant_id or new.request_hash is distinct from old.request_hash
            or new.client_row_id is distinct from old.client_row_id or new.redirect_uri is distinct from old.redirect_uri
            or new.scopes is distinct from old.scopes or new.state is distinct from old.state
            or new.code_challenge is distinct from old.code_challenge
            or new.expires_at is distinct from old.expires_at then
        raise exception 'pending request guard: a stored request is immutable' using errcode = 'check_violation';
    end if;
    if old.decided_at is not null and (new.decided_at is distinct from old.decided_at
            or new.outcome is distinct from old.outcome) then
        raise exception 'pending request guard: a request is decided once' using errcode = 'check_violation';
    end if;
    return new;
end;
$guard$;

create trigger oauth_pending_request_life_guard before insert or update or delete on oauth_pending_request
    for each row execute function platform_oauth_pending_request_guard();

-- ---- row level security of the two tenant-scoped tables ----

alter table oauth_client_redirect enable row level security;
alter table oauth_client_redirect force row level security;
create policy oauth_client_redirect_insert on oauth_client_redirect for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy oauth_client_redirect_select on oauth_client_redirect for select
    using (tenant_id = (select platform_current_tenant()));
create policy oauth_client_redirect_update on oauth_client_redirect for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
-- There is no delete policy: an address is ended, never deleted.

alter table oauth_consent enable row level security;
alter table oauth_consent force row level security;
create policy oauth_consent_insert on oauth_consent for insert
    with check (tenant_id = (select platform_current_tenant()));
create policy oauth_consent_select on oauth_consent for select
    using (tenant_id = (select platform_current_tenant()));
create policy oauth_consent_update on oauth_consent for update
    using (tenant_id = (select platform_current_tenant()))
    with check (tenant_id = (select platform_current_tenant()));
-- There is no delete policy: a consent is ended, never deleted.

-- ---- the grants of the three kinds ----

alter table oauth2_authorization add column consent_id uuid references oauth_consent (id);

alter table oauth2_authorization drop constraint oauth2_authorization_machine_shape;
-- A machine grant (client credentials) names its application and the secret that made it; a delegated grant (an
-- authorization code or a refresh of a user application) names its application and the consent it hangs on and no
-- secret; a person's own sign-in grant names none of them.
alter table oauth2_authorization add constraint oauth2_authorization_client_shape check (
    ((authorization_grant_type = 'client_credentials') = (client_secret_id is not null))
    and (client_secret_id is null or oauth_client_id is not null)
    and (authorization_grant_type <> 'client_credentials' or oauth_client_id is not null)
    and ((oauth_client_id is not null and authorization_grant_type <> 'client_credentials') = (consent_id is not null)))
    not valid;
alter table oauth2_authorization validate constraint oauth2_authorization_client_shape;

create index oauth2_authorization_consent on oauth2_authorization (consent_id) where consent_id is not null;

comment on table oauth_client_redirect is
    'The exact addresses a user application may be sent back to; text as registered, ended and never edited (ADR-0297).';
comment on table oauth_consent is
    'What a person agreed to for one user application: scopes and the end mark, nothing else changes (ADR-0299).';
comment on table oauth_pending_request is
    'One authorization request waiting for the person: found only by the hash of a secret, on its host, for minutes (ADR-0300).';
