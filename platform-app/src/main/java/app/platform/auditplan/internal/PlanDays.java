package app.platform.auditplan.internal;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Today in the time zone the deployment is set to, as the record store means it (ADR-0328). */
@Component
class PlanDays {

    private final Clock clock;
    private final ZoneId zone;

    PlanDays(Clock clock, @Value("${platform.data.time-zone:UTC}") ZoneId zone) {
        this.clock = clock;
        this.zone = zone;
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }
}
