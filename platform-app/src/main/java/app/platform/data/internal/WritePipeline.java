package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.QueryPlan;
import app.platform.data.SlotCopy;
import app.platform.data.StorageStrategy;
import app.platform.metadata.DefinitionKind;
import app.platform.metadata.FieldConfiguration.AutoNumberConfiguration;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordType;
import app.platform.security.ObjectAccess;
import app.platform.security.ObjectAction;
import app.platform.security.RecordAction;
import app.platformapi.ApiException;
import app.platform.sharedkernel.directory.ReferenceDirectory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * The write pipeline (ADR-0091): everything a create or an update goes through between the gate ({@link RecordGate}:
 * who, which organization, which object, may they use it) and the storage, in the order of the delivery plan:
 *
 * <ol>
 * <li><b>shape</b> of the keys and values ({@link RecordValues}, Sprint 14);</li>
 * <li><b>record type</b>: it exists, is in use, and offers the fields written ({@link RecordTypeCheck});</li>
 * <li><b>field permission</b>: every field named is one the member may edit ({@link FieldSecurity}); the record
 * permission of Sprint 17 goes between the gate and this step;</li>
 * <li><b>type</b>: each value belongs in its field, and a picklist value is one the record type allows
 * ({@link FieldValue});</li>
 * <li><b>before save</b>: the automations of the object with a before-save trigger set fields of the record
 * ({@link BeforeSave}, Sprint 25, ADR-0160), so that everything below judges what they set;</li>
 * <li><b>required</b>: a required field and a master-detail have a value after the write;</li>
 * <li><b>relationship</b>: a linked record exists, is live and is of the target object, in this organization;</li>
 * <li><b>dependent</b>: a picklist that depends on another has a value the other's value allows, judged only when the
 * write touches the pair ({@link DependentValues}, ADR-0177);</li>
 * <li><b>unique</b>: no other live record holds the value of a unique field, or links the same two parents of a
 * junction (ADR-0111; the database refuses what slips past, with the same answer);</li>
 * <li><b>rules</b>: every validation rule is judged ({@link Calculations});</li>
 * <li><b>formulas</b>: calculated in order, each result before the next, and stored with the record.</li>
 * </ol>
 *
 * <p>A stage reports <em>every</em> problem it finds, in one answer, and the pipeline stops after the first stage that
 * found any (a later stage would judge values an earlier one has called wrong). Nothing is changed by a refused write:
 * the auto-number is taken after the last check that can refuse, in the same transaction, so a refusal gives back
 * the number with everything else. The seam of the typed copies of indexed fields ({@link RecordSlots}) is the last
 * step before the storage.
 */
@Component
class WritePipeline {

    /** The stages in the order they run and answer. Tests hold the pipeline to this list. */
    static final List<String> STAGES = List.of("shape", "record type", "field permission", "type", "before save",
            "required",
            "relationship", "dependent", "unique", "rule", "formula");

    static final String MISSING_LINK = "The linked record does not exist.";
    // The words say that the value is in use, never whose record holds it: it may be one the member cannot see, and the
    // check runs across the whole organization whatever anyone can see (ADR-0125).
    static final String VALUE_TAKEN = "This value is already in use. This field must be unique.";
    static final String PAIR_TAKEN = "This combination is already in use.";

    /**
     * What a write that passed will store.
     *
     * @param recordType the record type the record has afterwards, or null
     * @param set the values to store, formula results and auto-numbers included
     * @param clear the fields that lose their value
     * @param slots the typed copies of the indexed fields the record has afterwards (ADR-0102)
     */
    record Plan(String recordType, Map<String, Object> set, List<String> clear, SlotCopy slots) {

        Plan {
            set = Map.copyOf(set);
            clear = List.copyOf(clear);
        }

        /** The names of every field the write stores or clears, in a stable order. */
        List<String> names() {
            Set<String> all = new LinkedHashSet<>(set.keySet().stream().sorted().toList());
            all.addAll(clear.stream().sorted().toList());
            return List.copyOf(all);
        }
    }

