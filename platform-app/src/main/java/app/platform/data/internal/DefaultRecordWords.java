package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.RecordWords;
import app.platform.data.Records;
import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.security.RecordExplanations;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/** Reads as a member through the ordinary record store, so a text holds only what that member could open. */
@Component
class DefaultRecordWords implements RecordWords {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US);

    private final Records records;
    private final Metadata metadata;
    private final RecordExplanations explanations;
    private final TenantContexts contexts;

    DefaultRecordWords(Records records, Metadata metadata, RecordExplanations explanations, TenantContexts contexts) {
        this.records = records;
        this.metadata = metadata;
        this.explanations = explanations;
        this.contexts = contexts;
    }

    @Override
    public <T> Optional<T> as(UUID userId, String object, Supplier<T> work) {
        TenantContext here = contexts.require();
        return explanations.explain(userId, object).map(explanation -> contexts.call(
                new TenantContext(here.tenantId(), userId, explanation.membershipId()), work::get));
    }

    @Override
    public Map<String, String> read(String object, UUID recordId, UUID userId, List<String> fields) {
        return as(userId, object, () -> words(object, recordId, fields)).orElse(Map.of());
    }

    private Map<String, String> words(String object, UUID recordId, List<String> fields) {
        DataRecord record;
        try {
            record = records.get(object, recordId);
        } catch (ApiException unreadable) {
            return Map.of();
        }
        ObjectDefinition definition = metadata.object(object).orElse(null);
        Map<String, String> words = new LinkedHashMap<>();
        for (String name : fields) {
            Object value = record.fields().get(name);
            FieldDefinition field = definition == null ? null : definition.field(name).orElse(null);
            if (value != null && field != null) {
                words.put(name, word(field, value));
            }
        }
        return words;
    }

    private static String word(FieldDefinition field, Object value) {
        return switch (field.type()) {
            case DATE -> day(value.toString());
            case BOOLEAN -> Boolean.parseBoolean(value.toString()) ? "Yes" : "No";
            case PICKLIST -> field.configuration() instanceof PicklistConfiguration list
                    ? list.values().stream().filter(one -> one.value().equals(value.toString()))
                            .map(one -> one.label()).findFirst().orElse(value.toString())
                    : value.toString();
            default -> value.toString();
        };
    }

    private static String day(String stored) {
        try {
            return DAY.format(LocalDate.parse(stored));
        } catch (DateTimeParseException notADay) {
            return stored;
        }
    }
}
