package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.ActorId;
import app.platform.sharedkernel.TenantId;
import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sheets.FillValueReports;
import app.platform.sheets.FillValueReports.Aggregate;
import app.platform.sheets.FillValueReports.Dimension;
import app.platform.sheets.FillValueReports.LabelRef;
import app.platform.sheets.FillValueReports.Measure;
import app.platform.sheets.FillValueReports.Order;
import app.platform.sheets.FillValueReports.Part;
import app.platform.sheets.FillValueReports.Result;
import app.platform.sheets.FillValueReports.Scope;
import app.platform.sheets.FillValueReports.Totals;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestDatabase;
import app.platform.testsupport.tenancy.TenantFixtures;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The totals of the report engine against a reference interpreter (R1, ADR-0308; the oracle style of ADR-0118): many
 * random value tables and random questions, and for each the pages the database statement gives, followed by their
 * cursors, are compared with what a few lines of Java compute over the explicit rows. It exercises every dimension and
 * total, the conditions, the ordering with missing values last in both directions, the continued labels, the financial
 * year and the paging, on a real PostgreSQL as the application role.
 *
 * <p>The fill-ins a person may read are a stand-in that the test controls (the fill-ins of the odd or the even
 * Revision, a rule the oracle knows too); how the real fragment is made is proved against the lists in
 * {@code VisibleRecordsIT}. The test can fail: change a total, an order or a condition in the statement and a seed
 * finds it.
 */
@PlatformIntegrationTest
class ReportTotalsOracleIT {

    private static final UUID ACTOR = ActorId.SYSTEM.value();
    private static final String[] PLANTS = {"plant-01", "plant-02", "plant-03"};
    private static final String[] POINTS = {"north", "south"};
    // Three labels: a, b and c; c continues b, so b and c are one series called b.
    private static final String A = "labela0001";
    private static final String B = "labelb0001";
    private static final String C = "labelc0001";
    private static final int SEEDS = 40;

    @Autowired
    private FillValueReports reports;

    @Autowired
    private TenantContexts contexts;

    @Autowired
    private TransactionTemplate transaction;

    /** One value row, as the oracle sees it. */
    private record Row(UUID id, UUID fill, int revision, String plant, String label, String root, boolean target,
            LocalDate period, Integer startMonth, String point, BigDecimal number, String text) {

        Integer year() {
            if (period == null || startMonth == null) {
                return null;
            }
            return period.getYear() - (period.getMonthValue() < startMonth ? 1 : 0);
        }

        String shown() {
            return number != null ? number.toPlainString() : text;
        }
    }

    private record Facts(UUID owner, List<Row> rows) {
    }

