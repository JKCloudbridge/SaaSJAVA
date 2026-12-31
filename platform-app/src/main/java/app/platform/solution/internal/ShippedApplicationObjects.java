package app.platform.solution.internal;

import app.platform.licensing.Entitlements;
import app.platform.sharedkernel.solution.ApplicationObjects;
import java.util.List;
import org.springframework.stereotype.Component;

/** The objects of the shipped applications that declare no parts, from the solution files (ADR-0329). */
@Component
final class ShippedApplicationObjects implements ApplicationObjects {

    private final Solutions solutions;
    private final Entitlements entitlements;

    ShippedApplicationObjects(Solutions solutions, Entitlements entitlements) {
        this.solutions = solutions;
        this.entitlements = entitlements;
    }

    @Override
    public List<String> available(String application) {
        return solutions.bundles().stream()
                .filter(bundle -> bundle.roles().isEmpty())
                .filter(bundle -> bundle.applications().stream().anyMatch(one -> one.apiName().equals(application)))
                .filter(bundle -> entitlements.enabled(bundle.feature()))
                .findFirst().map(SolutionBundle::objects).orElse(List.of());
    }
}
