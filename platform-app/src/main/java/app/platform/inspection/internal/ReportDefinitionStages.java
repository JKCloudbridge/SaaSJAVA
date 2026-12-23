package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionBody;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionCalculated;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionMeasure;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRun;
import app.platform.inspection.internal.ReportQuery.ReportFilters;
import app.platform.inspection.internal.ReportQuery.ReportMeasure;
import app.platform.inspection.internal.ReportQuery.ReportSort;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platform.sheets.MeasureFormulas;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * What a saved definition must be before the stages of a question look at it (R1C, ADR-0309): the shape of the
 * definition itself (its name, scope, format and the titles of its measures), and the way it becomes a question. A
 * definition then passes exactly the stages of a question ({@link ReportStages}: shape, fields with the person's
 * rights, operators and values), against the template as it is now, so there is no second set of rules to drift.
 *
 * <p>Every refusal is a stable code and fixed words, and a word that is not the engine's own is never repeated back, so
 * a typed name or title can reach no answer, log or audit record. Pure: no database, no setting, no clock.
 */
final class ReportDefinitionStages {

    /** The shape of a definition's own parts, in order; a test holds the corpus to this list. */
    static final List<String> STAGES = List.of("definition shape", "shape", "fields", "operators and values");

    /** The one format a definition is written in. */
    static final int FORMAT = 1;

    private static final int MOST_CHARS = 80;
    private static final Pattern FILTERS_PLACE = Pattern.compile("^filters(.*)$");
    private static final Pattern CALCULATED = Pattern.compile("c[0-9]{1,2}");

    private ReportDefinitionStages() {
    }

    /**
     * The problems of the definition's own parts; empty when the name, scope, format, titles and calculated measures
     * are acceptable. A formula is checked by the formula calculator of the sheets module and nothing else: its
     * refusal carries that module's own stable code and fixed words, which repeat nothing typed.
     */
    static List<Refusal> shape(String name, String scope, ReportDefinitionBody body, ReportProperties limits,
            MeasureFormulas formulas) {
        List<Refusal> problems = new ArrayList<>();
        if (!plain(name == null ? null : name.strip())) {
            problems.add(new Refusal("bad_name", "name", "Give the definition a name of 1 to " + MOST_CHARS
                    + " characters."));
        }
        if (!"PERSONAL".equals(scope) && !"SHARED".equals(scope)) {
            problems.add(new Refusal("bad_scope", "scope", "Choose PERSONAL or SHARED."));
        }
        if (body == null) {
            problems.add(new Refusal("definition_missing", "definition", "Send the choices of the definition."));
            return problems;
        }
        if (body.formatVersion() == null || body.formatVersion() != FORMAT) {
            problems.add(new Refusal("definition_format", "definition.formatVersion",
                    "The format of a definition is " + FORMAT + "."));
        }
        for (int index = 0; index < body.measures().size(); index++) {
            ReportDefinitionMeasure measure = body.measures().get(index);
            if (measure == null) {
                problems.add(new Refusal("measure_missing", "definition.measures[" + index + "]",
                        "A measure is not empty."));
            } else if (measure.title() != null && (!plain(measure.title()) || !measure.title().equals(
                    measure.title().strip()))) {
                problems.add(new Refusal("bad_title", "definition.measures[" + index + "].title",
                        "A title is 1 to " + MOST_CHARS + " characters with no space at either end."));
            }
        }
        for (int index = 0; index < body.sort().size(); index++) {
            ReportSort key = body.sort().get(index);
            if (key == null) {
                problems.add(new Refusal("sort_missing", "definition.sort[" + index + "]", "A key is not empty."));
            } else if (key.key() != null && CALCULATED.matcher(key.key()).matches()) {
                problems.add(new Refusal("sort_calculated", "definition.sort[" + index + "]",
                        "A calculated measure is shown, not used to order the groups."));
            }
        }
        if (body.calculated().size() > limits.maxCalculated()) {
            problems.add(new Refusal("too_many_calculated", "definition.calculated",
                    "At most " + limits.maxCalculated() + " calculated measures."));
        }
        for (int index = 0; index < body.calculated().size(); index++) {
            ReportDefinitionCalculated calculated = body.calculated().get(index);
            String place = "definition.calculated[" + index + "]";
            if (calculated == null) {
                problems.add(new Refusal("calculated_missing", place, "A calculated measure is not empty."));
                continue;
            }
            if (calculated.title() != null && (!plain(calculated.title())
                    || !calculated.title().equals(calculated.title().strip()))) {
                problems.add(new Refusal("bad_title", place + ".title",
                        "A title is 1 to " + MOST_CHARS + " characters with no space at either end."));
            }
            try {
                formulas.compile(calculated.formula(), body.measures().size(), limits.formulaLimits());
            } catch (MeasureFormulas.Refused refused) {
                problems.add(new Refusal(refused.code(), place + ".formula", refused.words()));
            }
        }
        if (body.dimensions().contains(null)) {
            problems.add(new Refusal("dimension_missing", "definition.dimensions", "A dimension is not empty."));
        }
        return problems;
    }

