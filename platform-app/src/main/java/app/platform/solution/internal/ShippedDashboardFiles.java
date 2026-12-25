package app.platform.solution.internal;

import app.platform.licensing.Entitlements;
import app.platform.sharedkernel.solution.ShippedDashboardDeclarations;
import app.platform.sharedkernel.solution.ShippedDashboardFile;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The dashboards the shipped solutions bring (R4, ADR-0318), answered to the module that owns reports and dashboards
 * through the shared-kernel contract. The files are read once, when the application starts, and are fixed while it
 * runs. Whether an organization has a dashboard is asked at the moment of the call from the plan feature of the
 * solution that brings it, and never stored, as the application itself is (ADR-0175).
 */
@Component
final class ShippedDashboardFiles implements ShippedDashboardDeclarations {

    private final List<ShippedDashboardFile> declared;
    private final Map<String, String> featureOf;
    private final Entitlements entitlements;

    @Autowired
    ShippedDashboardFiles(Solutions solutions, Entitlements entitlements) {
        this(solutions, entitlements, DashboardLoader.load(solutions));
    }

    /** The dashboards of these files (the tests hand it any combination). */
    ShippedDashboardFiles(Solutions solutions, Entitlements entitlements, List<ShippedDashboardFile> files) {
        this.entitlements = entitlements;
        this.declared = List.copyOf(files);
        Map<String, String> features = new java.util.HashMap<>();
        solutions.bundles().forEach(bundle -> features.put(bundle.key(), bundle.feature()));
        this.featureOf = Map.copyOf(features);
    }

    @Override
    public List<ShippedDashboardFile> declared() {
        return declared;
    }

    @Override
    public List<ShippedDashboardFile> available(String application) {
        if (application == null) {
            return List.of();
        }
        return declared.stream().filter(file -> file.application().equals(application))
                .filter(file -> entitlements.enabled(featureOf.get(file.solution()))).toList();
    }
}
