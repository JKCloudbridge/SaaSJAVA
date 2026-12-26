package app.platform.sharedkernel.solution;

/**
 * One dashboard file a shipped solution brings (R4, ADR-0318): the text of a JSON document that names a dashboard, the
 * reports its tiles run and the places of the tiles. The solution module only carries it (it holds no word of any one
 * solution); the module that owns reports and dashboards reads and judges it. It is data: an organization cannot
 * change it and nothing in it is run as code.
 *
 * @param solution the key of the solution that brings the file
 * @param application the API name of the application the dashboard belongs to
 * @param key the permanent key of the dashboard inside its application, a lower-case word
 * @param json the document, as written in the solution's {@code dashboards} folder
 */
public record ShippedDashboardFile(String solution, String application, String key, String json) {

    /** Prints the identity only: the document is long and is not for a log. */
    @Override
    public String toString() {
        return "ShippedDashboardFile[" + solution + "/" + key + "]";
    }
}
