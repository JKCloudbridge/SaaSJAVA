package app.platform.workflow.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.identity.User;
import app.platform.identity.UserStatus;
import app.platform.identity.Users;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.sharedkernel.directory.ReferenceDirectory;
import app.platform.sharedkernel.mail.MailQueue;
import app.platform.sharedkernel.mail.MailRequest;
import app.platform.sharedkernel.mail.MailTemplate;
import app.platform.tenant.TenantContexts;
import app.platformapi.WorkflowActionTypes;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Queues one platform mail to the person a record names (ADR-0138, ADR-0141). The request is written in the transaction
 * of the step, so it is queued once however often the step is claimed or retried; sending, and the retries of sending,
 * belong to the mail relay (ADR-0024) and nothing here adds a second retry.
 *
 * <p><strong>Facts only.</strong> The request holds the organization, the object (its API name and label) and the
 * record identifier. It never holds a value of the record, not even its title: the mail leaves the platform's control
 * and the queue row would keep the value for as long as the mail is retained. The relay builds the link to the record
 * on the organization's own host when it sends.
 *
 * <p>The recipient is the user a user field names, who must still be an active member of the organization, or the
 * address in an e-mail field. A record with no recipient fails the step with a stable reason that no retry can mend.
 */
@Component
class SendEmailAction implements ActionExecutor {

    private static final Pattern ADDRESS = Pattern.compile("[^@\\s<>\"]+@[^@\\s<>\"]+");
    private static final String USER_OBJECT = "User";

    private final BackgroundRecords records;
    private final Metadata metadata;
    private final Users users;
    private final MailQueue mail;
    private final TenantContexts contexts;
    private final ExecutionStore executions;
    private final WorkflowProperties.Limits limits;
    private final Clock clock;
    private final Map<String, ReferenceDirectory> directories;

    SendEmailAction(BackgroundRecords records, Metadata metadata, Users users, MailQueue mail,
            TenantContexts contexts, ExecutionStore executions, WorkflowProperties properties, Clock clock,
            List<ReferenceDirectory> directories) {
        this.records = records;
        this.metadata = metadata;
        this.users = users;
        this.mail = mail;
        this.contexts = contexts;
        this.executions = executions;
        this.limits = properties.limits();
        this.clock = clock;
        this.directories = directories.stream().collect(java.util.stream.Collectors.toMap(
                ReferenceDirectory::object, directory -> directory, (first, second) -> first));
    }

    @Override
    public String type() {
        return WorkflowActionTypes.SEND_EMAIL;
    }

    @Override
    public void execute(ActionContext context) {
        ObjectDefinition object = metadata.object(context.objectApiName())
                .orElseThrow(() -> StepFailure.permanent("object_unavailable"));
        DataRecord record = records.find(context.objectApiName(), context.recordId())
                .orElseThrow(() -> StepFailure.permanent("record_gone"));
        String several = context.settings().get("recipientFields");
        List<Recipient> recipients = several == null
                ? List.of(only(object, record, context.settings().get("recipientField")))
                : all(record, several.split(","));
        if (recipients.isEmpty()) {
            // Every field is empty, or nobody in them is a member any more: nobody to tell, which is not a failure.
            executions.mails(context.executionId(), context.position(), 0);
            return;
        }
        int sent = executions.mailStepsSince(clock.instant().minus(Duration.ofHours(1)));
        if (sent >= limits.mailsPerOrganizationPerHour()
                || sent > 0 && sent + recipients.size() > limits.mailsPerOrganizationPerHour()) {
            // Nothing is lost: the step waits for its next attempt, by which time the hour has moved on.
            throw StepFailure.transientFailure("mail_rate_limited");
        }
        Map<String, String> facts = new HashMap<>(Map.of(
                "organization_id", contexts.require().tenantId().value().toString(),
                "object", object.apiName(), "object_label", object.label(), "workflow_label", workflowLabel(context),
                "record_id", context.recordId().toString()));
        if (context.settings().containsKey("body")) {
            // Names only: the words are read and filled when the mail is sent (ADR-0334).
            facts.put("workflow", context.workflowApiName());
            facts.put("action", context.name());
        }
        recipients.forEach(one -> mail.enqueue(
                new MailRequest(MailTemplate.RECORD_NOTICE, one.address(), one.userId(), facts)));
        if (recipients.size() > 1) {
            executions.mails(context.executionId(), context.position(), recipients.size());
        }
    }

    private record Recipient(String address, UUID userId) {
    }

    /** The person of the one field: a record without them fails the step, as it always did. */
    private Recipient only(ObjectDefinition object, DataRecord record, String fieldName) {
        FieldDefinition field = object.field(fieldName)
                .orElseThrow(() -> StepFailure.permanent("recipient_field_gone"));
        Object value = record.fields().get(fieldName);
        if (value == null || value.toString().isBlank()) {
            throw StepFailure.permanent("recipient_missing");
        }
        if (field.type() == FieldType.EMAIL || field.type() == FieldType.FORMULA) {
            return checked(value.toString(), null);
        }
        UUID userId = userOf(value);
        User user = member(userId).orElseThrow(() -> StepFailure.permanent("recipient_not_member"));
        return checked(user.email(), userId);
    }

    /** The active members the fields name, each once; an empty field and a person who left are skipped. */
    private List<Recipient> all(DataRecord record, String[] fieldNames) {
        Map<UUID, Recipient> people = new LinkedHashMap<>();
        for (String name : fieldNames) {
            Object value = record.fields().get(name);
            if (value != null && !value.toString().isBlank()) {
                UUID userId = userOf(value);
                member(userId).ifPresent(user -> people.put(userId, checked(user.email(), userId)));
            }
        }
        return List.copyOf(people.values());
    }

    private Optional<User> member(UUID userId) {
        ReferenceDirectory members = directories.get(USER_OBJECT);
        return users.findById(userId).filter(user -> user.status() == UserStatus.ACTIVE && members != null
                && members.exists(userId));
    }

    private static Recipient checked(String written, UUID userId) {
        String address = written.strip().toLowerCase(Locale.ROOT);
        if (address.length() < 3 || address.length() > 254 || !ADDRESS.matcher(address).matches()) {
            throw StepFailure.permanent("recipient_invalid");
        }
        return new Recipient(address, userId);
    }

    /** The label of the workflow, for the words an administrator may have written (ADR-0155); never a value. */
    private String workflowLabel(ActionContext context) {
        return metadata.workflows(context.objectApiName()).stream()
                .filter(workflow -> workflow.apiName().equals(context.workflowApiName()))
                .map(workflow -> workflow.label()).findFirst().orElse(context.workflowApiName());
    }

    private static UUID userOf(Object value) {
        try {
            return UUID.fromString(value.toString());
        } catch (IllegalArgumentException notAnIdentifier) {
            throw StepFailure.permanent("recipient_not_member");
        }
    }
}
