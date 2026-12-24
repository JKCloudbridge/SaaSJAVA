package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionCalculated;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import app.platform.sheets.MeasureFormulas;
import app.platform.sheets.MeasureFormulas.Compiled;
import java.util.ArrayList;
import java.util.List;

/**
 * Calculated measures worked out <strong>after</strong> the totals of a page (R1C, ADR-0310): for each group of the
 * page the formula reads the totals of that group, as the page shows them (a scale is already applied), and gives one
 * more number, or none.
 *
 * <p>Why after, and what follows from it: the statement has no calculated measure, so the groups are chosen, ordered
 * and paged exactly as for a question without one; a calculated measure can therefore be shown and never be a key of
 * the order or of a cursor (the definition refuses it). A group with no value for a total a formula reads has no value
 * for the formula, a division by zero has none, and none is never zero.
 *
 * <p>Pure: the formulas are the checked ones of {@link MeasureFormulas}, fed only with the formula text of a definition
 * that passed {@link ReportDefinitionStages}; nothing here reads a database or prints a value.
 */
final class ReportCalculations {

    private ReportCalculations() {
    }

    /**
     * The formulas of a definition, checked against the number of totals it has.
     *
     * @param calculated the calculated measures
     * @param totals how many totals the definition has
     * @param properties the bounds
     * @param formulas the calculator
     * @return one checked formula for each calculated measure, in order
     */
    static List<Compiled> compile(List<ReportDefinitionCalculated> calculated, int totals,
            ReportProperties properties, MeasureFormulas formulas) {
        List<Compiled> compiled = new ArrayList<>();
        for (ReportDefinitionCalculated one : calculated) {
            compiled.add(formulas.compile(one.formula(), totals, properties.formulaLimits()));
        }
        return List.copyOf(compiled);
    }

    /**
     * Adds the calculated columns to a page of totals.
     *
     * @param page the page as the engine gave it
     * @param calculated the checked formulas, in the order of their columns {@code c0}, {@code c1}...
     * @return the page with one more column for each formula, and the same rows with one more cell each
     */
    static ReportResultView add(ReportResultView page, List<Compiled> calculated) {
        if (calculated.isEmpty()) {
            return page;
        }
        int first = 0;
        int totals = 0;
        for (DatasetColumnView column : page.columns()) {
            if ("DIMENSION".equals(column.role())) {
                first++;
            } else if ("TOTAL".equals(column.role())) {
                totals++;
            }
        }
        List<DatasetColumnView> columns = new ArrayList<>(page.columns());
        for (int index = 0; index < calculated.size(); index++) {
            columns.add(new DatasetColumnView("c" + index, "CALCULATED", "NUMBER", null, null, null));
        }
        List<List<String>> rows = new ArrayList<>();
        for (List<String> row : page.rows()) {
            List<String> measures = row.subList(first, first + totals);
            List<String> shown = new ArrayList<>(row);
            for (Compiled formula : calculated) {
                shown.add(formula.calculate(measures));
            }
            rows.add(shown);
        }
        return new ReportResultView(columns, rows, page.more(), page.next(), page.atLeast());
    }
}
