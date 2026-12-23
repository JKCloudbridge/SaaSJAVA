package app.platform.sheets.internal;

import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sheets.FillValueReports;
import app.platform.sheets.internal.ReportStatements.Built;
import app.platform.sheets.internal.ReportStatements.Phase;
import app.platform.tenant.TenantContexts;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Runs the statements of {@link ReportStatements} in the caller's transaction, in the organization of the tenant
 * context (R1, ADR-0308). It decides nothing: the statements are made from a closed question and the fill-ins the
 * person may read, and row level security of the table says the same about the organization.
 *
 * <p>A page asks for one group or row more than it returns, to know whether another follows; it never counts the
 * rest (a total would be a second scan).
 */
@Component
class DefaultFillValueReports implements FillValueReports {

    private final JdbcClient jdbc;
    private final TenantContexts contexts;

    DefaultFillValueReports(JdbcClient jdbc, TenantContexts contexts) {
        this.jdbc = jdbc;
        this.contexts = contexts;
    }

    @Override
    public Result totals(Totals query, RecordFragment visible) {
        Built built = ReportStatements.totals(query, visible, contexts.require().tenantId().value(),
                query.limit() + 1);
        List<List<String>> rows = run(built);
        boolean more = rows.size() > query.limit();
        return new Result(built.columns(), more ? rows.subList(0, query.limit()) : rows, more);
    }

    @Override
    public Result rows(Rows query, RecordFragment visible) {
        var tenant = contexts.require().tenantId().value();
        int fetch = query.limit() + 1;
        List<List<String>> rows = new ArrayList<>();
        Built last = null;
        if (!query.afterUndated()) {
            last = ReportStatements.rows(query, visible, tenant, Phase.DATED, fetch);
            rows.addAll(run(last));
        }
        if (rows.size() < fetch) {
            last = ReportStatements.rows(query, visible, tenant, Phase.UNDATED, fetch - rows.size());
            rows.addAll(run(last));
        }
        boolean more = rows.size() > query.limit();
        return new Result(last.columns(), more ? rows.subList(0, query.limit()) : rows, more);
    }

    private List<List<String>> run(Built built) {
        return jdbc.sql(built.sql()).params(built.parameters()).query((rs, number) -> row(rs)).list();
    }

    private static List<String> row(ResultSet rs) throws SQLException {
        int width = rs.getMetaData().getColumnCount();
        List<String> row = new ArrayList<>(width);
        for (int column = 1; column <= width; column++) {
            row.add(rs.getString(column));
        }
        return row;
    }
}
