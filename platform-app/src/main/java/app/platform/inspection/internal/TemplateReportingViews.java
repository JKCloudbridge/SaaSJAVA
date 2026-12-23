package app.platform.inspection.internal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * The shapes of the reporting details of a template's labels and of its Action plan rule (L1, ADR-0306). Public only so
 * that the API contract names them. A unit, a label and a number are the organization's data, so every shape prints
 * nothing when it is logged.
 */
public final class TemplateReportingViews {

    private static final String NUMBER = "-?[0-9]{1,13}(\\.[0-9]{1,6})?";

    private TemplateReportingViews() {
    }

    /**
     * One label of the Revision in use with what the template says about it for a report.
     *
     * @param labelId the permanent identifier
     * @param name the label's name
     * @param display what people read
     * @param kind {@code CELL}, {@code SERIES} or {@code LIST}
     * @param sheetKey the permanent key of the tab the label points into
     * @param unit a short text, or null
     * @param totalBy {@code SUM}, {@code AVERAGE}, {@code MIN}, {@code MAX} or {@code LATEST}, or null
     * @param better {@code UP} or {@code DOWN}, or null
     * @param targetLabelId another label of the template, or null
     * @param thresholdLow the lower threshold for the colours of a chart, as digits, or null
     * @param thresholdHigh the upper threshold, as digits, or null
     */
    public record LabelDetailView(@NotNull String labelId, @NotNull String name, @NotNull String display,
            @NotNull String kind, @NotNull String sheetKey, String unit, String totalBy, String better,
            String targetLabelId, String thresholdLow, String thresholdHigh) {

        /** Prints the identifier only. */
        @Override
        public String toString() {
            return "LabelDetailView[" + labelId + "]";
        }
    }

    /**
     * The Action plan rule of a template.
     *
     * @param chosen whether the template chose its rule or switched it off; false means it keeps the sheet's score
     *        marker and the application's limit, as it always has
     * @param enabled whether the rule is on
     * @param labelId the cell label that is the score, or null for the sheet's score marker
     * @param limit the template's own limit in percent points as digits, or null for the application's limit
     * @param applicationLimit the application's limit now, or null when it declares none
     * @param actionTemplateId the document that is the Action plan form, or null
     */
    public record ActionPlanRuleView(@NotNull Boolean chosen, @NotNull Boolean enabled, String labelId, String limit,
            Integer applicationLimit, UUID actionTemplateId) {

        /** Prints nothing. */
        @Override
        public String toString() {
            return "ActionPlanRuleView[redacted]";
        }
    }

    /**
     * The labels of a template with their details, and its Action plan rule.
     *
     * @param activeVersion the stored number of the version in use whose labels are listed, or 0 when none is in use
     * @param labels the labels of that version
     * @param rule the rule
     * @param canChange whether the caller may change the details and the rule: they may change the template
     */
    public record TemplateReportingView(@NotNull Integer activeVersion, @NotNull List<LabelDetailView> labels,
            @NotNull ActionPlanRuleView rule, @NotNull Boolean canChange) {
    }

    /**
     * The details of one label; every part may be left out, and a part left out is cleared.
     *
     * @param unit a short text of at most 20 characters
     * @param totalBy how to total the values of the label
     * @param better which way is better
     * @param targetLabelId another label of the same template
     * @param thresholdLow the lower threshold as digits
     * @param thresholdHigh the upper threshold as digits
     */
    public record ChangeLabelDetailRequest(
            @Size(max = 40) String unit,
            @Pattern(regexp = "SUM|AVERAGE|MIN|MAX|LATEST") String totalBy,
            @Pattern(regexp = "UP|DOWN") String better,
            @Pattern(regexp = "[a-z][a-z0-9]{7,19}") String targetLabelId,
            @Pattern(regexp = NUMBER) String thresholdLow,
            @Pattern(regexp = NUMBER) String thresholdHigh) {

        /** Prints nothing: a unit and a threshold are the organization's. */
        @Override
        public String toString() {
            return "ChangeLabelDetailRequest[redacted]";
        }
    }

    /**
     * The rule an author chooses.
     *
     * @param enabled whether an Action plan is needed by this rule; false switches it off
     * @param labelId the cell label that is the score; left out, the sheet's score marker
     * @param limit the limit in percent points as digits, 0 to 100; left out, the application's limit
     * @param actionTemplateId the document that is the Action plan form; left out, the one named stays
     */
    public record ChangeActionPlanRuleRequest(
            @NotNull Boolean enabled,
            @Pattern(regexp = "[a-z][a-z0-9]{7,19}") String labelId,
            @Pattern(regexp = "[0-9]{1,3}(\\.[0-9]{1,2})?") String limit,
            UUID actionTemplateId) {

        /** Prints nothing. */
        @Override
        public String toString() {
            return "ChangeActionPlanRuleRequest[redacted]";
        }
    }
}
