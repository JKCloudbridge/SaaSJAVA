package app.platform.metadata.internal;

import app.platform.identity.OrganizationAdministration.Caller;
import app.platform.metadata.DefinitionKind;
import app.platform.metadata.FieldConfiguration;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.ObjectUsage;
import app.platform.metadata.SlotClass;
import app.platform.sharedkernel.mapping.MappingUsage;
import app.platform.security.DataPermissionCleanup;
import app.platform.sharedkernel.ActorId;
import app.platformapi.AddFieldValueRequest;
import app.platformapi.AddedFieldValueView;
import app.platformapi.ApiException;
import app.platformapi.CreateFieldRequest;
import app.platformapi.CreateObjectRequest;
import app.platformapi.ErrorCode;
import app.platformapi.FieldSettings;
import app.platformapi.FieldTypeView;
import app.platformapi.FieldView;
import app.platformapi.FillTabView;
import app.platformapi.ObjectSummaryView;
import app.platformapi.ObjectView;
import app.platformapi.UpdateFieldRequest;
import app.platformapi.UpdateObjectRequest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * The rules of object and field definitions (ADR-0058 to ADR-0062). It runs inside the transaction that
 * {@link MetadataAdministration} opened after checking the caller's ability, in the organization of the current tenant
 * context. It changes only what the organization defines; anything the platform defines is refused with
 * {@link ProtectedDefinition}. Every change is audited in the same transaction, carries the version the caller read,
 * tells the security module to end the permissions of what it removes, and says to the catalogue that this
 * transaction has changed definitions (so that it reads its own changes).
 */
@Service
class MetadataService {

    private final MetadataStore store;
    private final MetadataCatalogue catalogue;
    private final MetadataVersions versions;
    private final ConfigCodec codec;
    private final MetadataAudit audit;
    private final DataPermissionCleanup cleanup;
    private final ObjectProvider<ObjectUsage> usage;
    private final ObjectProvider<MappingUsage> mappings;
    private final MetadataProperties properties;
    private final RecordTypeStore recordTypeStore;
    private final ExpressionSupport support;
    private final OrganizationValues organizationValues;
    private final PicklistDependencyLimits dependencyLimits;

    MetadataService(MetadataStore store, MetadataCatalogue catalogue, MetadataVersions versions, ConfigCodec codec,
            MetadataAudit audit, DataPermissionCleanup cleanup, ObjectProvider<ObjectUsage> usage,
            ObjectProvider<MappingUsage> mappings,
            MetadataProperties properties, RecordTypeStore recordTypeStore, ExpressionSupport support,
            OrganizationValues organizationValues, PicklistDependencyLimits dependencyLimits) {
        this.organizationValues = organizationValues;
        this.dependencyLimits = dependencyLimits;
        this.support = support;
        this.recordTypeStore = recordTypeStore;
        this.store = store;
        this.catalogue = catalogue;
        this.versions = versions;
        this.codec = codec;
        this.audit = audit;
        this.cleanup = cleanup;
        this.usage = usage;
        this.mappings = mappings;
        this.properties = properties;
    }

    // ---- reading ----

    List<ObjectSummaryView> objects() {
        return catalogue.objects().stream().map(MetadataService::summary).toList();
    }

    ObjectView object(String apiName) {
        return view(definition(apiName));
    }

    List<FieldTypeView> fieldTypes() {
        return Arrays.stream(FieldType.values())
                .map(type -> new FieldTypeView(type.name(), type.label(), type.description(), type.settings(),
                        type.allowsRequired(), type.allowsUnique(), type.allowsDefault(), type.calculated(),
                        FieldRules.FORMULA_RESULTS.contains(type), SlotClass.of(type).isPresent()))
                .toList();
    }

    // ---- objects ----

    ObjectView createObject(Caller caller, CreateObjectRequest request) {
        Problems problems = new Problems();
        String apiName = problems.check(() -> NameRules.objectApiName(request.name()));
        String label = problems.check(() -> NameRules.label("label", request.label()));
        String plural = problems.check(() -> NameRules.label("pluralLabel", request.pluralLabel()));
        String description = problems.check(() -> NameRules.description(request.description()));
        problems.throwIfAny();
        if (store.countObjects() >= properties.limits().maxObjects()) {
            throw new ApiException(ErrorCode.CONFLICT, "The organization has reached the most objects it may define ("
                    + properties.limits().maxObjects() + ").");
        }
        if (store.objectNameTaken(apiName)) {
            throw ApiException.validation("name", "An object with this name exists already.");
        }
        versions.wrote();
        try {
            store.insertObject(apiName, label, plural, description, caller.userId());
        } catch (DuplicateKeyException e) {
            throw ApiException.validation("name", "An object with this name exists already.");
        }
        audit.objectCreated(caller.userId(), apiName);
        return view(definition(apiName));
    }

