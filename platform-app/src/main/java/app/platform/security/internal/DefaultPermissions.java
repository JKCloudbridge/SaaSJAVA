package app.platform.security.internal;

import app.platform.licensing.LicenceHolding;
import app.platform.licensing.Licences;
import app.platform.security.Ability;
import app.platform.security.DataAccess;
import app.platform.security.EffectivePermissions;
import app.platform.security.ObjectAction;
import app.platform.security.Permissions;
import app.platform.security.RecordExplanations;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Reads what a member holds and hands it to the calculator ({@link EffectivePermissions}, ADR-0040, ADR-0049). The
 * answer is kept in the {@link SecurityCache} under the organization's security version (ADR-0053): a change of
 * profile, policy, group, grant, licence or membership raises the version in its own transaction, so the next question
 * on any instance computes again from the current rows. A transaction that has written already, and an instance with
 * the cache switched off, always read the rows. The abilities are read without the permissions on data (a cheaper
 * read, asked by every action); the permissions on data are read only when they are asked for.
 */
@Service
class DefaultPermissions implements Permissions {

    private final AccessStore store;
    private final GroupStore groups;
    private final DataAccessStore dataStore;
    private final Licences licences;
    private final AccessWork work;
    private final SecurityVersions versions;
    private final SecurityCache cache;

    DefaultPermissions(AccessStore store, GroupStore groups, DataAccessStore dataStore, Licences licences,
            AccessWork work, SecurityVersions versions, SecurityCache cache) {
        this.store = store;
        this.groups = groups;
        this.dataStore = dataStore;
        this.licences = licences;
        this.work = work;
        this.versions = versions;
        this.cache = cache;
    }

    @Override
    public Set<Ability> effective(UUID membershipId) {
        if (membershipId == null) {
            return Set.of();
        }
        return work.run(() -> cache.get(key(membershipId, SecurityCache.Kind.ABILITIES), versions.read(),
                () -> compute(membershipId, false).abilities()));
    }

    @Override
    public DataAccess data(UUID membershipId) {
        if (membershipId == null) {
            return DataAccess.none();
        }
        return work.run(() -> cache.get(key(membershipId, SecurityCache.Kind.EFFECTIVE), versions.read(),
                () -> compute(membershipId, true).data()));
    }

    private SecurityCache.Key key(UUID membershipId, SecurityCache.Kind kind) {
        return new SecurityCache.Key(work.tenant(), membershipId, kind);
    }

    private EffectivePermissions.Effective compute(UUID membershipId, boolean withData) {
        Held held = heldBy(membershipId, withData);
        return EffectivePermissions.computeAll(held.profile(),
                held.policies().stream().map(Named::input).toList(), held.grants());
    }

    /**
     * What gives the member an action on an object: each container that alone would give it, judged by the same
     * calculator as the decision. Nothing is cached: it is asked only to explain.
     */
    List<RecordExplanations.Source> sourcesOf(UUID membershipId, String object, ObjectAction action) {
        return work.run(() -> {
            Held held = heldBy(membershipId, true);
            List<RecordExplanations.Source> sources = new ArrayList<>();
            if (EffectivePermissions.computeAll(held.profile(), List.of(), List.of()).data().allows(object, action)) {
                sources.add(new RecordExplanations.Source("PROFILE", held.profileName()));
            }
            for (Named policy : held.policies()) {
                if (EffectivePermissions.computeAll(EffectivePermissions.ProfileInput.none(), List.of(policy.input()),
                        List.of()).data().allows(object, action)) {
                    sources.add(new RecordExplanations.Source("ACCESS_POLICY", policy.name()));
                }
            }
            if (EffectivePermissions.computeAll(EffectivePermissions.ProfileInput.none(), List.of(), held.grants())
                    .data().allows(object, action)) {
                sources.add(new RecordExplanations.Source("INDIVIDUAL_GRANT", null));
            }
            return sources;
        });
    }

    /** One access policy that reaches the member, with what it contributes. */
    private record Named(String name, EffectivePermissions.PolicyInput input) {
    }

    /** What the three kinds of containers of a member contribute. */
    private record Held(String profileName, EffectivePermissions.ProfileInput profile, List<Named> policies,
            List<EffectivePermissions.Holding> grants) {
    }

    private Held heldBy(UUID membershipId, boolean withData) {
        Map<UUID, String> typeKeys = licences.licenceTypeKeys();
        LicenceHolding holding = licences.holdingOf(membershipId);
        AccessStore.ProfileRow profileRow = store.memberAccess(membershipId)
                .flatMap(row -> store.profile(row.profileId())).orElse(null);
        // Policies that reach the member: assigned to them, and given to a group they are in (once each).
        Map<UUID, AccessStore.AssignedPolicy> reaching = new LinkedHashMap<>();
        store.policiesOf(membershipId).forEach(policy -> reaching.put(policy.policyId(), policy));
        groups.policiesViaGroups(membershipId).forEach(policy -> reaching.putIfAbsent(policy.policyId(), policy));
        DataAccessStore.Held held = null;
        if (withData) {
            held = dataStore.heldBy(profileRow == null ? null : profileRow.id(), reaching.keySet(), membershipId);
        }
        EffectivePermissions.ProfileInput profile = EffectivePermissions.ProfileInput.none();
        if (profileRow != null) {
            boolean licensed = holding.profileType() != null
                    && holding.profileType().equals(typeKeys.get(profileRow.licenceTypeId()));
            profile = new EffectivePermissions.ProfileInput(profileRow.fullAccess(),
                    Ability.knownAmong(profileRow.abilities()), held == null ? DataAccess.none() : held.profile(),
                    licensed);
        }
        List<Named> policies = new ArrayList<>();
        for (AccessStore.AssignedPolicy policy : reaching.values()) {
            String needed = policy.requiredLicenceTypeId() == null ? null
                    : typeKeys.get(policy.requiredLicenceTypeId());
            boolean licensed = policy.requiredLicenceTypeId() == null || holding.holds(needed);
            policies.add(new Named(policy.name(), new EffectivePermissions.PolicyInput(
                    new EffectivePermissions.Holding(Ability.knownAmong(policy.abilities()),
                            held == null ? DataAccess.none() : held.policies().get(policy.policyId())), licensed)));
        }
        Set<Ability> grantAbilities = Ability.knownAmong(store.grantsOf(membershipId).stream()
                .map(AccessStore.GrantRow::ability).toList());
        List<EffectivePermissions.Holding> grants = List.of(new EffectivePermissions.Holding(grantAbilities,
                held == null ? DataAccess.none() : held.member()));
        return new Held(profileRow == null ? null : profileRow.name(), profile, policies, grants);
    }
}
