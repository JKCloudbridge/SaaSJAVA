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
        STARTED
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
     */
    record RecordFillView(@NotNull String key, @NotNull String label, @NotNull RecordFillState state, String message,
            String application, @NotNull String templateObject, @NotNull String fillObject,
            @NotNull String requestObject, UUID fillId, String filledBy,
            @NotNull List<RecordFillPerson> handOverTo) {

        @Override
        public String toString() {
            return "RecordFillView[" + key + ", " + state + "]";
        }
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
