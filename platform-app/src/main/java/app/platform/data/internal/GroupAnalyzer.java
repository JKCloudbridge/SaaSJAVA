package app.platform.data.internal;

import app.platform.data.QueryPlan.ValueKind;
import app.platform.data.RecordGrouping;
import app.platform.data.RecordGrouping.Aggregate;
import app.platform.data.RecordGrouping.Grain;
import app.platform.data.RecordGrouping.Order;
import app.platform.data.RecordQuery;
import app.platform.metadata.FieldType;
import app.platform.metadata.ObjectDefinition;
import app.platform.security.ObjectAccess;
import app.platformapi.ApiException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.springframework.stereotype.Component;

/**
 * The first three stages of a grouping question (R1D, ADR-0311): the <strong>shape</strong> of the question, the
 * <strong>fields</strong> it names (against the metadata and what the member may read, in one step, the filter's and
 * the keys' and the totals' together) and the <strong>operators and values</strong> (by the kind of each field). The
 * first stage that finds problems answers alone, with all of its problems; nothing is read before the three pass.
 *
 * <p>It adds no rule of its own about fields: it asks {@link QueryAnalyzer}, which a list is asked too, so "a field the
 * member may not read does not exist" holds for a group key and a total exactly as for a filter, and no answer can tell
 * the two apart. Every refusal carries a stable code (under {@code fields.code}), fixed words and a place, and repeats
 * nothing the caller typed.
 */
@Component
class GroupAnalyzer {

    /** The stages, in the order they run and answer. Tests hold the service to this list. */
    static final List<String> STAGES = List.of("shape", "fields", "operators", "record security", "plan", "sql",
            "execute");

    static final int MAX_KEYS = 3;
    static final int MAX_TOTALS = 8;
    static final int MAX_ORDER = 3;

    static final String TOO_MANY_KEYS = "too_many_keys";
    static final String NO_TOTAL = "no_total";
    static final String TOO_MANY_TOTALS = "too_many_totals";
    static final String BLANK_FIELD = "blank_field";
    static final String REPEATED_KEY = "repeated_key";
    static final String UNKNOWN_AGGREGATE = "unknown_aggregate";
    static final String COUNT_TAKES_NO_FIELD = "count_takes_no_field";
    static final String TOTAL_NEEDS_FIELD = "total_needs_field";
    static final String TOO_MANY_ORDERS = "too_many_orders";
    static final String UNKNOWN_ORDER_TERM = "unknown_order_term";
    static final String REPEATED_ORDER = "repeated_order";
    static final String BAD_PAGE_SIZE = "bad_page_size";
    static final String BAD_FILTER = "bad_filter";
    static final String UNKNOWN_KEY_FIELD = "unknown_key_field";
    static final String UNKNOWN_TOTAL_FIELD = "unknown_total_field";
    static final String UNKNOWN_FILTER_FIELD = "unknown_filter_field";
    static final String KEY_NOT_GROUPABLE = "key_not_groupable";
    static final String GRAIN_ON_OTHER_KIND = "grain_on_other_kind";
    static final String TOTAL_NOT_A_NUMBER = "total_not_a_number";
    static final String TOTAL_NOT_COMPARABLE = "total_not_comparable";
    static final String FORMULA_NOT_CURRENT = "formula_not_current";
    static final String BAD_CURSOR = "bad_cursor";
    static final String CURSOR_OTHER_QUESTION = "cursor_other_question";
    static final String TOO_MANY_RECORDS = "too_many_records";

    /** Every code the stages can answer with (a test holds the corpus to it). */
    static final Set<String> CODES = Set.of(TOO_MANY_KEYS, NO_TOTAL, TOO_MANY_TOTALS, BLANK_FIELD,
            REPEATED_KEY, UNKNOWN_AGGREGATE, COUNT_TAKES_NO_FIELD, TOTAL_NEEDS_FIELD, TOO_MANY_ORDERS,
            UNKNOWN_ORDER_TERM, REPEATED_ORDER, BAD_PAGE_SIZE, BAD_FILTER, UNKNOWN_KEY_FIELD, UNKNOWN_TOTAL_FIELD,
            UNKNOWN_FILTER_FIELD, KEY_NOT_GROUPABLE, GRAIN_ON_OTHER_KIND, TOTAL_NOT_A_NUMBER, TOTAL_NOT_COMPARABLE,
            FORMULA_NOT_CURRENT, BAD_CURSOR, CURSOR_OTHER_QUESTION, TOO_MANY_RECORDS);