    /** A text of 1 to 80 characters with no control character. */
    private static boolean plain(String text) {
        return text != null && !text.isEmpty() && text.length() <= MOST_CHARS
                && text.chars().noneMatch(Character::isISOControl);
    }

    /** The question a definition stands for, as it is written out. */
    static ReportQuery query(ReportDefinitionBody body) {
        return query(body, null);
    }

    /**
     * The question a definition stands for when it is run with the given parts replaced: a condition the run names
     * replaces the definition's, a grouping the run names replaces the definition's (the order then keeps only the
     * keys that still exist), the page and the place to continue from come from the run.
     */
    static ReportQuery query(ReportDefinitionBody body, ReportDefinitionRun run) {
        List<String> dimensions = run != null && !run.dimensions().isEmpty() ? run.dimensions() : body.dimensions();
        List<ReportSort> sort = body.sort();
        if (run != null && !run.dimensions().isEmpty()) {
            sort = sort.stream().filter(key -> key.key() != null
                    && (key.key().matches("m[0-9]{1,2}") || run.dimensions().contains(key.key()))).toList();
        }
        List<ReportMeasure> measures = body.measures().stream().map(measure -> new ReportMeasure(measure.label(),
                measure.part(), measure.aggregate(), measure.scale())).toList();
        return new ReportQuery("TOTALS", dimensions, measures,
                run == null ? body.conditions() : merge(body.conditions(), run.conditions()), sort,
                run == null ? null : run.pageSize(), run == null ? null : run.cursor());
    }

    /** The conditions of a definition with those a run names laid over them, condition by condition. */
    static ReportFilters merge(ReportFilters base, ReportFilters over) {
        if (over == null) {
            return base;
        }
        return new ReportFilters(
                over.plants().isEmpty() ? base.plants() : over.plants(),
                over.fromMonth() != null ? over.fromMonth() : base.fromMonth(),
                over.toMonth() != null ? over.toMonth() : base.toMonth(),
                over.financialYears().isEmpty() ? base.financialYears() : over.financialYears(),
                over.labels().isEmpty() ? base.labels() : over.labels(),
                over.revisions().isEmpty() ? base.revisions() : over.revisions(),
                over.points().isEmpty() ? base.points() : over.points(),
                over.statuses().isEmpty() ? base.statuses() : over.statuses(),
                over.valueFrom() != null ? over.valueFrom() : base.valueFrom(),
                over.valueTo() != null ? over.valueTo() : base.valueTo());
    }

    /**
     * The place of a problem in the words of the definition: {@code measures[0].label} of a question is
     * {@code definition.measures[0].label}, and {@code filters.plants[0]} is {@code definition.conditions.plants[0]}.
     * The page and the place to continue from belong to the run, not the definition, and keep their own names.
     */
    static String place(String questionPlace) {
        if ("cursor".equals(questionPlace) || "pageSize".equals(questionPlace) || "kind".equals(questionPlace)) {
            return questionPlace;
        }
        var filters = FILTERS_PLACE.matcher(questionPlace);
        if (filters.matches()) {
            return "definition.conditions" + filters.group(1);
        }
        return "definition." + questionPlace;
    }

    /** The problems of the engine's stages in the words of the definition. */
    static List<Refusal> inDefinitionWords(List<Refusal> problems) {
        return problems.stream().map(problem -> new Refusal(problem.code(), place(problem.place()),
                problem.words())).toList();
    }
}
