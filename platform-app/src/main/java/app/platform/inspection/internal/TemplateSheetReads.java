package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.data.QueriedRecord;
import app.platform.data.QueryFilter;
import app.platform.data.QuerySort;
import app.platform.data.RecordQuery;
import app.platform.data.Records;
import app.platform.inspection.internal.ReferenceMatching.Plan;
import app.platform.inspection.internal.TemplateContext.Grain;
import app.platform.security.Decisions;
import app.platform.security.ObjectAccess;
import app.platform.security.ObjectAction;
import app.platform.sharedkernel.solution.OtherSheetReads;
import app.platform.sheets.FillContext;
import app.platform.sheets.FillLifecycle;
import app.platform.sheets.SheetLifecycle;
import app.platform.tenant.TenantContexts;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The module's answer to "which fill-in of another template does this reference mean, and may this person read it?"
 * (X1, ADR-0322), and to "is this reference of a draft right?". The sheets module asks both through the shared-kernel
 * contract {@link OtherSheetReads} and knows no template, number or plant.
 *
 * <p><strong>Who may read a fill-in is the record store's own rule, never a second one here.</strong> The matching
 * fill-ins are found with {@code Records.query} as the person of the thread, so a person gets a match exactly when
 * their
 * own list of fill-ins would show it; a person who cannot read the fields the question needs, or the fill-in object,
 * gets the same answer as for a fill-in that does not exist. Which template a reference names and whether its context
 * has a plant are the platform's facts and are read without a person (a plant head who fills a template need not read
 * the template that figure comes from).
 *
 * <p>Nothing in a request or an answer is logged, audited or put in an event: a plant, a period, a number and a
 * template are the organization's. Every refusal is a stable key with fixed words that repeat nothing typed.
 */
@Component
class TemplateSheetReads implements OtherSheetReads {

    static final String OWN_TEMPLATE = "reference_own_template";
    static final String UNKNOWN_TEMPLATE = "reference_template";
    static final String NOT_IN_USE = "reference_not_in_use";
    static final String UNKNOWN_TAB = "reference_tab";
    static final String UNKNOWN_CELL = "reference_cell";
    static final String NEEDS_PLANT = "reference_plant";
    static final String CHOOSE_PERIOD = "reference_choose_period";
    static final String CHOICE_NOT_USED = "reference_choice_not_used";
    static final String NEEDS_AXIS = "reference_column_axis";
    static final String NEEDS_TOTALLING = "reference_year_total";
    static final String CYCLE = "reference_cycle";
    static final String CHAIN = "reference_chain";

    private static final Map<String, String> WORDS = Map.ofEntries(
            Map.entry(OWN_TEMPLATE, "A template cannot read itself through its number. Use the name of the tab "
                    + "instead."),
            Map.entry(UNKNOWN_TEMPLATE, "No template with this number is available to you. A template has a "
                    + "number only after its first approval, so a draft cannot be read."),
            Map.entry(NOT_IN_USE, "This template has no Revision in use yet, so none of its cells can be read."),
            Map.entry(UNKNOWN_TAB, "This template has no tab with that name in its Revision in use."),
            Map.entry(UNKNOWN_CELL, "This template has no such cell in its Revision in use."),
            Map.entry(NEEDS_PLANT, "This template has no plant, so it cannot read a template that is filled in "
                    + "for each plant."),
            Map.entry(CHOOSE_PERIOD, "The two templates are kept for different periods. Choose the month with column, "
                    + "month=N or year."),
            Map.entry(CHOICE_NOT_USED, "A choice of month applies only when a yearly template reads a monthly one."),
            Map.entry(NEEDS_AXIS, "The choice column needs this cell to stand in a row or column of months."),
            Map.entry(NEEDS_TOTALLING, "The choice year needs the cell that is read to carry a label with a way "
                    + "of totalling."),
            Map.entry(CYCLE, "A template that reads this one is read by it in turn, which would be a loop."),
            Map.entry(CHAIN, "Templates would read one another in a chain longer than the allowed number."));

