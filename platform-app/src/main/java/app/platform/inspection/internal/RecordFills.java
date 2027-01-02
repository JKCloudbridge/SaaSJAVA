package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.BackgroundWriteException;
import app.platform.data.DataRecord;
import app.platform.data.RecordTitles;
import app.platform.data.RecordWords;
import app.platform.data.Records;
import app.platform.inspection.internal.RecordFillViews.RecordFillHomeView;
import app.platform.inspection.internal.RecordFillViews.RecordFillPerson;
import app.platform.inspection.internal.RecordFillViews.RecordFillState;
import app.platform.inspection.internal.RecordFillViews.RecordFillView;
import app.platform.inspection.internal.TemplateAccess.Caller;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.FillTab;
import app.platform.security.Ability;
import app.platform.security.Decisions;
import app.platform.security.ObjectAction;
import app.platform.security.Permissions;
import app.platform.sharedkernel.audit.AuditOutcome;
import app.platform.sharedkernel.audit.AuditRecord;
import app.platform.sharedkernel.audit.AuditRecorder;
import app.platform.sharedkernel.directory.ReferenceLabels;
import app.platform.sheets.FillContext;
import app.platform.sheets.FillLifecycle;
import app.platform.sheets.FillRefusal;
import app.platform.sheets.SheetLifecycle;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The fill-in tab of a record (AP2, ADR-0333): what it shows, starting its fill-in and handing a draft over. A fill-in
 * started here is an ordinary fill-in of a published document; what differs is that the record, not the document, says
 * who may start it, as the Action plan does (MC2B): the document is read as the platform, so the person needs it to be
 * readable but no publication of their own, takes no claim on a month, and carries the record's application, plant and
 * month.
 *
 * <p>The record is held while a fill-in is started, so two people pressing Start at once get one fill-in. Nothing of a
 * record, a name or a cell is logged or audited: identifiers only.
 */
@Service
@Transactional
class RecordFills {

    private static final int MAX_NAME = 160;
    private static final String NO_TAB = "This record has no such tab.";
    private static final String NOT_RIGHT = "You do not have the right to fill in templates.";

    private final TemplateAccess access;
    private final Records records;
    private final BackgroundRecords background;
    private final RecordTitles titles;
    private final RecordFillLinks links;
    private final RecordFillReaders readers;
    private final RecordSets sets;
    private final PublishedForms forms;
    private final ActionPlanLinkStore actionForms;
    private final SheetLifecycle sheets;
    private final FillLifecycle fills;
    private final FillHeaders headers;
    private final TemplateContexts templateContexts;
    private final DepartmentAudiences departments;
    private final QualityHomeStore home;
    private final RecordWords members;
    private final Permissions permissions;
    private final Decisions decisions;
    private final List<ReferenceLabels> labels;
    private final AuditRecorder audit;
    private final TenantContexts contexts;

    RecordFills(TemplateAccess access, Records records, BackgroundRecords background, RecordTitles titles,
            RecordFillLinks links, RecordFillReaders readers, RecordSets sets, PublishedForms forms,
            ActionPlanLinkStore actionForms, SheetLifecycle sheets, FillLifecycle fills, FillHeaders headers,
            TemplateContexts templateContexts, DepartmentAudiences departments, QualityHomeStore home,
            RecordWords members, Permissions permissions, Decisions decisions, List<ReferenceLabels> labels,
            AuditRecorder audit, TenantContexts contexts) {
        this.access = access;
        this.records = records;
        this.background = background;
        this.titles = titles;
        this.links = links;
        this.readers = readers;
        this.sets = sets;
        this.forms = forms;
        this.actionForms = actionForms;
        this.sheets = sheets;
        this.fills = fills;
        this.headers = headers;
        this.templateContexts = templateContexts;
        this.departments = departments;
        this.home = home;
        this.members = members;
        this.permissions = permissions;
        this.decisions = decisions;
        this.labels = labels;
        this.audit = audit;
        this.contexts = contexts;
    }

    /** Everything one request needs about a record and its tab. */
    private record Asked(Caller caller, ObjectDefinition object, FillTab tab, DataRecord record, RecordSet set) {

