package app.platform.workflow.internal;

import app.platform.data.RecordWords;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.sharedkernel.mail.MailWording;
import app.platform.sharedkernel.mail.WorkflowMailWords;
import app.platformapi.WorkflowActionTypes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Fills the text an organization wrote for one workflow's mail (AP2, ADR-0334), when the mail is sent: the values are
 * read as the recipient, so one they may not read is a dash.
 */
@Component
class DefaultWorkflowMailWords implements WorkflowMailWords {

    private final Metadata metadata;
    private final RecordWords words;

    DefaultWorkflowMailWords(Metadata metadata, RecordWords words) {
        this.metadata = metadata;
        this.words = words;
    }

    @Override
    public Optional<Words> of(String object, String workflow, String action, UUID recordId, UUID userId) {
        ObjectDefinition definition = metadata.object(object).orElse(null);
        if (definition == null) {
            return Optional.empty();
        }
        return metadata.workflows(object).stream().filter(one -> one.apiName().equals(workflow)).findFirst()
                .flatMap(found -> found.actions().stream()
                        .filter(one -> one.type().equals(WorkflowActionTypes.SEND_EMAIL) && one.name().equals(action)
                                && one.settings().containsKey("subject") && one.settings().containsKey("body"))
                        .findFirst()
                        .map(one -> fill(definition, found.label(), one.settings(), recordId, userId)));
    }

    private Words fill(ObjectDefinition object, String workflow, Map<String, String> settings, UUID recordId,
            UUID userId) {
        String body = settings.get("body");
        List<String> fields = new ArrayList<>(MailWording.names(body));
        Map<String, String> values = new HashMap<>(userId == null ? Map.of()
                : words.read(object.apiName(), recordId, userId, fields));
        values.put("object", object.label());
        values.put("workflow", workflow);
        // The organization's name is filled in by the module that sends, which knows it.
        values.put("organization", "{organization}");
        return new Words(MailWording.fill(settings.get("subject"), values), MailWording.fill(body, values));
    }
}
