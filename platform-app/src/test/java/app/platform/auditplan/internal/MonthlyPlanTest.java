package app.platform.auditplan.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MonthlyPlanTest {

    private static List<String> due(String closedOn, int months, String today, String... existing) {
        return MonthlyPlan.missing(LocalDate.parse(closedOn), months, LocalDate.parse(today), Set.of(existing))
                .stream().map(YearMonth::toString).toList();
    }

    @Test
    void theFirstMonthIsTheOneAfterClosingAndBeginsOnItsFirstDay() {
        assertThat(due("2027-01-31", 6, "2027-01-31")).isEmpty();
        assertThat(due("2027-01-31", 6, "2027-02-01")).containsExactly("2027-02");
        // The end of the month does not skip February.
        assertThat(due("2027-01-31", 2, "2027-05-01")).containsExactly("2027-02", "2027-03");
    }

    @Test
    void aStopIsCaughtUpOnceAndNeverPastTheNumber() {
        assertThat(due("2027-03-10", 6, "2027-06-02", "2027-04")).containsExactly("2027-05", "2027-06");
        assertThat(due("2027-03-10", 2, "2027-12-01")).containsExactly("2027-04", "2027-05");
        assertThat(due("2027-03-10", 2, "2027-12-01", "2027-04", "2027-05")).isEmpty();
    }

    @Test
    void theYearTurnsAndZeroMeansNone() {
        assertThat(due("2027-11-15", 3, "2028-02-01")).containsExactly("2027-12", "2028-01", "2028-02");
        assertThat(due("2027-11-15", 0, "2028-02-01")).isEmpty();
    }
}