        String fillObject() {
            return RecordFillLinks.target(object, tab.fillField());
        }

        UUID fillId() {
            return RecordFillLinks.id(record.fields().get(tab.fillField())).orElse(null);
        }

        boolean closed() {
            return tab.closedIn().contains(String.valueOf(record.fields().get(tab.statusField())));
        }
    }

    /** What the tab shows. NOT_FOUND for a record the caller cannot read and for a tab the object does not declare. */
    @Transactional(readOnly = true)
    RecordFillView view(String objectApiName, UUID recordId, String key) {
        return view(asked(objectApiName, recordId, key, false));
    }

    /**
     * Starts the fill-in of the tab.
     *
     * @throws ApiException {@code CONFLICT} with fixed words when it cannot be started; a fill-in that is already there
     *         is answered as it is
     */
    RecordFillView start(String objectApiName, UUID recordId, String key) {
        Asked asked = asked(objectApiName, recordId, key, true);
        if (asked.fillId() != null) {
            return view(asked);
        }
        String refusal = refusal(asked);
        if (refusal != null) {
            throw new ApiException(ErrorCode.CONFLICT, refusal);
        }
        Caller caller = asked.caller();
        RecordSet set = asked.set();
        UUID templateId = template(asked).orElseThrow();
        DataRecord form = background.find(set.template(), templateId).orElseThrow();
        int active = sheets.summaries(set.template(), List.of(templateId)).get(templateId).active();
        String plant = (String) asked.record().fields().get(asked.tab().plantField());
        String period = month(asked).orElseThrow();
        Object application = asked.record().fields().get(RecordSets.APPLICATION_FIELD);
        templateContexts.fix(form.fields().get(Templates.APPLICATION), templateId, caller.userId());
        int startMonth = templateContexts.financialYearStart();
        DataRecord header;
        try {
            header = headers.create(set, caller.userId(), templateId, name(form, asked),
                    application instanceof String named ? named : null, plant, period);
            fills.start(set.fill(), header.id(), set.template(), templateId, active,
                    new FillContext(plant, period, startMonth), caller.userId());
            headers.link(objectApiName, recordId, asked.tab().fillField(), header.id());
        } catch (BackgroundWriteException refused) {
            throw new ApiException(ErrorCode.CONFLICT, "The form could not be started right now. The record may be "
                    + "waiting for an approval.");
        } catch (FillRefusal refused) {
            throw new ApiException(ErrorCode.CONFLICT, "The form changed while you started. Try again.");
        }
        home.recordFillPlaces(header.id(), departments.placesOf(caller.membershipId()), caller.userId());
        audit.record(AuditRecord.of("inspection.fill.started", AuditOutcome.SUCCESS).forUser(caller.userId())
                .inTenant(contexts.require().tenantId()).onObject(set.fill(), header.id().toString())
                .with("template", templateId.toString()).with("version_no", Integer.toString(active))
                .with("record", recordId.toString()));
        return view(asked(objectApiName, recordId, key, false));
    }

    /**
     * Gives the draft of the tab to another person named on the record. Only the owner of the record does that.
     *
     * @throws ApiException {@code FORBIDDEN}, {@code CONFLICT} or {@code VALIDATION_ERROR}
     */
    RecordFillView handOver(String objectApiName, UUID recordId, String key, UUID userId) {
        Asked asked = asked(objectApiName, recordId, key, true);
        if (!asked.record().ownerId().equals(asked.caller().userId())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Only the owner of the record can hand the form over.");
        }
        UUID fillId = asked.fillId();
        FillLifecycle.Summary summary = fillId == null ? null
                : fills.summaries(asked.fillObject(), List.of(fillId)).get(fillId);
        if (summary == null || !summary.status().fillerMayChange() || asked.closed()) {
            throw new ApiException(ErrorCode.CONFLICT, "Only a draft can be handed over.");
        }
        if (candidates(asked, summary.startedBy()).stream().noneMatch(person -> person.userId().equals(userId))) {
            throw ApiException.validation("userId", "This person cannot fill in the form. Choose somebody named on "
                    + "the record who may fill in.");
        }
        fills.handOver(asked.fillObject(), fillId, userId, asked.caller().userId());
        try {
            headers.handOver(asked.fillObject(), fillId, userId);
        } catch (BackgroundWriteException refused) {
            throw new ApiException(ErrorCode.CONFLICT, "The form could not be handed over right now.");
        }
        // The person who filled it in before goes on reading it if they are still named.
        readers.keep(asked.tab(), asked.record(), Set.of(), asked.caller().userId());
        audit.record(AuditRecord.of("inspection.fill.handedover", AuditOutcome.SUCCESS)
                .forUser(asked.caller().userId()).inTenant(contexts.require().tenantId())
                .onObject(asked.fillObject(), fillId.toString()).with("from", summary.startedBy().toString())
                .with("to", userId.toString()).with("record", recordId.toString()));
        return view(asked(objectApiName, recordId, key, false));
    }

