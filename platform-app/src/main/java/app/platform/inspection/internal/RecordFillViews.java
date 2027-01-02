package app.platform.inspection.internal;

import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;

/** What the fill-in tabs of a record send and receive (AP2, ADR-0333). */
final class RecordFillViews {

    private RecordFillViews() {
    }

    /** What the tab shows. */
    enum RecordFillState {
        /** No document is chosen on the record. */
        NO_FORM,
        /** The caller may start the fill-in. */
        CAN_START,
        /** Nothing is started and the caller may not start it; the message says why. */
        NOT_STARTED,
        /** The fill-in exists. */
        STARTED,
        /** The tab has one fill-in for each line, and no line was asked for: the lines are shown. */
        LIST
    }

    /** How far the form of one line is. */
    enum RecordFillProgress {
        NOT_STARTED,
        IN_PROGRESS,
        DONE
    }

    /** The words above the columns of the lines: the labels of the fields, as the organization reads them. */
    record RecordFillColumns(String number, @NotNull String title, @NotNull String form, @NotNull String person,
            String date) {
    }

    /**
     * One line of a tab that has a fill-in for each record below the record.
     *
     * @param rowId the record below that the line stands for
     * @param number the short number of the line, or null
     * @param title what the line is about
     * @param formName the name of the chosen document, or null when none is chosen
     * @param person the name of the person who fills it in, or null when nobody is named
     * @param date the day of the line as {@code YYYY-MM-DD}, or null
     * @param early whether that day is still ahead
     * @param progress how far the form is
     * @param mine whether the caller is the person who fills it in
     */
    record RecordFillLine(@NotNull UUID rowId, String number, @NotNull String title, String formName, String person,
            String date, boolean early, @NotNull RecordFillProgress progress, boolean mine) {

        @Override
        public String toString() {
            return "RecordFillLine[" + rowId + ", " + progress + "]";
        }
    }

    /**
     * One fill-in tab of a record, as the caller may see it.
     *
     * @param key the tab
     * @param label the words of the tab
     * @param state what to draw
     * @param message why, in words, or null
     * @param application the application the fill-in screens must ask with, or null
     * @param templateObject the object of the documents
     * @param fillObject the object of the fill-ins
     * @param requestObject the object of the change requests of that application
     * @param fillId the fill-in, when there is one the caller may read
     * @param filledBy the name of the person who fills it in, or null
     * @param handOverTo the people it can be handed to; empty when the caller may not hand it over
     * @param submit whether the person who fills it in sends it; false for a form the platform sends itself
     * @param line the line that is shown, for a tab with lines; else null
     * @param lines all lines, when {@code state} is {@code LIST}; else empty
     * @param landOn the line to open when the caller asked for none, or null to show the list
     * @param columns the words above the columns of the lines, for a tab with lines; else null
     * @param note words that stand above the form while it can still change, or null
     * @param savedAt when the fill-in was last saved, for a tab that has a note; else null
     * @param below records below the record listed above the form, or null
     * @param warning a count of the platform that differs from a number the form holds, or null; never a refusal
     * @param hint what the owner of the record should know about that count, or null
     * @param starts the new records offered about the line that is shown; empty for the others
     */
    record RecordFillView(@NotNull String key, @NotNull String label, @NotNull RecordFillState state, String message,
            String application, @NotNull String templateObject, @NotNull String fillObject,
            @NotNull String requestObject, UUID fillId, String filledBy,
            @NotNull List<RecordFillPerson> handOverTo, boolean submit, RecordFillLine line,
            @NotNull List<RecordFillLine> lines, UUID landOn, RecordFillColumns columns, String note,
            java.time.Instant savedAt, RecordFillBelow below, String warning, String hint,
            @NotNull List<app.platformapi.RecordStartView> starts) {

        @Override
        public String toString() {
            return "RecordFillView[" + key + ", " + state + "]";
        }
    }

    /**
     * Records below the record, listed above the form to copy from.
     *
     * @param object the object of those records
     * @param link its link to the record
     * @param label the words above the list
     * @param columns the fields the caller may read, in order
     */
    record RecordFillBelow(@NotNull String object, @NotNull String link, @NotNull String label,
            @NotNull List<String> columns) {
    }

    /** A person a draft can be handed to. */
    record RecordFillPerson(@NotNull UUID userId, @NotNull String name) {

        @Override
        public String toString() {
            return "RecordFillPerson[" + userId + "]";
        }
    }

    /** Whom to hand a draft to. */
    record RecordFillHandOverRequest(@NotNull UUID userId) {
    }

    /**
     * The record a fill-in was started in.
     *
     * @param label the words, such as the kind of record and its number; null when there is none the caller may read
     * @param path where the record is read, on the tab of the fill-in
     */
    record RecordFillHomeView(String label, String path) {

        @Override
        public String toString() {
            return "RecordFillHomeView[redacted]";
        }
    }
}
