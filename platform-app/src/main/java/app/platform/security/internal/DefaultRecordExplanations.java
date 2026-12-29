package app.platform.security.internal;

import app.platform.security.DataAccess;
import app.platform.security.ObjectAction;
import app.platform.security.ObjectCatalog;
import app.platform.security.Permissions;
import app.platform.security.RecordExplanations;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * The explanation behind {@link RecordExplanations}: the facts are gathered by the class that gathers them for a
 * decision, asked to read everything, and resolved by the same function. Nothing is cached, so it shows what holds now.
 */
@Service
class DefaultRecordExplanations implements RecordExplanations {

    private final DefaultRecordSecurity security;
    private final DefaultPermissions permissions;
    private final Permissions effective;
    private final ObjectCatalog catalogue;
    private final SharingStore store;
    private final AccessWork work;

    DefaultRecordExplanations(DefaultRecordSecurity security, DefaultPermissions permissions, Permissions effective,
            ObjectCatalog catalogue, SharingStore store, AccessWork work) {
        this.security = security;
        this.permissions = permissions;
        this.effective = effective;
        this.catalogue = catalogue;
        this.store = store;
        this.work = work;
    }

    @Override
    public Optional<Explanation> explain(UUID userId, String object) {
        if (userId == null || object == null) {
            return Optional.empty();
        }
        return work.run(() -> catalogue.object(object).flatMap(info -> store.membershipOf(userId)
                .flatMap(membership -> explain(membership, info))));
    }

    private Optional<Explanation> explain(UUID membershipId, ObjectCatalog.ObjectInfo info) {
        return security.gather(membershipId, info, true).map(gathered -> {
            String object = info.key();
            DataAccess data = effective.data(membershipId);
            RecordAccessResolver.Resolution resolution = RecordAccessResolver.explain(gathered.facts());
            Set<UUID> reaching = gathered.facts().rules().stream().map(RecordAccessResolver.Rule::id)
                    .collect(Collectors.toSet());
            List<Policy> policies = gathered.policies().stream()
                    .map(row -> new Policy(row.id(), row.name(), reaching.contains(row.id()))).toList();
            return new Explanation(membershipId, data.allows(object, ObjectAction.READ),
                    data.allows(object, ObjectAction.UPDATE),
                    !info.retainRecords() && data.allows(object, ObjectAction.DELETE),
                    gathered.setting().defaultAccess().key(), gathered.setting().hierarchy(),
                    gathered.setting().hierarchyChanges(), resolution.access(), resolution.reasons(), policies,
                    permissions.sourcesOf(membershipId, object, ObjectAction.VIEW_ALL),
                    permissions.sourcesOf(membershipId, object, ObjectAction.MODIFY_ALL));
        });
    }
}
