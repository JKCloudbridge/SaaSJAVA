package app.platform.data.internal;

import app.platform.data.GroupPlan;
import app.platform.data.QueryPlan;
import app.platform.data.RecordGrouping;
import app.platform.security.Admission;
import app.platform.security.internal.ReportViewers;
import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sheets.FillValueReports;
import app.platform.sheets.internal.EngineBridge;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Array;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sprint R0 harness (benchmark/reports, outside the build and CI): measures totals by group over the value store
 * under record security. The security condition is the product's own: the description comes from the product's
 * resolver (ReportViewers), AdmissionPlans turns it into a plan and JsonbQuerySql into the statement text. Usage:
 * ReportsRunner outputFolder [mode=default|custom] [runs=50] [only=a,b,c,d,t7]. Needs the scratch database
 * (run-reports-benchmark.ps1). Statement text and numbers only; no value of any record is ever printed.
 */
public final class ReportsRunner {

    private static final Pattern NAMED = Pattern.compile("(?<![:\\w]):([A-Za-z_][A-Za-z0-9_]*)");
    private static final String DB = "127.0.0.1:55433/bench";
    private static final int PAGE = 50;
    private static final int SCAN_LIMIT = 50_000;

    private final String mode;
    private int runs;
    private final Set<String> only;
    private final Connection owner;
    private final Connection app;
    private final StringBuilder csv = new StringBuilder("id,candidate,query,viewer,mode,n,rows,p50_ms,p95_ms,max_ms,first_ms,note\n");
    private final StringBuilder plans = new StringBuilder();
    private final List<String> log = new ArrayList<>();
    private final UUID tenantA;
    private final UUID tenantB;

    /** A viewer: the name, and the condition of the statement or null when the viewer reaches every record. */
    record Viewer(String name, JsonbQuerySql.Condition condition, QueryPlan.Node node) {
    }

    /** What one measured call produced. */
    record Outcome(long rows, boolean complete, String note) {
    }

    @FunctionalInterface
    interface Call {
        Outcome run(int i) throws SQLException;
    }

