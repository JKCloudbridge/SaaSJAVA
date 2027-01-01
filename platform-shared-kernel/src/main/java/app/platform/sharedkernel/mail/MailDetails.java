package app.platform.sharedkernel.mail;

import java.util.List;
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
}
