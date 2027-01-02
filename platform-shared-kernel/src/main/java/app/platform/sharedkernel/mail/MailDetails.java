package app.platform.sharedkernel.mail;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The lines an application adds to the mail about something scheduled (AP2, ADR-0334), made when the mail is sent and
 * only with what the recipient may read. Nothing of them is queued or logged.
 */
public interface MailDetails {

    /** Whether the application adds lines for records of the object. */
    boolean serves(String object);

    /** The lines; empty when the organization switched them off or the recipient cannot read the record. */
    List<String> lines(String object, UUID recordId, UUID userId);

    /**
     * Where a mail about the record should take this recipient when the application knows a better place than the
     * record itself (AP3), such as a tab of the record above it: a path under the organization's own address, of the
     * form {@code /records/<object>/<id>?tab=<key>}, optionally followed by {@code &row=<id>}. Empty keeps the record.
     * Made when the mail is sent, as the recipient may read.
     */
    default Optional<String> page(String object, UUID recordId, UUID userId) {
        return Optional.empty();
    }
}