    private final RecordValues shape;
    private final RecordTypeCheck recordTypes;
    private final FieldSecurity security;
    private final Calculations calculations;
    private final AutoNumbers autoNumbers;
    private final StorageStrategy storage;
    private final Metadata metadata;
    private final RecordSlots slots;
    private final RecordLinks recordLinks;
    private final Map<String, ReferenceDirectory> directories;
    private final RecordVisibility visibility;
    private final BeforeSave beforeSave;
    private final DependentValues dependentValues;
    private final RecordWriteRules writeRules;
    private final DeclaredValues declared;
    private final Today today;
    private final OfferedLinks offered;
    private final RecordParts parts;

    WritePipeline(RecordValues shape, RecordTypeCheck recordTypes, FieldSecurity security,
            Calculations calculations, AutoNumbers autoNumbers, StorageStrategy storage, Metadata metadata,
            RecordSlots slots, RecordLinks recordLinks, List<ReferenceDirectory> directories,
            RecordVisibility visibility, BeforeSave beforeSave, DependentValues dependentValues,
            RecordWriteRules writeRules, DeclaredValues declared, Today today, OfferedLinks offered,
            RecordParts parts) {
        this.parts = parts;
        this.offered = offered;
        this.today = today;
        this.declared = declared;
        this.writeRules = writeRules;
        this.dependentValues = dependentValues;
        this.beforeSave = beforeSave;
        this.visibility = visibility;
        this.shape = shape;
        this.recordTypes = recordTypes;
        this.security = security;
        this.calculations = calculations;
        this.autoNumbers = autoNumbers;
        this.storage = storage;
        this.metadata = metadata;
        this.slots = slots;
        this.recordLinks = recordLinks;
        Map<String, ReferenceDirectory> byObject = new HashMap<>();
        directories.forEach(directory -> byObject.put(directory.object(), directory));
        this.directories = Map.copyOf(byObject);
    }

    /**
     * Runs a write through the stages.
     *
     * @param passed what the gate let through
     * @param access what the member may do with the object and its fields (once per request)
     * @param current the record as it is now, or null for a create
     * @param requestedType the record type named in the request, or null
     * @param set the values given
     * @param clear the fields to empty
     * @throws app.platformapi.ApiException {@code VALIDATION_ERROR} with every problem of the first failing stage
     */
    Plan run(RecordGate.Passed passed, ObjectAccess access, DataRecord current, String requestedType,
            Map<String, Object> set, List<String> clear) {
        return run(passed, access, current, requestedType, set, clear, stage -> { });
    }

