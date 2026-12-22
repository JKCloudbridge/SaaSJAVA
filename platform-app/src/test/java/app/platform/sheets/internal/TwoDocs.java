package app.platform.sheets.internal;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Documents of format version 2 for the tests of the sheets module (SH1A; the only format since RV1, ADR-0304), as
 * plain maps so that a test can break one thing at a time. A test that needs a sheet of some body writes one line:
 * {@code TwoDocs.wrap(GridDocs.minimal())}, or {@link #bytesOf} for the bytes the validator takes.
 */
final class TwoDocs {

    private TwoDocs() {
    }

    /** The smallest valid document: the smallest body ({@link GridDocs#minimal()}) as the one sheet {@code main}. */
    static Map<String, Object> minimal() {
        return wrap(GridDocs.minimal());
    }

    /** A body as the one sheet {@code main} of a document, with nothing of the look added. */
    static Map<String, Object> wrap(Map<String, Object> body) {
        Map<String, Object> sheet = GridDocs.map("key", "main");
        body.forEach((name, value) -> {
            if (!"formatVersion".equals(name)) {
                sheet.put(name, value);
            }
        });
        return GridDocs.map("formatVersion", 2, "sheets", new ArrayList<>(List.of(sheet)));
    }

    /** The first sheet of a document made by {@link #minimal()} or {@link #rich()}, as the mutable map it is. */
    @SuppressWarnings("unchecked") // the documents are built by this class, so the sheet is a map
    static Map<String, Object> sheet(Map<String, Object> document) {
        return ((List<Map<String, Object>>) document.get("sheets")).get(0);
    }

    @SuppressWarnings("unchecked") // the documents are built by this class, so the sheets are a list of maps
    static List<Map<String, Object>> sheets(Map<String, Object> document) {
        return (List<Map<String, Object>>) document.get("sheets");
    }

    @SuppressWarnings("unchecked") // as above: the cells are a map
    static Map<String, Object> cells(Map<String, Object> document) {
        return (Map<String, Object>) sheet(document).get("cells");
    }

    /** The cells of one sheet. */
    @SuppressWarnings("unchecked") // as above
    static Map<String, Object> cells0(Map<String, Object> sheet) {
        return (Map<String, Object>) sheet.get("cells");
    }

    /**
     * A document that uses every part of format version 2: a title, frozen panes, a page set-up, a look on a header
     * cell, a link, an input cell with a look and no value, and an attachment cell.
     */
    static Map<String, Object> rich() {
        Map<String, Object> document = minimal();
        Map<String, Object> sheet = sheet(document);
        sheet.put("title", "Plant activity");
        sheet.put("freeze", GridDocs.map("rows", 1, "columns", 1));
        sheet.put("print", GridDocs.map("paper", "A4", "orientation", "LANDSCAPE", "fitToWidth", true,
                "repeatHeaderRows", true));
        GridDocs.list(sheet, "columns").get(0).put("width", 8);
        GridDocs.list(sheet, "rows").get(0).put("height", 4);
        Map<String, Object> cells = cells(document);
        cells.put("h1:c1", GridDocs.map("value", "Item", "style", GridDocs.map("bold", true), "look",
                GridDocs.map("font", "SANS_NEUTRAL", "size", 12, "fill", "#FFEECC", "colour", "#112233",
                        "borders", GridDocs.map("top", "THIN", "bottom", "DOUBLE"), "wrap", true)));
        cells.put("h1:c2", GridDocs.map("value", "Open the guide", "link", "https://example.test/guide"));
        cells.put("r1:c2", GridDocs.map("look", GridDocs.map("fill", "#AABBCC", "verticalAlignment", "TOP",
                "numberFormat", "TWO_DECIMALS")));
        sheet.put("inputs", GridDocs.map("r1:c1", GridDocs.map("type", "attachment", "required", true, "maxFiles", 3)));
        return document;
    }

    static byte[] bytes(Map<String, Object> document) {
        return GridDocs.bytes(document);
    }

    /** The bytes of a document whose one sheet has this body: what a test of the validator sends. */
    static byte[] bytesOf(Map<String, Object> body) {
        return GridDocs.bytes(wrap(body));
    }

    /** The text of a document whose one sheet has this body. */
    static String jsonOf(Map<String, Object> body) {
        return GridDocs.json(wrap(body));
    }
}