    private static final int MOST_PER_QUESTION = 24;

    private final RecordSets sets;
    private final Records records;
    private final BackgroundRecords background;
    private final TemplateContexts templateContexts;
    private final TemplateNumbers numbers;
    private final FillLifecycle fills;
    private final SheetLifecycle sheets;
    private final LabelDetailStore details;
    private final Decisions decisions;
    private final TenantContexts contexts;
    private final TemplateReadGraph graph;

    TemplateSheetReads(RecordSets sets, Records records, BackgroundRecords background,
            TemplateContexts templateContexts, TemplateNumbers numbers, FillLifecycle fills, SheetLifecycle sheets,
            LabelDetailStore details, Decisions decisions, TenantContexts contexts, TemplateReadGraph graph) {
        this.graph = graph;
        this.sets = sets;
        this.records = records;
        this.background = background;
        this.templateContexts = templateContexts;
        this.numbers = numbers;
        this.fills = fills;
        this.sheets = sheets;
        this.details = details;
        this.decisions = decisions;
        this.contexts = contexts;
    }

    @Override
    public boolean serves(String fillObject) {
        return sets.ofFill(fillObject).isPresent();
    }

    @Override
    public boolean servesOwner(String ownerObject) {
        return sets.ofTemplate(ownerObject).isPresent();
    }

    // ---- which fill-in ----

    @Override
    public List<Found> find(Target target, List<Want> wants) {
        Optional<RecordSet> set = sets.ofFill(target.fillObject());
        List<Found> out = new ArrayList<>();
        for (Want want : wants) {
            out.add(set.isEmpty() ? Found.none(want.key()) : one(set.get(), target, want));
        }
        return out;
    }

    private Found one(RecordSet set, Target target, Want want) {
        Optional<DataRecord> template = background.find(set.template(), want.sourceOwner());
        if (template.isEmpty()) {
            return Found.none(want.key());
        }
        TemplateContext source = templateContexts.effective(template.get().fields().get(Templates.APPLICATION),
                want.sourceOwner());
        Plan plan = ReferenceMatching.plan(target.period(), target.periodStartMonth(), target.dimension() != null,
                source.grain(), source.asksForPlant(), templateContexts.financialYearStart(), want.period(),
                want.month(), want.monthPosition());
        if (plan.outcome() != Outcome.FOUND) {
            return new Found(want.key(), plan.outcome(), null, List.of(), null);
        }
        if (!mayAsk(set, want, plan)) {
            return Found.none(want.key());
        }
        String totalling = null;
        if (plan.total()) {
            totalling = totalling(set, want);
            if (totalling == null) {
                return Found.none(want.key());
            }
        }
        List<DataRecord> candidates = candidates(set, target, want, plan);
        List<DataRecord> chosen = plan.total() ? onePerPeriod(candidates) : candidates.stream().limit(1).toList();
        if (chosen.isEmpty()) {
            return Found.none(want.key());
        }
        Map<UUID, FillContext> started = fills.contexts(set.fill(), chosen.stream().map(DataRecord::id).toList());
        List<Source> sources = new ArrayList<>();
        for (DataRecord found : chosen) {
            FillContext own = started.get(found.id());
            String period = text(found, Fills.PERIOD);
            Integer startMonth = own == null ? null : own.periodStartMonth();
            if (!ReferenceMatching.yearsLineUp(target.period(), target.periodStartMonth(), period, startMonth)) {
                return new Found(want.key(), Outcome.YEAR_MISMATCH, null, List.of(), null);
            }
            sources.add(new Source(set.fill(), found.id(), text(found, Fills.STATUS), period));
        }
        return new Found(want.key(), Outcome.FOUND, set.template(), sources, totalling);
    }

