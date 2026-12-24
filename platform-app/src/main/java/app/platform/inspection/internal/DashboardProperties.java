package app.platform.inspection.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the saved dashboards (R3, ADR-0316). Every bound is a number the answer states back when it is reached.
 * The kill switch of the report engine ({@code platform.reports.enabled}) switches dashboards off too.
 *
 * @param maxTiles the most tiles of one dashboard (24)
 * @param maxPersonal the most personal dashboards one person keeps in one application (50)
 * @param maxShared the most shared dashboards one application has (50)
 * @param maxMonthSpan the most months a period filter may cover (36)
 */
@ConfigurationProperties("platform.reports.dashboards")
record DashboardProperties(@DefaultValue("24") int maxTiles, @DefaultValue("50") int maxPersonal,
        @DefaultValue("50") int maxShared, @DefaultValue("36") int maxMonthSpan) {

    DashboardProperties {
        range("max-tiles", maxTiles, 1, 48);
        range("max-personal", maxPersonal, 1, 500);
        range("max-shared", maxShared, 1, 500);
        range("max-month-span", maxMonthSpan, 1, 120);
    }

    /** The bounds of the product, for tests and callers that need no setting. */
    static DashboardProperties standard() {
        return new DashboardProperties(24, 50, 50, 36);
    }

    private static void range(String name, int value, int low, int high) {
        if (value < low || value > high) {
            throw new IllegalArgumentException("platform.reports.dashboards." + name + " must be " + low + " to "
                    + high);
        }
    }
}
