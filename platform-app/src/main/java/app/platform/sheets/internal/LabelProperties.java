package app.platform.sheets.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The bounds of the labels of a template (L1, ADR-0306). A bound that is reached is a refusal at save that names it;
 * nothing is cut. The defaults are sized on the largest workbook that was looked at, which has about sixty KPI rows:
 * one label for each, a label for the figures kept beside them, and room to spare.
 *
 * @param maxLabels the labels of one template (300)
 * @param maxSets the sets of labels of one template (20)
 * @param maxMembersPerSet the labels in one set (300)
 * @param maxValuesPerFill the values one fill-in may copy into the value table (20,000); a save above it is refused
 */
@ConfigurationProperties("platform.sheets.labels")
record LabelProperties(@DefaultValue("300") int maxLabels, @DefaultValue("20") int maxSets,
        @DefaultValue("300") int maxMembersPerSet, @DefaultValue("20000") int maxValuesPerFill) {

    LabelProperties {
        range("max-labels", maxLabels, 1, 1_000);
        range("max-sets", maxSets, 1, 200);
        range("max-members-per-set", maxMembersPerSet, 1, 1_000);
        range("max-values-per-fill", maxValuesPerFill, 100, 200_000);
    }

    /** The bounds as the validator takes them. */
    Limits limits() {
        return new Limits(maxLabels, maxSets, maxMembersPerSet);
    }

    /**
     * The bounds, without the settings machinery, for the validator and the tests.
     *
     * @param maxLabels the labels of one template
     * @param maxSets the sets of one template
     * @param maxMembersPerSet the labels in one set
     */
    record Limits(int maxLabels, int maxSets, int maxMembersPerSet) {

        /** The bounds of the product. */
        static final Limits DEFAULTS = new Limits(300, 20, 300);
    }

    private static void range(String name, int value, int least, int most) {
        if (value < least || value > most) {
            throw new IllegalArgumentException("platform.sheets.labels." + name + " must be " + least + " to " + most);
        }
    }
}