    /**
     * Whether the person may ask the record store at all: the object, and every field the question names. A field they
     * may not read does not exist for them, so the answer is the one of a fill-in that does not exist.
     */
    private boolean mayAsk(RecordSet set, Want want, Plan plan) {
        ObjectAccess access = decisions.accessTo(contexts.require().membershipId(), set.fill());
        List<String> named = new ArrayList<>(List.of(Fills.TEMPLATE_ID));
        if (want.approvedOnly()) {
            named.add(Fills.STATUS);
        }
        if (plan.matchPlant()) {
            named.add(Fills.PLANT);
        }
        if (!plan.periods().isEmpty() || plan.latestPeriod()) {
            named.add(Fills.PERIOD);
        }
        return access.can(ObjectAction.READ) && access.readableFields().containsAll(named);
    }

    private List<DataRecord> candidates(RecordSet set, Target target, Want want, Plan plan) {
        List<QueryFilter> all = new ArrayList<>();
        all.add(new QueryFilter(QueryFilter.Op.EQ, null, Fills.TEMPLATE_ID, List.of(want.sourceOwner().toString())));
        if (want.approvedOnly()) {
            all.add(new QueryFilter(QueryFilter.Op.EQ, null, Fills.STATUS, List.of("APPROVED")));
        }
        if (plan.matchPlant()) {
            all.add(new QueryFilter(QueryFilter.Op.EQ, null, Fills.PLANT, List.of(target.dimension())));
        }
        if (plan.periods().size() == 1) {
            all.add(new QueryFilter(QueryFilter.Op.EQ, null, Fills.PERIOD, List.of(plan.periods().get(0))));
        } else if (!plan.periods().isEmpty()) {
            all.add(new QueryFilter(QueryFilter.Op.IN, null, Fills.PERIOD,
                    plan.periods().stream().map(one -> (Object) one).toList()));
        }
        QueryFilter filter = all.size() == 1 ? all.get(0) : new QueryFilter(QueryFilter.Op.AND, all, null, null);
        List<QuerySort> sort = plan.latestPeriod()
                ? List.of(new QuerySort(Fills.PERIOD, true), new QuerySort("createdAt", true))
                : List.of(new QuerySort("createdAt", true));
        return records.query(set.fill(), new RecordQuery(filter, sort, null, List.of(), MOST_PER_QUESTION, null))
                .records().stream().map(QueriedRecord::record).toList();
    }

    /** The newest fill-in of each month, in the order of the months. */
    private static List<DataRecord> onePerPeriod(List<DataRecord> found) {
        Map<String, DataRecord> byPeriod = new LinkedHashMap<>();
        for (DataRecord one : found) {
            byPeriod.putIfAbsent(text(one, Fills.PERIOD), one);
        }
        return byPeriod.values().stream().sorted(Comparator.comparing(one -> text(one, Fills.PERIOD))).toList();
    }

    private static String text(DataRecord record, String field) {
        return record.fields().get(field) instanceof String value ? value : "";
    }

    /** The way the months of a year are combined: that of the label on the cell, or null when it has none. */
    private String totalling(RecordSet set, Want want) {
        int active = activeRevision(set, want.sourceOwner());
        if (active == 0) {
            return null;
        }
        Optional<String> label = sheets.cellLabelOf(set.template(), want.sourceOwner(), active, want.sheetKey(),
                want.row(), want.column());
        return label.flatMap(id -> details.of(want.sourceOwner()).stream()
                .filter(detail -> detail.labelId().equals(id) && detail.totalBy() != null).findFirst())
                .map(detail -> switch (detail.totalBy()) {
                    case "SUM" -> "SUM";
                    case "AVERAGE" -> "AVERAGE";
                    case "MIN" -> "SMALLEST";
                    case "MAX" -> "LARGEST";
                    case "LATEST" -> "LATEST";
                    default -> null;
                }).orElse(null);
    }

    private int activeRevision(RecordSet set, UUID template) {
        SheetLifecycle.Summary summary = sheets.summaries(set.template(), Set.of(template)).get(template);
        return summary == null ? 0 : summary.active();
    }

    // ---- is the reference of a draft right ----

