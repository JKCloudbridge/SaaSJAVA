package app.platform.data.internal;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The one meaning of "today" in the record store (ADR-0328): the day in the time zone the deployment is set to, the
 * same for the values the platform writes and for the comparisons of a list.
 */
@Component
final class Today {

    private final Clock clock;
    private final ZoneId zone;

    Today(Clock clock, @Value("${platform.data.time-zone:UTC}") ZoneId zone) {
        this.clock = clock;
        this.zone = zone;
    }

    LocalDate date() {
        return LocalDate.now(clock.withZone(zone));
    }
}
