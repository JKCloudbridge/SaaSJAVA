package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportQuery.ReportFilters;
import app.platform.inspection.internal.ReportQuery.ReportSort;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import app.platformapi.QueryFilterNode;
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
     * What a definition stands on (R2, ADR-0315).
     *
     * @param kind {@code TEMPLATE} (the values the labels of one template keep: the template is named beside the
     *        definition, not in it), {@code OBJECT} (the records of one object), {@code APPROVAL} (the approval
     *        requests of one object) or {@code SYSTEM} (a table a system dataset of the platform works out, R4: a
     *        shipped
     *        report and a report a person builds may stand on one); missing means {@code TEMPLATE}, as every definition
     *        made before R2
     * @param object the API name of the object of an {@code OBJECT} or {@code APPROVAL} definition, the name of the
     *        system dataset of a {@code SYSTEM} one; none for a template
     */
    public record ReportDefinitionDataset(String kind, String object) {

        /** The dataset of a definition made before R2: one template. */
        static final ReportDefinitionDataset TEMPLATE = new ReportDefinitionDataset("TEMPLATE", null);

        /** Prints the kind only: an object's name is the organization's. */
        @Override
        public String toString() {
            return "ReportDefinitionDataset[" + kind + "]";
        }
    }

    /**
     * The question of an {@code OBJECT} definition: the grouping of the record store in the words of the API
     * (R1D, ADR-0312), without the page and the place to continue from, which belong to a run.
     *
     * @param filter the conditions, as for a list of records, or null
     * @param keys one to three fields to group by
     * @param totals one to eight totals
     * @param order up to three terms; the keys not named follow
     */
    public record ReportDefinitionObjectQuestion(app.platformapi.QueryFilterNode filter,
            List<ObjectReportViews.ObjectReportKeyRequest> keys,
            List<ObjectReportViews.ObjectReportTotalRequest> totals,
            List<ObjectReportViews.ObjectReportOrderRequest> order) {

        /** Copies the lists. */
        public ReportDefinitionObjectQuestion {
            keys = keys == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(keys));
            totals = totals == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(totals));
            order = order == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(order));
        }

        /** Prints a marker: a filter value is the organization's. */
        @Override
        public String toString() {
            return "ReportDefinitionObjectQuestion[redacted]";
        }
    }

    /**
     * The question of an {@code APPROVAL} definition (R1D, ADR-0313).
     *
     * @param statuses only requests in these states, or none for all
     * @param keys what to group by, none for one row
     * @param totals at least one
     */
    public record ReportDefinitionApprovalQuestion(List<String> statuses, List<String> keys, List<String> totals) {

        /** Copies the lists. */
        public ReportDefinitionApprovalQuestion {
            statuses = statuses == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(statuses));
            keys = keys == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(keys));
            totals = totals == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(totals));
        }

        /** Prints a marker. */
        @Override
        public String toString() {
            return "ReportDefinitionApprovalQuestion[redacted]";
        }
    }

    /**
     * The question of a {@code SYSTEM} definition (R4, ADR-0318): which table of a system dataset the report shows. A
     * system dataset is code of the platform that works its numbers out from the records the person may read, so a
     * report
     * on one adds no rule of who may see a record: a solution's shipped report and a report a person builds both ask
     * it for the person who runs them.
     *
     * @param table the permanent key of one table of the dataset, such as {@code PLANTS_SENT}
     */
    public record ReportDefinitionSystemQuestion(String table) {
    }

    /**
     * How a definition is drawn (R2, ADR-0314): our own closed description of a chart, never a library's options. Every
     * column is named as the answer names it ({@code PLANT}, {@code m0}, {@code c0}, {@code k0}, {@code t0}, a key of
     * the approval dataset). A colour is a token number 1 to 6, never a colour. Every text is data, drawn as text.
     *
     * @param kind a key of the registry {@code GET /api/v1/reports/chart-kinds}
     * @param title the title, or null
     * @param subtitle a line under the title, or null
     * @param xTitle the text under the axis, or null
     * @param yTitle the text beside the values, or null
     * @param axis the dimension column on the axis, for the kinds that have one
     * @param split the dimension column whose values make the series, or null
     * @param bars the total columns drawn as bars
     * @param lines the total columns drawn as lines
     * @param target the total column drawn as the target line
     * @param value the total column a number tile shows
     * @param colours the token number (1 to 6) of a total column; a column not named takes the next free one
     * @param decimals how many decimals the labels at the marks show (0 to 4), or null for the digits as they are; the
     *        tooltip and the table always show the digits the server sent
     * @param compare the total column a number tile compares its value with (the earlier month, R4), or null
     * @param whole the total column a number tile says it is "of" (R4), or null
     * @param extra the total column a number tile adds as a second figure (R4), or null
     * @param bands the plain numbers, each higher than the one before, at which a heat map changes colour (at most
     *        three: below the first is the worst colour); none for another kind or for one colour scale
     * @param mark the dimension column whose value a heat map writes in the cell under the number (such as the state of
     *        an Action plan), or null
     * @param titles the words a person gave to columns of the report (B2, "Rename"), by the column's name as the
     *        chart names it; a column with none is read by its own name; none for a report that renames nothing
     */
    public record ReportDefinitionChart(String kind, String title, String subtitle, String xTitle, String yTitle,
            String axis, String split, List<String> bars, List<String> lines, String target, String value,
            java.util.Map<String, Integer> colours, Integer decimals, String compare, String whole, String extra,
            List<String> bands, String mark, java.util.Map<String, String> titles) {

        /** Copies the lists and the map; a missing one is empty. */
        public ReportDefinitionChart {
            bars = bars == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(bars));
            lines = lines == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(lines));
            colours = colours == null ? java.util.Map.of() : java.util.Collections.unmodifiableMap(
                    new java.util.LinkedHashMap<>(colours));
            bands = bands == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(bands));
            titles = titles == null ? java.util.Map.of() : java.util.Collections.unmodifiableMap(
                    new java.util.LinkedHashMap<>(titles));
        }

        /** A chart that renames no column, as every chart was described before B2. */
        public ReportDefinitionChart(String kind, String title, String subtitle, String xTitle, String yTitle,
                String axis, String split, List<String> bars, List<String> lines, String target, String value,
                java.util.Map<String, Integer> colours, Integer decimals, String compare, String whole,
                String extra, List<String> bands, String mark) {
            this(kind, title, subtitle, xTitle, yTitle, axis, split, bars, lines, target, value, colours, decimals,
                    compare, whole, extra, bands, mark, null);
        }

        /** A chart with no mark, as every chart was described before the heat map had one. */
        public ReportDefinitionChart(String kind, String title, String subtitle, String xTitle, String yTitle,
                String axis, String split, List<String> bars, List<String> lines, String target, String value,
                java.util.Map<String, Integer> colours, Integer decimals, String compare, String whole,
                String extra, List<String> bands) {
            this(kind, title, subtitle, xTitle, yTitle, axis, split, bars, lines, target, value, colours, decimals,
                    compare, whole, extra, bands, null);
        }

        /** A chart with no bands, as every chart was described before the heat map. */
        public ReportDefinitionChart(String kind, String title, String subtitle, String xTitle, String yTitle,
                String axis, String split, List<String> bars, List<String> lines, String target, String value,
                java.util.Map<String, Integer> colours, Integer decimals, String compare, String whole,
                String extra) {
            this(kind, title, subtitle, xTitle, yTitle, axis, split, bars, lines, target, value, colours, decimals,
                    compare, whole, extra, null, null);
        }

        /** A chart with no comparison, whole or second figure, as every chart was described before R4. */
        public ReportDefinitionChart(String kind, String title, String subtitle, String xTitle, String yTitle,
                String axis, String split, List<String> bars, List<String> lines, String target, String value,
                java.util.Map<String, Integer> colours, Integer decimals) {
            this(kind, title, subtitle, xTitle, yTitle, axis, split, bars, lines, target, value, colours, decimals,
                    null, null, null, null, null);
        }

        /** Prints the kind only: the texts are the organization's. */
        @Override
        public String toString() {
            return "ReportDefinitionChart[" + kind + "]";
        }
    }

    /**
     * A second template added to a template report (Data Structuring): its totals are matched to the first template's
     * groups on the plant and the month and shown beside them as {@code j0}, {@code j1}... The match is fixed to those
     * two keys, so a group of the first template has at most one value of each added total.
     *
     * @param templateId the added template, a UUID
     * @param measures what to total in it (at least one, at most four), in the words of a measure of a report
     * @param words {@code true} adds the word that stands with the plan of each plant and month (a dimension named
     *        {@code PLAN}: "Plan owed", "Plan submitted"...), judged as the plant board judges it; missing means no
     */
    public record ReportDefinitionJoin(String templateId, List<ReportDefinitionMeasure> measures, Boolean words) {

        /** A join that brings totals only. */
        public ReportDefinitionJoin(String templateId, List<ReportDefinitionMeasure> measures) {
            this(templateId, measures, null);
        }

        /** Whether the word of the plan is asked for. */
        boolean wordsAsked() {
            return Boolean.TRUE.equals(words);
        }

        /** Copies the list; a missing list is empty. */
        public ReportDefinitionJoin {
            measures = measures == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(measures));
        }

        /** Prints a marker: the choices are the organization's. */
        @Override
        public String toString() {
            return "ReportDefinitionJoin[redacted]";
        }
    }

    /**
     * The choices a definition keeps.
     *
     * @param formatVersion {@code 1}
     * @param dimensions what a report starts grouping by (at most 3); a {@code TEMPLATE} definition only
     * @param measures what a report starts totalling; a {@code TEMPLATE} definition only
     * @param calculated what a report works out from the totals of each group (at most 8); a definition made before
     *        calculated measures has none; a {@code TEMPLATE} definition only
     * @param conditions the standard conditions a report starts with; none means every one the engine's default gives
     * @param sort the starting order, at most two keys: a dimension or {@code m0}, {@code m1}...
     * @param dataset what the definition stands on; missing means one template
     * @param objectQuestion the question of an {@code OBJECT} definition, none for another
     * @param approvalQuestion the question of an {@code APPROVAL} definition, none for another
     * @param chart how it is drawn, or none for a report that is only a table
     * @param systemQuestion the question of a {@code SYSTEM} definition, none for another
     * @param join a second template matched to the first on plant and month, none for a report on one template; a
     *        {@code TEMPLATE} definition only
     */
    public record ReportDefinitionBody(Integer formatVersion, List<String> dimensions,
            List<ReportDefinitionMeasure> measures, List<ReportDefinitionCalculated> calculated,
            ReportFilters conditions, List<ReportSort> sort, ReportDefinitionDataset dataset,
            ReportDefinitionObjectQuestion objectQuestion, ReportDefinitionApprovalQuestion approvalQuestion,
            ReportDefinitionChart chart, ReportDefinitionSystemQuestion systemQuestion, ReportDefinitionJoin join) {

        /** Copies the lists; a missing list is empty, a missing condition is none and a missing dataset a template. */
        public ReportDefinitionBody {
            dimensions = dimensions == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(dimensions));
            measures = measures == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(measures));
            calculated = calculated == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(calculated));
            sort = sort == null ? List.of() : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sort));
            conditions = conditions == null ? ReportFilters.NONE : conditions;
            dataset = dataset == null ? ReportDefinitionDataset.TEMPLATE : dataset;
        }

        /** A definition with no join, as every definition was written before Data Structuring. */
        ReportDefinitionBody(Integer formatVersion, List<String> dimensions, List<ReportDefinitionMeasure> measures,
                List<ReportDefinitionCalculated> calculated, ReportFilters conditions, List<ReportSort> sort,
                ReportDefinitionDataset dataset, ReportDefinitionObjectQuestion objectQuestion,
                ReportDefinitionApprovalQuestion approvalQuestion, ReportDefinitionChart chart,
                ReportDefinitionSystemQuestion systemQuestion) {
            this(formatVersion, dimensions, measures, calculated, conditions, sort, dataset, objectQuestion,
                    approvalQuestion, chart, systemQuestion, null);
        }

        /** A definition with no system question, as every definition was written before R4. */
        ReportDefinitionBody(Integer formatVersion, List<String> dimensions, List<ReportDefinitionMeasure> measures,
                List<ReportDefinitionCalculated> calculated, ReportFilters conditions, List<ReportSort> sort,
                ReportDefinitionDataset dataset, ReportDefinitionObjectQuestion objectQuestion,
                ReportDefinitionApprovalQuestion approvalQuestion, ReportDefinitionChart chart) {
            this(formatVersion, dimensions, measures, calculated, conditions, sort, dataset, objectQuestion,
                    approvalQuestion, chart, null);
        }

        /** A template definition with no dataset, question or chart part, as R1C wrote it. */
        ReportDefinitionBody(Integer formatVersion, List<String> dimensions, List<ReportDefinitionMeasure> measures,
                List<ReportDefinitionCalculated> calculated, ReportFilters conditions, List<ReportSort> sort) {
            this(formatVersion, dimensions, measures, calculated, conditions, sort, null, null, null, null, null);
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
     * @param shipped whether a solution ships the report (R4): it is read only for everyone, runs for the person who
     *        looks like any report, and exists for an organization only while it has the solution
     */
    public record ReportDefinitionView(String id, String templateId, String name, String scope, boolean mine,
            ReportDefinitionBody definition, String status, List<ReportDefinitionProblem> problems,
            List<String> missingLabels, long version, Instant updatedAt, boolean shipped) {

        /** Copies the lists. */
        public ReportDefinitionView {
            problems = List.copyOf(problems);
            missingLabels = List.copyOf(missingLabels);
        }

        /** A report a person made. */
        public ReportDefinitionView(String id, String templateId, String name, String scope, boolean mine,
                ReportDefinitionBody definition, String status, List<ReportDefinitionProblem> problems,
                List<String> missingLabels, long version, Instant updatedAt) {
            this(id, templateId, name, scope, mine, definition, status, problems, missingLabels, version, updatedAt,
                    false);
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
     * @param narrowing what a dashboard adds to the report's own conditions for this run (R3, ADR-0316), or none
     */
    public record ReportDefinitionRun(ReportFilters conditions, List<String> dimensions, Integer pageSize,
            String cursor, ReportNarrowing narrowing) {

        /** Copies the list. */
        public ReportDefinitionRun {
            dimensions = dimensions == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(dimensions));
        }

        /** A run that asks no narrowing, as before R3. */
        public ReportDefinitionRun(ReportFilters conditions, List<String> dimensions, Integer pageSize,
                String cursor) {
            this(conditions, dimensions, pageSize, cursor, null);
        }

        /** Prints a marker: conditions and a cursor are never printed. */
        @Override
        public String toString() {
            return "ReportDefinitionRun[redacted]";
        }
    }

    /**
     * What a dashboard adds to a report for one run (R3, ADR-0316): the plants and the months its filters name. It
     * <strong>adds</strong> to the report's own conditions and never replaces them: the report keeps what it was
     * made to count, and a plant or month outside it stays outside. The server judges it with the same stages as any
     * condition. A part that is missing is not asked.
     *
     * @param plants the plants (codes), or empty for no plant filter
     * @param fromMonth the first month, {@code yyyy-MM}, or null
     * @param toMonth the last month, {@code yyyy-MM}, or null
     * @param forms the documents (identifiers) whose fill-ins count, or empty for no document filter (R4)
     * @param choices the single picks of the filters that offer a list and take one value (a period of days, a
     *        location, a department; R4): the filter and its one code; a filter that is not named is not asked
     */
    public record ReportNarrowing(List<String> plants, String fromMonth, String toMonth, List<String> forms,
            java.util.Map<String, List<String>> choices) {

        /** Copies the lists. */
        public ReportNarrowing {
            plants = plants == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(plants));
            forms = forms == null ? List.of() : java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(forms));
            java.util.Map<String, List<String>> copy = new java.util.TreeMap<>();
            if (choices != null) {
                choices.forEach((key, codes) -> copy.put(key, codes == null ? List.of()
                        : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(codes))));
            }
            choices = java.util.Collections.unmodifiableMap(copy);
        }

        /** A narrowing that names no single pick, as before the Quality dashboard. */
        public ReportNarrowing(List<String> plants, String fromMonth, String toMonth, List<String> forms) {
            this(plants, fromMonth, toMonth, forms, null);
        }

        /** A narrowing that names no document, as before R4. */
        public ReportNarrowing(List<String> plants, String fromMonth, String toMonth) {
            this(plants, fromMonth, toMonth, null, null);
        }

        /** The one code chosen for a filter, or null when it is not asked. */
        public String choice(String filter) {
            List<String> codes = choices.get(filter);
            return codes == null || codes.isEmpty() ? null : codes.get(0);
        }

        /** Prints a marker: a plant and a month are the organization's data. */
        @Override
        public String toString() {
            return "ReportNarrowing[redacted]";
        }
    }

    /**
     * What a dashboard filter did to one run, so a screen can say it in words and decides nothing (R3, ADR-0316).
     *
     * @param applied the filters that narrowed this answer: {@code PLANT}, {@code PERIOD}, {@code FORM}, or a single
     *        pick such as {@code WINDOW}
     * @param notApplied the filters asked for that this report cannot be narrowed by (its dataset has no such
     *        dimension, or the person may not read it): the answer is not narrowed by them, and a screen says so
     * @param noData whether the filter leaves nothing in common with the report's own conditions (a plant the report
     *        excludes, months outside its months): the table is empty, which is not "every plant"
     */
    public record ReportNarrowed(List<String> applied, List<String> notApplied, boolean noData) {

        /** No filter was asked. */
        static final ReportNarrowed NONE = new ReportNarrowed(List.of(), List.of(), false);

        /** Copies the lists. */
        public ReportNarrowed {
            applied = List.copyOf(applied);
            notApplied = List.copyOf(notApplied);
        }
    }

    /**
     * The answer of a definition run.
     *
     * @param result the table, as a question written out would give it
     * @param missingLabels the keys ({@code m0}...) of the measures whose label is gone from the Revision in use
     * @param narrowed what the dashboard filters did to this answer (nothing, when none was asked)
     * @param opens for each row, the filter of the object's list that shows exactly its records (AP6, ADR-0338), a
     *        null entry meaning every record; null when no list can be opened
     */
    public record ReportDefinitionRunView(ReportResultView result, List<String> missingLabels,
            ReportNarrowed narrowed, List<QueryFilterNode> opens) {

        /** Copies the lists; a missing narrowing is none. */
        public ReportDefinitionRunView {
            missingLabels = List.copyOf(missingLabels);
            narrowed = narrowed == null ? ReportNarrowed.NONE : narrowed;
            opens = opens == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(opens));
        }

        /** An answer no list is opened from. */
        public ReportDefinitionRunView(ReportResultView result, List<String> missingLabels,
                ReportNarrowed narrowed) {
            this(result, missingLabels, narrowed, null);
        }

        /** An answer no dashboard filter touched. */
        public ReportDefinitionRunView(ReportResultView result, List<String> missingLabels) {
            this(result, missingLabels, null, null);
        }
    }

    /**
     * What a person sends to look at a report that is not saved (R2, ADR-0315): the choices a builder is holding, and
     * the same replacements a run takes. It is run by the very code a saved definition is, for the person who asks.
     *
     * @param templateId the template of a {@code TEMPLATE} definition; none for another kind
     * @param definition the choices, in the shape a saved definition has
     * @param run replaces conditions or grouping for this look, and carries the page and the place to continue from
     */
    public record ReportDefinitionPreviewRequest(java.util.UUID templateId, ReportDefinitionBody definition,
            ReportDefinitionRun run) {

        /** Prints a marker: the choices are the organization's. */
        @Override
        public String toString() {
            return "ReportDefinitionPreviewRequest[redacted]";
        }
    }

    /**
     * One kind of chart a report can be drawn as (R2, ADR-0314): what it needs, so a screen holds no list.
     *
     * @param key the key a chart description names
     * @param label what people read
     * @param minDimensions the fewest dimension columns a question needs for this kind
     * @param maxDimensions the most
     * @param minMeasures the fewest total columns (calculated ones included)
     * @param maxMeasures the most
     * @param roles which parts of the description the kind uses, from {@code AXIS}, {@code SPLIT}, {@code BARS},
     *        {@code LINES}, {@code TARGET}, {@code VALUE}
     * @param family the key of the section of the chart list the kind is shown under, one of the registry's families
     */
    public record ReportChartKindView(String key, String label, int minDimensions, int maxDimensions, int minMeasures,
            int maxMeasures, List<String> roles, String family) {

        /** Copies the list. */
        public ReportChartKindView {
            roles = List.copyOf(roles);
        }
    }

    /**
     * One section of the chart list (owner, 2026-12-28): a key and the words for its heading. A section may hold no
     * kind yet, and a screen still shows it.
     *
     * @param key the key a kind names as its family
     * @param label what people read
     */
    public record ReportChartFamilyView(String key, String label) {
    }

    /**
     * The registry of chart kinds with the bounds of a description.
     *
     * @param kinds every kind, in the order a gallery shows them
     * @param maxTextChars the most characters of a title or an axis text
     * @param seriesColours how many series colours there are; a seventh series is not drawn
     * @param maxDecimals the most decimals of a label at a mark
     * @param families the sections of the chart list in the order to show them, empty ones included
     */
    public record ReportChartKindsView(List<ReportChartKindView> kinds, int maxTextChars, int seriesColours,
            int maxDecimals, List<ReportChartFamilyView> families) {

        /** Copies the lists. */
        public ReportChartKindsView {
            kinds = List.copyOf(kinds);
            families = families == null ? List.of() : List.copyOf(families);
        }
    }
}
