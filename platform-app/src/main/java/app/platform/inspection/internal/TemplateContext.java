package app.platform.inspection.internal;

import java.util.Locale;
import java.util.Optional;

/**
 * The context of a template (L1, ADR-0306): what identifies one fill-in of it besides the template, and how its period
 * is kept. Closed words, never an organization's text. The author chooses it on the template; the application gives the
 * default; it is fixed once the first fill-in exists.
 *
 * @param dimension what identifies a fill-in: nothing, or the plant it is for
 * @param grain how the period is kept: none, a month, or a financial year
 */
record TemplateContext(Dimension dimension, Grain grain) {

    /** What identifies a fill-in of a template besides the template. Other dimensions come later. */
    enum Dimension {
        NONE, PLANT
    }

    /** How the period of a fill-in is kept. A quarter comes later. */
    enum Grain {
        NONE, MONTH, YEAR
    }

    /** No plant and no period: any number of fill-ins, as before. */
    static final TemplateContext NONE = new TemplateContext(Dimension.NONE, Grain.NONE);

    /** Plant and month: the default of an application that asks for a monthly fill-in. */
    static final TemplateContext PLANT_MONTH = new TemplateContext(Dimension.PLANT, Grain.MONTH);

    /** Whether a fill-in names the plant it is for. */
    boolean asksForPlant() {
        return dimension == Dimension.PLANT;
    }

    /** Whether a fill-in names a period. */
    boolean asksForPeriod() {
        return grain != Grain.NONE;
    }

    /** Whether a fill-in has any part of the context (and so has one claim for its document, plant and period). */
    boolean asksAnything() {
        return asksForPlant() || asksForPeriod();
    }

    /** The context for the two words a request or a row holds, or empty when either is not a closed word. */
    static Optional<TemplateContext> of(String dimension, String grain) {
        if (dimension == null || grain == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new TemplateContext(Dimension.valueOf(dimension.toUpperCase(Locale.ROOT)),
                    Grain.valueOf(grain.toUpperCase(Locale.ROOT))));
        } catch (IllegalArgumentException unknown) {
            return Optional.empty();
        }
    }
}
