package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * What a button on a list of rows did (AP2, ADR-0333).
 *
 * @param added how many rows were added
 * @param notes what the caller should know, in words
 */
public record RecordListResultView(int added, @NotNull List<String> notes) {

    public RecordListResultView {
        notes = List.copyOf(notes);
    }

    @Override
    public String toString() {
        return "RecordListResultView[" + added + " added]";
    }
}