    ObjectView updateObject(Caller caller, String apiName, UpdateObjectRequest request) {
        ObjectDefinition definition = definition(apiName);
        requireCustomObject(caller, "object.update", definition);
        MetadataStore.ObjectRow row = store.object(apiName).orElseThrow(MetadataService::missingObject);
        Problems problems = new Problems();
        String label = problems.check(() -> NameRules.label("label", request.label()));
        String plural = problems.check(() -> NameRules.label("pluralLabel", request.pluralLabel()));
        String description = problems.check(() -> NameRules.description(request.description()));
        problems.throwIfAny();
        List<String> changed = new ArrayList<>();
        addIf(changed, "label", !label.equals(row.label()));
        addIf(changed, "pluralLabel", !plural.equals(row.pluralLabel()));
        addIf(changed, "description", !description.equals(row.description()));
        if (row.version() != request.version()) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        if (changed.isEmpty()) {
            return view(definition);
        }
        versions.wrote();
        if (!store.updateObject(row.id(), request.version(), label, plural, description, caller.userId())) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        audit.objectUpdated(caller.userId(), apiName, String.join(",", changed));
        return view(definition(apiName));
    }

    void deleteObject(Caller caller, String apiName) {
        ObjectDefinition definition = definition(apiName);
        requireCustomObject(caller, "object.delete", definition);
        MetadataStore.ObjectRow row = store.object(apiName).orElseThrow(MetadataService::missingObject);
        List<String> references = store.referencesTo(apiName);
        if (!references.isEmpty()) {
            throw new ApiException(ErrorCode.CONFLICT, "Other fields point to this object, so it cannot be removed "
                    + "yet: " + String.join(", ", references.stream().limit(5).toList())
                    + (references.size() > 5 ? " and " + (references.size() - 5) + " more" : "")
                    + ". Remove those fields first.");
        }
        MappingUsage mapped = mappings.getIfAvailable();
        if (mapped != null && mapped.usesObject(apiName)) {
            throw new ApiException(ErrorCode.CONFLICT, "A mapping to an external system uses this object, so it cannot "
                    + "be removed. Stop the mapping first.");
        }
        ObjectUsage records = usage.getIfAvailable();
        if (records != null && records.hasRecords(apiName)) {
            throw new ApiException(ErrorCode.CONFLICT, "The object still has records, so it cannot be removed.");
        }
        versions.wrote();
        ActorId actor = new ActorId(caller.userId());
        int recordTypes = recordTypeStore.deleteOf(apiName, caller.userId());
        int fields = store.deleteFieldsOf(apiName, caller.userId());
        int lines = cleanup.forgetObject(apiName, actor);
        store.deleteObject(row.id(), caller.userId());
        audit.objectDeleted(caller.userId(), apiName, fields, recordTypes, lines);
    }

    // ---- fields ----

    FieldView createField(Caller caller, String objectApiName, CreateFieldRequest request) {
        ObjectDefinition definition = definition(objectApiName);
        if (!definition.extensible()) {
            throw new ProtectedDefinition(caller.userId(), "field.create", objectApiName);
        }
        Problems problems = new Problems();
        FieldType type = problems.check(() -> FieldType.fromCode(request.type())
                .orElseThrow(() -> ApiException.validation("type", "Choose one of the field types.")));
        String apiName = problems.check(() -> NameRules.fieldApiName(request.name()));
        String label = problems.check(() -> NameRules.label("label", request.label()));
        String description = problems.check(() -> NameRules.description(request.description()));
        // An external identifier is unique by being one (ADR-0123), so the uniqueness rules judge it as unique.
        FieldRules.Checked checked = type == null ? null : problems.check(() -> FieldRules.check(type,
                flag(request.required()), flag(request.unique()) || flag(request.externalId()),
                request.defaultValue(), request.settings(),
                context(definition, store.countMasterDetails(objectApiName))));
        boolean indexed = type != null
                && Boolean.TRUE.equals(problems.check(() -> FieldRules.checkIndexed(type, flag(request.indexed()))));
        boolean externalId = type != null && Boolean.TRUE.equals(problems.check(
                () -> FieldRules.checkExternalId(type, flag(request.externalId()))));
        boolean searchable = type != null && Boolean.TRUE.equals(problems.check(
                () -> FieldRules.checkSearchable(type, flag(request.searchable()))));
        problems.throwIfAny();
        if (searchable) {
            requireRoomToSearch(objectApiName, null);
        }
        if (store.countFields(objectApiName) >= properties.limits().maxFieldsPerObject()) {
            throw new ApiException(ErrorCode.CONFLICT, "The object has reached the most fields it may have ("
                    + properties.limits().maxFieldsPerObject() + ").");
        }
        if (store.fieldNameTaken(objectApiName, apiName)) {
            throw ApiException.validation("name", "A field with this name exists already on this object.");
        }
        versions.wrote();
        MetadataStore.FieldRow row;
        try {
            row = store.insertField(objectApiName, apiName, label, description, type.name(), checked.required(),
                    checked.unique(), indexed, externalId, searchable, checked.defaultValue(),
                    codec.write(checked.configuration()), store.nextSortOrder(objectApiName), caller.userId());
        } catch (DuplicateKeyException e) {
            throw ApiException.validation("name", "A field with this name exists already on this object.");
        }
        audit.fieldCreated(caller.userId(), objectApiName, apiName, type.name(), checked.required(),
                checked.unique(), indexed);
        return fieldView(definition(objectApiName), row.apiName());
    }

