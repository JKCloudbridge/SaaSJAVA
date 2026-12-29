package app.platform.application.internal;

import app.platform.sharedkernel.access.CustomPageAccess;
import org.springframework.stereotype.Component;

/**
 * Answers the identity module's question "may this member open this page" with the rule that serves the script itself
 * ({@link MyApplications#openable}), so a token and a script are never given for different reasons (CP1, ADR-0323).
 */
@Component
class DefaultCustomPageAccess implements CustomPageAccess {

    private final MyApplications applications;

    DefaultCustomPageAccess(MyApplications applications) {
        this.applications = applications;
    }

    @Override
    public boolean mayOpen(String customPageApiName) {
        return applications.openable(customPageApiName).isPresent();
    }
}
