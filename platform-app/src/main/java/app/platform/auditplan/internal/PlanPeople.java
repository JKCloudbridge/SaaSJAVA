package app.platform.auditplan.internal;

import app.platform.sharedkernel.directory.ReferenceDirectory;
import app.platform.sharedkernel.directory.ReferenceLabels;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Whether a person a field names is still an active member, and what they are called. */
@Component
class PlanPeople {

    private final List<ReferenceDirectory> directories;
    private final List<ReferenceLabels> labels;

    PlanPeople(List<ReferenceDirectory> directories, List<ReferenceLabels> labels) {
        this.directories = directories;
        this.labels = labels;
    }

    /** The person the value names, when they are an active member. */
    Optional<UUID> active(Object value) {
        ReferenceDirectory members = directories.stream().filter(one -> "User".equals(one.object())).findFirst()
                .orElse(null);
        return PlanRecords.id(value).filter(person -> members != null && members.exists(person));
    }

    /** The name of the person the value names, or "nobody". */
    String name(Object value) {
        return PlanRecords.id(value).map(id -> labels.stream().filter(one -> "User".equals(one.object()))
                .findFirst().map(one -> one.labels(Set.of(id)).get(id)).orElse(null)).orElse("nobody");
    }
}