    @Override
    public List<Refusal> check(String ownerObject, UUID ownerId, List<Checked> references) {
        Optional<RecordSet> found = sets.ofTemplate(ownerObject);
        List<Refusal> out = new ArrayList<>();
        if (found.isEmpty() || references.isEmpty()) {
            return out;
        }
        RecordSet set = found.get();
        Object ownApplication = background.find(set.template(), ownerId).map(DataRecord::fields)
                .map(fields -> fields.get(Templates.APPLICATION)).orElse(null);
        TemplateContext reader = templateContexts.effective(ownApplication, ownerId);
        Set<UUID> named = new java.util.LinkedHashSet<>();
        references.forEach(one -> named.add(one.sourceOwner()));
        named.remove(ownerId);
        Map<UUID, String> numbered = numbers.of(set, named);
        Map<UUID, Integer> active = new HashMap<>();
        for (Checked reference : references) {
            String reason = judge(set, ownerId, reader, reference, numbered, active);
            if (reason != null) {
                out.add(new Refusal(reference.place(), reason, WORDS.get(reason)));
            }
        }
        return out;
    }

    private String judge(RecordSet set, UUID ownerId, TemplateContext reader, Checked reference,
            Map<UUID, String> numbered, Map<UUID, Integer> active) {
        UUID source = reference.sourceOwner();
        if (source.equals(ownerId)) {
            return OWN_TEMPLATE;
        }
        if (!numbered.containsKey(source)) {
            return UNKNOWN_TEMPLATE;
        }
        int revision = active.computeIfAbsent(source, id -> activeRevision(set, id));
        if (revision == 0) {
            return NOT_IN_USE;
        }
        Optional<SheetLifecycle.Layout> layout = sheets.layoutOf(set.template(), source, revision,
                reference.sheetKey());
        if (layout.isEmpty()) {
            return UNKNOWN_TAB;
        }
        if (!layout.get().columns().containsKey(reference.column())
                || !layout.get().rows().containsKey(reference.row())) {
            return UNKNOWN_CELL;
        }
        String foreseen = graph.foresee(ownerId, Set.of(source));
        if (foreseen != null) {
            return foreseen;
        }
        Object sourceApplication = background.find(set.template(), source).map(DataRecord::fields)
                .map(fields -> fields.get(Templates.APPLICATION)).orElse(null);
        TemplateContext read = templateContexts.effective(sourceApplication, source);
        if (read.asksForPlant() && !reader.asksForPlant()) {
            return NEEDS_PLANT;
        }
        ExternalChoice choice = ExternalChoice.of(reference.options());
        boolean yearReadsMonth = reader.grain() == Grain.YEAR && read.grain() == Grain.MONTH;
        if (choice.chosen() && !yearReadsMonth) {
            return CHOICE_NOT_USED;
        }
        if (yearReadsMonth && !choice.chosen()) {
            return CHOOSE_PERIOD;
        }
        if (choice.column() && !reference.inPeriodSeries()) {
            return NEEDS_AXIS;
        }
        if (choice.year() && sheets.cellLabelOf(set.template(), source, revision, reference.sheetKey(),
                reference.row(), reference.column()).flatMap(label -> details.of(source).stream()
                        .filter(detail -> detail.labelId().equals(label) && detail.totalBy() != null).findFirst())
                .isEmpty()) {
            return NEEDS_TOTALLING;
        }
        return null;
    }

    /** What the canonical spelling of the choices says, read without the sheets module's classes. */
    private record ExternalChoice(boolean chosen, boolean column, boolean year) {

        static ExternalChoice of(String spelling) {
            String rest = spelling == null ? "" : spelling.startsWith("a") ? spelling.substring(1) : spelling;
            return new ExternalChoice(!rest.isEmpty(), rest.equals("c"), rest.equals("y"));
        }
    }

    /** Words for a stable key, for the tests of the corpus. */
    static Map<String, String> words() {
        return WORDS;
    }
}