    /**
     * Runs a write through the stages, telling the observer which stage refused it before the refusal is thrown. The
     * platform's own writes (ADR-0139) use it to turn a refusal into a stable reason; a person's write ignores it.
     *
     * @param refused called with the name of the stage (one of {@link #STAGES}) that found problems
     */
    Plan run(RecordGate.Passed passed, ObjectAccess access, DataRecord current, String requestedType,
            Map<String, Object> set, List<String> clear, Consumer<String> refused) {
        ObjectDefinition object = passed.object();
        boolean creating = current == null;
        Map<String, Object> held = current == null ? Map.of() : current.fields();
        String heldType = current == null ? null : current.recordType();

        // 1. shape
        RecordValues.Checked checked = refusing("shape", refused, () -> shape.check(set, clear,
                !creating && requestedType == null));

        // 2. record type
        Findings typeFindings = new Findings();
        Optional<RecordType> resolved = recordTypes.resolve(object, passed.membershipId(), requestedType, heldType,
                typeFindings);
        throwIfAny("record type", typeFindings, refused);
        RecordType type = resolved.orElse(null);
        String typeName = resolved.map(RecordType::apiName).orElse(heldType);

        // 3. field permission (and the fields the record type offers)
        Findings permission = new Findings();
        List<String> named = new ArrayList<>(checked.set().keySet());
        named.addAll(checked.clear());
        // The platform's own writes (no member, ADR-0139) may set a field only the platform writes (ADR-0183).
        List<String> allowed = security.checkWrite(object, access, named, permission, passed.byPlatform());
        recordTypes.checkOffered(type, object, allowed.stream().filter(checked.set()::containsKey).toList(),
                permission);
        throwIfAny("field permission", permission, refused);
        refusing("field permission", refused, () -> {
            writeRules.checkLocked(object, current, requestedType, checked.set(), checked.clear());
            return Boolean.TRUE;
        });

        Map<String, Object> values = new LinkedHashMap<>(checked.set());
        List<String> cleared = new ArrayList<>(checked.clear());
        if (creating) {
            applyDefaults(object, type, values);
        }
        if (creating && !passed.byPlatform()) {
            applyCreatorDefaults(object, type, passed.userId(), values, cleared);
        }
        if (creating) {
            applyStartingValues(object, type, values, cleared);
        }
        emptyTextIsNoValue(values, cleared);

        // 4. type
        Findings typing = new Findings();
        Map<String, Object> typed = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            FieldValue.Outcome outcome = FieldValue.check(object.field(key).orElseThrow(), value, held.get(key));
            if (outcome.valid()) {
                typed.put(key, outcome.value());
            } else {
                typing.add(key, outcome.problem());
            }
        });
        if (typing.isEmpty()) {
            RecordTypeCheck.checkPicklists(type, typed, held, typing);
        }
        throwIfAny("type", typing, refused);

        Map<String, Object> merged = new HashMap<>(held);
        cleared.forEach(merged::remove);
        merged.putAll(typed);

        // 4b. before save: automations set fields of this record, once, judged on the record as it is now (ADR-0160)
        if (beforeSave.any(object.apiName(), creating)) {
            Findings automation = new Findings();
            BeforeSave.Changes automated = beforeSave.run(object, type, creating, merged, held, automation);
            throwIfAny("before save", automation, refused);
            automated.set().forEach((field, value) -> {
                typed.put(field, value);
                cleared.remove(field);
                merged.put(field, value);
            });
            automated.clear().forEach(field -> {
                typed.remove(field);
                if (!cleared.contains(field)) {
                    cleared.add(field);
                }
                merged.remove(field);
            });
        }

        // 4c. parts: fields that only one person of the record writes, judged on everything the write changes,
        // automations included (ADR-0337). The platform's own writes are judged where they come in.
        if (!passed.byPlatform() && (!object.behaviour().parts().isEmpty()
                || object.behaviour().fixedWhile().isPresent())) {
            Findings others = new Findings();
            Map<String, String> closed = parts.closed(object, current, merged, passed.userId(), passed.membershipId());
            closed.forEach((field, words) -> {
                boolean changes = typed.containsKey(field) && !sameValue(held.get(field), typed.get(field))
                        || cleared.contains(field) && held.containsKey(field);
                if (changes) {
                    others.add(FieldSecurity.place(access, field), words);
                }
            });
            throwIfAny("field permission", others, refused);
        }

        // 5. required
        Findings required = new Findings();
        checkRequired(object, type, writeRules.requiredFields(object, typeName), access, merged,
                Set.copyOf(typed.keySet()), Set.copyOf(cleared), creating, required);
        throwIfAny("required", required, refused);

        // The shared lock of the object and the constraints that are enforced, read together (ADR-0101, ADR-0111).
        RecordSlots.Active active = slots.begin(object);

        // 6. relationship
        Findings links = new Findings();
        checkLinks(passed.membershipId(), object, typed, held, links);
        // Until the database enforces the pair of parents of a junction, a lock in the pipeline keeps it unique.
        boolean pairEnforced = active.constraints().stream().anyMatch(row -> row.kind() == UniqueStore.Kind.PAIR);
        if (links.isEmpty() && !pairEnforced && RecordLinks.isJunction(object) && masterChanged(object, typed, held)
                && recordLinks.pairTaken(object, merged, current == null ? null : current.id())) {
            links.add(RecordLinks.masterDetails(object).get(1).apiName(), PAIR_TAKEN);
        }
        throwIfAny("relationship", links, refused);

        // 6b. dependent: a picklist that depends on another judges its pair when the write touches either (ADR-0177)
        Findings pairs = new Findings();
        dependentValues.check(object, access, merged, typed, cleared, held, pairs);
        throwIfAny("dependent", pairs, refused);

        // Trusted domain contributions use this same pipeline; member input was checked before this seam.
        var contribution = refusing("rule", refused, () -> writeRules.prepare(object, current, merged,
                access.editableFields(), passed.byPlatform()));
        var platformValues = declared.apply(object, current, merged, passed.byPlatform() ? null : passed.userId());
        Map<String, Object> contributed = new LinkedHashMap<>(contribution.set());
        contributed.putAll(platformValues.set());
        List<String> emptied = new ArrayList<>(contribution.clear());
        emptied.addAll(platformValues.clear());
        contributed.forEach((field, value) -> {
            // Code of the platform chose the value, often copying it from another record: a picklist value that has
            // been switched off since is still a value of the field.
            var outcome = FieldValue.check(object.field(field).orElseThrow(), value, value);
            if (!outcome.valid()) {
                throw ApiException.validation(field, outcome.problem());
            }
            typed.put(field, outcome.value());
            merged.put(field, outcome.value());
            cleared.remove(field);
        });
        emptied.forEach(field -> {
            typed.remove(field);
            merged.remove(field);
            if (!cleared.contains(field)) {
                cleared.add(field);
            }
        });

        // 6c. offered: a link that offers only some records, judged after the platform's own values are in (ADR-0333)
        Findings offers = new Findings();
        offered.check(object, held, merged, typed, cleared, offers);
        throwIfAny("relationship", offers, refused);

        // 7. unique (the database refuses a duplicate that slips past this, and the answer is the same)
        Findings unique = new Findings();
        UUID self = current == null ? null : current.id();
        for (RecordSlots.Probe probe : slots.probes(active, object, merged, held)) {
            if (storage.valueTaken(object.apiName(), probe.bit(), probe.values(), self)) {
                unique.add(FieldSecurity.place(access, probe.place()), probe.pair() ? PAIR_TAKEN
                        : uniqueWords(object.apiName(), probe.place(), VALUE_TAKEN));
            }
        }
        throwIfAny("unique", unique, refused);

        // 7. rules (a rule that reads a formula field judges the value this save gives it)
        Findings rules = new Findings();
        Map<String, Object> ruleValues = Calculations.engineValues(object, merged);
        if (calculations.rulesReadFormulas(object.apiName())) {
            calculations.formulas(object, ruleValues, access, new Findings());
        }
        calculations.rules(object, ruleValues, access, rules);
        throwIfAny("rule", rules, refused);

        // 8. formulas, after the auto-numbers (the last thing that can lock a row)
        Map<String, Object> generated = creating ? autoNumbers(passed, object, type) : Map.of();
        merged.putAll(generated);
        Findings formulas = new Findings();
        Map<String, Object> results = calculations.formulas(object, Calculations.engineValues(object, merged), access,
                formulas);
        throwIfAny("formula", formulas, refused);

        Map<String, Object> toStore = new LinkedHashMap<>(typed);
        toStore.putAll(generated);
        List<String> toClear = new ArrayList<>(cleared);
        results.forEach((field, result) -> {
            if (result == null) {
                if (held.containsKey(field)) {
                    toClear.add(field);
                }
            } else if (!sameValue(held.get(field), result)) {
                toStore.put(field, result);
            }
        });

        // persist: the seam for the typed copies of indexed fields, then the storage (the caller)
        Map<String, Object> after = new HashMap<>(merged);
        results.forEach((field, result) -> {
            if (result == null) {
                after.remove(field);
            } else {
                after.put(field, result);
            }
        });
        SlotCopy copies = slots.copyIndexed(active, object, after);
        return new Plan(typeName, toStore, toClear, copies);
    }

    void stored(DataRecord before, DataRecord after) {
        writeRules.stored(before, after);
    }

    void ownerChanged(DataRecord before, DataRecord after) {
        writeRules.ownerChanged(before, after);
    }

    String uniqueWords(String object, String field, String fallback) {
        return writeRules.uniqueWords(object, field, fallback);
    }

    // ---- reporting which stage refused ----

    private static void throwIfAny(String stage, Findings findings, Consumer<String> refused) {
        if (!findings.isEmpty()) {
            refused.accept(stage);
            findings.throwIfAny();
        }
    }

    private static <T> T refusing(String stage, Consumer<String> refused, Supplier<T> check) {
        try {
            return check.get();
        } catch (ApiException refusal) {
            refused.accept(stage);
            throw refusal;
        }
    }

    // ---- defaults ----

    /** A field default applies on create when the key is absent and the field is one a record of the type offers. */
    private static void applyDefaults(ObjectDefinition object, RecordType type, Map<String, Object> values) {
        for (FieldDefinition field : object.fields()) {
            if (field.defaultValue() != null && !values.containsKey(field.apiName()) && writable(field)
                    && RecordTypeCheck.offers(type, field)) {
                Object value = FieldValue.defaultOf(field);
                if (value != null) {
                    values.put(field.apiName(), value);
                }
            }
        }
    }

    /** A link to a user that starts as the person creating the record, unless they chose or emptied it (ADR-0327). */
    private static void applyCreatorDefaults(ObjectDefinition object, RecordType type, UUID creator,
            Map<String, Object> values, List<String> cleared) {
        for (String name : object.behaviour().creatorDefaults()) {
            object.field(name).filter(field -> writable(field) && RecordTypeCheck.offers(type, field)
                    && !values.containsKey(name) && !cleared.contains(name))
                    .ifPresent(field -> values.put(name, creator.toString()));
        }
    }

    /** What a write rule says a new record starts with, where the caller gave no value and emptied none (ADR-0331). */
    private void applyStartingValues(ObjectDefinition object, RecordType type, Map<String, Object> values,
            List<String> cleared) {
        writeRules.startingValues(object, values, today.date()).forEach((name, value) -> object.field(name)
                .filter(field -> value != null && writable(field) && !field.platformWritten()
                        && RecordTypeCheck.offers(type, field) && !values.containsKey(name)
                        && !cleared.contains(name))
                .ifPresent(field -> values.put(name, value)));
    }

    private static boolean writable(FieldDefinition field) {
        return field.kind() != DefinitionKind.SYSTEM && !field.type().calculated() && !field.retired();
    }

    /** An empty text is no value: it clears the field and never satisfies a required field. */
    private static void emptyTextIsNoValue(Map<String, Object> values, List<String> cleared) {
        values.entrySet().removeIf(entry -> {
            boolean empty = entry.getValue() instanceof String text && text.isEmpty();
            if (empty && !cleared.contains(entry.getKey())) {
                cleared.add(entry.getKey());
            }
            return empty;
        });
    }

    // ---- required ----

    private void checkRequired(ObjectDefinition object, RecordType type, Set<String> alsoRequired, ObjectAccess access,
            Map<String, Object> merged, Set<String> written, Set<String> cleared, boolean creating,
            Findings findings) {
        for (FieldDefinition field : object.fields()) {
            boolean mustHave = field.required() || field.type() == FieldType.MASTER_DETAIL
                    || alsoRequired.contains(field.apiName());
            if (!mustHave || !writable(field) || !RecordTypeCheck.offers(type, field)
                    || merged.containsKey(field.apiName())) {
                continue;
            }
            // A save is not blocked by a required field the member may not edit and did not touch: they could never
            // fix it. A create is: the record would be saved without the value.
            boolean touched = written.contains(field.apiName()) || cleared.contains(field.apiName());
            if (creating || touched || access.editableFields().contains(field.apiName())) {
                boolean readable = access.readableFields().contains(field.apiName());
                findings.add(FieldSecurity.place(access, field.apiName()),
                        readable ? "A value is required." : "A required value is missing.");
            }
        }
    }

    // ---- relationships ----

    /** Whether the write sets or moves either master of a junction (only then can the pair be a new one). */
    private static boolean masterChanged(ObjectDefinition object, Map<String, Object> typed, Map<String, Object> held) {
        return RecordLinks.masterDetails(object).stream().anyMatch(
                field -> typed.containsKey(field.apiName())
                        && !Objects.equals(typed.get(field.apiName()), held.get(field.apiName())));
    }

    private void checkLinks(UUID membershipId, ObjectDefinition object, Map<String, Object> typed,
            Map<String, Object> held, Findings findings) {
        Map<String, Map<String, UUID>> wanted = new TreeMap<>();
        // Values of a link to one of several objects: which object each is of is asked once, for all of them.
        Map<FieldDefinition, UUID> ofSeveral = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : typed.entrySet()) {
            FieldDefinition field = object.field(entry.getKey()).orElseThrow();
            if (!field.type().isReference() || Objects.equals(entry.getValue(), held.get(entry.getKey()))) {
                continue;
            }
            ReferenceConfiguration reference = (ReferenceConfiguration) field.configuration();
            if (field.type() == FieldType.MASTER_DETAIL && held.containsKey(field.apiName())
                    && !reference.reparentable()) {
                findings.add(field.apiName(), "The master of this record cannot be changed.");
                continue;
            }
            if (reference.several()) {
                if (entry.getValue() != null) {
                    ofSeveral.put(field, UUID.fromString((String) entry.getValue()));
                }
                continue;
            }
            Optional<ObjectDefinition> target = metadata.object(reference.firstTarget());
            if (target.isEmpty()) {
                findings.add(field.apiName(), MISSING_LINK);
            } else if (target.get().managedBy() != null) {
                ReferenceDirectory directory = directories.get(target.get().apiName());
                if (directory == null) {
                    findings.add(field.apiName(), "Links to this kind of object are not available yet.");
                } else if (!directory.exists(UUID.fromString((String) entry.getValue()))) {
                    findings.add(field.apiName(), MISSING_LINK);
                }
            } else {
                wanted.computeIfAbsent(target.get().apiName(), name -> new LinkedHashMap<>())
                        .put(field.apiName(), UUID.fromString((String) entry.getValue()));
            }
        }
        if (!ofSeveral.isEmpty()) {
            // A record of an object the field does not point to, of an object the organization does not have, and no
            // record at all are refused in the same words as one the member cannot read (ADR-0125, ADR-0326).
            Map<UUID, String> objects = storage.objectsOf(ofSeveral.values());
            ofSeveral.forEach((field, id) -> {
                ReferenceConfiguration reference = (ReferenceConfiguration) field.configuration();
                String found = objects.get(id);
                if (found == null || !reference.pointsTo(found) || metadata.object(found).isEmpty()) {
                    findings.add(field.apiName(), MISSING_LINK);
                } else {
                    wanted.computeIfAbsent(found, name -> new LinkedHashMap<>()).put(field.apiName(), id);
                }
            });
        }
        // One question per target object, however many fields point at it.
        wanted.forEach((targetObject, byField) -> {
            Set<UUID> reachable = reachable(membershipId, targetObject, byField.values());
            byField.forEach((field, id) -> {
                if (!reachable.contains(id)) {
                    findings.add(field, MISSING_LINK);
                }
            });
        });
    }

    /**
     * The linked records the member may link to: live records of the target object that they can read (ADR-0125). A
     * record that does not exist, one in the recycle bin, one of another object, one the member cannot read and every
     * record of an object they may not use all give the same answer, so a write is no way to find out what exists.
     */
    private Set<UUID> reachable(UUID membershipId, String targetObject, Collection<UUID> ids) {
        if (membershipId == null) {
            // The platform acting for a workflow (ADR-0139): the target need only be a live record of the object.
            return storage.liveIds(targetObject, ids);
        }
        ObjectAccess access = security.accessOf(membershipId, targetObject);
        if (!access.can(ObjectAction.READ)) {
            return Set.of();
        }
        ObjectDefinition target = metadata.object(targetObject).orElseThrow();
        Optional<QueryPlan.Node> readable = visibility.constraintFor(target, membershipId, access, RecordAction.READ);
        return readable.isPresent() ? storage.liveIds(targetObject, ids, readable.get())
                : storage.liveIds(targetObject, ids);
    }

    // ---- auto-numbers ----

    /** The next number of every auto-number field the record type offers, in field order (so locks are taken alike). */
    private Map<String, Object> autoNumbers(RecordGate.Passed passed, ObjectDefinition object, RecordType type) {
        Map<String, Object> numbers = new TreeMap<>();
        for (FieldDefinition field : object.fields()) {
            if (field.type() == FieldType.AUTO_NUMBER && !field.retired() && RecordTypeCheck.offers(type, field)) {
                numbers.put(field.apiName(), autoNumbers.next(object.apiName(), field.apiName(),
                        (AutoNumberConfiguration) field.configuration(), passed.userId()));
            }
        }
        return numbers;
    }

    /** Whether a stored value and a calculated one are the same value (numbers by value, not by spelling). */
    static boolean sameValue(Object before, Object after) {
        if (before instanceof Number left && after instanceof Number right) {
            return new BigDecimal(left.toString()).compareTo(new BigDecimal(right.toString())) == 0;
        }
        return Objects.equals(before, after);
    }
}
