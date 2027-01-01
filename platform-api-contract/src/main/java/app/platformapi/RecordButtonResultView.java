package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * What a button did.
 *
 * @param notes what the person should know, in words; empty when there is nothing
 */
public record RecordButtonResultView(@NotNull List<String> notes) {

    public RecordButtonResultView {
        notes = List.copyOf(notes);
    }
}