    FieldView updateField(Caller caller, String objectApiName, String fieldApiName, UpdateFieldRequest request) {
        ObjectDefinition definition = definition(objectApiName);
        FieldDefinition field = definition.field(fieldApiName).orElseThrow(MetadataService::missingField);
        if (field.kind() != DefinitionKind.CUSTOM) {
            if (field.organizationTargets()) {
                // The platform owns this field; the organization may add objects to it (ADR-0327).
                organizationValues.addTargets(caller, field, request,
                        keepingHiddenTargets(field.configuration(), request.settings()), context(definition, 0));
                return fieldView(definition(objectApiName), fieldApiName);
            }
            if (!field.organizationValues()) {
                throw new ProtectedDefinition(caller.userId(), "field.update", objectApiName + "." + fieldApiName);
            }
            // The platform owns this field; the organization owns its list of values and pairs (ADR-0182).
            organizationValues.update(caller, field, request, context(definition, 0));
            return fieldView(definition(objectApiName), fieldApiName);
        }
        MetadataStore.FieldRow row = store.field(objectApiName, fieldApiName)
                .orElseThrow(MetadataService::missingField);
        int otherMasterDetails = store.countMasterDetails(objectApiName) - (field.type() == FieldType.MASTER_DETAIL
                ? 1 : 0);
        Problems problems = new Problems();
        String label = problems.check(() -> NameRules.label("label", request.label()));
        String description = problems.check(() -> NameRules.description(request.description()));
        // Every independent check runs before the one throw (as in createField), so a field that is wrong in two
        // ways at once (for example a date flagged both unique and an external identifier) is reported at both
        // places and not just the first one found.
        FieldRules.Checked checked = problems.check(() -> FieldRules.checkChange(field.type(),
                field.configuration(), flag(request.required()), flag(request.unique()) || flag(request.externalId()),
                request.defaultValue(), keepingHiddenTargets(field.configuration(), request.settings()),
                context(definition, otherMasterDetails)));
        boolean indexed = Boolean.TRUE.equals(problems.check(
                () -> FieldRules.checkIndexed(field.type(), flag(request.indexed()))));
        boolean externalId = Boolean.TRUE.equals(problems.check(
                () -> FieldRules.checkExternalId(field.type(), flag(request.externalId()))));
        boolean searchable = Boolean.TRUE.equals(problems.check(
                () -> FieldRules.checkSearchable(field.type(), flag(request.searchable()))));
        problems.throwIfAny();
        if (searchable && !row.searchable()) {
            requireRoomToSearch(objectApiName, fieldApiName);
        }
        String newConfig = codec.write(checked.configuration());
        List<String> changed = new ArrayList<>();
        addIf(changed, "label", !label.equals(row.label()));
        addIf(changed, "description", !description.equals(row.description()));
        addIf(changed, "required", checked.required() != row.required());
        addIf(changed, "unique", checked.unique() != row.unique());
        addIf(changed, "indexed", indexed != row.indexed());
        addIf(changed, "externalId", externalId != row.externalId());
        addIf(changed, "searchable", searchable != row.searchable());
        addIf(changed, "defaultValue", !Objects.equals(checked.defaultValue(), row.defaultValue()));
        addIf(changed, "settings", !newConfig.equals(codec.write(codec.read(field.type(), row.config()))));
        if (row.version() != request.version()) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        if (changed.isEmpty()) {
            return fieldView(definition, fieldApiName);
        }
        if (checked.unique() && !row.unique() && field.type() != FieldType.AUTO_NUMBER) {
            refuseWhileDuplicates(objectApiName, fieldApiName);
        }
        versions.wrote();
        if (!store.updateField(row.id(), request.version(), label, description, checked.required(),
                checked.unique(), indexed, externalId, searchable, checked.defaultValue(), newConfig,
                caller.userId())) {
            throw new ApiException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        audit.fieldUpdated(caller.userId(), objectApiName, fieldApiName, String.join(",", changed), null, null);
        return fieldView(definition(objectApiName), fieldApiName);
    }

    /**
     * A field becomes unique only when no two live records hold the same value in it (ADR-0111). The answer says how
     * many records collide, never which values or which records, so an administrator can fix the data first.
     */
    private void refuseWhileDuplicates(String objectApiName, String fieldApiName) {
        ObjectUsage records = usage.getIfAvailable();
        if (records == null) {
            return;
        }
        long colliding = records.duplicates(objectApiName, fieldApiName);
        if (colliding > 0) {
            throw ApiException.validation("unique", colliding + " records have a value in this field that another "
                    + "record has too, so it cannot be made unique yet. Change or remove the duplicates first; "
                    + "records in the recycle bin do not count.");
        }
    }

    void deleteField(Caller caller, String objectApiName, String fieldApiName) {
        ObjectDefinition definition = definition(objectApiName);
        FieldDefinition field = definition.field(fieldApiName).orElseThrow(MetadataService::missingField);
        if (field.kind() != DefinitionKind.CUSTOM) {
            throw new ProtectedDefinition(caller.userId(), "field.delete", objectApiName + "." + fieldApiName);
        }
        MetadataStore.FieldRow row = store.field(objectApiName, fieldApiName)
                .orElseThrow(MetadataService::missingField);
        // A field that records still hold values in keeps its definition: the values would stay in the records with
        // nothing to explain them (ADR-0062, ADR-0090). The type of a field never changes, so this is also what keeps
        // a field from being "retyped" by removing and adding it.
        MappingUsage mapped = mappings.getIfAvailable();
        if (mapped != null && mapped.usesField(objectApiName, fieldApiName)) {
            throw new ApiException(ErrorCode.CONFLICT, "A mapping to an external system uses this field, so it cannot "
                    + "be removed. Stop the mapping, or publish one that does not use the field, first.");
        }
        ObjectUsage records = usage.getIfAvailable();
        if (records != null && records.hasValues(objectApiName, fieldApiName)) {
            throw new ApiException(ErrorCode.CONFLICT, "Records still hold values in this field, so it cannot be "
                    + "removed. Empty the field in those records first, and remove records in the recycle bin for "
                    + "good.");
        }
        versions.wrote();
        int lines = cleanup.forgetField(objectApiName, fieldApiName, new ActorId(caller.userId()));
        store.deleteField(row.id(), caller.userId());
        audit.fieldDeleted(caller.userId(), objectApiName, fieldApiName, lines);
    }

    // ---- helpers ----

    private ObjectDefinition definition(String apiName) {
        return catalogue.object(apiName).orElseThrow(MetadataService::missingObject);
    }

    private FieldRules.Context context(ObjectDefinition owner, int otherMasterDetails) {
        return new FieldRules.Context(name -> catalogue.object(name).isPresent(), owner.apiName(), owner.isCustom(),
                otherMasterDetails, properties.limits().maxPicklistValues(), support.engine(),
                dependencyLimits.controllingValues(), dependencyLimits.pairs(),
                name -> catalogue.object(name).map(object -> object.managedBy() != null).orElse(false));
    }

    /**
     * The targets of a link that the organization no longer has (a plan feature was switched off) are not shown to it,
     * so a change sent back from what it was shown does not take them away (ADR-0326).
     */
    private FieldSettings keepingHiddenTargets(FieldConfiguration before, FieldSettings asked) {
        if (asked == null || !(before instanceof ReferenceConfiguration held) || !held.several()) {
            return asked;
        }
        List<String> hidden = held.targets().stream().filter(target -> !catalogue.entitled(target)).toList();
        if (hidden.isEmpty() || hidden.size() == held.targets().size()
                || asked.targetObject() == null && asked.targetObjects() == null) {
            return asked;
        }
        LinkedHashSet<String> targets = new LinkedHashSet<>();
        if (asked.targetObjects() != null) {
            targets.addAll(asked.targetObjects());
        }
        if (asked.targetObject() != null) {
            targets.add(asked.targetObject());
        }
        targets.addAll(hidden);
        return asked.withTargets(List.copyOf(targets));
    }

    /** The settings as this organization is told them: without the targets of a link it does not have. */
    private FieldSettings shownSettings(FieldDefinition field) {
        if (field.configuration() instanceof ReferenceConfiguration link && link.several()) {
            List<String> had = link.targets().stream().filter(catalogue::entitled).toList();
            if (!had.isEmpty() && had.size() < link.targets().size()) {
                return FieldRules.settingsOf(field.type(), new ReferenceConfiguration(had, link.onDelete(),
                        link.reparentable(), link.listLabel()));
            }
        }
        return FieldRules.settingsOf(field.type(), field.configuration());
    }

    /**
     * A member adds a value to a picklist the organization owns the list of (ADR-0182). The ability to add values is
     * checked by the caller of this method; whether the member may edit the field is checked inside.
     */
    AddedFieldValueView addFieldValue(Caller caller, String objectApiName, String fieldApiName,
            AddFieldValueRequest request) {
        ObjectDefinition definition = definition(objectApiName);
        return organizationValues.add(caller, objectApiName, fieldApiName, request, context(definition, 0));
    }

    private static void requireCustomObject(Caller caller, String action, ObjectDefinition definition) {
        if (!definition.isCustom()) {
            throw new ProtectedDefinition(caller.userId(), action, definition.apiName());
        }
    }

    private static boolean flag(Boolean value) {
        return Boolean.TRUE.equals(value);
    }

    private static void addIf(List<String> changed, String what, boolean differs) {
        if (differs) {
            changed.add(what);
        }
    }

    private static ApiException missingObject() {
        return ApiException.notFound("This object does not exist.");
    }

    private static ApiException missingField() {
        return ApiException.notFound("This field does not exist.");
    }

    // ---- views ----

    private static ObjectSummaryView summary(ObjectDefinition object) {
        long custom = object.fields().stream().filter(field -> field.kind() == DefinitionKind.CUSTOM).count();
        return new ObjectSummaryView(object.apiName(), object.label(), object.pluralLabel(), object.kind().name(),
                object.managedBy(), object.fields().size(), (int) custom);
    }

    private ObjectView view(ObjectDefinition object) {
        FormulaAnalysis formulas = FormulaAnalysis.of(object, support.engine(), support.maxFormulaDepth());
        return new ObjectView(object.apiName(), object.label(), object.pluralLabel(), object.description(),
                object.kind().name(), object.managedBy(), object.isCustom(), object.extensible(), object.version(),
                object.fields().stream().map(field -> fieldView(field, formulas)).toList(),
                object.behaviour().screens().fillTabs().stream()
                        .map(tab -> new FillTabView(tab.key(), tab.label())).toList());
    }

    private FieldView fieldView(ObjectDefinition object, String fieldApiName) {
        FormulaAnalysis formulas = FormulaAnalysis.of(object, support.engine(), support.maxFormulaDepth());
        return fieldView(object.field(fieldApiName).orElseThrow(), formulas);
    }

    private FieldView fieldView(FieldDefinition field, FormulaAnalysis formulas) {
        FieldSettings settings = shownSettings(field);
        return new FieldView(field.apiName(), field.label(), field.description(), field.kind().name(),
                field.type().name(), field.required(), field.unique(), field.indexed(), field.externalId(),
                field.searchable(), field.defaultValue(), settings,
                field.retired(), field.kind() == DefinitionKind.CUSTOM, field.version(),
                storedProblem(field, formulas), field.organizationValues() ? Boolean.TRUE : null,
                field.codeValues() ? Boolean.TRUE : null, field.platformWritten() ? Boolean.TRUE : null,
                field.organizationTargets() ? Boolean.TRUE : null);
    }

    /** An object can have only so many searchable fields (the search table keeps the word list of each). */
    private void requireRoomToSearch(String objectApiName, String exceptField) {
        int most = properties.limits().maxSearchableFieldsPerObject();
        if (store.countSearchable(objectApiName, exceptField) >= most) {
            throw ApiException.validation("searchable", "An object can have at most " + most
                    + " searchable fields. Take the search off another field first.");
        }
    }

    /**
     * Why a formula that was stored before formulas were checked does not pass the language, or null: a formula saved
     * under the checks cannot be in that state (ADR-0077).
     */
    private static String storedProblem(FieldDefinition field, FormulaAnalysis formulas) {
        FormulaAnalysis.Entry entry = formulas.entries().get(field.apiName());
        if (entry == null || entry.verified() || entry.valid()) {
            return null;
        }
        return entry.problem().getMessage();
    }
}