    private Facts seed(TenantId tenant, Random random) throws SQLException {
        UUID owner = UUID.randomUUID();
        List<Row> rows = new ArrayList<>();
        long counter = 1_000_000L * (1 + random.nextInt(1000));
        int fills = 4 + random.nextInt(8);
        for (int f = 0; f < fills; f++) {
            UUID fill = UUID.randomUUID();
            int revision = 1 + random.nextInt(3);
            String plant = random.nextInt(8) == 0 ? null : PLANTS[random.nextInt(PLANTS.length)];
            Integer start = random.nextInt(6) == 0 ? null : 1 + random.nextInt(12);
            int values = 1 + random.nextInt(10);
            for (int v = 0; v < values; v++) {
                String label = new String[] {A, B, C}[random.nextInt(3)];
                String root = label.equals(C) ? B : label;
                boolean text = random.nextInt(10) == 0;
                LocalDate period = random.nextInt(6) == 0 ? null
                        : LocalDate.of(2026 + random.nextInt(2), 1 + random.nextInt(12), 1);
                String point = random.nextInt(3) == 0 ? POINTS[random.nextInt(POINTS.length)] : null;
                BigDecimal number = text ? null : BigDecimal.valueOf(random.nextInt(20_001) - 5_000, 2);
                rows.add(new Row(new UUID(++counter, counter), fill, revision, plant, label, root,
                        random.nextInt(5) == 0, period, start, point, number, text ? "t" + random.nextInt(4) : null));
            }
        }
        try (Connection connection = TestDatabase.ownerConnection();
                PreparedStatement insert = connection.prepareStatement("insert into sheet_fill_value (id, tenant_id, "
                        + "fill_object, fill_id, owner_object, owner_id, version_no, sheet_key, row_id, column_id, "
                        + "kind, text_value, number_value, label_id, part, period, point_name, context_dimension, "
                        + "period_start_month, created_by, updated_by) values (?, ?, 'Fill', ?, 'Template', ?, ?, "
                        + "'main', ?, 'c', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            int index = 0;
            for (Row row : rows) {
                insert.setObject(1, row.id());
                insert.setObject(2, tenant.value());
                insert.setObject(3, row.fill());
                insert.setObject(4, owner);
                insert.setInt(5, row.revision());
                insert.setString(6, "r" + index++);
                insert.setString(7, row.number() != null ? "NUMBER" : "TEXT");
                insert.setString(8, row.text());
                insert.setBigDecimal(9, row.number());
                insert.setString(10, row.label());
                insert.setString(11, row.target() ? "TARGET" : "VALUE");
                insert.setObject(12, row.period() == null ? null : Date.valueOf(row.period()), Types.DATE);
                insert.setString(13, row.point());
                insert.setString(14, row.plant());
                insert.setObject(15, row.startMonth(), Types.SMALLINT);
                insert.setObject(16, ACTOR);
                insert.setObject(17, ACTOR);
                insert.executeUpdate();
            }
        }
        return new Facts(owner, rows);
    }

    /** The fill-ins "the person may read": the ones of the odd Revisions, or the even ones, by a parameter. */
    private static RecordFragment visible(TenantId tenant, int parity) {
        return new RecordFragment("Fill", "select r.fill_id from sheet_fill_value r where r.tenant_id = :q1 "
                + "and r.fill_object = :q2 and mod(r.version_no, 2) = :q3",
                Map.of("q1", tenant.value(), "q2", "Fill", "q3", parity));
    }

    // ---- the random question and its oracle ----

    private record Question(Scope scope, List<Dimension> dimensions, List<Measure> measures, List<Order> order,
            int parity) {
    }

    private Question question(Facts facts, Random random) {
        List<LabelRef> labels = new ArrayList<>(List.of(new LabelRef(A, A), new LabelRef(B, B), new LabelRef(C, B)));
        if (random.nextBoolean()) {
            labels.remove(random.nextInt(labels.size()));
            if (labels.stream().noneMatch(ref -> ref.root().equals(B))) {
                labels.add(new LabelRef(B, B));
            }
        }
        List<Dimension> all = new ArrayList<>(List.of(Dimension.values()));
        java.util.Collections.shuffle(all, random);
        List<Dimension> dimensions = new ArrayList<>(all.subList(0, random.nextInt(4)));
        List<Measure> measures = new ArrayList<>();
        int count = 1 + random.nextInt(3);
        for (int index = 0; index < count; index++) {
            Aggregate aggregate = Aggregate.values()[random.nextInt(Aggregate.values().length)];
            String label = random.nextInt(3) == 0 ? null : new String[] {A, B}[random.nextInt(2)];
            measures.add(new Measure(label, random.nextInt(4) == 0 ? Part.TARGET : Part.VALUE, aggregate));
        }
        List<Order> order = new ArrayList<>();
        List<Object> candidates = new ArrayList<>(dimensions);
        for (int index = 0; index < measures.size(); index++) {
            if (measures.get(index).aggregate().ordered()) {
                candidates.add(index);
            }
        }
        java.util.Collections.shuffle(candidates, random);
        for (Object key : candidates.subList(0, Math.min(random.nextInt(3), candidates.size()))) {
            order.add(key instanceof Dimension dimension ? new Order(dimension, null, random.nextBoolean())
                    : new Order(null, (Integer) key, random.nextBoolean()));
        }
        List<String> contexts = random.nextInt(3) == 0 ? List.of(PLANTS[random.nextInt(3)], PLANTS[0]) : List.of();
        LocalDate from = random.nextInt(3) == 0 ? LocalDate.of(2026, 1 + random.nextInt(12), 1) : null;
        LocalDate before = random.nextInt(3) == 0 ? LocalDate.of(2027, 1 + random.nextInt(12), 1) : null;
        List<Integer> years = random.nextInt(4) == 0 ? List.of(2025 + random.nextInt(3)) : List.of();
        List<Integer> revisions = random.nextInt(4) == 0 ? List.of(1 + random.nextInt(3)) : List.of();
        List<String> points = random.nextInt(4) == 0 ? List.of(POINTS[random.nextInt(2)]) : List.of();
        BigDecimal least = random.nextInt(4) == 0 ? BigDecimal.valueOf(random.nextInt(50)) : null;
        BigDecimal most = random.nextInt(4) == 0 ? BigDecimal.valueOf(60 + random.nextInt(100)) : null;
        Scope scope = new Scope("Fill", "Template", facts.owner(), labels, contexts, from, before, years, revisions,
                points, least, most);
        return new Question(scope, dimensions, measures, order, random.nextInt(2));
    }

    /** The rows the scope keeps, as the oracle reads the conditions. */
    private static List<Row> kept(Question question, List<Row> rows) {
        Scope scope = question.scope();
        Map<String, String> roots = scope.labels().stream().collect(Collectors.toMap(LabelRef::id, LabelRef::root));
        return rows.stream().filter(row -> roots.containsKey(row.label()))
                .filter(row -> row.revision() % 2 == question.parity())
                .filter(row -> scope.contexts().isEmpty()
                        || (row.plant() != null && scope.contexts().contains(row.plant())))
                .filter(row -> scope.from() == null || (row.period() != null && !row.period().isBefore(scope.from())))
                .filter(row -> scope.before() == null
                        || (row.period() != null && row.period().isBefore(scope.before())))
                .filter(row -> scope.years().isEmpty() || (row.year() != null && scope.years().contains(row.year())))
                .filter(row -> scope.revisions().isEmpty() || scope.revisions().contains(row.revision()))
                .filter(row -> scope.points().isEmpty()
                        || (row.point() != null && scope.points().contains(row.point())))
                .filter(row -> scope.least() == null
                        || (row.number() != null && row.number().compareTo(scope.least()) >= 0))
                .filter(row -> scope.most() == null
                        || (row.number() != null && row.number().compareTo(scope.most()) <= 0)).toList();
    }

    private static String key(Dimension dimension, Row row) {
        return switch (dimension) {
            case CONTEXT -> row.plant();
            case MONTH -> row.period() == null ? null : row.period().toString();
            case FINANCIAL_YEAR -> row.year() == null ? null : row.year().toString();
            case LABEL -> row.root();
            case POINT -> row.point();
        };
    }

    private static String total(Measure measure, List<Row> group) {
        List<Row> in = group.stream().filter(row -> row.target() == (measure.part() == Part.TARGET))
                .filter(row -> measure.label() == null || row.root().equals(measure.label())).toList();
        List<BigDecimal> numbers = in.stream().map(Row::number).filter(Objects::nonNull).toList();
        return switch (measure.aggregate()) {
            case SUM -> numbers.isEmpty() ? null : numbers.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .toPlainString();
            case AVERAGE -> numbers.isEmpty() ? null : numbers.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                    .divide(BigDecimal.valueOf(numbers.size()), 30, RoundingMode.HALF_UP)
                    .setScale(10, RoundingMode.HALF_UP).toPlainString();
            case SMALLEST -> numbers.stream().min(Comparator.naturalOrder()).map(BigDecimal::toPlainString)
                    .orElse(null);
            case LARGEST -> numbers.stream().max(Comparator.naturalOrder()).map(BigDecimal::toPlainString)
                    .orElse(null);
            case COUNT -> Integer.toString(in.size());
            case COUNT_DISTINCT -> Long.toString(in.stream().map(Row::fill).distinct().count());
            case LATEST -> in.stream().max(Comparator.comparing((Row row) -> row.period(),
                    Comparator.nullsFirst(Comparator.naturalOrder())).thenComparing(Row::id))
                    .map(Row::shown).orElse(null);
        };
    }

    /** Every group of the question in its order, as the cells of the answer: dimensions then totals. */
    private static List<List<String>> oracle(Question question, List<Row> rows) {
        Map<List<String>, List<Row>> groups = new LinkedHashMap<>();
        for (Row row : kept(question, rows)) {
            List<String> key = question.dimensions().stream().map(d -> key(d, row)).toList();
            groups.computeIfAbsent(key, k -> new ArrayList<>())
                    .add(row);
        }
        if (question.dimensions().isEmpty() && groups.isEmpty()) {
            groups.put(List.of(), List.of());
        }
        List<List<String>> table = new ArrayList<>();
        groups.forEach((dimensions, group) -> {
            List<String> cells = new ArrayList<>(dimensions);
            question.measures().forEach(measure -> cells.add(total(measure, group)));
            table.add(cells);
        });
        List<Order> keys = new Totals(question.scope(), question.dimensions(), question.measures(), question.order(),
                1, null).keys();
        Comparator<List<String>> comparator = (left, right) -> 0;
        for (Order key : keys) {
            int position = key.dimension() != null ? question.dimensions().indexOf(key.dimension())
                    : question.dimensions().size() + key.measure();
            boolean numeric = key.measure() != null || key.dimension() == Dimension.FINANCIAL_YEAR;
            Comparator<String> by = numeric ? Comparator.comparing(BigDecimal::new) : Comparator.<String>naturalOrder();
            Comparator<String> directed = key.descending() ? by.reversed() : by;
            comparator = comparator.thenComparing(row -> row.get(position), Comparator.nullsLast(directed));
        }
        table.sort(comparator);
        return table;
    }

    /** The pages the engine gives, followed by their cursors, put end to end. */
    private List<List<String>> engine(TenantId tenant, Question question, int pageSize) {
        List<List<String>> all = new ArrayList<>();
        List<String> after = null;
        for (int page = 0; page < 200; page++) {
            Totals asked = new Totals(question.scope(), question.dimensions(), question.measures(),
                    question.order(), pageSize, after);
            Result result = contexts.call(TenantContext.of(tenant), () -> transaction.execute(status ->
                    reports.totals(asked, visible(tenant, question.parity()))));
            all.addAll(result.rows());
            if (!result.more()) {
                return all;
            }
            List<String> last = result.rows().get(result.rows().size() - 1);
            after = new ArrayList<>();
            for (Order key : asked.keys()) {
                after.add(last.get(key.dimension() != null ? question.dimensions().indexOf(key.dimension())
                        : question.dimensions().size() + key.measure()));
            }
        }
        throw new AssertionError("the pages never ended");
    }

    private static boolean sameCells(List<String> expected, List<String> actual) {
        if (expected.size() != actual.size()) {
            return false;
        }
        for (int index = 0; index < expected.size(); index++) {
            String left = expected.get(index);
            String right = actual.get(index);
            if (left == null || right == null) {
                if (left != right) {
                    return false;
                }
            } else if (!left.equals(right) && !numbersEqual(left, right)) {
                return false;
            }
        }
        return true;
    }

    private static boolean numbersEqual(String left, String right) {
        try {
            return new BigDecimal(left).compareTo(new BigDecimal(right)) == 0 && !left.contains("-0");
        } catch (NumberFormatException e) {
            return false;
        }
    }

    @Test
    void theTotalsOfRandomQuestionsEqualTheReferenceInterpreterPageByPage() throws SQLException {
        TenantId tenant = TenantFixtures.createActiveTenant().id();
        int groups = 0;
        for (int seed = 0; seed < SEEDS; seed++) {
            Random random = new Random(seed);
            Facts facts = seed(tenant, random);
            for (int q = 0; q < 6; q++) {
                Question question = question(facts, random);
                int pageSize = 1 + random.nextInt(4);
                List<List<String>> expected = oracle(question, facts.rows());
                List<List<String>> actual = engine(tenant, question, pageSize);
                String where = "seed " + seed + ", question " + q + ", page size " + pageSize + ": "
                        + question.dimensions() + " " + question.measures() + " " + question.order();
                assertThat(actual).as(where + " (the number of groups)").hasSameSizeAs(expected);
                for (int row = 0; row < expected.size(); row++) {
                    assertThat(sameCells(expected.get(row), actual.get(row)))
                            .as(where + " row " + row + " expected " + expected.get(row) + " but was "
                                    + actual.get(row)).isTrue();
                }
                groups += expected.size();
            }
        }
        assertThat(groups).as("the seeds did exercise the statement").isGreaterThan(300);
    }
}
