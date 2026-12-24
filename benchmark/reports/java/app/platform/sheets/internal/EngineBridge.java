package app.platform.sheets.internal;

import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sheets.FillValueReports.Rows;
import app.platform.sheets.FillValueReports.Totals;
import java.util.Map;
import java.util.UUID;

/**
 * Sprint R1 harness (benchmark/reports, outside the build and CI): hands the harness the statements of the report
 * engine itself, made by {@link ReportStatements} from a closed question and the fragment of the fill-ins a viewer may
 * read, so that the regression run of the R0 thresholds measures the product's real statements and never an imitation.
 * It lives in the package of the builder only because the builder is package private.
 */
public final class EngineBridge {

    private EngineBridge() {
    }

    /**
     * A statement of the engine.
     *
     * @param sql the text, with named parameters
     * @param parameters the value of each
     */
    public record Statement(String sql, Map<String, Object> parameters) {
    }

    /** The statement of the first page of a totals question (a page asks for one group more). */
    public static Statement totals(Totals query, RecordFragment visible, UUID tenant) {
        ReportStatements.Built built = ReportStatements.totals(query, visible, tenant, query.limit() + 1);
        return new Statement(built.sql(), built.parameters());
    }

    /** The statement of the dated part of a page of rows. */
    public static Statement rows(Rows query, RecordFragment visible, UUID tenant) {
        ReportStatements.Built built = ReportStatements.rows(query, visible, tenant,
                ReportStatements.Phase.DATED, query.limit() + 1);
        return new Statement(built.sql(), built.parameters());
    }
}
