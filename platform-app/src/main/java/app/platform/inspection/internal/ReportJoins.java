package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionJoin;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionMeasure;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lays the totals of an added template beside the groups of the first one (Data Structuring).
 *
 * <p>The match is made on the plant and the month and nothing else. The added template is totalled for each plant and
 * month <strong>before</strong> the match, so a group of the first template meets at most one row of the added one and
 * the match can never multiply or add up a row twice. A group the added template has no row for has no value for its
 * columns: none is never zero. The first template's groups are all kept (a left match).
 *
 * <p>Pure: the two tables come from the engine, each already judged for the person who runs the report; nothing here
 * reads a database, decides who may see a record or prints a value.
 */
final class ReportJoins {

    /** The role of a column that comes from the added template. */
    static final String JOINED = "JOINED";

    /** The name of the dimension that holds the word of the plan. */
    static final String PLAN = "PLAN";

    private static final String PLANT = "PLANT";
    private static final String MONTH = "MONTH";

    private ReportJoins() {
    }

    /** The question's columns for the added template's totals, named {@code j0}, {@code j1}... */
    static List<DatasetColumnView> columnsOf(ReportDefinitionJoin join) {
        List<DatasetColumnView> columns = new ArrayList<>();
        for (int index = 0; index < join.measures().size(); index++) {
            ReportDefinitionMeasure measure = join.measures().get(index);
            columns.add(new DatasetColumnView("j" + index, JOINED, "NUMBER", measure.label(), measure.part(),
                    measure.aggregate()));
        }
        return columns;
    }

    /**
     * The first table with the added columns, in the order of the added measures.
     *
     * @param first the answer of the first template
     * @param join the added template and its totals
     * @param added the answer of the added template grouped by plant and month, or none when the person cannot read it
     *        (every added value is then empty)
     * @return the first table with one more column for each added total and one more cell in each row
     */
    static ReportResultView merge(ReportResultView first, ReportDefinitionJoin join, ReportResultView added) {
        return merge(first, join, added, null);
    }

    /**
     * The first table with the added columns, and the word of the plan of each plant and month when the join asks for
     * it.
     *
     * @param words the word of each plant and month (see {@link PlanStates}), or none; asked for only by a join whose
     *        {@code words} is true, in which case a group with no word has an empty one
     */
    static ReportResultView merge(ReportResultView first, ReportDefinitionJoin join, ReportResultView added,
            Map<String, String> words) {
        List<DatasetColumnView> columns = new ArrayList<>(first.columns());
        columns.addAll(columnsOf(join));
        if (join.wordsAsked()) {
            columns.add(new DatasetColumnView(PLAN, "DIMENSION", "TEXT", null, null, null));
        }
        int plant = indexOf(first.columns(), PLANT);
        int month = indexOf(first.columns(), MONTH);
        Map<String, List<String>> byKey = added == null ? Map.of() : byKey(added, join.measures().size());
        List<List<String>> rows = new ArrayList<>();
        for (List<String> row : first.rows()) {
            List<String> shown = new ArrayList<>(row);
            List<String> found = plant < 0 || month < 0 ? null
                    : byKey.get(key(row.get(plant), row.get(month)));
            for (int index = 0; index < join.measures().size(); index++) {
                shown.add(found == null ? null : found.get(index));
            }
            if (join.wordsAsked()) {
                shown.add(plant < 0 || month < 0 || words == null ? null
                        : words.get(key(row.get(plant), row.get(month))));
            }
            rows.add(shown);
        }
        return new ReportResultView(columns, rows, first.more(), first.next(), first.atLeast());
    }

    private static Map<String, List<String>> byKey(ReportResultView added, int totals) {
        int plant = indexOf(added.columns(), PLANT);
        int month = indexOf(added.columns(), MONTH);
        List<Integer> at = new ArrayList<>();
        for (int index = 0; index < added.columns().size(); index++) {
            if ("TOTAL".equals(added.columns().get(index).role())) {
                at.add(index);
            }
        }
        Map<String, List<String>> map = new HashMap<>();
        if (plant < 0 || month < 0 || at.size() < totals) {
            return map;
        }
        for (List<String> row : added.rows()) {
            String key = key(row.get(plant), row.get(month));
            if (key == null) {
                continue;
            }
            List<String> values = new ArrayList<>();
            for (int index = 0; index < totals; index++) {
                values.add(row.get(at.get(index)));
            }
            map.put(key, values);
        }
        return map;
    }

    private static int indexOf(List<DatasetColumnView> columns, String name) {
        for (int index = 0; index < columns.size(); index++) {
            if (name.equals(columns.get(index).name()) && "DIMENSION".equals(columns.get(index).role())) {
                return index;
            }
        }
        return -1;
    }

    static String key(String plant, String month) {
        return plant == null || month == null ? null : plant + "\u0000" + month;
    }
}
