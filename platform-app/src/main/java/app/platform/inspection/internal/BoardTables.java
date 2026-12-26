package app.platform.inspection.internal;

import app.platform.inspection.internal.ManagementBoardViews.ManagementBoardCell;
import app.platform.inspection.internal.ManagementBoardViews.ManagementBoardGridRow;
import app.platform.inspection.internal.ManagementBoardViews.ManagementBoardKpis;
import app.platform.inspection.internal.ManagementBoardViews.ManagementBoardPending;
import app.platform.inspection.internal.ManagementBoardViews.ManagementBoardPlan;
import app.platform.inspection.internal.ManagementBoardViews.ManagementBoardPlant;
import app.platform.inspection.internal.ManagementBoardViews.ManagementBoardTotals;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The tables of the plant board (R4, ADR-0318), as the shipped dashboard asks for them: the tile of each plant, the
 * score
 * of each plant by month, the tracker grid, the Action plans with their status, the three totals over them, the
 * fill-ins and plans that wait for a decision and the four figures of the board. Pure: it only lays out what
 * {@link PlantBoardNumbers} worked out, which has not changed, so every status (Awaiting, Submitted, Late, Overdue) is
 * the one the board always decided from the two stamped days and the platform's day. Nothing is calculated here.
 */
final class BoardTables {

    static final String PLANTS = "BOARD_PLANTS";
    static final String SCORES = "BOARD_SCORES";
    static final String GRID = "BOARD_GRID";
    static final String HEAT = "BOARD_HEAT";
    static final String PLANS = "BOARD_PLANS";
    static final String TOTALS = "BOARD_TOTALS";
    static final String PENDING = "BOARD_PENDING";
    static final String KPIS = "BOARD_KPIS";

    /** The columns of every table: dimensions first, then the totals; the answer has exactly these. */
    static final Map<String, List<DatasetColumnView>> COLUMNS = Map.of(
            PLANTS, List.of(dimension("PLANT_LABEL", "TEXT"), dimension("LATEST_MONTH", "MONTH"),
                    dimension("CHANGE_MONTH", "MONTH"), total("LATEST_SCORE"), total("CHANGE"),
                    total("SCORES_SUBMITTED"), total("SCORES_OF"), total("PLANS_SENT"), total("PLANS_SUBMITTED"),
                    total("OVERDUE")),
            SCORES, List.of(dimension("MONTH", "MONTH"), dimension("PLANT_LABEL", "TEXT"), total("SCORE")),
            GRID, List.of(dimension("MONTH", "MONTH"), dimension("PLANT_LABEL", "TEXT"), dimension("STATUS", "TEXT"),
                    dimension("WORD", "TEXT"), total("SCORE")),
            // The tracker as a heat map wants it: the score, and in PLAN the words of the Action plan (empty for none).
            HEAT, List.of(dimension("MONTH", "MONTH"), dimension("PLANT_LABEL", "TEXT"), dimension("PLAN", "TEXT"),
                    total("SCORE")),
            PLANS, List.of(dimension("PLANT_LABEL", "TEXT"), dimension("MONTH", "MONTH"), dimension("TOLD_ON", "TEXT"),
                    dimension("DUE_ON", "TEXT"), dimension("SENT_ON", "TEXT"), dimension("STATUS", "TEXT"),
                    dimension("STATUS_TEXT", "TEXT"), total("SCORE"), total("OVERDUE_DAYS")),
            TOTALS, List.of(total("PLANS_SENT"), total("PLANS_SUBMITTED"), total("OVERDUE")),
            PENDING, List.of(dimension("PLANT_LABEL", "TEXT"), dimension("MONTH", "MONTH"), dimension("NAME", "TEXT"),
                    dimension("SENT_ON", "TEXT"), total("SCORE"), total("DAYS_WAITING"), total("IS_ACTION_PLAN")),
            KPIS, List.of(dimension("REPORTING_MONTH", "MONTH"), dimension("STREAK_PLANT", "TEXT"),
                    total("AVG_DAYS_TO_SUBMIT"), total("AVG_DAYS_OF"), total("ON_TIME_PERCENT"),
                    total("ON_TIME_COUNT"), total("REPORTING_SENT"), total("REPORTING_OF"), total("STREAK_MONTHS")));

