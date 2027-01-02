package app.platform.sharedkernel.solution;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The forms a record holds in its tabs, for the module that owns the record (AP6, ADR-0338). The fill-in module
 * implements it: the module of the record decides when, the fill-in module knows how. Called inside the organization's
 * own tenant context and the caller's transaction.
 */
public interface RecordForms {

    /**
     * A form that could not be sent.
     *
     * @param tab the key of the tab of the record
     * @param label the words of the tab
     * @param words what is wrong
     * @param place where in the form, by identifiers, or null
     */
    record Unsent(String tab, String label, String words, String place) {
    }

    /**
     * Sends the forms of the named tabs that are still being filled in, as they are, with no review and in the name of
     * who filled each. A tab with no form, and a form that was sent already, are left alone.
     *
     * @param pressedBy the person whose act sends them, kept in the audit trail
     * @return the forms that could not be sent; the caller then refuses its whole act, which undoes the others
     */
    List<Unsent> send(String object, UUID recordId, List<String> tabKeys, UUID pressedBy);

    /** What the count of a tab says differs from the number its form holds (ADR-0337), or empty. */
    Optional<String> warning(String object, UUID recordId, String tabKey);
}