    /** The record a fill-in was started in, for a caller who may read that record; else nothing. */
    @Transactional(readOnly = true)
    RecordFillHomeView homeOf(UUID fillId) {
        access.member();
        for (String fillObject : sets.fills()) {
            Optional<RecordFillLinks.Home> found = titles.titlesOf(fillObject, List.of(fillId)).containsKey(fillId)
                    ? links.homeOf(fillObject, fillId) : Optional.empty();
            if (found.isPresent() && titles.titlesOf(found.get().object().apiName(),
                    List.of(found.get().record().id())).containsKey(found.get().record().id())) {
                RecordFillLinks.Home at = found.get();
                return new RecordFillHomeView(
                        at.object().label() + " " + RecordFillLinks.numberOf(at.object(), at.record()),
                        RecordFillLinks.address(at.object(), at.record(), at.tab()));
            }
        }
        return new RecordFillHomeView(null, null);
    }

    // ---- reading ----

    private Asked asked(String objectApiName, UUID recordId, String key, boolean hold) {
        Caller caller = access.member();
        records.get(objectApiName, recordId);
        ObjectDefinition object = links.object(objectApiName).orElseThrow(() -> ApiException.notFound(NO_TAB));
        FillTab tab = object.behaviour().screens().fillTab(key).orElseThrow(() -> ApiException.notFound(NO_TAB));
        DataRecord record = (hold ? background.findAndHold(objectApiName, recordId)
                : background.find(objectApiName, recordId)).orElseThrow(() -> ApiException.notFound(NO_TAB));
        RecordSet set = sets.ofTemplate(RecordFillLinks.target(object, tab.templateField()))
                .orElseThrow(() -> ApiException.notFound(NO_TAB));
        return new Asked(caller, object, tab, record, set);
    }

    private RecordFillView view(Asked asked) {
        UUID fillId = asked.fillId();
        RecordFillState state;
        String message = null;
        UUID readable = null;
        String filledBy = null;
        List<RecordFillPerson> handOverTo = List.of();
        if (fillId != null) {
            state = RecordFillState.STARTED;
            FillLifecycle.Summary summary = fills.summaries(asked.fillObject(), List.of(fillId)).get(fillId);
            if (!titles.titlesOf(asked.fillObject(), List.of(fillId)).containsKey(fillId)) {
                message = "This form is not shared with you.";
            } else {
                readable = fillId;
                if (asked.closed()) {
                    message = RecordFillGate.words(
                            new RecordFillLinks.Home(asked.object(), asked.tab(), asked.record()));
                }
            }
            if (summary != null) {
                filledBy = names(Set.of(summary.startedBy())).get(summary.startedBy());
                if (summary.status().fillerMayChange() && !asked.closed()
                        && asked.record().ownerId().equals(asked.caller().userId())) {
                    handOverTo = candidates(asked, summary.startedBy());
                }
            }
        } else {
            message = refusal(asked);
            state = message == null ? RecordFillState.CAN_START
                    : template(asked).isEmpty() ? RecordFillState.NO_FORM : RecordFillState.NOT_STARTED;
        }
        return new RecordFillView(asked.tab().key(), asked.tab().label(), state, message,
                sets.sourceApplication(asked.set()).orElse(null), asked.set().template(), asked.set().fill(),
                asked.set().request(), readable, filledBy, handOverTo);
    }