    private BoardTables() {
    }

    /** What the board is: the months drawn, the board itself, what waits and the four figures. */
    record Shown(List<String> months, PlantBoardNumbers.Board board, List<ManagementBoardPending> pending) {
    }

    /** The rows of a table, in the order of its columns. */
    static List<List<String>> rows(String table, Shown shown) {
        PlantBoardNumbers.Board board = shown.board();
        List<List<String>> rows = new ArrayList<>();
        switch (table) {
            case PLANTS -> {
                for (ManagementBoardPlant one : board.plants()) {
                    rows.add(row(one.label(), one.latestMonth(), one.changeMonth(), n(one.latestScore()),
                            n(one.change()), n(one.scoresSubmitted()), n(one.scoresOf()), n(one.plansSent()),
                            n(one.plansSubmitted()), n(one.overdue())));
                }
            }
            case SCORES -> {
                for (ManagementBoardPlant one : board.plants()) {
                    for (int at = 0; at < shown.months().size() && at < one.points().size(); at++) {
                        rows.add(row(shown.months().get(at), one.label(), n(one.points().get(at))));
                    }
                }
            }
            case GRID -> {
                for (ManagementBoardGridRow one : board.grid()) {
                    List<ManagementBoardCell> cells = new ArrayList<>(one.cells());
                    if (one.current() != null) {
                        cells.add(one.current());
                    }
                    for (ManagementBoardCell cell : cells) {
                        rows.add(row(cell.month(), one.label(), cell.status(), cell.word(), n(cell.score())));
                    }
                }
            }
            case HEAT -> {
                for (ManagementBoardGridRow one : board.grid()) {
                    List<ManagementBoardCell> cells = new ArrayList<>(one.cells());
                    if (one.current() != null) {
                        cells.add(one.current());
                    }
                    for (ManagementBoardCell cell : cells) {
                        rows.add(row(cell.month(), one.label(), planWords(cell.status()), n(cell.score())));
                    }
                }
            }
            case PLANS -> {
                for (ManagementBoardPlan one : board.plans()) {
                    rows.add(row(one.label(), one.month(), one.sentOn(), one.dueOn(), one.submittedOn(), one.status(),
                            one.statusText(), n(one.score()), n(one.overdueDays())));
                }
            }
            case TOTALS -> {
                ManagementBoardTotals totals = board.totals();
                rows.add(row(n(totals.plansSent()), n(totals.plansSubmitted()), n(totals.overdue())));
            }
            case PENDING -> {
                for (ManagementBoardPending one : shown.pending()) {
                    rows.add(row(one.label(), one.month(), one.name(), one.sentOn(), n(one.score()),
                            n(one.daysWaiting()), one.actionPlan() ? "1" : "0"));
                }
            }
            default -> {
                ManagementBoardKpis kpis = board.kpis();
                rows.add(row(kpis.reportingMonth(), kpis.streakPlant(), n(kpis.avgDaysToSubmit()), n(kpis.avgDaysOf()),
                        n(kpis.onTimePercent()), n(kpis.onTimeCount()), n(kpis.reportingSent()),
                        n(kpis.reportingOf()), n(kpis.streakMonths())));
            }
        }
        return rows;
    }

    /** The words under a score on the heat map: what stands with the plan, nothing for a month that needs none. */
    static String planWords(String status) {
        return switch (status) {
            case "AWAITING" -> "Plan owed";
            case "OVERDUE" -> "Plan overdue";
            case "SUBMITTED" -> "Plan submitted";
            case "LATE" -> "Plan late";
            case "NO_DATE" -> "Plan sent";
            case "IN_REVIEW" -> "In review";
            default -> "";
        };
    }

    private static List<String> row(String... cells) {
        List<String> row = new ArrayList<>();
        for (String cell : cells) {
            row.add(cell);
        }
        return row;
    }

    private static String n(Number value) {
        return ManagementDataset.number(value);
    }

    private static DatasetColumnView dimension(String name, String type) {
        return new DatasetColumnView(name, "DIMENSION", type, null, null, null);
    }

    private static DatasetColumnView total(String name) {
        return new DatasetColumnView(name, "TOTAL", "NUMBER", null, null, null);
    }
}
