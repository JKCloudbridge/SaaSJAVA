package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.BackgroundWriteException;
import app.platform.data.DataRecord;
import app.platform.data.RecordButtons;
import app.platform.data.RecordTitles;
import app.platform.data.RecordWords;
import app.platform.data.Records;
import app.platform.inspection.internal.RecordFillTallies.Tallied;
import app.platform.inspection.internal.RecordFillViews.RecordFillBelow;
import app.platform.inspection.internal.RecordFillViews.RecordFillColumns;
import app.platform.inspection.internal.RecordFillViews.RecordFillHomeView;
import app.platform.inspection.internal.RecordFillViews.RecordFillLine;
import app.platform.inspection.internal.RecordFillViews.RecordFillPerson;
import app.platform.inspection.internal.RecordFillViews.RecordFillProgress;
import app.platform.inspection.internal.RecordFillViews.RecordFillState;
import app.platform.inspection.internal.RecordFillViews.RecordFillView;
import app.platform.inspection.internal.TemplateAccess.Caller;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.ObjectDefinition;
import app.platform.metadata.RecordScreens.FillRows;
import app.platform.metadata.RecordScreens.FillTab;
import app.platform.metadata.RecordScreens.Progress;
import app.platform.security.Ability;
import app.platform.security.Decisions;
import app.platform.security.ObjectAccess;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The fill-in tab of a record (AP2, ADR-0333): what it shows, starting its fill-in and handing a draft over. A fill-in
 * started here is an ordinary fill-in of a published document; what differs is that the record, not the document, says
 * who may start it, as the Action plan does (MC2B): the document is read as the platform, so the person needs it to be
 * readable but no publication of their own, takes no claim on a month, and carries the record's application, plant and
 * month.
 *
 * <p>A tab with rows (AP3, ADR-0333) has one fill-in for each record below the record. The row names its document and
 * who fills it in; that person needs no access to the document at all, since the record's owner chose it among those
 * published to the plant. The record's status still says whether anything may be started.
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
    private final FillPeriods periods;
    private final RecordFillTallies tallies;
    private final ObjectProvider<RecordButtons> buttons;

    RecordFills(TemplateAccess access, Records records, BackgroundRecords background, RecordTitles titles,
            RecordFillLinks links, RecordFillReaders readers, RecordSets sets, PublishedForms forms,
            ActionPlanLinkStore actionForms, SheetLifecycle sheets, FillLifecycle fills, FillHeaders headers,
            TemplateContexts templateContexts, DepartmentAudiences departments, QualityHomeStore home,
            RecordWords members, Permissions permissions, Decisions decisions, List<ReferenceLabels> labels,
            AuditRecorder audit, TenantContexts contexts, FillPeriods periods, RecordFillTallies tallies,
            ObjectProvider<RecordButtons> buttons) {
        this.buttons = buttons;
        this.tallies = tallies;
        this.periods = periods;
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

    /**
     * Everything one request needs about a record, its tab and, for a tab with rows, the row asked for.
     *
     * @param holder the object that holds the tab's link to the document and to the fill-in
     * @param row the row asked for, or null
     */
    private record Asked(Caller caller, ObjectDefinition object, FillTab tab, DataRecord record, RecordSet set,
            ObjectDefinition holder, DataRecord row) {

        /** The record whose fields name the document, the fill-in and the filler: the row, or the record itself. */
        DataRecord source() {
            return row == null ? record : row;
        }

        /** Whether this is the list of the rows: a tab with rows and no row asked for. */
        boolean listing() {
            return tab.rows().isPresent() && row == null;
        }

        String fillObject() {
            return RecordFillLinks.target(holder, tab.fillField());
        }

        UUID fillId() {
            return RecordFillLinks.id(source().fields().get(tab.fillField())).orElse(null);
        }

        boolean closed() {
            return tab.closedIn().contains(String.valueOf(record.fields().get(tab.statusField())));
        }
    }

    /** What the tab shows. NOT_FOUND for a record the caller cannot read and for a tab the object does not declare. */
    @Transactional(readOnly = true)
    RecordFillView view(String objectApiName, UUID recordId, String key, UUID rowId) {
        return view(asked(objectApiName, recordId, key, rowId, false));
    }

    /**
     * Starts the fill-in of the tab, or of one row of it.
     *
     * @throws ApiException {@code CONFLICT} with fixed words when it cannot be started; a fill-in that is already there
     *         is answered as it is
     */
    RecordFillView start(String objectApiName, UUID recordId, String key, UUID rowId) {
        Asked asked = one(asked(objectApiName, recordId, key, rowId, true));
        if (asked.fillId() != null) {
            return view(asked);
        }
        String refusal = refusal(asked);
        if (refusal != null) {
            throw new ApiException(ErrorCode.CONFLICT, refusal);
        }
        Caller caller = asked.caller();
        RecordSet set = asked.set();
        UUID templateId = template(asked.tab(), asked.source()).orElseThrow();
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
            link(asked, header.id());
        } catch (BackgroundWriteException refused) {
            throw new ApiException(ErrorCode.CONFLICT, "The form could not be started right now. The record may be "
                    + "waiting for an approval.");
        } catch (FillRefusal refused) {
            throw new ApiException(ErrorCode.CONFLICT, "The form changed while you started. Try again.");
        }
        home.recordFillPlaces(header.id(), departments.placesOf(caller.membershipId()), caller.userId());
        AuditRecord started = AuditRecord.of("inspection.fill.started", AuditOutcome.SUCCESS).forUser(caller.userId())
                .inTenant(contexts.require().tenantId()).onObject(set.fill(), header.id().toString())
                .with("template", templateId.toString()).with("version_no", Integer.toString(active))
                .with("record", recordId.toString());
        audit.record(asked.row() == null ? started : started.with("row", asked.row().id().toString()));
        return view(asked(objectApiName, recordId, key, rowId, false));
    }

    /**
     * Gives the draft of the tab, or of one row of it, to another person named on the record. Only the owner of the
     * record does that.
     *
     * @throws ApiException {@code FORBIDDEN}, {@code CONFLICT} or {@code VALIDATION_ERROR}
     */
    RecordFillView handOver(String objectApiName, UUID recordId, String key, UUID rowId, UUID userId) {
        Asked asked = one(asked(objectApiName, recordId, key, rowId, true));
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
            if (asked.row() != null) {
                headers.assign(asked.holder().apiName(), asked.row().id(), asked.tab().filledBy(), userId);
            }
        } catch (BackgroundWriteException refused) {
            throw new ApiException(ErrorCode.CONFLICT, "The form could not be handed over right now.");
        }
        // The person who filled it in before goes on reading it if they are still named.
        readers.keep(asked.tab(), asked.record(), Set.of(), asked.caller().userId());
        audit.record(AuditRecord.of("inspection.fill.handedover", AuditOutcome.SUCCESS)
                .forUser(asked.caller().userId()).inTenant(contexts.require().tenantId())
                .onObject(asked.fillObject(), fillId.toString()).with("from", summary.startedBy().toString())
                .with("to", userId.toString()).with("record", recordId.toString()));
        return view(asked(objectApiName, recordId, key, rowId, false));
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
                        RecordFillLinks.address(at));
            }
        }
        return new RecordFillHomeView(null, null);
    }

    // ---- reading ----

    private Asked asked(String objectApiName, UUID recordId, String key, UUID rowId, boolean hold) {
        Caller caller = access.member();
        records.get(objectApiName, recordId);
        ObjectDefinition object = links.object(objectApiName).orElseThrow(() -> ApiException.notFound(NO_TAB));
        FillTab tab = object.behaviour().screens().fillTab(key).orElseThrow(() -> ApiException.notFound(NO_TAB));
        ObjectDefinition holder = links.holder(object, tab);
        // A tab without lines ignores a line left over in the address from another tab.
        UUID wanted = tab.rows().isPresent() ? rowId : null;
        if (wanted != null) {
            records.get(holder.apiName(), wanted);
        }
        DataRecord record = (hold ? background.findAndHold(objectApiName, recordId)
                : background.find(objectApiName, recordId)).orElseThrow(() -> ApiException.notFound(NO_TAB));
        // Read after the record is held, so that two presses at once see the same row.
        DataRecord row = wanted == null ? null : background.find(holder.apiName(), wanted)
                .filter(found -> RecordFillLinks.id(found.fields().get(tab.rows().orElseThrow().link()))
                        .filter(recordId::equals).isPresent())
                .orElseThrow(() -> ApiException.notFound(NO_TAB));
        RecordSet set = sets.ofTemplate(RecordFillLinks.target(holder, tab.templateField()))
                .orElseThrow(() -> ApiException.notFound(NO_TAB));
        return new Asked(caller, object, tab, record, set, holder, row);
    }

    /** One fill-in is asked about: a tab with rows needs the row. */
    private static Asked one(Asked asked) {
        if (asked.listing()) {
            throw ApiException.notFound(NO_TAB);
        }
        return asked;
    }

    private RecordFillView view(Asked asked) {
        RecordFillState state;
        String message = null;
        UUID readable = null;
        String filledBy = null;
        List<RecordFillPerson> handOverTo = List.of();
        RecordFillLine line = null;
        List<RecordFillLine> lines = List.of();
        UUID landOn = null;
        java.time.Instant savedAt = null;
        String warning = null;
        String hint = null;
        UUID fillId = asked.listing() ? null : asked.fillId();
        if (asked.listing()) {
            state = RecordFillState.LIST;
            lines = lines(asked, readableRows(asked));
            landOn = RecordFillLandings.landing(lines).orElse(null);
            message = allDone(asked, lines);
        } else if (fillId != null) {
            state = RecordFillState.STARTED;
            FillLifecycle.Summary summary = fills.summaries(asked.fillObject(), List.of(fillId)).get(fillId);
            if (!titles.titlesOf(asked.fillObject(), List.of(fillId)).containsKey(fillId)) {
                message = "This form is not shared with you.";
            } else {
                readable = fillId;
                if (asked.closed()) {
                    message = RecordFillGate.words(asked.object(), asked.tab(), asked.record());
                }
            }
            if (summary != null) {
                filledBy = names(Set.of(summary.startedBy())).get(summary.startedBy());
                if (summary.status().fillerMayChange() && !asked.closed()
                        && asked.record().ownerId().equals(asked.caller().userId())) {
                    handOverTo = candidates(asked, summary.startedBy());
                }
                if (summary.status().fillerMayChange() && !asked.closed()) {
                    message = replaced(asked, summary.startedBy()).orElse(message);
                }
                if (asked.tab().note() != null && !asked.closed()) {
                    savedAt = summary.updatedAt();
                }
            }
            if (readable != null && asked.tab().tally().isPresent()) {
                Tallied tallied = tallies.compare(asked.tab().tally().get(), asked.record().id(), asked.fillObject(),
                        fillId);
                warning = tallied.warning();
                hint = asked.record().ownerId().equals(asked.caller().userId()) ? tallied.hint() : null;
            }
        } else {
            message = refusal(asked);
            state = message == null ? RecordFillState.CAN_START
                    : template(asked.tab(), asked.source()).isEmpty() ? RecordFillState.NO_FORM
                            : RecordFillState.NOT_STARTED;
        }
        if (asked.row() != null) {
            line = lines(asked, List.of(records.get(asked.holder().apiName(), asked.row().id()))).get(0);
        }
        return new RecordFillView(asked.tab().key(), asked.tab().label(), state, message,
                sets.sourceApplication(asked.set()).orElse(null), asked.set().template(), asked.set().fill(),
                asked.set().request(), readable, filledBy, handOverTo, asked.tab().submitByPerson(), line, lines,
                landOn, asked.tab().rows().map(rows -> columns(asked, rows)).orElse(null),
                asked.closed() ? null : asked.tab().note(), savedAt, below(asked), warning, hint,
                asked.row() == null ? List.of() : buttons.orderedStream()
                        .filter(one -> one.object().equals(asked.object().apiName()))
                        .flatMap(one -> one.starts(asked.record(), asked.row()).stream()).toList());
    }

    /**
     * The draft is another person's than the field of the record now names: the owner of the record hands it over.
     */
    private Optional<String> replaced(Asked asked, UUID filler) {
        String field = asked.tab().filledBy();
        if (asked.row() != null || "ownerId".equals(field)) {
            return Optional.empty();
        }
        return RecordFillLinks.id(asked.record().fields().get(field)).filter(named -> !named.equals(filler))
                .map(named -> {
                    Map<UUID, String> names = names(new LinkedHashSet<>(List.of(named, asked.record().ownerId())));
                    String owner = names.getOrDefault(asked.record().ownerId(), "The owner of the record");
                    return label(asked, field) + " is now " + names.getOrDefault(named, "somebody else") + ". "
                            + owner + " hands the draft over on this tab.";
                });
    }

    /** The list above the form, with only the fields the caller may read; null when they may not read the object. */
    private RecordFillBelow below(Asked asked) {
        return asked.tab().list().map(list -> {
            ObjectAccess readable = decisions.accessTo(asked.caller().membershipId(), list.object());
            List<String> columns = list.columns().stream().filter(readable.readableFields()::contains).toList();
            return !readable.can(ObjectAction.READ) || columns.isEmpty()
                    || !readable.readableFields().contains(list.link()) ? null
                    : new RecordFillBelow(list.object(), list.link(), list.label(), columns);
        }).orElse(null);
    }

    private static RecordFillColumns columns(Asked asked, FillRows rows) {
        return new RecordFillColumns(rows.numberField() == null ? null : label(asked, rows.numberField()),
                label(asked, rows.titleField()), asked.tab().label(), label(asked, asked.tab().filledBy()),
                rows.dateField() == null ? null : label(asked, rows.dateField()));
    }

    private static String label(Asked asked, String field) {
        return asked.holder().field(field).map(FieldDefinition::label).orElse("");
    }

    /** The rows of the record that the caller may read, as the caller reads them, in their order. */
    private List<DataRecord> readableRows(Asked asked) {
        List<UUID> all = links.rows(asked.tab(), asked.record().id()).stream().map(DataRecord::id).toList();
        Set<UUID> readable = titles.titlesOf(asked.holder().apiName(), all).keySet();
        return all.stream().filter(readable::contains)
                .map(id -> records.get(asked.holder().apiName(), id)).toList();
    }

    /** The lines of rows the caller read: nothing the caller may not read of a row is told. */
    private List<RecordFillLine> lines(Asked asked, List<DataRecord> rows) {
        FillRows declared = asked.tab().rows().orElseThrow();
        List<UUID> fillIds = rows.stream()
                .flatMap(row -> RecordFillLinks.id(row.fields().get(asked.tab().fillField())).stream()).toList();
        Map<UUID, FillLifecycle.Summary> summaries = fillIds.isEmpty() ? Map.of()
                : fills.summaries(asked.fillObject(), fillIds);
        Map<UUID, UUID> fillers = new LinkedHashMap<>();
        for (DataRecord row : rows) {
            FillLifecycle.Summary summary = RecordFillLinks.id(row.fields().get(asked.tab().fillField()))
                    .map(summaries::get).orElse(null);
            UUID filler = summary != null ? summary.startedBy()
                    : RecordFillLinks.id(row.fields().get(asked.tab().filledBy())).orElse(null);
            if (filler != null) {
                fillers.put(row.id(), filler);
            }
        }
        Map<UUID, String> names = names(new LinkedHashSet<>(fillers.values()));
        Map<UUID, String> forms = new HashMap<>();
        String today = periods.today();
        List<RecordFillLine> lines = new ArrayList<>();
        for (DataRecord row : rows) {
            UUID filler = fillers.get(row.id());
            String formName = template(asked.tab(), row).map(id -> forms.computeIfAbsent(id, form -> background
                    .find(asked.set().template(), form).map(found -> text(found, Templates.NAME)).orElse(null)))
                    .orElse(null);
            String date = declared.dateField() == null ? null : text(row, declared.dateField());
            RecordFillProgress progress = RecordFillLandings.progress(
                    RecordFillLinks.id(row.fields().get(asked.tab().fillField())).map(summaries::get)
                            .map(FillLifecycle.Summary::status).orElse(null));
            String title = text(row, declared.titleField());
            lines.add(new RecordFillLine(row.id(),
                    declared.numberField() == null ? null : text(row, declared.numberField()),
                    title == null ? "" : title, formName, filler == null ? null : names.get(filler), date,
                    date != null && date.compareTo(today) > 0, progress, asked.caller().userId().equals(filler)));
        }
        return lines;
    }

    private static String text(DataRecord record, String field) {
        return record.fields().get(field) instanceof String value && !value.isBlank() ? value : null;
    }

    /** Writes the new fill-in on the record, or on the line with how far the line now is. */
    private void link(Asked asked, UUID fillId) {
        if (asked.row() == null) {
            headers.link(asked.holder().apiName(), asked.record().id(), asked.tab().fillField(), fillId);
            return;
        }
        Progress progress = asked.tab().rows().orElseThrow().progress();
        headers.startLine(asked.holder().apiName(), asked.row().id(), asked.tab().fillField(), fillId,
                progress == null ? null : progress.field(), progress == null ? null : progress.started());
    }

    /** "All check sheets are done": every line that has a form has sent it, and there is at least one. */
    private static String allDone(Asked asked, List<RecordFillLine> lines) {
        List<RecordFillLine> with = lines.stream().filter(line -> line.formName() != null).toList();
        return !with.isEmpty() && with.stream().allMatch(line -> line.progress() == RecordFillProgress.DONE)
                ? "All " + RecordFillGate.lower(asked.tab().label()) + "s are done." : null;
    }

    /** Why the caller cannot start the fill-in, or null when they can. */
    private String refusal(Asked asked) {
        if (asked.closed()) {
            return RecordFillGate.words(asked.object(), asked.tab(), asked.record());
        }
        Optional<UUID> templateId = template(asked.tab(), asked.source());
        if (templateId.isEmpty()) {
            if (asked.row() == null) {
                return "No form is chosen yet. Choose it on the Details tab.";
            }
            String owner = names(Set.of(asked.record().ownerId())).get(asked.record().ownerId());
            return "No " + RecordFillGate.lower(asked.tab().label()) + " is chosen for this "
                    + RecordFillGate.lower(asked.holder().label()) + " yet. "
                    + (owner == null ? "The owner of the " + RecordFillGate.lower(asked.object().label()) : owner)
                    + " can choose one on the Details tab.";
        }
        Object status = asked.record().fields().get(asked.tab().statusField());
        if (!asked.tab().openIn().isEmpty() && !asked.tab().openIn().contains(String.valueOf(status))) {
            return "It can be started once the " + RecordFillGate.lower(asked.object().label()) + " is "
                    + RecordFillGate.statusLabel(asked.object(), asked.tab(), asked.tab().openIn().get(0)) + ".";
        }
        UUID filler = "ownerId".equals(asked.tab().filledBy()) ? asked.source().ownerId()
                : RecordFillLinks.id(asked.source().fields().get(asked.tab().filledBy())).orElse(null);
        if (filler == null && asked.row() != null) {
            return "Nobody is named to fill it in yet.";
        }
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
        // Somebody who fills in a row, or whom a field of the record names, needs no access to the document: the
        // record's owner chose it among those published to the plant.
        if (asked.row() == null && "ownerId".equals(asked.tab().filledBy())
                && !titles.titlesOf(object, List.of(id)).containsKey(id)
                || actionForms.isActionForm(id) || forms.admitted(object, location, List.of(id)).isEmpty()) {
            return "The chosen form cannot be used here: it is not published to this plant for you, is retired or "
                    + "view only. Choose another.";
        }
        return null;
    }

    /** Who a draft can be handed to: the people of the record who may fill in, but not the one who has it. */
    private List<RecordFillPerson> candidates(Asked asked, UUID filler) {
        Set<UUID> people = new LinkedHashSet<>(asked.row() == null ? links.people(asked.tab(), asked.record())
                : rowCandidates(asked));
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

    /**
     * The people a row's draft can go to: those the declaration names on the record, and those who fill in other rows;
     * never the one the declaration excepts for that row.
     */
    private Set<UUID> rowCandidates(Asked asked) {
        FillRows declared = asked.tab().rows().orElseThrow();
        Set<UUID> people = new LinkedHashSet<>();
        declared.handOverTo().forEach(field -> RecordFillLinks.id(asked.record().fields().get(field))
                .ifPresent(people::add));
        links.rows(asked.tab(), asked.record().id()).forEach(row -> RecordFillLinks
                .id(row.fields().get(asked.tab().filledBy())).ifPresent(people::add));
        if (declared.except() != null) {
            RecordFillLinks.id(asked.row().fields().get(declared.except())).ifPresent(people::remove);
        }
        return people;
    }

    private boolean mayFillIn(UUID membershipId, String fillObject) {
        return permissions.has(membershipId, Ability.SHEETS_FILL)
                && decisions.can(membershipId, fillObject, ObjectAction.UPDATE).allowed();
    }

    private static Optional<UUID> template(FillTab tab, DataRecord source) {
        return RecordFillLinks.id(source.fields().get(tab.templateField()));
    }

    /** The month of the row's day, else of the record's date, as a fill-in keeps it. */
    private static Optional<String> month(Asked asked) {
        Object day0 = asked.row() == null ? null : asked.tab().rows().map(FillRows::dateField)
                .map(field -> asked.row().fields().get(field)).orElse(null);
        Object given = day0 != null ? day0 : asked.record().fields().get(asked.tab().periodField());
        if (given instanceof String day) {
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
        String line = asked.row() == null ? null : asked.tab().rows().map(FillRows::numberField)
                .map(field -> text(asked.row(), field)).orElse(null);
        if (line != null) {
            number = number.isEmpty() ? line : number + ", " + line;
        }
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
