package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.QueriedRecord;
import app.platform.data.QueryPlan;
import app.platform.data.QueryFilter;
import app.platform.data.QueryResult;
import app.platform.data.QuerySort;
import app.platform.data.RecordQuery;
import app.platform.data.Records;
import app.platform.data.StorageStrategy;
import app.platform.metadata.DefinitionKind;
import app.platform.metadata.FieldConfiguration.PicklistConfiguration;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.LinkOffer;
import app.platform.metadata.TitlePart;
import app.platform.security.ObjectAccess;
import app.platform.security.ObjectAction;
import app.platform.sharedkernel.directory.ReferenceLabels;
import app.platformapi.ApiException;
import app.platformapi.LookupOptionView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The names behind the identifiers a link field holds, and the records a link could point to (Sprint 19, ADR-0129):
 * what a list needs to write "Owner: user-a" instead of an identifier, and what a form's picker offers. It adds no rule
 * of its own about who may see a record: for an ordinary object it asks {@link Records#query} and
 * {@link Records#search}, which apply the object permission, the field permissions and record-level security of the
 * <em>target</em> object to this member, so a link never names a record the member could not read; for an object a
 * platform module owns (a user) it asks that module's {@link ReferenceLabels}. A link that can point to several kinds
 * of object (ADR-0326) is answered one kind at a time, each by the same rules.
 *
 * <p>No path here lets an expected refusal travel through a transactional proxy: an exception thrown through the record
 * store would mark this call's own transaction rollback-only even when caught, and the commit would then fail. So the
 * checks that can refuse (the target object, the member's right to read it) are made first, and a record that cannot be
 * reached is simply absent from a read that does not throw.
 *
 * <p>The answer never says why a name is missing: an unreadable record, one that does not exist, one in the recycle bin
 * and a target object the member may not read all leave the identifier out. Names are text people typed, so nothing
 * here logs them.
 */
@Service
@Transactional(readOnly = true)
class LookupService {

    static final int DEFAULT_OPTIONS = 10;
    static final int MAX_OPTIONS = 25;
    /** How many records are asked at a time, and how often, to find those an offer admits. */
    private static final int NARROWED_PAGE = 100;
    private static final int NARROWED_ROUNDS = 5;
    private static final int BY_READ_LIMIT = 100;

    private static final String NOT_A_LINK = "This is not a link to another object.";

    /** What a link field points at, for this member. */
    private record Target(RecordGate.Passed passed, ObjectAccess access) {

        ObjectDefinition definition() {
            return passed.object();
        }
    }

    private final RecordGate gate;
    private final FieldSecurity security;
    private final Records records;
    private final StorageStrategy storage;
    private final RecordVisibility visibility;
    private final Metadata metadata;
    private final OfferedLinks offeredLinks;
    private final Map<String, ReferenceLabels> directories = new HashMap<>();

    LookupService(RecordGate gate, FieldSecurity security, Records records, StorageStrategy storage,
            RecordVisibility visibility, Metadata metadata, List<ReferenceLabels> directories,
            OfferedLinks offeredLinks) {
        this.offeredLinks = offeredLinks;
        this.metadata = metadata;
        this.gate = gate;
        this.security = security;
        this.records = records;
        this.storage = storage;
        this.visibility = visibility;
        directories.forEach(directory -> this.directories.put(directory.object(), directory));
    }

    /**
     * The names found, and for each record the caller may open the object it belongs to. A person is named but is not a
     * record with a page, so is not listed there. Never printed: the names are text people typed.
     */
    record Named(Map<String, String> labels, Map<String, String> objects) {

        @Override
        public String toString() {
            return "Named[redacted]";
        }
    }

    /**
     * The names of the linked records, by identifier; an identifier that cannot be named is left out.
     *
     * @throws ApiException {@code NOT_FOUND} for an object the member may not read or a field that is not a link they
     *         may read; {@code VALIDATION_ERROR} for a value that is not an identifier
     */
    Named labels(String objectApiName, String fieldApiName, List<String> ids) {
        ReferenceConfiguration link = linkOf(objectApiName, fieldApiName);
        Set<UUID> wanted = new LinkedHashSet<>();
        for (int index = 0; index < ids.size(); index++) {
            try {
                wanted.add(UUID.fromString(ids.get(index)));
            } catch (IllegalArgumentException e) {
                throw ApiException.validation("ids[" + index + "]", "Is not an identifier.");
            }
        }
        Named named = new Named(new LinkedHashMap<>(), new LinkedHashMap<>());
        if (link.several()) {
            Map<UUID, String> objects = storage.objectsOf(wanted);
            for (String target : link.targets()) {
                Set<UUID> ofTarget = new LinkedHashSet<>(wanted);
                ofTarget.removeIf(id -> !target.equals(objects.get(id)));
                name(target, ofTarget, named);
            }
            return named;
        }
        ReferenceLabels directory = directories.get(link.firstTarget());
        if (directory != null) {
            directory.labels(wanted).forEach((id, label) -> named.labels().put(id.toString(), label));
            return named;
        }
        name(link.firstTarget(), wanted, named);
        return named;
    }

    /**
     * The people the master of the record being filled in names, as the member may read it, whose names hold the typed
     * text: they are offered before everybody else (ADR-0330). Only for a shipped object, and only people.
     */
    private Map<UUID, String> namedOnMaster(String objectApiName, String master, String typed,
            ReferenceLabels directory) {
        UUID id = RecordLinks.uuidOf(master);
        Optional<FieldDefinition> link = metadata.object(objectApiName).filter(object -> !object.isCustom())
                .flatMap(object -> object.fields().stream().filter(field -> field.type() == FieldType.MASTER_DETAIL)
                        .findFirst());
        if (id == null || link.isEmpty() || !"User".equals(directory.object())) {
            return Map.of();
        }
        ObjectDefinition parent = metadata
                .object(((ReferenceConfiguration) link.get().configuration()).firstTarget()).orElseThrow();
        Map<String, Object> values = records.get(parent.apiName(), id).fields();
        Set<UUID> people = new LinkedHashSet<>();
        parent.fields().stream().filter(field -> field.kind() != DefinitionKind.SYSTEM
                        && field.configuration() instanceof ReferenceConfiguration user && user.pointsOnlyTo("User"))
                .map(field -> RecordLinks.uuidOf(values.get(field.apiName()))).filter(Objects::nonNull)
                .forEach(people::add);
        Map<UUID, String> names = directory.labels(people);
        String wanted = typed.toLowerCase(Locale.ROOT);
        Map<UUID, String> named = new LinkedHashMap<>();
        people.stream().filter(person -> names.containsKey(person)
                        && names.get(person).toLowerCase(Locale.ROOT).contains(wanted))
                .forEach(person -> named.put(person, names.get(person)));
        return named;
    }

    /** Names the records of one object, those the member may read. */
    private void name(String target, Set<UUID> wanted, Named named) {
        Optional<Target> reachable = wanted.isEmpty() ? Optional.empty() : reachable(target);
        if (reachable.isEmpty()) {
            return;
        }
        Target pointedAt = reachable.get();
        CompositeTitle title = titleOf(pointedAt);
        if (title.fields().isEmpty()) {
            return;
        }
        if (pointedAt.access().readableFields().contains("id")) {
            QueryFilter filter = QueryFilter.on("id", QueryFilter.Op.IN, wanted.stream().map(UUID::toString).toArray());
            RecordQuery query = new RecordQuery(filter, List.of(), title.fields(), List.of(), wanted.size(), null);
            for (QueriedRecord found : records.query(target, query).records()) {
                keep(named, target, found.record().id(), title.of(found.record().fields()));
            }
            return;
        }
        // The member may read the object but not its identifier as a field, so the identifier cannot be a filter:
        // the records are read one at a time, through the same record security as a list; one not reached is absent.
        Optional<QueryPlan.Node> constraint = visibility.constraintFor(pointedAt.passed(), pointedAt.access());
        for (UUID id : wanted.stream().limit(BY_READ_LIMIT).toList()) {
            DataRecord found = constraint.isPresent() ? storage.find(target, id, constraint.get())
                    : storage.find(target, id);
            if (found != null && !found.deleted()) {
                keep(named, target, id, title.of(FieldSecurity.visible(found, pointedAt.access()).fields()));
            }
        }
    }

    private static void keep(Named named, String object, UUID id, String label) {
        named.objects().put(id.toString(), object);
        if (label != null) {
            named.labels().put(id.toString(), label);
        }
    }

    /**
     * Records the link could point to, for a picker.
     *
     * @param text what the person typed, or null
     * @param limit how many at most; 0 for the default
     * @param targetObject for a link to several kinds of object, the one to search; null for the first the member may
     *        read
     */
    List<LookupOptionView> options(String objectApiName, String fieldApiName, String text, int limit,
            String targetObject, String master, String by) {
        String target = chosen(linkOf(objectApiName, fieldApiName), targetObject);
        int count = limit <= 0 ? DEFAULT_OPTIONS : Math.min(limit, MAX_OPTIONS);
        String typed = text == null ? "" : text.strip();
        ReferenceLabels directory = directories.get(target);
        if (directory != null) {
            Map<UUID, String> offered = new LinkedHashMap<>(namedOnMaster(objectApiName, master, typed, directory));
            directory.options(typed, count).forEach(option -> offered.putIfAbsent(option.id(), option.label()));
            return offered.entrySet().stream()
                    .map(option -> new LookupOptionView(option.getKey().toString(), option.getValue())).toList();
        }
        Optional<Target> reachable = reachable(target);
        if (reachable.isEmpty()) {
            return List.of();
        }
        Target found = reachable.get();
        // A link that offers only some records (ADR-0333) keeps to those its rule admits for the value it depends on.
        ObjectDefinition source = metadata.object(objectApiName).orElseThrow();
        LinkOffer offer = source.behaviour().screens().offers().get(fieldApiName);
        String offeredFor = offer == null ? null : offeredFor(source, offer, master, by);
        if (offer != null && offeredFor == null && !offer.optional()) {
            return List.of();
        }
        CompositeTitle title = titleOf(found);
        if (title.fields().isEmpty()) {
            return List.of();
        }
        String first = title.fields().get(0);
        boolean searchable = found.definition().fields().stream().anyMatch(field -> field.searchable()
                && !field.retired() && found.access().readableFields().contains(field.apiName()));
        QueryFilter filter = typed.isEmpty() ? null : title.matching(typed);
        List<QuerySort> order = found.definition().field(first)
                .filter(field -> QueryAnalyzer.queryingOf(field).sortable()).isPresent()
                ? List.of(new QuerySort(first, false)) : List.of();
        int page = offeredFor == null ? count : NARROWED_PAGE;
        List<LookupOptionView> options = new ArrayList<>();
        String cursor = null;
        for (int round = 0; round < NARROWED_ROUNDS && options.size() < count; round++) {
            QueryResult result = !typed.isEmpty() && searchable ? records.search(target, typed, page, cursor)
                    : records.query(target, new RecordQuery(filter, order, title.fields(), List.of(), page, cursor));
            Set<UUID> admitted = offeredFor == null ? null : offeredLinks.admitted(offer, target, offeredFor,
                    result.records().stream().map(record -> record.record().id()).toList());
            for (QueriedRecord record : result.records()) {
                if (options.size() < count && (admitted == null || admitted.contains(record.record().id()))) {
                    // A search answers with whole records as the member may read them, so the parts are all there.
                    String label = title.of(record.record().fields());
                    String id = record.record().id().toString();
                    options.add(new LookupOptionView(id,
                            label == null ? found.definition().label() + " " + id.substring(0, 8) : label));
                }
            }
            cursor = result.nextCursor();
            if (cursor == null || admitted == null) {
                break;
            }
        }
        return options;
    }

    /** The value an offer depends on: what the form holds, or read from the record above by a member who may. */
    private String offeredFor(ObjectDefinition source, LinkOffer offer, String master, String by) {
        if (offer.from() == null) {
            return by == null || by.isBlank() ? null : by;
        }
        UUID above = RecordLinks.uuidOf(master);
        if (above == null) {
            return null;
        }
        String parent = ((ReferenceConfiguration) source.field(offer.from()).orElseThrow().configuration())
                .firstTarget();
        return records.get(parent, above).fields().get(offer.by()) instanceof String text && !text.isBlank() ? text
                : null;
    }

    // ---- what the link points at ----

    /** A link field of an object, for a member who may read both the object and the field. */
    private ReferenceConfiguration linkOf(String objectApiName, String fieldApiName) {
        RecordGate.Passed passed = gate.pass(objectApiName, ObjectAction.READ);
        ObjectAccess access = security.accessOf(passed.membershipId(), passed.object().apiName());
        return passed.object().field(fieldApiName).filter(field -> access.readableFields().contains(field.apiName()))
                .map(FieldDefinition::configuration).filter(ReferenceConfiguration.class::isInstance)
                .map(ReferenceConfiguration.class::cast)
                .orElseThrow(() -> ApiException.notFound(NOT_A_LINK));
    }

    /** The object to search. */
    private String chosen(ReferenceConfiguration link, String asked) {
        if (asked != null && !link.pointsTo(asked)) {
            throw ApiException.validation("targetObject", "This link does not point to that kind of record.");
        }
        if (asked != null) {
            return asked;
        }
        if (!link.several()) {
            return link.firstTarget();
        }
        return link.targets().stream().filter(target -> reachable(target).isPresent()).findFirst()
                .orElse(link.firstTarget());
    }

    /**
     * The target object when this member may read it and the generic store holds it; empty otherwise. The gate asks
     * the permission decision API about the member of the request, and refuses an object a platform module owns.
     */
    private Optional<Target> reachable(String target) {
        try {
            RecordGate.Passed passed = gate.pass(target, ObjectAction.READ);
            return Optional.of(new Target(passed, security.accessOf(passed.membershipId(), passed.object().apiName())));
        } catch (ApiException e) {
            return Optional.empty();
        }
    }

    /** How records of the object are named for this member: the parts the object declares, else its one name field. */
    private CompositeTitle titleOf(Target target) {
        ObjectDefinition object = target.definition();
        Set<String> readable = target.access().readableFields();
        List<TitlePart> parts = object.titleParts().stream()
                .filter(part -> readable.contains(part.field())
                        && object.field(part.field()).filter(field -> !field.retired()).isPresent())
                .toList();
        if (parts.isEmpty()) {
            parts = TitleFields.of(object, readable).map(field -> List.of(new TitlePart(field.apiName())))
                    .orElse(List.of());
        }
        return new CompositeTitle(parts, this::listed);
    }

    /** The stored codes of a picklist with their labels, for a part of a name that stands for one. */
    private Map<String, String> listed(TitlePart part) {
        int dot = part.labelsFrom().indexOf('.');
        Map<String, String> labels = new LinkedHashMap<>();
        metadata.object(part.labelsFrom().substring(0, dot))
                .flatMap(object -> object.field(part.labelsFrom().substring(dot + 1)))
                .map(FieldDefinition::configuration).filter(PicklistConfiguration.class::isInstance)
                .map(PicklistConfiguration.class::cast)
                .ifPresent(list -> list.values().forEach(value -> labels.put(value.value(), value.label())));
        return labels;
    }
}
