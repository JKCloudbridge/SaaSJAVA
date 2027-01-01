package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * What the platform offers on a list of rows kept on a record (AP2, ADR-0333), besides the rows themselves.
 *
 * @param actions the buttons the caller may press
 * @param warnings what is worth a look in the rows, in words; nothing is refused because of them
 */
public record RecordListView(@NotNull List<RecordListActionView> actions, @NotNull List<String> warnings) {

    public RecordListView {
        actions = List.copyOf(actions);
        warnings = List.copyOf(warnings);
    }

    @Override
    public String toString() {
        return "RecordListView[" + actions.size() + " actions, " + warnings.size() + " warnings]";
    }
}
