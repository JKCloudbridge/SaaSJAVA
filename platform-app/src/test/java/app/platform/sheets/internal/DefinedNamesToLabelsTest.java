package app.platform.sheets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sheets.internal.SpreadsheetImporter.Format;
import app.platform.sheets.internal.SpreadsheetImporter.Imported;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The defined names of a workbook that become labels of the draft (L1, ADR-0306): a name that points at one cell of
 * the table is a cell label, every other name is counted by the reason it was left out, and the document the upload
 * makes passes the validator with its labels in it. A synthetic workbook, because no real file holds a name that points
 * at a cell.
 */
class DefinedNamesToLabelsTest {

    private static XlsxFile form() {
        return new XlsxFile()
                .row(1, XlsxFile.text("A1", "Item", XlsxFile.BOLD), XlsxFile.text("B1", "Value", XlsxFile.BOLD))
                .row(2, XlsxFile.text("A2", "Rejects"))
                .row(3, XlsxFile.text("A3", "Total"), XlsxFile.formula("B3", "B2*2", "0"));
    }

    private static List<String> names(Imported imported) {
        return imported.checked().document().labels().labels().stream().map(SheetLabels.Label::name).toList();
    }

    private static int count(Imported imported, ImportNote note) {
        return imported.report().notes().stream().filter(entry -> entry.note() == note)
                .mapToInt(ImportNote.Entry::count).sum();
    }

    @Test
    void aNameOfOneCellOfTheTableBecomesACellLabelAndIsCountedAsMade() {
        Imported imported = SpreadsheetImporterTest.read(form().definedName("Rejects.Total", "One!$B$2")
                .definedName("grand_total", "'One'!B3").bytes(), Format.XLSX);

        assertThat(names(imported)).containsExactlyInAnyOrder("rejects_total", "grand_total");
        SheetLabels.Label label = imported.checked().document().labels().labels().get(0);
        assertThat(label.kind()).isEqualTo(SheetLabels.Kind.CELL);
        assertThat(label.sheet()).isEqualTo("main");
        assertThat(label.id()).matches("^[a-z][a-z0-9]{7,19}$");
        assertThat(count(imported, ImportNote.LABELS_MADE)).isEqualTo(2);
        assertThat(count(imported, ImportNote.DEFINED_NAMES)).isZero();
    }

    @Test
    void everyOtherNameIsCountedByItsReasonAndMakesNoLabel() {
        Imported imported = SpreadsheetImporterTest.read(form()
                .definedName("a_range", "One!$A$2:$B$3")
                .definedName("a_formula", "SUM(One!$B$2:$B$3)")
                .definedName("a_row", "One!$2:$2")
                .definedName("a_column", "One!$B:$B")
                .definedName("the_header", "One!$B$1")
                .definedName("on_text", "One!$A$2")
                .definedName("far_away", "One!$Z$99")
                .definedName("1bad", "One!$B$2")
                .definedName("twin", "One!$B$2")
                .definedName("TWIN", "One!$B$3")
                .definedName("other_cell_twin", "One!$B$2")
                .definedName("_xlnm.Print_Area", "One!$A$1:$B$3").bytes(), Format.XLSX);

        assertThat(names(imported)).containsExactly("twin");
        assertThat(count(imported, ImportNote.NAMES_ON_TEXT)).isEqualTo(1);
        assertThat(count(imported, ImportNote.LABELS_MADE)).isEqualTo(1);
        assertThat(count(imported, ImportNote.NAMES_OF_LINES)).as("a row and a column of a sheet that names its rows")
                .isEqualTo(2);
        assertThat(count(imported, ImportNote.NAMES_OUTSIDE)).as("the header row and a cell past the table")
                .isEqualTo(2);
        assertThat(count(imported, ImportNote.NAMES_UNUSABLE)).isEqualTo(1);
        assertThat(count(imported, ImportNote.NAMES_TAKEN)).as("a name twice, and a cell twice").isEqualTo(2);
        assertThat(count(imported, ImportNote.DEFINED_NAMES)).as("a range, a formula and a built-in name").isEqualTo(3);
    }

    @Test
    void aWorkbookWithNoNamesMakesNoLabelsAndKeepsTheDocumentAsItWas() {
        Imported imported = SpreadsheetImporterTest.read(form().bytes(), Format.XLSX);

        assertThat(imported.checked().document().labels().labels()).isEmpty();
        assertThat(count(imported, ImportNote.LABELS_MADE)).isZero();
    }
}