    /** Why the caller cannot start the fill-in, or null when they can. */
    private String refusal(Asked asked) {
        if (asked.closed()) {
            return RecordFillGate.words(new RecordFillLinks.Home(asked.object(), asked.tab(), asked.record()));
        }
        Optional<UUID> templateId = template(asked);
        if (templateId.isEmpty()) {
            return "No form is chosen yet. Choose it on the Details tab.";
        }
        UUID filler = "ownerId".equals(asked.tab().filledBy()) ? asked.record().ownerId()
                : RecordFillLinks.id(asked.record().fields().get(asked.tab().filledBy())).orElse(null);
        if (!asked.caller().userId().equals(filler)) {
            String name = filler == null ? null : names(Set.of(filler)).get(filler);
            return name == null ? "This form is not started yet." : "This form is not started yet. " + name
                    + " can start it.";
        }
        if (!mayFillIn(asked.caller().membershipId(), asked.fillObject())) {
            return NOT_RIGHT;
        }
        Object plant = asked.record().fields().get(asked.tab().plantField());
        if (!(plant instanceof String location) || month(asked).isEmpty()) {
            return "Give the plant and the start date first.";
        }
        String object = asked.set().template();
        UUID id = templateId.get();
        if (!titles.titlesOf(object, List.of(id)).containsKey(id) || actionForms.isActionForm(id)
                || forms.admitted(object, location, List.of(id)).isEmpty()) {
            return "The chosen form cannot be used here: it is not published to this plant for you, is retired or "
                    + "view only. Choose another.";
        }
        return null;
    }

    /** Who a draft can be handed to: the people of the record who may fill in, but not the one who has it. */
    private List<RecordFillPerson> candidates(Asked asked, UUID filler) {
        Set<UUID> people = new LinkedHashSet<>(links.people(asked.tab(), asked.record()));
        people.remove(filler);
        // Judged as each of them: only a member of the organization who may fill in is offered.
        List<UUID> able = people.stream()
                .filter(person -> members.as(person, asked.fillObject(),
                        () -> mayFillIn(contexts.require().membershipId(), asked.fillObject())).orElse(false))
                .toList();
        Map<UUID, String> names = names(new LinkedHashSet<>(able));
        List<RecordFillPerson> found = new ArrayList<>();
        able.stream().filter(names::containsKey)
                .forEach(person -> found.add(new RecordFillPerson(person, names.get(person))));
        found.sort(Comparator.comparing(RecordFillPerson::name));
        return found;
    }

    private boolean mayFillIn(UUID membershipId, String fillObject) {
        return permissions.has(membershipId, Ability.SHEETS_FILL)
                && decisions.can(membershipId, fillObject, ObjectAction.UPDATE).allowed();
    }

    private static Optional<UUID> template(Asked asked) {
        return RecordFillLinks.id(asked.record().fields().get(asked.tab().templateField()));
    }

    /** The month of the record's date, as a fill-in keeps it. */
    private static Optional<String> month(Asked asked) {
        if (asked.record().fields().get(asked.tab().periodField()) instanceof String day) {
            try {
                return Optional.of(YearMonth.from(LocalDate.parse(day)).toString());
            } catch (DateTimeParseException notADay) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /** The name of the fill-in: the document's, and the record it belongs to. */
    private static String name(DataRecord form, Asked asked) {
        String number = RecordFillLinks.numberOf(asked.object(), asked.record());
        String document = form.fields().get(Templates.NAME) instanceof String text && !text.isBlank() ? text
                : "Fill-in";
        String suffix = number.isEmpty() ? "" : ", " + number;
        return (document.length() + suffix.length() > MAX_NAME
                ? document.substring(0, MAX_NAME - suffix.length()) : document) + suffix;
    }

    private Map<UUID, String> names(Set<UUID> people) {
        return labels.stream().filter(one -> "User".equals(one.object())).findFirst()
                .map(one -> one.labels(people)).orElse(Map.of());
    }
}