    private ReportsRunner(String mode, int runs, Set<String> only) throws SQLException {
        this.mode = mode;
        this.runs = runs;
        this.only = only;
        String threshold = mode.equals("custom") ? "0" : "5";
        owner = DriverManager.getConnection("jdbc:postgresql://" + DB + "?prepareThreshold=" + threshold, "postgres", "bench");
        app = DriverManager.getConnection("jdbc:postgresql://" + DB + "?prepareThreshold=" + threshold, "platform_app", "bench");
        tenantA = uuid("select r0_tenant(1)");
        tenantB = uuid("select r0_tenant(2)");
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);
        String mode = "default";
        int runs = 50;
        Set<String> only = Set.of("a", "b", "c", "d", "t7", "list");
        for (int i = 1; i < args.length; i++) {
            String[] kv = args[i].split("=", 2);
            switch (kv[0]) {
                case "mode" -> mode = kv[1];
                case "runs" -> runs = Integer.parseInt(kv[1]);
                case "only" -> only = Set.of(kv[1].split(","));
                case "savefix" -> FIXED = kv[1].equals("on");
                default -> throw new IllegalArgumentException(kv[0]);
            }
        }
        ReportsRunner runner = new ReportsRunner(mode, runs, only);
        try {
            runner.guards();
            runner.measure();
        } finally {
            Files.writeString(out.resolve("raw-" + mode + ".csv"), runner.csv.toString());
            Files.writeString(out.resolve("plans-" + mode + ".txt"), runner.plans.toString());
            Files.writeString(out.resolve("log-" + mode + ".txt"), String.join("\n", runner.log) + "\n");
        }
    }

    // ---------------------------------------------------------------------------------------------------- guards

    /** Refuses to run when the connection could skip row level security (a measurement that lies). */
    private void guards() throws SQLException {
        try (ResultSet rs = app.createStatement().executeQuery(
                "select rolsuper, rolbypassrls from pg_roles where rolname = current_user")) {
            rs.next();
            if (rs.getBoolean(1) || rs.getBoolean(2)) {
                throw new IllegalStateException("The application role can bypass row level security.");
            }
        }
        try (ResultSet rs = owner.createStatement().executeQuery("select count(*) from pg_class where relname in "
                + "('object_record','sheet_fill_value','record_share','sheet_fill') and relrowsecurity and relforcerowsecurity")) {
            rs.next();
            if (rs.getInt(1) != 4) {
                throw new IllegalStateException("Row level security is not enabled and forced on all four tables.");
            }
        }
        // Without a tenant the application role must see nothing; with the other tenant it must not see tenant-a rows.
        app.setAutoCommit(false);
        try (ResultSet rs = app.createStatement().executeQuery("select count(*) from sheet_fill_value")) {
            rs.next();
            if (rs.getLong(1) != 0) {
                throw new IllegalStateException("The application role saw rows with no tenant set.");
            }
        }
        app.rollback();
        long cross = inTenant(tenantB, c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "select count(*) from sheet_fill_value where tenant_id = ?")) {
                ps.setObject(1, tenantA);
                ResultSet rs = ps.executeQuery();
                rs.next();
                return rs.getLong(1);
            }
        });
        if (cross != 0) {
            throw new IllegalStateException("Tenant-b read a row of tenant-a.");
        }
        log.add("guards ok: application role cannot bypass, security forced on 4 tables, no rows without tenant, "
                + "no cross-tenant rows");
    }

    private interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    private <T> T inTenant(UUID tenant, Work<T> work) throws SQLException {
        app.setAutoCommit(false);
        try {
            try (PreparedStatement ps = app.prepareStatement(
                    "select set_config('application_name', 'r0', true), set_config('app.current_tenant', ?, true)")) {
                ps.setString(1, tenant.toString());
                ps.execute();
            }
            T result = work.run(app);
            app.commit();
            return result;
        } catch (SQLException | RuntimeException e) {
            app.rollback();
            throw e;
        }
    }

    private UUID uuid(String sql) throws SQLException {
        try (ResultSet rs = owner.createStatement().executeQuery(sql)) {
            rs.next();
            return (UUID) rs.getObject(1);
        }
    }

    private List<UUID> uuids(String sql) throws SQLException {
        List<UUID> list = new ArrayList<>();
        try (ResultSet rs = owner.createStatement().executeQuery(sql)) {
            while (rs.next()) {
                list.add((UUID) rs.getObject(1));
            }
        }
        return list;
    }

    // ----------------------------------------------------------------------------------------------- statements

    /** Binds the named parameters of the statement text in order of appearance. */
    private PreparedStatement bind(Connection c, String sql, Map<String, Object> params) throws SQLException {
        Matcher m = NAMED.matcher(sql);
        StringBuilder text = new StringBuilder();
        List<Object> values = new ArrayList<>();
        while (m.find()) {
            String name = m.group(1);
            if (!params.containsKey(name)) {
                throw new IllegalStateException("No value for :" + name);
            }
            values.add(params.get(name));
            m.appendReplacement(text, "?");
        }
        m.appendTail(text);
        PreparedStatement ps = c.prepareStatement(text.toString());
        for (int i = 0; i < values.size(); i++) {
            Object v = values.get(i);
            if (v instanceof LocalDate d) {
                ps.setDate(i + 1, Date.valueOf(d));
            } else if (v instanceof String s) {
                ps.setString(i + 1, s);
            } else {
                ps.setObject(i + 1, v);
            }
        }
        return ps;
    }

    private static Map<String, Object> merge(JsonbQuerySql.Condition condition, Object... kv) {
        Map<String, Object> params = new HashMap<>();
        if (condition != null) {
            params.putAll(condition.params());
        }
        for (int i = 0; i < kv.length; i += 2) {
            params.put((String) kv[i], kv[i + 1]);
        }
        return params;
    }

    /** The headers a viewer reaches (the product's own conditions: tenant, object, live, the admission). */
    private static String visible(JsonbQuerySql.Condition c, boolean approved, String select) {
        return "select " + select + " from object_record r where r.tenant_id = :tenant and r.object_api_name = :object "
                + "and r.deleted_at is null" + (approved ? " and r.s_text_2 = 'APPROVED'" : "")
                + (c == null ? "" : " and (" + c.sql() + ")");
    }

    private static final String VALUES_OF_LABEL = "from sheet_fill_value v where v.tenant_id = :tenant "
            + "and v.owner_object = 'InspectionTemplate' and v.owner_id = :template and v.label_id = :label "
            + "and v.part = 'VALUE' and v.period >= :from and v.period < :to";
    private static final String VALUES_OF_PLANT_YEAR = "from sheet_fill_value v where v.tenant_id = :tenant "
            + "and v.owner_object = 'InspectionTemplate' and v.owner_id = :template and v.context_dimension = :plant "
            + "and v.context_period = :fy and v.label_id is not null";
    private static final String POINTS = "from sheet_fill_value v where v.tenant_id = :tenant "
            + "and v.owner_object = 'InspectionTemplate' and v.owner_id = :template and v.label_id is not null "
            + "and v.part = 'VALUE' and (v.period, v.id) > (cast(:cp as date), cast(:cid as uuid))";

    /** One measured call that runs a statement in a transaction and counts the rows it fetched. */
    private Outcome query(UUID tenant, String sql, Map<String, Object> params) throws SQLException {
        return inTenant(tenant, c -> {
            try (PreparedStatement ps = bind(c, sql, params); ResultSet rs = ps.executeQuery()) {
                long rows = 0;
                while (rs.next()) {
                    rows++;
                }
                return new Outcome(rows, true, "");
            }
        });
    }

    private void explain(String id, UUID tenant, String sql, Map<String, Object> params) {
        try {
            String text = inTenant(tenant, c -> {
                StringBuilder sb = new StringBuilder();
                try (PreparedStatement ps = bind(c, "explain (analyze, buffers, settings) " + sql, params);
                        ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        sb.append(rs.getString(1)).append('\n');
                    }
                }
                return sb.toString();
            });
            plans.append("==== ").append(id).append(" (").append(mode).append(")\n").append(text).append('\n');
        } catch (SQLException e) {
            plans.append("==== ").append(id).append(" explain failed: ").append(e.getSQLState()).append('\n');
        }
    }

    // ----------------------------------------------------------------------------------------------- measuring

    private record Stats(int n, double p50, double p95, double max, double first, long rows, boolean complete,
            String note) {
    }

    private Stats time(Call call, int n) throws SQLException {
        long t0 = System.nanoTime();
        Outcome firstOutcome = call.run(0);
        double first = (System.nanoTime() - t0) / 1e6;
        if (first > 20_000) {
            return new Stats(1, first, first, first, first, firstOutcome.rows(), false, "slow: only one run");
        }
        for (int i = 1; i <= 5; i++) {
            call.run(i);
        }
        List<Double> times = new ArrayList<>();
        long rows = 0;
        boolean complete = true;
        String note = firstOutcome.note();
        for (int i = 0; i < n; i++) {
            long s = System.nanoTime();
            Outcome o = call.run(100 + i);
            times.add((System.nanoTime() - s) / 1e6);
            rows = Math.max(rows, o.rows());
            complete &= o.complete();
            if (!o.note().isEmpty()) {
                note = o.note();
            }
        }
        Collections.sort(times);
        double p95 = times.get((int) Math.ceil(times.size() * 0.95) - 1);
        return new Stats(n, times.get(times.size() / 2), p95, times.get(times.size() - 1), first, rows, complete, note);
    }

    private Stats record(String id, String candidate, String queryName, String viewer, Call call) {
        try {
            Stats s = time(call, runs);
            csv.append(String.format(Locale.ROOT, "%s,%s,%s,%s,%s,%d,%d,%.2f,%.2f,%.2f,%.2f,%s%n", id, candidate, queryName,
                    viewer, mode, s.n(), s.rows(), s.p50(), s.p95(), s.max(), s.first(),
                    (s.complete() ? "" : "INCOMPLETE ") + s.note()));
            System.out.printf(Locale.ROOT, "%-6s %-10s %-3s %-4s p50 %8.2f p95 %8.2f ms rows %d %s%n", id, candidate,
                    queryName, viewer, s.p50(), s.p95(), s.rows(), s.complete() ? "" : "INCOMPLETE");
            return s;
        } catch (SQLException e) {
            csv.append(id).append(',').append(candidate).append(',').append(queryName).append(',').append(viewer).append(',')
                    .append(mode).append(",0,0,0,0,0,0,ERROR ").append(e.getSQLState()).append('\n');
            System.out.println("ERROR " + id + " " + candidate + " " + queryName + " " + viewer + " " + e.getMessage());
            return null;
        }
    }

    private QueryPlan.Node node(Admission admission) {
        return new AdmissionPlans(null, null, null).conditionOf(null, admission).orElse(null);
    }

    private JsonbQuerySql.Condition condition(Admission admission) {
        java.util.Optional<QueryPlan.Node> node = new AdmissionPlans(null, null, null).conditionOf(null, admission);
        return node.map(JsonbQuerySql::condition).orElse(null);
    }

    private void measure() throws SQLException, InterruptedException {
        // parameters the data has (read as the owner; the measured statements run as the application role)
        List<UUID> monthly = uuids("select distinct template_id from r0_fill where k = 1 and shape = 'M' order by 1");
        List<UUID> yearly = uuids("select distinct template_id from r0_fill where k = 1 and shape = 'Y' order by 1");
        List<UUID> listed = uuids("select distinct template_id from r0_fill where k = 1 and shape = 'L' order by 1");
        Map<UUID, Integer> templateNo = new HashMap<>();
        try (ResultSet rs = owner.createStatement().executeQuery("select distinct template_id, t from r0_fill where k = 1")) {
            while (rs.next()) {
                templateNo.put((UUID) rs.getObject(1), rs.getInt(2));
            }
        }

        UUID u2 = uuid("select r0_user(1, 80001)");
        UUID u3 = uuid("select r0_user(1, 90001)");
        UUID u4 = uuid("select r0_user(1, 95001)");
        Set<UUID> g2 = new java.util.HashSet<>(uuids("select r0_group(1, g) from generate_series(1, 1) g where false union all select r0_group(1, 7) union all select r0_group(1, 41) union all select r0_group(1, 42)"));
        Set<UUID> g3 = Set.copyOf(uuids("select r0_group(1, 43)"));
        Set<UUID> g4 = Set.copyOf(uuids("select r0_group(1, 44)"));
        List<UUID> r = uuids("select r0_role(1, g) from generate_series(1, 6) g order by g");
        Admission a2 = ReportViewers.read(u2, g2, r.get(4), Set.of(r.get(4), r.get(1), r.get(0)), Set.of(), true);
        Admission a3 = ReportViewers.read(u3, g3, r.get(3), Set.of(r.get(3), r.get(2), r.get(1), r.get(0)),
                Set.of(uuid("select r0_user(1, 90002)"), uuid("select r0_user(1, 90003)")), true);
        Admission a4 = ReportViewers.read(u4, g4, r.get(5), Set.of(r.get(5), r.get(1), r.get(0)), Set.of(), true);
        List<Viewer> viewers = List.of(new Viewer("V1", null, null), new Viewer("V2", condition(a2), node(a2)),
                new Viewer("V3", condition(a3), node(a3)), new Viewer("V4", condition(a4), node(a4)));
        for (Viewer v : viewers) {
            log.add(v.name() + " statement: " + (v.condition() == null ? "(no condition: view-all)" : v.condition().sql()));
        }
        log.add("V2 admission: " + a2 + "  V3: " + a3 + "  V4: " + a4);
        String plant = "plant-07";

        if (only.contains("a")) {
            for (Viewer v : viewers) {
                queryA(v, true, monthly, plant);
                queryA(v, false, monthly, plant);
            }
        }
        if (only.contains("b")) {
            for (Viewer v : viewers) {
                queryB(v, yearly, plant);
            }
        }
        if (only.contains("c")) {
            for (Viewer v : viewers) {
                queryC(v);
            }
        }
        if (only.contains("d")) {
            for (Viewer v : viewers) {
                queryD(v, monthly);
            }
        }
        if (only.contains("list")) {
            queryList(viewers.get(0), listed);
            queryList(viewers.get(1), listed);
        }
        if (only.contains("rollup")) {
            rollup(monthly, yearly);
        }
        if (only.contains("engine")) {
            engine(viewers, monthly, yearly, plant);
        }
        if (only.contains("t7e")) {
            concurrency(viewers.get(1), "engine", i -> engineA(viewers.get(1), true, monthly, i));
        }
        if (only.contains("t7")) {
            JsonbQuerySql.Condition c = viewers.get(1).condition();
            String semi = SELECT_A + VALUES_OF_LABEL + " and v.fill_id in (" + visible(c, true, "r.id") + ")" + GROUP_A;
            concurrency(viewers.get(1), "A-semi", i -> query(tenantA, semi, aParams(c, monthly, i, plant)));
        }
        for (String line : log) {
            System.out.println(line.length() > 300 ? line.substring(0, 300) + "..." : line);
        }
    }

    private Map<String, Object> aParams(JsonbQuerySql.Condition c, List<UUID> templates, int i, String plant) {
        int year = 2019 + (i % 8);
        UUID template = templates.get(i % templates.size());
        int label = 1 + (i * 7) % 40;
        return merge(c, "tenant", tenantA, "object", "InspectionFill", "template", template,
                "label", "m" + String.format("%02d", templateNoOf(template)) + String.format("%05d", label),
                "from", LocalDate.of(year, 1, 1), "to", LocalDate.of(year + 1, 1, 1), "plant", plant);
    }

    private final Map<UUID, Integer> numbers = new HashMap<>();

    private int templateNoOf(UUID id) throws RuntimeException {
        return numbers.computeIfAbsent(id, k -> {
            try (ResultSet rs = owner.createStatement().executeQuery(
                    "select t from r0_fill where template_id = '" + k + "' limit 1")) {
                rs.next();
                return rs.getInt(1);
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    // ------------------------------------------------------------------------ Sprint R1: through the engine

    private final Map<UUID, List<String>> labelCache = new HashMap<>();

    /** The labels a template's values carry (read as the owner; the measured statements run as the application role). */
    private List<String> labelsOf(UUID template) {
        return labelCache.computeIfAbsent(template, key -> {
            List<String> labels = new ArrayList<>();
            try (ResultSet rs = owner.createStatement().executeQuery("select distinct label_id from sheet_fill_value "
                    + "where owner_id = '" + key + "' and label_id is not null order by 1")) {
                while (rs.next()) {
                    labels.add(rs.getString(1));
                }
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
            return labels;
        });
    }

    /** The fill-ins a viewer may read, as the product's own fragment makes it (approved only, as the platform asks). */
    private RecordFragment fragment(Viewer v, boolean secured) {
        List<QueryPlan.Node> parts = new ArrayList<>();
        parts.add(new QueryPlan.Test(new QueryPlan.Slot("s_text_2", "status", QueryPlan.ValueKind.TEXT),
                QueryPlan.Compare.IN, List.of("APPROVED")));
        if (secured && v.node() != null) {
            parts.add(v.node());
        }
        return DefaultVisibleRecords.fragment("InspectionFill", tenantA, parts);
    }

    private static FillValueReports.Scope scope(UUID template, List<String> labels, List<String> contexts,
            LocalDate from, LocalDate before, List<Integer> years) {
        return new FillValueReports.Scope("InspectionFill", "InspectionTemplate", template,
                labels.stream().map(id -> new FillValueReports.LabelRef(id, id)).toList(), contexts, from, before,
                years, List.of(), List.of(), null, null);
    }

    /** The scope of a question that reads every label of the template (the engine then drops the label condition). */
    private FillValueReports.Scope everyLabel(UUID template, List<String> contexts, LocalDate from, LocalDate before) {
        return new FillValueReports.Scope("InspectionFill", "InspectionTemplate", template,
                labelsOf(template).stream().map(id -> new FillValueReports.LabelRef(id, id)).toList(), contexts, from,
                before, List.of(), List.of(), List.of(), null, null, true);
    }

    /** T1, T2, T6, T7, T8 (a): one label by plant and month for one year. */
    private Outcome engineA(Viewer v, boolean secured, List<UUID> templates, int i) throws SQLException {
        int year = 2019 + (i % 8);
        UUID template = templates.get(i % templates.size());
        List<String> labels = labelsOf(template);
        String label = labels.get(((i * 7) % 40) % labels.size());
        FillValueReports.Totals totals = new FillValueReports.Totals(scope(template, List.of(label), List.of(),
                LocalDate.of(year, 1, 1), LocalDate.of(year + 1, 1, 1), List.of()),
                List.of(FillValueReports.Dimension.CONTEXT, FillValueReports.Dimension.MONTH),
                List.of(new FillValueReports.Measure(null, FillValueReports.Part.VALUE, FillValueReports.Aggregate.SUM),
                        new FillValueReports.Measure(null, FillValueReports.Part.VALUE,
                                FillValueReports.Aggregate.COUNT)), List.of(), 1000, null);
        EngineBridge.Statement statement = EngineBridge.totals(totals, fragment(v, secured), tenantA);
        return query(tenantA, statement.sql(), statement.parameters());
    }

    /**
     * T4 (c) through the record store's grouping (R1D, ADR-0311): the very statement {@code Records.group} runs, for the
     * question "count by plant and status" of the fill-in header, under the viewer's security condition.
     */
    private Outcome engineC(Viewer v) throws SQLException {
        GroupPlan plan = new GroupPlan("InspectionFill", v.node(),
                List.of(new GroupPlan.PlanKey(new QueryPlan.Slot("s_text_1", "plant", QueryPlan.ValueKind.TEXT), null),
                        new GroupPlan.PlanKey(new QueryPlan.Slot("s_text_2", "status", QueryPlan.ValueKind.TEXT),
                                null)),
                List.of(new GroupPlan.PlanTotal(RecordGrouping.Aggregate.COUNT, null)),
                List.of(new GroupPlan.PlanOrder(false, 0, false), new GroupPlan.PlanOrder(false, 1, false)), null,
                1001);
        JsonbQuerySql.GroupBuilt built = JsonbQuerySql.buildGroup(plan);
        String sql = "select * from (select " + built.select() + " from object_record where tenant_id = :tenant "
                + "and object_api_name = :object and deleted_at is null and (" + built.filter() + ") group by "
                + built.groupBy() + ") g " + built.after() + " order by " + built.order() + " limit :limit";
        Map<String, Object> params = new LinkedHashMap<>(built.params());
        params.put("tenant", tenantA);
        params.put("object", "InspectionFill");
        params.put("limit", 1001);
        return query(tenantA, sql, params);
    }

    /** T3 (b): the table of one plant and one financial year of a yearly template: every label by month. */
    private Outcome engineB(Viewer v, List<UUID> yearly, String plant, int i) throws SQLException {
        UUID template = yearly.get(i % yearly.size());
        FillValueReports.Totals totals = new FillValueReports.Totals(scope(template, labelsOf(template),
                List.of(plant), null, null, List.of(2017 + (i % 10))),
                List.of(FillValueReports.Dimension.LABEL, FillValueReports.Dimension.MONTH),
                List.of(new FillValueReports.Measure(null, FillValueReports.Part.VALUE, FillValueReports.Aggregate.SUM),
                        new FillValueReports.Measure(null, FillValueReports.Part.TARGET,
                                FillValueReports.Aggregate.SUM)), List.of(), 1000, null);
        EngineBridge.Statement statement = EngineBridge.totals(totals, fragment(v, true), tenantA);
        return query(tenantA, statement.sql(), statement.parameters());
    }

    /** T5 (d): the first page of the points list and pages 2 to 20, by the engine's keyset. */
    private void engineD(Viewer v, List<UUID> monthly) throws SQLException {
        List<Double> first = new ArrayList<>();
        List<Double> later = new ArrayList<>();
        int sessions = Math.max(5, runs / 4);
        for (int s = -2; s < sessions; s++) {
            UUID template = monthly.get(Math.abs(s) % monthly.size());
            LocalDate afterPeriod = null;
            UUID afterId = null;
            for (int page = 0; page < 20; page++) {
                FillValueReports.Rows rows = new FillValueReports.Rows(everyLabel(template, List.of(),
                        null, null), FillValueReports.Part.VALUE, PAGE, afterPeriod, afterId, false);
                EngineBridge.Statement statement = EngineBridge.rows(rows, fragment(v, true), tenantA);
                long t0 = System.nanoTime();
                String[] last = inTenant(tenantA, con -> {
                    String period = null;
                    String id = null;
                    try (PreparedStatement ps = bind(con, statement.sql(), statement.parameters());
                            ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            period = rs.getString(3);
                            id = rs.getString(9);
                        }
                    }
                    return new String[] {period, id};
                });
                double ms = (System.nanoTime() - t0) / 1e6;
                if (s >= 0) {
                    (page == 0 ? first : later).add(ms);
                }
                if (last[0] == null || ms > 5000) {
                    break;
                }
                afterPeriod = LocalDate.parse(last[0]);
                afterId = UUID.fromString(last[1]);
            }
        }
        addPageStats("engine", v.name(), first, later);
    }

    /** The thresholds T1 to T8 asked of the engine's own statements (T4, counts by status, is not an engine question). */
    private void engine(List<Viewer> viewers, List<UUID> monthly, List<UUID> yearly, String plant) throws SQLException {
        for (Viewer v : viewers) {
            record("e-a", "engine", "a", v.name(), i -> engineA(v, true, monthly, i));
            record("e-a", "engine-nosec", "a", v.name(), i -> engineA(v, false, monthly, i));
            record("e-b", "engine", "b", v.name(), i -> engineB(v, yearly, plant, i));
            engineD(v, monthly);
            record("e-c", "engine", "c", v.name(), i -> engineC(v));
        }
        log.add("T4 (counts of fill-ins by status and plant) is answered since R1D by the record store's own grouping "
                + "(JsonbQuerySql.buildGroup, the statement of Records.group): rows e-c.");
        UUID template = monthly.get(3);
        FillValueReports.Totals totals = new FillValueReports.Totals(scope(template, List.of(labelsOf(template).get(0)),
                List.of(), LocalDate.of(2022, 1, 1), LocalDate.of(2023, 1, 1), List.of()),
                List.of(FillValueReports.Dimension.CONTEXT, FillValueReports.Dimension.MONTH),
                List.of(new FillValueReports.Measure(null, FillValueReports.Part.VALUE,
                        FillValueReports.Aggregate.SUM)), List.of(), 1000, null);
        for (Viewer v : viewers) {
            EngineBridge.Statement statement = EngineBridge.totals(totals, fragment(v, true), tenantA);
            explain("e-a/engine/" + v.name(), tenantA, statement.sql(), statement.parameters());
        }
    }

    private static final String GROUP_A = " group by 1, 2 order by 1, 2";
    private static final String SELECT_A = "select v.context_dimension, v.period, sum(v.number_value), count(*) ";

    /** Query (a). Candidate A (one statement, semi-join and exists), B (ids, then totals) and C (ids, rows, Java). */
    private void queryA(Viewer v, boolean secured, List<UUID> templates, String plant) {
        JsonbQuerySql.Condition c = secured ? v.condition() : null;
        String tag = secured ? "" : "-nosec";
        String semi = SELECT_A + VALUES_OF_LABEL + " and v.fill_id in (" + visible(c, true, "r.id") + ")" + GROUP_A;
        String exists = SELECT_A + VALUES_OF_LABEL + " and exists (select 1 from object_record r where r.id = v.fill_id "
                + "and r.tenant_id = :tenant and r.object_api_name = :object and r.deleted_at is null "
                + "and r.s_text_2 = 'APPROVED'" + (c == null ? "" : " and (" + c.sql() + ")") + ")" + GROUP_A;
        record("a", "A-semi" + tag, "a", v.name(), i -> query(tenantA, semi, aParams(c, templates, i, plant)));
        explain("a/A-semi" + tag + "/" + v.name(), tenantA, semi, aParams(c, templates, 3, plant));
        record("a", "A-exists" + tag, "a", v.name(), i -> query(tenantA, exists, aParams(c, templates, i, plant)));
        explain("a/A-exists" + tag + "/" + v.name(), tenantA, exists, aParams(c, templates, 3, plant));
        if (!secured) {
            return;
        }
        // B: the identifiers first (nothing to ask for a viewer who reaches every record: the semi-join without a
        // condition is the answer), then the totals over the identifiers
        String ids = visible(c, true, "r.id") + " limit 200000";
        String totals = SELECT_A + VALUES_OF_LABEL + " and v.fill_id = any(:ids)" + GROUP_A;
        record("a", "B", "a", v.name(), i -> {
            if (c == null) {
                return query(tenantA, SELECT_A + VALUES_OF_LABEL + " and v.fill_id in ("
                        + visible(null, true, "r.id") + ")" + GROUP_A, aParams(null, templates, i, plant));
            }
            return inTenant(tenantA, con -> {
                List<UUID> found = new ArrayList<>();
                try (PreparedStatement ps = bind(con, ids, aParams(c, templates, i, plant)); ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        found.add((UUID) rs.getObject(1));
                    }
                }
                Map<String, Object> p = aParams(null, templates, i, plant);
                Array arr = con.createArrayOf("uuid", found.toArray());
                p.put("ids", arr);
                long rows = 0;
                try (PreparedStatement ps = bind(con, totals, p); ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        rows++;
                    }
                }
                return new Outcome(rows, true, "ids=" + found.size());
            });
        });
        // C: the identifiers (at most the scan limit), the raw values, the totals in memory; the memory is measured
        String raw = "select v.context_dimension, v.period, v.number_value " + VALUES_OF_LABEL + " and v.fill_id = any(:ids)";
        String idsLimited = visible(c, true, "r.id") + " limit " + (SCAN_LIMIT + 1);
        record("a", "C", "a", v.name(), i -> inTenant(tenantA, con -> {
            List<UUID> found = new ArrayList<>();
            try (PreparedStatement ps = bind(con, idsLimited, aParams(c, templates, i, plant)); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    found.add((UUID) rs.getObject(1));
                }
            }
            boolean complete = found.size() <= SCAN_LIMIT;
            if (!complete) {
                found = found.subList(0, SCAN_LIMIT);
            }
            Map<String, Object> p = aParams(null, templates, i, plant);
            p.put("ids", con.createArrayOf("uuid", found.toArray()));
            Map<String, double[]> sums = new HashMap<>();
            List<Object[]> held = new ArrayList<>();
            try (PreparedStatement ps = bind(con, raw, p); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    held.add(new Object[] {rs.getString(1), rs.getDate(2), rs.getBigDecimal(3)});
                }
            }
            for (Object[] row : held) {
                double[] cell = sums.computeIfAbsent(row[0] + "|" + row[1], k -> new double[2]);
                cell[0] += ((java.math.BigDecimal) row[2]).doubleValue();
                cell[1]++;
            }
            String note = "ids=" + found.size() + " heldBytes~" + heldBytes(held, found);
            return new Outcome(sums.size(), complete, note);
        }));
    }

    /** Live memory of what the Java side holds at the point where everything was read (T9): measured after a collection. */
    private static long heldBytes(List<Object[]> rows, List<UUID> ids) {
        System.gc();
        Runtime rt = Runtime.getRuntime();
        long used = rt.totalMemory() - rt.freeMemory();
        // the live objects include the two lists passed in; the figure is an upper bound of what the way holds
        return Math.max(0, used - BASE);
    }

    private static final long BASE;

    static {
        System.gc();
        Runtime rt = Runtime.getRuntime();
        BASE = rt.totalMemory() - rt.freeMemory();
    }

    private void queryB(Viewer v, List<UUID> yearly, String plant) {
        String semi = "select v.label_id, v.period, v.part, sum(v.number_value) " + VALUES_OF_PLANT_YEAR
                + " and v.fill_id in (" + visible(v.condition(), true, "r.id") + ") group by 1, 2, 3";
        String nosec = "select v.label_id, v.period, v.part, sum(v.number_value) " + VALUES_OF_PLANT_YEAR
                + " and v.fill_id in (" + visible(null, true, "r.id") + ") group by 1, 2, 3";
        java.util.function.IntFunction<Map<String, Object>> p = i -> merge(v.condition(), "tenant", tenantA,
                "object", "InspectionFill", "template", yearly.get(i % yearly.size()), "plant", plant, "fy", "FY" + (2017 + (i % 10)));
        java.util.function.IntFunction<Map<String, Object>> pn = i -> merge(null, "tenant", tenantA,
                "object", "InspectionFill", "template", yearly.get(i % yearly.size()), "plant", plant, "fy", "FY" + (2017 + (i % 10)));
        record("b", "A-semi", "b", v.name(), i -> query(tenantA, semi, p.apply(i)));
        explain("b/A-semi/" + v.name(), tenantA, semi, p.apply(3));
        record("b", "A-semi-nosec", "b", v.name(), i -> query(tenantA, nosec, pn.apply(i)));
        // B: the identifiers of the plant's fill-ins the viewer may read first, then the totals over them
        String ids = visible(v.condition(), true, "r.id") + " and r.s_text_1 = :plant and r.s_text_3 = :fy limit 200000";
        String totals = "select v.label_id, v.period, v.part, sum(v.number_value) " + VALUES_OF_PLANT_YEAR
                + " and v.fill_id = any(:ids) group by 1, 2, 3";
        record("b", "B", "b", v.name(), i -> inTenant(tenantA, con -> {
            List<UUID> found = new ArrayList<>();
            try (PreparedStatement ps = bind(con, ids, p.apply(i)); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    found.add((UUID) rs.getObject(1));
                }
            }
            Map<String, Object> q = pn.apply(i);
            q.put("ids", con.createArrayOf("uuid", found.toArray()));
            long rows = 0;
            try (PreparedStatement ps = bind(con, totals, q); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows++;
                }
            }
            return new Outcome(rows, true, "ids=" + found.size());
        }));
    }

    private void queryC(Viewer v) {
        String sql = "select r.s_text_1, r.s_text_2, count(*) from object_record r where r.tenant_id = :tenant "
                + "and r.object_api_name = :object and r.deleted_at is null"
                + (v.condition() == null ? "" : " and (" + v.condition().sql() + ")") + " group by 1, 2";
        java.util.function.IntFunction<Map<String, Object>> p = i -> merge(v.condition(), "tenant", tenantA, "object", "InspectionFill");
        record("c", "A", "c", v.name(), i -> query(tenantA, sql, p.apply(i)));
        explain("c/A/" + v.name(), tenantA, sql, p.apply(1));
        String rows = "select r.s_text_1, r.s_text_2 from object_record r where r.tenant_id = :tenant "
                + "and r.object_api_name = :object and r.deleted_at is null"
                + (v.condition() == null ? "" : " and (" + v.condition().sql() + ")") + " limit " + (SCAN_LIMIT + 1);
        record("c", "C", "c", v.name(), i -> inTenant(tenantA, con -> {
            Map<String, long[]> counts = new HashMap<>();
            long n = 0;
            try (PreparedStatement ps = bind(con, rows, p.apply(i)); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    n++;
                    if (n <= SCAN_LIMIT) {
                        counts.computeIfAbsent(rs.getString(1) + "|" + rs.getString(2), k -> new long[1])[0]++;
                    }
                }
            }
            return new Outcome(counts.size(), n <= SCAN_LIMIT, "read=" + Math.min(n, SCAN_LIMIT));
        }));
    }

    /** Query (d): the first page of the points list and the next 19 pages, by the cursor (period, id). */
    private void queryD(Viewer v, List<UUID> monthly) {
        String sql = "select v.id, v.period, v.context_dimension, v.label_id, v.number_value " + POINTS
                + " and v.fill_id in (" + visible(v.condition(), true, "r.id") + ") order by v.period, v.id limit " + PAGE;
        String ids = visible(v.condition(), true, "r.id") + " limit 200000";
        String pageB = "select v.id, v.period, v.context_dimension, v.label_id, v.number_value " + POINTS
                + " and v.fill_id = any(:ids) order by v.period, v.id limit " + PAGE;
        for (String candidate : new String[] {"A-semi", "B"}) {
            List<Double> first = new ArrayList<>();
            List<Double> later = new ArrayList<>();
            long[] pagesRead = new long[1];
            boolean tooSlow = false;
            int sessions = Math.max(5, runs / 4);
            try {
                for (int s = -2; s < sessions && !tooSlow; s++) {
                    UUID template = monthly.get(Math.abs(s) % monthly.size());
                    Map<String, Object> p = merge(v.condition(), "tenant", tenantA, "object", "InspectionFill",
                            "template", template, "cp", "0001-01-01", "cid", new UUID(0, 0));
                    String text = sql;
                    if (candidate.equals("B")) {
                        text = pageB;
                    }
                    UUID lastId = new UUID(0, 0);
                    String lastPeriod = "0001-01-01";
                    final String statement = text;
                    final Map<String, Object> base = p;
                    for (int page = 0; page < 20; page++) {
                        final String cp = lastPeriod;
                        final UUID cid = lastId;
                        long t0 = System.nanoTime();
                        String[] cursor = inTenant(tenantA, con -> {
                            Map<String, Object> q = new HashMap<>(base);
                            q.put("cp", cp);
                            q.put("cid", cid);
                            if (candidate.equals("B")) {
                                List<UUID> found = new ArrayList<>();
                                try (PreparedStatement ps = bind(con, ids, merge(v.condition(), "tenant", tenantA, "object", "InspectionFill"));
                                        ResultSet rs = ps.executeQuery()) {
                                    while (rs.next()) {
                                        found.add((UUID) rs.getObject(1));
                                    }
                                }
                                q.put("ids", con.createArrayOf("uuid", found.toArray()));
                            }
                            String lp = null;
                            String li = null;
                            try (PreparedStatement ps = bind(con, statement, q); ResultSet rs = ps.executeQuery()) {
                                while (rs.next()) {
                                    li = rs.getObject(1).toString();
                                    lp = rs.getDate(2).toString();
                                }
                            }
                            return new String[] {lp, li};
                        });
                        double ms = (System.nanoTime() - t0) / 1e6;
                        if (s >= 0) {
                            (page == 0 ? first : later).add(ms);
                        }
                        if (ms > 5000) {
                            // a page that takes over 5 s fails every limit; stop measuring this way for this viewer
                            tooSlow = true;
                            break;
                        }
                        if (cursor[0] == null) {
                            break;
                        }
                        lastPeriod = cursor[0];
                        lastId = UUID.fromString(cursor[1]);
                        pagesRead[0]++;
                    }
                }
                if (candidate.equals("A-semi")) {
                    Map<String, Object> pe = merge(v.condition(), "tenant", tenantA, "object", "InspectionFill",
                            "template", monthly.get(3), "cp", "2022-01-01", "cid", new UUID(0, 0));
                    explain("d/A-semi/" + v.name(), tenantA, sql, pe);
                }
                addPageStats(candidate, v.name(), first, later);
                if (tooSlow) {
                    csv.append("d,").append(candidate).append(",d,").append(v.name()).append(',').append(mode)
                            .append(",1,0,0,0,0,0,TOO SLOW: a page took over 5 s; measurement stopped\n");
                    System.out.println("d      " + candidate + " " + v.name() + " TOO SLOW (a page over 5 s)");
                }
            } catch (SQLException e) {
                csv.append("d,").append(candidate).append(",d,").append(v.name()).append(',').append(mode)
                        .append(",0,0,0,0,0,0,ERROR ").append(e.getSQLState()).append('\n');
                System.out.println("ERROR d " + candidate + " " + v.name() + " " + e.getMessage());
            }
        }
    }

    private void addPageStats(String candidate, String viewer, List<Double> first, List<Double> later) {
        for (int k = 0; k < 2; k++) {
            List<Double> list = k == 0 ? first : later;
            if (list.isEmpty()) {
                continue;
            }
            Collections.sort(list);
            double p95 = list.get((int) Math.ceil(list.size() * 0.95) - 1);
            String name = k == 0 ? "d-first" : "d-later";
            csv.append(String.format(Locale.ROOT, "d,%s,%s,%s,%s,%d,0,%.2f,%.2f,%.2f,0,%n", candidate, name, viewer, mode,
                    list.size(), list.get(list.size() / 2), p95, list.get(list.size() - 1)));
            System.out.printf(Locale.ROOT, "d      %-10s %-7s %-4s p50 %8.2f p95 %8.2f ms n %d%n", candidate, name, viewer,
                    list.get(list.size() / 2), p95, list.size());
        }
    }

    /** The list shape (reported, not judged): first page of the points of a list template. */
    private void queryList(Viewer v, List<UUID> listed) {
        String sql = "select v.id, v.period, v.context_dimension, v.label_id, v.number_value " + POINTS
                + " and v.fill_id in (" + visible(v.condition(), true, "r.id") + ") order by v.period, v.id limit " + PAGE;
        record("list", "A-semi", "d", v.name(), i -> query(tenantA, sql, merge(v.condition(), "tenant", tenantA,
                "object", "InspectionFill", "template", listed.get(i % listed.size()), "cp", "0001-01-01",
                "cid", new UUID(0, 0))));
    }

    /** Candidate D: reads of the rolled-up table for the viewers it can express by plant, then T10 (write cost, correctness). */
    private void rollup(List<UUID> monthly, List<UUID> yearly) throws SQLException {
        String[][] byPlant = {{"V1", ""}, {"V2", " and plant = :plant"}, {"V3", null}, {"V4", " and false"}};
        for (String[] viewer : byPlant) {
            if (viewer[1] == null) {
                csv.append("rollup,D,a,V3,").append(mode).append(",0,0,0,0,0,0,NOT ANSWERABLE: shares and hierarchy are not plant rights\n");
                System.out.println("rollup D a V3 NOT ANSWERABLE (record-level shares and hierarchy)");
                continue;
            }
            String a = "select plant, period, sum(total) from r0_rollup where tenant_id = :tenant and template_id = :template "
                    + "and label_id = :label and part = 'VALUE' and status = 'APPROVED' and period >= :from and period < :to"
                    + viewer[1] + " group by 1, 2 order by 1, 2";
            record("rollup", "D", "a", viewer[0], i -> query(tenantA, a, aParams(null, monthly, i, "plant-07")));
            explain("a/D/" + viewer[0], tenantA, a, aParams(null, monthly, 3, "plant-07"));
            String b = "select label_id, period, part, sum(total) from r0_rollup where tenant_id = :tenant and template_id = :template "
                    + "and plant = :plant and status = 'APPROVED' and period >= :from and period < :to"
                    + (viewer[1].equals(" and false") ? " and false" : "") + " group by 1, 2, 3";
            if (!viewer[0].equals("V1")) {
                record("rollup", "D", "b", viewer[0], i -> {
                    int fy = 2017 + (i % 10);
                    return query(tenantA, b, merge(null, "tenant", tenantA, "template", yearly.get(i % yearly.size()),
                            "plant", "plant-07", "from", LocalDate.of(fy, 4, 1), "to", LocalDate.of(fy + 1, 4, 1)));
                });
            }
            String c = "select plant, status, n from r0_rollup_count where tenant_id = :tenant" + viewer[1];
            record("rollup", "D", "c", viewer[0], i -> query(tenantA, c, merge(null, "tenant", tenantA, "plant", "plant-07")));
        }
        csv.append("rollup,D,d,all,").append(mode).append(",0,0,0,0,0,0,NOT ANSWERABLE: the points list needs the rows\n");

        // T10: the cost of keeping the table, on 300 fixed saves with the triggers off and on
        List<UUID> targets = uuids("select id from r0_fill where k = 1 and shape = 'M' order by seq limit 300");
        double[] off = saves(targets, false);
        double[] on = saves(targets, true);
        log.add(String.format(Locale.ROOT, "T10 save cost: triggers off p50 %.2f mean %.2f p95 %.2f ms; on p50 %.2f mean %.2f p95 %.2f ms; "
                + "extra p50 %.2f ms, extra mean %.2f ms", off[0], off[1], off[2], on[0], on[1], on[2], on[0] - off[0], on[1] - off[1]));
        // correctness after 1,000 operations: 600 saves, 300 approvals, 100 corrections (a save of an approved fill-in)
        List<UUID> pool = uuids("select id from r0_fill where k = 1 and shape in ('M','Y') order by seq desc limit 5000");
        List<UUID> approved = uuids("select id from r0_fill where k = 1 and status = 'APPROVED' and shape = 'M' order by seq desc limit 2000");
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int op = 0; op < 1000; op++) {
            if (op % 10 < 6) {
                oneSave(pool.get(rnd.nextInt(pool.size())));
            } else if (op % 10 < 9) {
                approve(pool.get(rnd.nextInt(pool.size())), op % 2 == 0 ? "APPROVED" : "RETURNED");
            } else {
                oneSave(approved.get(rnd.nextInt(approved.size())));
            }
        }
        String recount = "select v.tenant_id, v.owner_id, v.label_id, v.part, r.s_text_2 as status, v.context_dimension as plant, v.period, "
                + "count(*) as n, sum(v.number_value) as total from sheet_fill_value v join object_record r on r.id = v.fill_id "
                + "where v.number_value is not null and v.label_id is not null and v.period is not null and v.context_dimension is not null group by 1, 2, 3, 4, 5, 6, 7";
        long diff1 = scalar("select count(*) from (" + recount + " except select tenant_id, template_id, label_id, part, status, plant, period, n, total from r0_rollup where n <> 0) x");
        long diff2 = scalar("select count(*) from (select tenant_id, template_id, label_id, part, status, plant, period, n, total from r0_rollup where n <> 0 except " + recount + ") x");
        long diff3 = scalar("select count(*) from (select tenant_id, s_text_1, s_text_2, count(*) from object_record where object_api_name = 'InspectionFill' and deleted_at is null group by 1, 2, 3 "
                + "except select tenant_id, plant, status, n from r0_rollup_count where n <> 0) x");
        long diff4 = scalar("select count(*) from (select tenant_id, plant, status, n from r0_rollup_count where n <> 0 except select tenant_id, s_text_1, s_text_2, count(*) from object_record "
                + "where object_api_name = 'InspectionFill' and deleted_at is null group by 1, 2, 3) x");
        log.add("T10 correctness after 1,000 operations: rows only in the recount " + diff1 + ", only in the rollup " + diff2
                + "; count table differences " + diff3 + " and " + diff4 + (diff1 + diff2 + diff3 + diff4 == 0 ? " -> equal" : " -> DIFFERENT"));
    }

    private long scalar(String sql) throws SQLException {
        try (ResultSet rs = owner.createStatement().executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static boolean FIXED;

    private static String save() {
        return "with old as (delete from sheet_fill_value where tenant_id = ? and fill_object = 'InspectionFill' "
            + "and fill_id = ? " + (FIXED ? "and deleted_at is null " : "") + "returning *) insert into sheet_fill_value (tenant_id, fill_object, fill_id, owner_object, "
            + "owner_id, version_no, sheet_key, row_id, column_id, kind, number_value, text_value, date_value, "
            + "boolean_value, label_id, part, period, point_name, context_dimension, context_period, created_by, "
            + "updated_by) select tenant_id, fill_object, fill_id, owner_object, owner_id, version_no, sheet_key, "
            + "row_id, column_id, kind, number_value, text_value, date_value, boolean_value, label_id, part, period, "
            + "point_name, context_dimension, context_period, created_by, updated_by from old";
    }

    private void oneSave(UUID fill) throws SQLException {
        inTenant(tenantA, c -> {
            try (PreparedStatement ps = c.prepareStatement(save())) {
                ps.setObject(1, tenantA);
                ps.setObject(2, fill);
                return ps.executeUpdate();
            }
        });
    }

    private void approve(UUID fill, String status) throws SQLException {
        inTenant(tenantA, c -> {
            try (PreparedStatement ps = c.prepareStatement("update object_record set s_text_2 = ?, version = version + 1 where id = ?")) {
                ps.setString(1, status);
                ps.setObject(2, fill);
                return ps.executeUpdate();
            }
        });
    }

    private double[] saves(List<UUID> targets, boolean triggersOn) throws SQLException {
        String action = triggersOn ? "enable" : "disable";
        owner.createStatement().execute("alter table sheet_fill_value " + action + " trigger r0_roll_ins");
        owner.createStatement().execute("alter table sheet_fill_value " + action + " trigger r0_roll_del");
        List<Double> times = new ArrayList<>();
        for (UUID id : targets) {
            long t0 = System.nanoTime();
            oneSave(id);
            times.add((System.nanoTime() - t0) / 1e6);
        }
        owner.createStatement().execute("alter table sheet_fill_value enable trigger r0_roll_ins");
        owner.createStatement().execute("alter table sheet_fill_value enable trigger r0_roll_del");
        Collections.sort(times);
        double mean = times.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        return new double[] {times.get(times.size() / 2), mean, times.get((int) Math.ceil(times.size() * 0.95) - 1)};
    }

    /** T7: query (a) of the plant head, alone and then while 20 sessions save fill-ins. */
    private void concurrency(Viewer v, String tag, Call read)
            throws SQLException, InterruptedException {
        runs = Math.max(runs, 1000);
        Stats idle = record("t7", tag + "-idle", "a", v.name(), read);
        List<UUID> targets = uuids("select id from r0_fill where k = 1 and shape = 'M' order by seq limit 20000");
        AtomicBoolean stop = new AtomicBoolean();
        AtomicLong saves = new AtomicLong();
        List<Thread> threads = new ArrayList<>();
        String save = "with old as (delete from sheet_fill_value where tenant_id = ? and fill_object = 'InspectionFill' "
                + "and fill_id = ? " + (FIXED ? "and deleted_at is null " : "") + "returning *) insert into sheet_fill_value (tenant_id, fill_object, fill_id, owner_object, "
                + "owner_id, version_no, sheet_key, row_id, column_id, kind, number_value, text_value, date_value, "
                + "boolean_value, label_id, part, period, point_name, context_dimension, context_period, created_by, "
                + "updated_by) select tenant_id, fill_object, fill_id, owner_object, owner_id, version_no, sheet_key, "
                + "row_id, column_id, kind, number_value, text_value, date_value, boolean_value, label_id, part, period, "
                + "point_name, context_dimension, context_period, created_by, updated_by from old";
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        for (int t = 0; t < 20; t++) {
            Thread th = new Thread(() -> {
                try (Connection con = DriverManager.getConnection("jdbc:postgresql://" + DB, "platform_app", "bench")) {
                    con.setAutoCommit(false);
                    while (!stop.get()) {
                        try (PreparedStatement cfg = con.prepareStatement(
                                "select set_config('app.current_tenant', ?, true)")) {
                            cfg.setString(1, tenantA.toString());
                            cfg.execute();
                        }
                        try (PreparedStatement ps = con.prepareStatement(save)) {
                            ps.setObject(1, tenantA);
                            ps.setObject(2, targets.get(ThreadLocalRandom.current().nextInt(targets.size())));
                            ps.executeUpdate();
                        }
                        con.commit();
                        saves.incrementAndGet();
                        Thread.sleep(100);
                    }
                } catch (Exception e) {
                    errors.add(e);
                }
            });
            th.setDaemon(true);
            threads.add(th);
            th.start();
        }
        Thread.sleep(4000);
        long start = saves.get();
        long t0 = System.nanoTime();
        Stats loaded = record("t7", tag + "-loaded", "a", v.name(), read);
        double seconds = (System.nanoTime() - t0) / 1e9;
        stop.set(true);
        for (Thread th : threads) {
            th.join(5000);
        }
        log.add(String.format(Locale.ROOT, "T7: %d saves in %.1f s (%.0f saves/s) during the loaded run; writer errors: %d %s",
                saves.get() - start, seconds, (saves.get() - start) / seconds, errors.size(),
                errors.isEmpty() ? "" : errors.get(0).getMessage()));
        if (idle != null && loaded != null) {
            log.add(String.format(Locale.ROOT, "T7: idle p95 %.2f ms, loaded p95 %.2f ms, ratio %.2f", idle.p95(),
                    loaded.p95(), loaded.p95() / idle.p95()));
        }
    }
}
