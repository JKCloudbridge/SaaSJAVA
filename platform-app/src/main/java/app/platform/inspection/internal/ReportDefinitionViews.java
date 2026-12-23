package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportQuery.ReportFilters;
import app.platform.inspection.internal.ReportQuery.ReportSort;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import java.time.Instant;
import java.util.List;

/**
 * What a saved dataset definition looks like going in and coming out (R1C, ADR-0309). The body is the closed shape of a
 * definition: data, never code and never SQL. Every label is a permanent identifier; every word that names a
 * dimension, a way of totalling or a scale is one of the engine's own and is described by the dataset of the template,
 * so no screen holds a list.
 *
 * <p>The name, the titles and the conditions are the organization's text: every record here prints a marker, so
 * nothing of it reaches a log even when a framework prints a request whole.
 */
public final class ReportDefinitionViews {

    private ReportDefinitionViews() {
    }

    /**
     * One measure of a definition: a label totalled in a way, at a scale. Its key is its position: {@code m0},
     * {@code m1}... in the order listed, the names the answer and the order use.
     *
     * @param label the permanent identifier of a label of the template (the first label of its chain)
     * @param part {@code VALUE} (the default) or {@code TARGET}
     * @param aggregate how to total, or null for the way the label's reporting details say
     * @param scale {@code 1} (the default) or {@code 100}; a count takes none
     * @param title the text a report shows for the measure, or null; at most 80 characters
     */
    public record ReportDefinitionMeasure(String label, String part, String aggregate, Integer scale, String title) {

        /** Prints a marker: a label or a title typed by a person is never printed. */
        @Override
        public String toString() {
            return "ReportDefinitionMeasure[redacted]";
        }
    }

    /**
     * One calculated measure of a definition (ADR-0310): a number worked out, for each group, from the totals of that
     * group with the sheet formulas' own closed formula language. Its key is its position: {@code c0}, {@code c1}...,
     * the name of its column in the answer. It is shown and never used to order the groups or to page.
     *
     * @param formula the formula, written with the totals by position: {@code @{m0}-@{m1}}, at most the bound of
     *        {@code platform.reports.max-formula-chars}; no code, no name, no range
     * @param title the text a report shows for the measure, or null; at most 80 characters
     */
    public record ReportDefinitionCalculated(String formula, String title) {

        /** Prints a marker: a formula and a title are text a person typed. */
        @Override
        public String toString() {
            return "ReportDefinitionCalculated[redacted]";
        }
    }

    /**
     * The choices a definition keeps.
     *
     * @param formatVersion {@code 1}
     * @param dimensions what a report starts grouping by (at most 3)
     * @param measures what a report starts totalling
     * @param calculated what a report works out from the totals of each group (at most 8); a definition made before
     *        calculated measures has none
     * @param conditions the standard conditions a report starts with; none means every one the engine's default gives
     * @param sort the starting order, at most two keys: a dimension or {@code m0}, {@code m1}...
     */
    public record ReportDefinitionBody(Integer formatVersion, List<String> dimensions,
            List<ReportDefinitionMeasure> measures, List<ReportDefinitionCalculated> calculated,
            ReportFilters conditions, List<ReportSort> sort) {

        /** Copies the lists; a missing list is empty and a missing condition is none. */
        public ReportDefinitionBody {
            dimensions = dimensions == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(dimensions));
            measures = measures == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(measures));
            calculated = calculated == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(calculated));
            sort = sort == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sort));
            conditions = conditions == null ? ReportFilters.NONE : conditions;
        }

        /** A definition with no calculated measure, as slice A wrote it. */
        ReportDefinitionBody(Integer formatVersion, List<String> dimensions,
                List<ReportDefinitionMeasure> measures, ReportFilters conditions, List<ReportSort> sort) {
            this(formatVersion, dimensions, measures, null, conditions, sort);
        }

        /** Prints a marker: the choices are the organization's. */
        @Override
        public String toString() {
            return "ReportDefinitionBody[redacted]";
        }
    }

    /**
     * What a person sends to make or change a definition.
     *
     * @param name the name, 1 to 80 characters, unique among what the person sees for the template
     * @param scope {@code PERSONAL} or {@code SHARED}
     * @param definition the choices
     * @param version the version read, required to change one and ignored to make one
     */
    public record ReportDefinitionRequest(String name, String scope, ReportDefinitionBody definition, Long version) {

        /** Prints a marker: a name is text a person typed. */
        @Override
        public String toString() {
            return "ReportDefinitionRequest[redacted]";
        }
    }

    /**
     * One reason a definition does not pass today's template.
     *
     * @param code the stable code of the engine's stages
     * @param place where, in the words of the definition ({@code definition.measures[0].label})
     * @param words the fixed sentence for the person
     */
    public record ReportDefinitionProblem(String code, String place, String words) {
    }

    /**
     * A saved definition as the person who asks sees it.
     *
     * @param id the identifier
     * @param templateId the template it is for
     * @param name the name
     * @param scope {@code PERSONAL} or {@code SHARED}
     * @param mine whether the person made it
     * @param definition the choices
     * @param status {@code OK}, or {@code BROKEN} when it no longer passes the stages for this person against the
     *        template as it is now (a broken definition is never run)
     * @param problems why it is broken, empty when it is not
     * @param missingLabels the keys ({@code m0}...) of the measures whose label the Revision in use no longer has; the
     *        values kept are still counted and a screen says "label missing"
     * @param version the version, which a change must carry
     * @param updatedAt when it last changed
     */
    public record ReportDefinitionView(String id, String templateId, String name, String scope, boolean mine,
            ReportDefinitionBody definition, String status, List<ReportDefinitionProblem> problems,
            List<String> missingLabels, long version, Instant updatedAt) {

        /** Copies the lists. */
        public ReportDefinitionView {
            problems = List.copyOf(problems);
            missingLabels = List.copyOf(missingLabels);
        }

        /** Prints the identifier only: the name and the choices are the organization's. */
        @Override
        public String toString() {
            return "ReportDefinitionView[" + id + " v" + version + "]";
        }
    }

    /**
     * What a person sends to run a definition: anything given replaces the same part of the definition for this run.
     * An empty list or a missing part leaves the definition's own.
     *
     * @param conditions conditions that replace the definition's, condition by condition
     * @param dimensions the grouping to use instead of the definition's
     * @param pageSize the page, or null for the default
     * @param cursor where the previous page ended, or null
     */
    public record ReportDefinitionRun(ReportFilters conditions, List<String> dimensions, Integer pageSize,
            String cursor) {

        /** Copies the list. */
        public ReportDefinitionRun {
            dimensions = dimensions == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(dimensions));
        }

        /** Prints a marker: conditions and a cursor are never printed. */
        @Override
        public String toString() {
            return "ReportDefinitionRun[redacted]";
        }
    }

    /**
     * The answer of a definition run.
     *
     * @param result the table, as a question written out would give it
     * @param missingLabels the keys ({@code m0}...) of the measures whose label is gone from the Revision in use
     */
    public record ReportDefinitionRunView(ReportResultView result, List<String> missingLabels) {

        /** Copies the list. */
        public ReportDefinitionRunView {
            missingLabels = List.copyOf(missingLabels);
        }
    }
}
