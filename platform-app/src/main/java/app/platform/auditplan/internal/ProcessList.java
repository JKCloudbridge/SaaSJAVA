package app.platform.auditplan.internal;

import app.platform.data.DataRecord;
import app.platform.data.QueriedRecord;
import app.platform.data.QueryFilter;
import app.platform.data.QueryResult;
import app.platform.data.RecordListSupport;
import app.platform.data.RecordQuery;
import app.platform.data.RecordTitles;
import app.platform.data.Records;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.Metadata;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.RecordRef;
import app.platform.sharedkernel.directory.ReferenceLabels;
import app.platform.sharedkernel.solution.LinkOfferRule;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.RecordListActionView;
import app.platformapi.RecordListResultView;
import app.platformapi.RecordListView;
import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The process list of an audit (AP2, ADR-0333): filling it from the usual processes, and the words about rows that are
 * worth a look. Everything is read and written as the caller, through the record store.
 */
@Component
class ProcessList implements RecordListSupport {

    private static final String FILL = "from-list";
    private static final Set<String> FIXED = Set.of("Closed", "Cancelled");
    private static final String RULE = "published-forms";
    private static final int PAGE = 200;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US);

    private final Records records;
    private final RecordTitles titles;
    private final Decisions decisions;
    private final TenantContexts contexts;
    private final ObjectProvider<LinkOfferRule> offers;
    private final List<ReferenceLabels> labels;
    private final Metadata metadata;

    ProcessList(Records records, RecordTitles titles, Decisions decisions, TenantContexts contexts,
            ObjectProvider<LinkOfferRule> offers, List<ReferenceLabels> labels, Metadata metadata) {
        this.metadata = metadata;
        this.records = records;
        this.titles = titles;
        this.decisions = decisions;
        this.contexts = contexts;
        this.offers = offers;
        this.labels = labels;
    }

    @Override
    public String object() {
        return PlanNames.ROW;
    }

    @Override
    @Transactional(readOnly = true)
    public RecordListView describe(UUID planId) {
        DataRecord plan = records.get(PlanNames.PLAN, planId);
        List<RecordListActionView> actions = mayAdd(plan)
                ? List.of(new RecordListActionView(FILL, "Fill from the usual processes")) : List.of();
        return new RecordListView(actions, warnings(plan, rows(planId)));
    }

    @Override
    @Transactional
    public RecordListResultView run(String key, UUID planId) {
        DataRecord plan = records.get(PlanNames.PLAN, planId);
        if (!FILL.equals(key) || !mayAdd(plan)) {
            throw ApiException.notFound("This list offers no such button.");
        }
        if (!(plan.fields().get(PlanNames.STANDARD) instanceof String standard)) {
            throw new ApiException(ErrorCode.CONFLICT, "Choose the standard of the audit first.");
        }
        Object plant = plan.fields().get(PlanNames.PLANT);
        Set<String> there = new HashSet<>();
        rows(planId).forEach(row -> there.add(name(row)));
        int added = 0;
        List<String> notes = new ArrayList<>();
        for (DataRecord entry : entries(standard)) {
            Object entryPlant = entry.fields().get(PlanNames.PLANT);
            if (entryPlant != null && !entryPlant.equals(plant) || !there.add(name(entry))) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put(PlanNames.PLAN_ID, planId.toString());
            for (String field : List.of(PlanNames.PROCESS, PlanNames.DEPARTMENT, PlanNames.SCOPE)) {
                if (entry.fields().get(field) != null) {
                    row.put(field, entry.fields().get(field));
                }
            }
            Object sheet = entry.fields().get(PlanNames.CHECK_FORM);
            if (sheet != null && admitted(plant, sheet)) {
                row.put(PlanNames.CHECK_FORM, sheet);
            } else if (sheet != null) {
                notes.add("No check sheet for " + entry.fields().get(PlanNames.PROCESS)
                        + ": its form is not published to this plant for you.");
            }
            records.create(PlanNames.ROW, null, row);
            added++;
        }
        if (added == 0) {
            notes.add("No process to add: the Process list has none for this standard and plant that is not here.");
        }
        return new RecordListResultView(added, notes);
    }

    private boolean mayAdd(DataRecord plan) {
        return !FIXED.contains(String.valueOf(plan.fields().get(PlanNames.STATUS)))
                && contexts.current().filter(context -> context.membershipId() != null)
                        .map(context -> decisions.can(context.membershipId(), PlanNames.PLAN, ObjectAction.UPDATE,
                                new RecordRef(plan.id())).allowed()
                                && decisions.can(context.membershipId(), PlanNames.ROW, ObjectAction.CREATE)
                                        .allowed())
                        .orElse(false);
    }

    private boolean admitted(Object plant, Object sheet) {
        LinkOfferRule rule = offers.orderedStream().filter(one -> one.rule().equals(RULE)).findFirst().orElse(null);
        String forms = sheetObject();
        return rule != null && forms != null && plant instanceof String location && PlanRecords.id(sheet)
                .map(id -> titles.titlesOf(forms, List.of(id)).containsKey(id)
                        && rule.admitted(forms, location, List.of(id)).contains(id))
                .orElse(false);
    }

    /** The object a row's check sheet links to: the object's file names it, this module does not. */
    private String sheetObject() {
        return metadata.object(PlanNames.ROW).flatMap(object -> object.field(PlanNames.CHECK_FORM))
                .map(field -> field.configuration() instanceof ReferenceConfiguration link
                        ? link.targets().iterator().next() : null)
                .orElse(null);
    }

    /** The active usual processes of the standard, in their order. */
    private List<DataRecord> entries(String standard) {
        QueryFilter filter = QueryFilter.and(List.of(
                QueryFilter.on(PlanNames.STANDARD, QueryFilter.Op.EQ, standard),
                QueryFilter.on("active", QueryFilter.Op.EQ, true)));
        return ordered(all(PlanNames.ENTRY, filter));
    }

    /** The rows of the audit the caller reads, in their order. */
    private List<DataRecord> rows(UUID planId) {
        return ordered(all(PlanNames.ROW,
                QueryFilter.on(PlanNames.PLAN_ID, QueryFilter.Op.EQ, planId.toString())));
    }

    private List<DataRecord> all(String object, QueryFilter filter) {
        List<DataRecord> found = new ArrayList<>();
        String cursor = null;
        do {
            QueryResult page = records.query(object,
                    new RecordQuery(filter, List.of(), null, List.of(), PAGE, cursor));
            page.records().stream().map(QueriedRecord::record).forEach(found::add);
            cursor = page.nextCursor();
        } while (cursor != null);
        return found;
    }

    private static List<DataRecord> ordered(List<DataRecord> found) {
        return found.stream().sorted(java.util.Comparator
                .comparingLong((DataRecord record) -> order(record.fields().get(PlanNames.ORDER)))
                .thenComparing(DataRecord::createdAt)).toList();
    }

    static long order(Object value) {
        return value instanceof Number number ? number.longValue() : Long.MAX_VALUE;
    }

    private static String name(DataRecord record) {
        return String.valueOf(record.fields().get(PlanNames.PROCESS)).strip().toLowerCase(Locale.ROOT);
    }

    /** Rows outside the audit, and a person in two rows at the same time. Neither is refused. */
    private List<String> warnings(DataRecord plan, List<DataRecord> rows) {
        List<String> warnings = new ArrayList<>();
        for (DataRecord row : rows) {
            if (row.fields().get(PlanNames.PROCESS_DATE) instanceof String day && !PlanRules.within(plan.fields(),
                    day)) {
                warnings.add("The date of " + row.fields().get(PlanNames.PROCESS)
                        + " lies outside the dates of the audit.");
            }
        }
        Map<String, Integer> busy = new LinkedHashMap<>();
        Map<String, UUID> who = new LinkedHashMap<>();
        Map<String, String> when = new LinkedHashMap<>();
        for (DataRecord row : rows) {
            Object day = row.fields().get(PlanNames.PROCESS_DATE);
            Object time = row.fields().get(PlanNames.PROCESS_TIME);
            if (day == null || time == null) {
                continue;
            }
            for (String field : List.of(PlanNames.AUDITOR, PlanNames.AUDITEE)) {
                PlanRecords.id(row.fields().get(field)).ifPresent(person -> {
                    String slot = person + " " + day + " " + time;
                    busy.merge(slot, 1, Integer::sum);
                    who.put(slot, person);
                    when.put(slot, day(String.valueOf(day)) + " at " + time);
                });
            }
        }
        Set<UUID> twice = new HashSet<>();
        busy.forEach((slot, count) -> {
            if (count > 1) {
                twice.add(who.get(slot));
            }
        });
        Map<UUID, String> names = twice.isEmpty() ? Map.of()
                : labels.stream().filter(one -> "User".equals(one.object())).findFirst()
                        .map(one -> one.labels(twice)).orElse(Map.of());
        busy.forEach((slot, count) -> {
            if (count > 1) {
                warnings.add(names.getOrDefault(who.get(slot), "Somebody") + " is in two processes on "
                        + when.get(slot) + ".");
            }
        });
        return warnings;
    }

    private static String day(String stored) {
        try {
            return DAY.format(LocalDate.parse(stored));
        } catch (java.time.format.DateTimeParseException notADay) {
            return stored;
        }
    }
}
