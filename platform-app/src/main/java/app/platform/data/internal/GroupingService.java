package app.platform.data.internal;

import app.platform.data.GroupPlan;
import app.platform.data.GroupPlan.PlanKey;
import app.platform.data.GroupPlan.PlanOrder;
import app.platform.data.GroupPlan.PlanTotal;
import app.platform.data.GroupResult;
import app.platform.data.QueryPlan;
import app.platform.data.QueryPlan.Column;
import app.platform.data.QueryPlan.Payload;
import app.platform.data.QueryPlan.Slot;
import app.platform.data.QueryPlan.Source;
import app.platform.data.QueryPlan.SystemColumn;
import app.platform.data.QueryPlan.ValueKind;
import app.platform.data.RecordGrouping;
import app.platform.data.RecordGrouping.Order;
import app.platform.data.StorageStrategy;
import app.platform.data.StorageStrategy.StoredGroup;
import app.platform.metadata.ObjectDefinition;
import app.platform.security.ObjectAccess;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Runs a grouping question through the same stages as a list, in this order ({@link GroupAnalyzer#STAGES}): the
 * <strong>shape</strong>, the <strong>fields</strong> and the <strong>operators and values</strong> (the analyzers),
 * <strong>record security</strong> (the seam {@link RecordVisibility}, the very builder a list uses), the
 * <strong>plan</strong> (where each value is read from, whether the question reads more than an index can narrow), one
 * parameterized <strong>statement</strong> built by the storage and its <strong>execution</strong> (R1D, ADR-0311).
 * There is no rule of this class about who may see a record: the condition is the one {@link QueryService} adds to a
 * list, so a count never includes a record the person may not read.
 *
 * <p>A question that would read a large object without an index to narrow it, or group or total a field with no
 * complete index on one, is refused with the fields to flag, as a list is (ADR-0105). A page ends at the bound on the
 * groups one question may return over all its pages ({@code platform.data.query.max-groups}) and says "at least" when
 * more existed: nothing is cut in silence. Numbers are returned as their digits with no trailing zeros.
 */
@Component
class GroupingService {

    private final GroupAnalyzer analyzer;
    private final QueryPlanner planner;
    private final RecordVisibility visibility;
    private final IndexPolicy policy;
    private final StorageStrategy storage;
    private final FormulaCurrency currency;
    private final RecordProperties.Query limits;

    private final Today today;
    private final RecordLinks links;

    GroupingService(GroupAnalyzer analyzer, QueryPlanner planner, RecordVisibility visibility, IndexPolicy policy,
            StorageStrategy storage, FormulaCurrency currency, RecordProperties properties, Today today,
            RecordLinks links) {
        this.links = links;
        this.today = today;
        this.analyzer = analyzer;
        this.planner = planner;
        this.visibility = visibility;
        this.policy = policy;
        this.storage = storage;
        this.currency = currency;
        this.limits = properties.query();
    }

    /** Runs a question for a member who passed the gate. */
    GroupResult run(RecordGate.Passed passed, ObjectAccess access, RecordGrouping grouping) {
        GroupAnalyzer.Analyzed analyzed = analyzer.analyze(passed.object(), access, grouping,
                () -> currency.isCurrent(passed.object()), new Viewer(passed.userId(), today.date()));
        int maxGroups = limits.maxGroups();
        GroupCursor cursor = cursor(analyzed, maxGroups);
        List<QueryPlan.Node> constraint = visibility.constraintFor(passed, access).stream().toList();
        Map<String, SlotColumn> complete = policy.completeSlots(passed.object().apiName());
        QueryPlanner.Planned filter = planner.plan(analyzed.filter(), complete, links.answerable(passed.object()),
                constraint.isEmpty() ? null : constraint.get(0), null, 1);

        List<PlanKey> keys = new ArrayList<>();
        List<PlanTotal> totals = new ArrayList<>();
        Map<String, QueryPlanner.Blame> blame = new LinkedHashMap<>();
        filter.blame().forEach(one -> blame.put(one.field(), one));
        analyzed.keys().forEach(key -> keys.add(new PlanKey(source(key.ref(), complete, blame), key.grain())));
        analyzed.totals().forEach(total -> totals.add(new PlanTotal(total.aggregate(),
                total.ref() == null ? null : source(total.ref(), complete, blame))));
        // The filter decides first, as for a list: one with no index to narrow it reads every record. A key or total on
        // a field with no complete index reads every record too, unless a filter that is indexed narrows them first
        // (a question with no filter at all is not narrowed).
        boolean narrowed = analyzed.filter().where() != null && !filter.scan();
        if (filter.scan() || (!blame.isEmpty() && !narrowed)) {
            refuseIfTooLarge(passed.object(), List.copyOf(blame.values()));
        }

        int returned = cursor == null ? 0 : cursor.returned();
        int page = Math.min(analyzed.limit(), maxGroups - returned);
        List<PlanOrder> order = analyzed.order().stream()
                .map(term -> new PlanOrder(term.total(), term.index(), term.descending())).toList();
        GroupPlan plan = new GroupPlan(passed.object().apiName(), filter.plan().where(), keys, totals, order,
                cursor == null ? null : cursor.values(), page + 1);
        List<StoredGroup> rows = storage.group(plan);

        boolean more = rows.size() > page;
        List<StoredGroup> shown = more ? rows.subList(0, page) : rows;
        boolean bound = more && returned + page >= maxGroups;
        String next = null;
        if (more && !bound) {
            next = new GroupCursor(analyzed.signature(), returned + page, orderValues(analyzed.order(),
                    shown.get(shown.size() - 1))).encode();
        }
        List<GroupResult.Group> groups = new ArrayList<>();
        for (StoredGroup row : shown) {
            groups.add(new GroupResult.Group(keyValues(row.keys(), keys), totalValues(row.totals())));
        }
        return new GroupResult(groups, next, page, bound);
    }

    /** The cursor of the question, judged against it; refused with its own code when it is not one of this question. */
    static GroupCursor cursor(GroupAnalyzer.Analyzed analyzed, int maxGroups) {
        if (analyzed.cursor() == null) {
            return null;
        }
        Optional<GroupCursor> decoded = GroupCursor.decode(analyzed.cursor());
        GroupAnalyzer.Refusals refusals = new GroupAnalyzer.Refusals();
        if (decoded.isEmpty() || decoded.get().values().size() != analyzed.order().size()
                || decoded.get().returned() < 1 || decoded.get().returned() >= maxGroups) {
            refusals.add(GroupAnalyzer.BAD_CURSOR, "cursor", "Is not a valid cursor for this question.");
            throw refusals.exception();
        }
        if (!decoded.get().signature().equals(analyzed.signature())) {
            refusals.add(GroupAnalyzer.CURSOR_OTHER_QUESTION, "cursor", "Is not a valid cursor for this question.");
            throw refusals.exception();
        }
        return decoded.get();
    }

    /** Where a field is read from: a column of the record, its complete slot, or the record's values. */
    private static Source source(QueryAnalyzer.Ref ref, Map<String, SlotColumn> complete,
            Map<String, QueryPlanner.Blame> blame) {
        if (ref.system() != null) {
            if (ref.system() != SystemColumn.ID && ref.system() != SystemColumn.CREATED_AT
                    && ref.system() != SystemColumn.OWNER) {
                blame.putIfAbsent(ref.name(), QueryPlanner.blameOf(ref, false));
            }
            return new Column(ref.system());
        }
        SlotColumn slot = complete.get(ref.name());
        if (slot == null) {
            blame.putIfAbsent(ref.name(), QueryPlanner.blameOf(ref, false));
        }
        // A number is read exactly from the record's values; the slot holds a double precision copy (ADR-0101).
        return slot != null && ref.kind() != ValueKind.NUMBER ? new Slot(slot.column(), ref.name(), ref.kind())
                : new Payload(ref.name(), ref.kind());
    }

    private void refuseIfTooLarge(ObjectDefinition object, List<QueryPlanner.Blame> blame) {
        int allowed = limits.unindexedScanLimit();
        if (storage.liveCountUpTo(object.apiName(), allowed + 1) <= allowed) {
            return;
        }
        GroupAnalyzer.Refusals refusals = new GroupAnalyzer.Refusals();
        refusals.add(GroupAnalyzer.TOO_MANY_RECORDS, "query", QueryService.refusal(object, blame));
        throw refusals.exception();
    }

    /** The values the order terms of the last group of a page had, as the database gave them. */
    private static List<String> orderValues(List<Order> order, StoredGroup last) {
        List<String> values = new ArrayList<>();
        for (Order term : order) {
            values.add(term.total() ? last.totals().get(term.index()) : last.keys().get(term.index()));
        }
        return values;
    }

    /** The keys as text: a number key as its digits, every other as it is. */
    private static List<String> keyValues(List<String> raw, List<PlanKey> keys) {
        List<String> result = new ArrayList<>();
        for (int index = 0; index < raw.size(); index++) {
            result.add(keys.get(index).source().kind() == ValueKind.NUMBER ? trimmed(raw.get(index))
                    : raw.get(index));
        }
        return result;
    }

    /** Every total is a number (a count, a sum, an average, a smallest, a largest). */
    private static List<String> totalValues(List<String> raw) {
        return raw.stream().map(GroupingService::trimmed).toList();
    }

    /** The digits of a number with no trailing zeros ({@code 90.0000000000} is {@code 90}); a missing one stays so. */
    static String trimmed(String number) {
        if (number == null) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(number);
            return value.signum() == 0 ? "0" : value.stripTrailingZeros().toPlainString();
        } catch (NumberFormatException notDigits) {
            // The database's number type also has "not a number"; it is no value for a report.
            return null;
        }
    }
}
