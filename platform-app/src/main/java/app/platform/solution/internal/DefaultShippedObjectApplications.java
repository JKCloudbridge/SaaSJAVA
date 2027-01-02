package app.platform.solution.internal;

import app.platform.licensing.Entitlements;
import app.platform.sharedkernel.solution.ShippedObjectApplications;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** The objects of the shipped applications, from the solution files (ADR-0336). */
@Component
final class DefaultShippedObjectApplications implements ShippedObjectApplications {

    private final Solutions solutions;
    private final Entitlements entitlements;

    DefaultShippedObjectApplications(Solutions solutions, Entitlements entitlements) {
        this.solutions = solutions;
        this.entitlements = entitlements;
    }

    @Override
    public List<ObjectApplication> available() {
        List<ObjectApplication> found = new ArrayList<>();
        // The bundles stand in the order of the grid.
        for (SolutionBundle bundle : solutions.bundles()) {
            if (!entitlements.enabled(bundle.feature())) {
                continue;
            }
            boolean narrowed = "true".equals(bundle.options().get("routedByNumber"));
            for (SolutionBundle.Application application : bundle.applications()) {
                Set<String> objects = new LinkedHashSet<>(bundle.objects());
                objects.addAll(bundle.roles().values());
                application.entries().forEach(entry -> {
                    add(objects, entry.object());
                    add(objects, entry.readsObject());
                });
                found.add(new ObjectApplication(application.apiName(), application.label(), List.copyOf(objects),
                        narrowed));
            }
        }
        return found;
    }

    private static void add(Set<String> objects, String object) {
        if (object != null && !object.isEmpty()) {
            objects.add(object);
        }
    }
}
