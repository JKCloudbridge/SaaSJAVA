package app.platform.sharedkernel.mail;

import java.util.Optional;
import java.util.UUID;

/**
 * The subject and body an organization wrote for the mail of one workflow action, made when the mail is sent (AP2,
 * ADR-0334). The queue holds identifiers only; a value of the record is put in only if this recipient may read it.
 */
public interface WorkflowMailWords {

    /** The words, or empty when the action has none (any more). Never logged. */
    Optional<Words> of(String object, String workflow, String action, UUID recordId, UUID userId);

    record Words(String subject, String body) {

        @Override
        public String toString() {
            return "Words[redacted]";
        }
    }
}