    private static final Set<Aggregate> NEEDS_NUMBER = EnumSet.of(Aggregate.SUM, Aggregate.AVERAGE,
            Aggregate.SMALLEST, Aggregate.LARGEST);

    /**
     * A key after the stages.
     *
     * @param ref the field as a query reads it
     * @param grain how a day or a time is cut, or null
     */
    record KeyRef(QueryAnalyzer.Ref ref, Grain grain) {
    }

    /**
     * A total after the stages.
     *
     * @param aggregate how it is worked out
     * @param ref the field, or null for a count of records
     */
    record TotalRef(Aggregate aggregate, QueryAnalyzer.Ref ref) {
    }

    /**
     * A question that passed the first three stages.
     *
     * @param object the object
     * @param filter the checked filter (its order is empty)
     * @param keys the keys
     * @param totals the totals
     * @param order the whole order: the terms asked, then the keys not named in their own order
     * @param limit the page size
     * @param cursor the cursor given, or null
     * @param signature what identifies the question to its cursors (not the page size)
     */
    record Analyzed(ObjectDefinition object, QueryAnalyzer.Analyzed filter, List<KeyRef> keys, List<TotalRef> totals,
            List<Order> order, int limit, String cursor, String signature) {
    }

    /** The problems of one stage, by place, and the codes they carry. */
    static final class Refusals {

        private final Map<String, List<String>> fields = new LinkedHashMap<>();
        private final List<String> codes = new ArrayList<>();

        void add(String code, String place, String words) {
            List<String> texts = fields.computeIfAbsent(place, name -> new ArrayList<>());
            if (!texts.contains(words)) {
                texts.add(words);
            }
            if (!codes.contains(code)) {
                codes.add(code);
            }
        }

        boolean any() {
            return !fields.isEmpty();
        }

        /** The refusal: every place with its fixed words, and the codes under {@code code}. */
        ApiException exception() {
            Map<String, List<String>> all = new LinkedHashMap<>(fields);
            all.put("code", List.copyOf(codes));
            return ApiException.validation(all);
        }

        /** The codes so far (tests). */
        List<String> codes() {
            return List.copyOf(codes);
        }
    }

    private final QueryAnalyzer analyzer;
    private final RecordProperties.Query limits;

    GroupAnalyzer(QueryAnalyzer analyzer, RecordProperties properties) {
        this.analyzer = analyzer;
        this.limits = properties.query();
    }

    /**
     * Runs the three stages.
     *
     * @param formulasCurrent whether the stored formula results of the object are current (asked only when the question
     *        uses a formula field)
     * @throws ApiException {@code VALIDATION_ERROR} with the places, the fixed words and the codes of the first stage
     *         that found a problem
     */
    Analyzed analyze(ObjectDefinition object, ObjectAccess access, RecordGrouping grouping,
            BooleanSupplier formulasCurrent) {
        return analyze(object, access, grouping, formulasCurrent, null);
    }

    /** As above, with who is asking and the day, so that a condition may say "me" and "today" (ADR-0328). */
    Analyzed analyze(ObjectDefinition object, ObjectAccess access, RecordGrouping grouping,
            BooleanSupplier formulasCurrent, Viewer viewer) {
        shape(grouping);
        Map<String, String> names = new LinkedHashMap<>();
        for (int index = 0; index < grouping.keys().size(); index++) {
            names.put("keys[" + index + "].field", grouping.keys().get(index).field());
        }
        for (int index = 0; index < grouping.totals().size(); index++) {
            if (grouping.totals().get(index).field() != null) {
                names.put("totals[" + index + "].field", grouping.totals().get(index).field());
            }
        }
        QueryAnalyzer.Grouped grouped;
        try {
            grouped = analyzer.analyzeGrouping(object, access, grouping.filter(), names, formulasCurrent, viewer);
        } catch (ApiException refused) {
            throw withCodes(refused);
        }
        return operators(object, grouped, grouping, formulasCurrent);
    }

