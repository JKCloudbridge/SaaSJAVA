package app.platform.inspection.internal;

import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The registry of the system datasets (R4, ADR-0318): tables of numbers that the platform's own code works out of the
 * records a person may read. A solution ships reports on them and, since the tables were opened, a person with the
 * right to build reports may build one on a table too: the table is chosen by name from this closed list, and what the
 * person sees is judged at every run by the dataset itself, never by the report. No screen holds a list of them: the
 * description endpoint reads this. Pure: it names the datasets and the columns of their tables, so a report can be
 * checked (and its chart) without asking any dataset to run.
 */
final class SystemDatasets {

    private static final List<String> NAMES = List.of(ManagementDataset.NAME, QualityDataset.NAME);

    private static final String BOARD_PREFIX = "BOARD_";

    private SystemDatasets() {
    }

    /** The datasets, in the order they are offered. */
    static List<String> names() {
        return NAMES;
    }

    /** What people read for a dataset; none for a name that is not one. */
    static Optional<String> label(String dataset) {
        if (ManagementDataset.NAME.equals(dataset)) {
            return Optional.of("Plant comparison tables");
        }
        return QualityDataset.NAME.equals(dataset) ? Optional.of("Quality tables") : Optional.empty();
    }

    /** The tables of a dataset in the order its page showed them; none for a name that is not a dataset. */
    static List<String> tables(String dataset) {
        if (ManagementDataset.NAME.equals(dataset)) {
            return ManagementDataset.allTables();
        }
        return QualityDataset.NAME.equals(dataset) ? QualityDataset.TABLES : List.of();
    }

    /** Whether the dataset exists and has the table. */
    static boolean has(String dataset, String table) {
        return columns(dataset, table).isPresent();
    }

    /** The columns the answer of a table has, or nothing for a dataset or a table that is not one. */
    static Optional<List<DatasetColumnView>> columns(String dataset, String table) {
        if (ManagementDataset.NAME.equals(dataset) && ManagementDataset.has(table)) {
            return Optional.of(ManagementDataset.columnsOf(table));
        }
        if (QualityDataset.NAME.equals(dataset) && QualityDataset.has(table)) {
            return Optional.of(QualityDataset.columnsOf(table));
        }
        return Optional.empty();
    }

    /**
     * A table or column name in words: {@code PLANTS_SENT} is "Plants sent", {@code BOARD_KPIS} is "Plant board: KPIs".
     * The one rule, so no list of labels.
     */
    static String words(String name) {
        boolean board = name.startsWith(BOARD_PREFIX) && name.length() > BOARD_PREFIX.length();
        String rest = board ? name.substring(BOARD_PREFIX.length()) : name;
        String spaced = rest.replace('_', ' ').toLowerCase(Locale.ROOT).replaceAll("\\bkpis\\b", "KPIs")
                .replaceAll("\\bkpi\\b", "KPI");
        if (spaced.isEmpty()) {
            return spaced;
        }
        return board ? "Plant board: " + spaced : Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
