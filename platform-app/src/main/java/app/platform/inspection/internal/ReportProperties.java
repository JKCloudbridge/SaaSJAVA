package app.platform.inspection.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the report engine (R1, ADR-0308). Every bound is a number the engine states back when it is reached: a
 * question over a bound is refused with the number, an answer that reached the bound says so and is never cut in
 * silence.
 *
 * @param enabled the kill switch: false answers every report call as if it did not exist
 * @param maxDimensions the most dimensions of one question (3)
 * @param maxMeasures the most totals of one question (8)
 * @param maxLabels the most labels one question reads (50)
 * @param maxFilterValues the most values of one condition (100)
 * @param pageSize the page when none is asked (100)
 * @param maxPageSize the largest page (500)
 * @param maxGroups the most groups or rows one question returns over all its pages (5,000)
 * @param maxPersonalDefinitions the most personal dataset definitions one person keeps for one template (50, R1C)
 * @param maxSharedDefinitions the most shared dataset definitions one template has (50, R1C)
 * @param maxCalculated the most calculated measures of one definition (8, R1C)
 * @param maxFormulaChars the longest formula of a calculated measure in characters (400, R1C)
 * @param maxFormulaDepth the deepest nesting of one formula (8, R1C)
 * @param maxFormulaNodes the most parts of one formula (100, R1C)
 */
@ConfigurationProperties("platform.reports")
record ReportProperties(@DefaultValue("true") boolean enabled, @DefaultValue("3") int maxDimensions,
        @DefaultValue("8") int maxMeasures, @DefaultValue("50") int maxLabels,
        @DefaultValue("100") int maxFilterValues, @DefaultValue("100") int pageSize,
        @DefaultValue("500") int maxPageSize, @DefaultValue("5000") int maxGroups,
        @DefaultValue("50") int maxPersonalDefinitions, @DefaultValue("50") int maxSharedDefinitions,
        @DefaultValue("8") int maxCalculated, @DefaultValue("400") int maxFormulaChars,
        @DefaultValue("8") int maxFormulaDepth, @DefaultValue("100") int maxFormulaNodes) {

    ReportProperties {
        range("max-dimensions", maxDimensions, 1, 3);
        range("max-measures", maxMeasures, 1, 8);
        range("max-labels", maxLabels, 1, 100);
        range("max-filter-values", maxFilterValues, 1, 1_000);
        range("max-page-size", maxPageSize, 1, 1_000);
        range("page-size", pageSize, 1, maxPageSize);
        range("max-groups", maxGroups, 1, 100_000);
        range("max-personal-definitions", maxPersonalDefinitions, 1, 500);
        range("max-shared-definitions", maxSharedDefinitions, 1, 500);
        range("max-calculated", maxCalculated, 0, 8);
        range("max-formula-chars", maxFormulaChars, 1, 4_000);
        range("max-formula-depth", maxFormulaDepth, 1, 32);
        range("max-formula-nodes", maxFormulaNodes, 1, 1_000);
    }

    /** The bounds of one formula, in the terms of the formula calculator. */
    app.platform.sheets.MeasureFormulas.Limits formulaLimits() {
        return new app.platform.sheets.MeasureFormulas.Limits(maxFormulaChars, maxFormulaDepth, maxFormulaNodes,
                10_000);
    }

    /** The bounds of the product, for tests and callers that need no setting. */
    static ReportProperties standard() {
        return new ReportProperties(true, 3, 8, 50, 100, 100, 500, 5_000, 50, 50, 8, 400, 8, 100);
    }

    private static void range(String name, int value, int low, int high) {
        if (value < low || value > high) {
            throw new IllegalArgumentException("platform.reports." + name + " must be " + low + " to " + high);
        }
    }
}