    // ---- stage 1: shape ----

    private void shape(RecordGrouping grouping) {
        Refusals refusals = new Refusals();
        if (grouping.keys().size() > MAX_KEYS) {
            refusals.add(TOO_MANY_KEYS, "keys", "Group by at most " + MAX_KEYS + " fields.");
        }
        if (grouping.totals().isEmpty()) {
            refusals.add(NO_TOTAL, "totals", "Ask for at least one total.");
        }
        if (grouping.totals().size() > MAX_TOTALS) {
            refusals.add(TOO_MANY_TOTALS, "totals", "Ask for at most " + MAX_TOTALS + " totals.");
        }
        Set<String> seen = new HashSet<>();
        for (int index = 0; index < grouping.keys().size(); index++) {
            RecordGrouping.Key key = grouping.keys().get(index);
            if (blank(key.field())) {
                refusals.add(BLANK_FIELD, "keys[" + index + "].field", "Name a field.");
            } else if (!seen.add(key.field() + "|" + key.grain())) {
                refusals.add(REPEATED_KEY, "keys[" + index + "]", "Each field can be a key once, with one grain.");
            }
        }
        for (int index = 0; index < grouping.totals().size(); index++) {
            RecordGrouping.Total total = grouping.totals().get(index);
            if (total.aggregate() == null) {
                refusals.add(UNKNOWN_AGGREGATE, "totals[" + index + "].aggregate", "Choose how to total.");
            } else if (total.aggregate() == Aggregate.COUNT) {
                if (total.field() != null) {
                    refusals.add(COUNT_TAKES_NO_FIELD, "totals[" + index + "].field", "A count takes no field.");
                }
            } else if (blank(total.field())) {
                refusals.add(total.field() == null ? TOTAL_NEEDS_FIELD : BLANK_FIELD,
                        "totals[" + index + "].field", total.field() == null ? "This total needs a field."
                                : "Name a field.");
            }
        }
        if (grouping.order().size() > MAX_ORDER) {
            refusals.add(TOO_MANY_ORDERS, "order", "Order by at most " + MAX_ORDER + " terms.");
        }
        Set<String> ordered = new HashSet<>();
        for (int index = 0; index < grouping.order().size(); index++) {
            Order term = grouping.order().get(index);
            int size = term.total() ? grouping.totals().size() : grouping.keys().size();
            if (term.index() < 0 || term.index() >= size) {
                refusals.add(UNKNOWN_ORDER_TERM, "order[" + index + "]",
                        "This is not a key or a total of the question.");
            } else if (!ordered.add(term.total() + ":" + term.index())) {
                refusals.add(REPEATED_ORDER, "order[" + index + "]", "Each term can be used once in the order.");
            }
        }
        if (grouping.limit() < 0 || grouping.limit() > limits.maxPageSize()) {
            refusals.add(BAD_PAGE_SIZE, "limit", "Ask for a page of 1 to " + limits.maxPageSize() + " groups.");
        }
        // The filter's own shape answers in the same stage.
        analyzer.shapeFindings(new RecordQuery(grouping.filter(), List.of(), List.of(), List.of(), 0, null)).asMap()
                .forEach((place, texts) -> texts.forEach(text -> refusals.add(BAD_FILTER, place, text)));
        if (refusals.any()) {
            throw refusals.exception();
        }
    }

    private static boolean blank(String name) {
        return name == null || name.isBlank();
    }

    /** What the analyzer of queries refused, with the code of each place. */
    private static ApiException withCodes(ApiException refused) {
        Refusals refusals = new Refusals();
        refused.fields().forEach((place, texts) -> texts.forEach(text -> {
            String code = place.startsWith("keys[") ? UNKNOWN_KEY_FIELD
                    : place.startsWith("totals[") ? UNKNOWN_TOTAL_FIELD
                    : QueryAnalyzer.NOT_A_FIELD.equals(text) ? UNKNOWN_FILTER_FIELD
                    : QueryAnalyzer.FORMULA_NOT_CURRENT.equals(text) ? FORMULA_NOT_CURRENT : BAD_FILTER;
            refusals.add(code, place, text);
        }));
        return refusals.exception();
    }

