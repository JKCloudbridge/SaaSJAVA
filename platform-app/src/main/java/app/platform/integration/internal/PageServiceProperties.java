package app.platform.integration.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the page service (CP1, ADR-0323). Every number has a ceiling and a safe default that is generous enough
 * for
 * an organization's own use. The circuit breaker is the one of Sprint 29 with the same defaults.
 *
 * @param enabled the kill switch ({@code PLATFORM_PAGE_SERVICE_ENABLED}): with it off every call is refused in plain
 *        words and nothing is sent; the setup screens still work
 * @param deadline the one deadline of a call, from the name lookup to the last byte (default 10 seconds)
 * @param maxRequestBytes the most bytes of the signed message that is sent (default 65,536)
 * @param maxResponseBytes the most bytes of an answer that are read; more is a failure (default 262,144)
 * @param maxPathChars the longest path a page may ask for (default 200)
 * @param perPersonPerMinute how many calls one person may start in a minute (default 60)
 * @param maxInProgressPerOrganization how many calls of one organization may be under way at once, on all instances
 *        (default 8)
 * @param maxInProgressPerInstance how many calls one instance makes at once, for all organizations: it protects the
 *        threads of the instance (default 64)
 * @param maxOverlap the longest two signing secrets may work at once while one is replaced (default 24 hours)
 * @param circuit the circuit breaker of the address
 * @param test how a verification ping is bounded
 * @param retention how long a counted call is kept; never fewer than a minute and a half (default 5 minutes)
 */
@ConfigurationProperties("platform.page-service")
record PageServiceProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("10s") Duration deadline,
        @DefaultValue("65536") int maxRequestBytes,
        @DefaultValue("262144") int maxResponseBytes,
        @DefaultValue("200") int maxPathChars,
        @DefaultValue("60") int perPersonPerMinute,
        @DefaultValue("8") int maxInProgressPerOrganization,
        @DefaultValue("64") int maxInProgressPerInstance,
        @DefaultValue("24h") Duration maxOverlap,
        @DefaultValue IntegrationProperties.Circuit circuit,
        @DefaultValue Test test,
        @DefaultValue("5m") Duration retention) {

    PageServiceProperties {
        if (deadline.compareTo(Duration.ofSeconds(1)) < 0 || deadline.compareTo(Duration.ofSeconds(60)) > 0
                || maxRequestBytes < 1024 || maxRequestBytes > 1_048_576
                || maxResponseBytes < 1024 || maxResponseBytes > 4_194_304
                || maxPathChars < 8 || maxPathChars > 500
                || perPersonPerMinute < 1 || perPersonPerMinute > 6000
                || maxInProgressPerOrganization < 1 || maxInProgressPerOrganization > 200
                || maxInProgressPerInstance < 1 || maxInProgressPerInstance > 2000
                || maxOverlap.compareTo(Duration.ZERO) < 0 || maxOverlap.compareTo(Duration.ofHours(24)) > 0
                || retention.compareTo(Duration.ofSeconds(90)) < 0 || retention.compareTo(Duration.ofHours(1)) > 0) {
            throw new IllegalArgumentException("platform.page-service.* is out of range");
        }
    }

    /** The calls an organization may make a minute, as the bucket of the address takes it: ten times a person. */
    int perMinute() {
        return Math.max(600, perPersonPerMinute * 10);
    }

    /**
     * How a verification ping is bounded.
     *
     * @param minInterval the shortest time between two pings (default 5 seconds)
     * @param maxConcurrent how many pings one instance sends at once (default 4)
     */
    record Test(@DefaultValue("5s") Duration minInterval, @DefaultValue("4") int maxConcurrent) {

        Test {
            if (minInterval.compareTo(Duration.ofSeconds(1)) < 0 || minInterval.compareTo(Duration.ofMinutes(10)) > 0
                    || maxConcurrent < 1 || maxConcurrent > 64) {
                throw new IllegalArgumentException("platform.page-service.test.* is out of range");
            }
        }
    }
}
