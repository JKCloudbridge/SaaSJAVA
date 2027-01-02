package app.platform.auditplan.internal;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Which monthly checks of a closed NCR are due: pure arithmetic of months (AP6, ADR-0338). */
final class MonthlyPlan {

    private MonthlyPlan() {
    }

    /**
     * The months that have begun and have no check yet. The first is the month after the NCR was closed, the last the
     * one {@code months} after it.
     *
     * @param months how many checks the NCR gets, 0 for none
     * @param existing the months that have a check, as {@code yyyy-MM}
     */
    static List<YearMonth> missing(LocalDate closedOn, int months, LocalDate today, Set<String> existing) {
        List<YearMonth> missing = new ArrayList<>();
        YearMonth closed = YearMonth.from(closedOn);
        YearMonth current = YearMonth.from(today);
        for (int i = 1; i <= months; i++) {
            YearMonth month = closed.plusMonths(i);
            if (month.isAfter(current)) {
                break;
            }
            if (!existing.contains(month.toString())) {
                missing.add(month);
            }
        }
        return missing;
    }
}
