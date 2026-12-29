package app.platform.security.internal;

import app.platform.security.ObjectCatalog;
import app.platform.security.StartingSharing;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * What is set up for the records of one object: its default and its active record level policies. It is the one place
 * that joins what is stored with what a shipped object starts with (ADR-0324), so a decision, an explanation and the
 * setup screens see the same thing.
 *
 * <p>Nothing is written here: a starting policy that has no row yet is applied from the declaration. It becomes a row
 * the first time an administrator opens the policies, and from then on the row, removed or not, is what counts.
 */
@Component
class ObjectSharing {

    private final SharingStore store;
    private final CriterionCodec codec;

    ObjectSharing(SharingStore store, CriterionCodec codec) {
        this.store = store;
        this.codec = codec;
    }

    /** The default of an object, whether its hierarchy is on and whether it lets a manager change records. */
    record Setting(SharingDefault defaultAccess, boolean hierarchy, boolean hierarchyChanges) {
    }

    /** The setting that applies to the object. */
    Setting setting(ObjectCatalog.ObjectInfo info) {
        // An object whose default the platform fixes (FA4, ADR-0189) is private with no hierarchy whatever a row says:
        // the row is not even read, so one that got in some other way changes nothing.
        if (info.sharingFixed()) {
            return new Setting(SharingDefault.PRIVATE, false, false);
        }
        Optional<SharingStore.SettingRow> row = store.setting(info.key());
        if (row.isEmpty()) {
            return new Setting(startingDefault(info), true, false);
        }
        // A default this release does not know is treated as the strictest, never as the loosest.
        SharingDefault defaultAccess = SharingDefault.ofKey(row.get().defaultAccess()).orElse(SharingDefault.PRIVATE);
        boolean hierarchy = row.get().grantViaHierarchy();
        return new Setting(defaultAccess, hierarchy,
                hierarchy && PolicyAccess.READ_WRITE.key().equals(row.get().hierarchyAccess()));
    }

    /** The default of an object for which no administrator has saved a setting. */
    static SharingDefault startingDefault(ObjectCatalog.ObjectInfo info) {
        String declared = info.startingSharing().defaultAccess();
        return declared == null ? SharingDefault.PUBLIC_READ_WRITE
                : SharingDefault.ofKey(declared).orElse(SharingDefault.PRIVATE);
    }

    /** The active policies of the object: the stored ones and the starting ones that have no row yet. */
    List<SharingStore.RuleRow> activeRules(ObjectCatalog.ObjectInfo info) {
        List<SharingStore.RuleRow> rules = new ArrayList<>(store.activeRules(info.key()));
        for (StartingSharing.Policy policy : unwritten(info)) {
            rules.add(row(info.key(), policy, declaredId(info.key(), policy.key())));
        }
        return rules;
    }

    /** The starting policies of the object that no row, live or removed, stands for. */
    List<StartingSharing.Policy> unwritten(ObjectCatalog.ObjectInfo info) {
        List<StartingSharing.Policy> declared = info.startingSharing().policies();
        if (declared.isEmpty()) {
            return List.of();
        }
        Set<String> written = store.startingKeys(info.key());
        return declared.stream().filter(policy -> !written.contains(policy.key())).toList();
    }

    /** A starting policy in the shape of a stored one. */
    SharingStore.RuleRow row(String object, StartingSharing.Policy policy, UUID id) {
        return new SharingStore.RuleRow(id, object, policy.name(), "CRITERIA", null, null,
                codec.write(policy.criterion()), "EVERYONE", null, policy.accessLevel(), true, 0);
    }

    /** The identifier a starting policy has while it has no row: the same on every instance. */
    private static UUID declaredId(String object, String key) {
        return UUID.nameUUIDFromBytes(("starting-policy:" + object + ":" + key).getBytes(StandardCharsets.UTF_8));
    }
}