    // ---- stage 3: what each field allows ----

    private Analyzed operators(ObjectDefinition object, QueryAnalyzer.Grouped grouped, RecordGrouping grouping,
            BooleanSupplier formulasCurrent) {
        Refusals refusals = new Refusals();
        List<KeyRef> keys = new ArrayList<>();
        for (int index = 0; index < grouping.keys().size(); index++) {
            RecordGrouping.Key key = grouping.keys().get(index);
            QueryAnalyzer.Ref ref = grouped.refs().get(key.field());
            String place = "keys[" + index + "]";
            if (ref.kind() == null) {
                refusals.add(KEY_NOT_GROUPABLE, place + ".field", "This field cannot be grouped by.");
            } else if (key.grain() != null && ref.kind() != ValueKind.DATE && ref.kind() != ValueKind.TIMESTAMP) {
                refusals.add(GRAIN_ON_OTHER_KIND, place + ".grain",
                        "Only a day or a time can be cut by day, month or year.");
            } else if (ref.field().type() == FieldType.FORMULA && !formulasCurrent.getAsBoolean()) {
                refusals.add(FORMULA_NOT_CURRENT, place + ".field", QueryAnalyzer.FORMULA_NOT_CURRENT);
            } else {
                keys.add(new KeyRef(ref, key.grain()));
            }
        }
        List<TotalRef> totals = new ArrayList<>();
        for (int index = 0; index < grouping.totals().size(); index++) {
            RecordGrouping.Total total = grouping.totals().get(index);
            String place = "totals[" + index + "].field";
            if (total.aggregate() == Aggregate.COUNT) {
                totals.add(new TotalRef(Aggregate.COUNT, null));
                continue;
            }
            QueryAnalyzer.Ref ref = grouped.refs().get(total.field());
            if (ref.kind() == null) {
                refusals.add(TOTAL_NOT_COMPARABLE, place, "This field cannot be counted by its values.");
            } else if (NEEDS_NUMBER.contains(total.aggregate()) && ref.kind() != ValueKind.NUMBER) {
                refusals.add(TOTAL_NOT_A_NUMBER, place, "This total needs a number field.");
            } else if (ref.field().type() == FieldType.FORMULA && !formulasCurrent.getAsBoolean()) {
                refusals.add(FORMULA_NOT_CURRENT, place, QueryAnalyzer.FORMULA_NOT_CURRENT);
            } else {
                totals.add(new TotalRef(total.aggregate(), ref));
            }
        }
        if (refusals.any()) {
            throw refusals.exception();
        }
        List<Order> order = new ArrayList<>(grouping.order());
        for (int index = 0; index < keys.size(); index++) {
            int at = index;
            if (order.stream().noneMatch(term -> !term.total() && term.index() == at)) {
                order.add(new Order(false, index, false));
            }
        }
        int limit = grouping.limit() == 0 ? limits.defaultPageSize() : grouping.limit();
        return new Analyzed(object, grouped.filter(), List.copyOf(keys), List.copyOf(totals), List.copyOf(order),
                limit, grouping.cursor(), signature(grouped.filter().signature(), keys, totals, order));
    }

    // ---- what identifies a question to its cursors ----

    private static String signature(String filter, List<KeyRef> keys, List<TotalRef> totals, List<Order> order) {
        StringBuilder canonical = new StringBuilder(filter).append('|');
        keys.forEach(key -> canonical.append(key.ref().name()).append(':').append(key.grain()).append(','));
        canonical.append('|');
        totals.forEach(total -> canonical.append(total.aggregate()).append(':')
                .append(total.ref() == null ? "" : total.ref().name()).append(','));
        canonical.append('|');
        order.forEach(term -> canonical.append(term.total() ? 't' : 'k').append(term.index())
                .append(term.descending() ? '-' : '+').append(','));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java release", e);
        }
    }
}
