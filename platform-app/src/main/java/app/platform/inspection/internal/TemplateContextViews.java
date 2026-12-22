package app.platform.inspection.internal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * The shapes of the context of a template (L1, ADR-0306). They are public only so that the API contract names them;
 * nothing outside the module uses them.
 */
public final class TemplateContextViews {

    private TemplateContextViews() {
    }

    /**
     * What a template's context is and whether the caller may change it.
     *
     * @param dimension {@code NONE} or {@code PLANT}: what identifies a fill-in besides the template
     * @param grain {@code NONE}, {@code MONTH} or {@code YEAR}: how the period of a fill-in is kept
     * @param fromApplication whether the context is the default of the template's application (the author chose
     *        nothing and no fill-in fixed it yet)
     * @param locked whether the first fill-in was started, so the context never changes
     * @param canChange whether the caller may change it now: they may change the template and it is not locked
     * @param reason the words that say why it cannot be changed, or null
     * @param financialYearStartMonth the first month of the financial year as the organization has it now, 1 to 12
     */
    public record TemplateContextView(@NotNull String dimension, @NotNull String grain,
            @NotNull Boolean fromApplication, @NotNull Boolean locked, @NotNull Boolean canChange, String reason,
            @NotNull Integer financialYearStartMonth) {
    }

    /**
     * The context an author chooses for a template.
     *
     * @param dimension {@code NONE} or {@code PLANT}
     * @param grain {@code NONE}, {@code MONTH} or {@code YEAR}
     */
    public record ChangeContextRequest(
            @NotNull @Pattern(regexp = "NONE|PLANT") String dimension,
            @NotNull @Pattern(regexp = "NONE|MONTH|YEAR") String grain) {
    }
}
