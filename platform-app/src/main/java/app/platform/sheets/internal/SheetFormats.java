package app.platform.sheets.internal;

import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The one format of the module (RV1, ADR-0304): a sheet is a document of format version 2 and the cells of a fill-in
 * are a document of fill format 3. Format version 1 and fill formats 1 and 2 were retired before anything was in
 * production; nothing converts them. A document of a retired format that is offered is refused by the validators with
 * the codes {@code format_retired} and {@code fill_format_retired}. A row of a retired format that is still stored (a
 * laptop or a test database from before RV1) is met by the one statement that reads a grid or a cells document, which
 * says so in fixed words and writes the identifiers, never the content, to the log; it never turns into an error of the
 * server.
 */
final class SheetFormats {

    /** The format of every sheet. */
    static final int SHEET_FORMAT = SheetDocument.FORMAT_VERSION;

    /** The format of the cells of every fill-in. */
    static final int FILL_FORMAT = FillDoc.FORMAT_THREE;

    /** Said of a sheet of a retired format, offered or stored. */
    static final String SHEET_RETIRED = "This sheet is in a format that is no longer used.";

    /** Said of the cells of a fill-in of a retired format, offered or stored. */
    static final String FILL_RETIRED = "This fill-in is in a format that is no longer used.";

    private static final Logger LOG = LoggerFactory.getLogger(SheetFormats.class);

    private SheetFormats() {
    }

    /**
     * Refuses a stored version whose grid is not of format version 2.
     *
     * @param format the format number the database read from the stored grid, or null when it states none
     */
    static void requireStoredSheet(String format, String object, UUID owner, int versionNo) {
        if (!Integer.toString(SHEET_FORMAT).equals(format)) {
            LOG.warn("Version {} of the sheet of {} {} is stored in a retired format and is not read", versionNo,
                    object, owner);
            throw new ApiException(ErrorCode.CONFLICT, SHEET_RETIRED);
        }
    }

    /**
     * Refuses the stored cells of a fill-in that are not of fill format 3.
     *
     * @param format the format number the database read from the stored cells, or null when they state none
     */
    static void requireStoredFill(String format, String object, UUID fill) {
        if (!Integer.toString(FILL_FORMAT).equals(format)) {
            LOG.warn("The cells of fill-in {} of {} are stored in a retired format and are not read", fill, object);
            throw new ApiException(ErrorCode.CONFLICT, FILL_RETIRED);
        }
    }

    /** Refuses the cells of an archived fill-in, read back from the object store, that are not of fill format 3. */
    static void requireArchivedFill(String canonical, UUID fill) {
        if (!canonical.startsWith("{\"formatVersion\":" + FILL_FORMAT + ",")) {
            LOG.warn("The archived cells of fill-in {} are in a retired format and are not read", fill);
            throw new ApiException(ErrorCode.CONFLICT, FILL_RETIRED);
        }
    }
}
