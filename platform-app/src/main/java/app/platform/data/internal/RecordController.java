package app.platform.data.internal;

import app.platform.data.DataRecord;
import app.platform.data.QueriedRecord;
import app.platform.data.QueryFilter;
import app.platform.data.QueryResolve;
import app.platform.data.QueryResult;
import app.platform.data.QuerySort;
import app.platform.data.RecordQuery;
import app.platform.data.RecordSlice;
import app.platform.data.Records;
import app.platform.security.ShareLevel;
import app.platformapi.AccessExplanationView;
import app.platformapi.ApiException;
import app.platformapi.ApiPageResponse;
import app.platformapi.ApiPaths;
import app.platformapi.ApiResponse;
import app.platformapi.ChangeOwnerRequest;
import app.platformapi.CreateRecordRequest;
import app.platformapi.Cursors;
import app.platformapi.ExplainAccessRequest;
import app.platformapi.FormulaRecalculationView;
import app.platformapi.LinkedRecordView;
import app.platformapi.ObjectIndexStatusView;
import app.platformapi.QueriedRecordView;
import app.platformapi.QueryFilterNode;
import app.platformapi.QueryRequest;
import app.platformapi.PageRequest;
import app.platformapi.Pagination;
import app.platformapi.RecordShareView;
import app.platformapi.SearchRecordsRequest;
import app.platformapi.RecordView;
import app.platformapi.ShareRecordRequest;
import app.platformapi.ShareTargetView;
import app.platformapi.UpdateRecordRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The records of an object and its recycle bin (Sprint 14, ADR-0084 to ADR-0089). Thin: the rules are in
 * {@link Records}. Answered only on an organization host, for a signed-in member; what a member may do is decided by
 * their permissions on the object (the permission decision API), never by a role of the platform. The organization is
 * the host's, never a parameter: a record identifier is not proof of anything.
 *
 * <p>A write goes through the pipeline of Sprint 15 (ADR-0091): record type, field permission, the type of each value,
 * required fields, linked records, validation rules and formulas, in that order, and a read leaves out the fields the
 * caller may not read. Reads are limited to the records the caller may reach (Sprint 17, record-level security: the
 * owner, the default of the object, the role hierarchy, sharing rules, explicit shares, view-all and modify-all);
 * a change, a removal, a restore and a removal for good of a particular record are judged by the same rules, so a
 * record the caller cannot read is answered as one that does not exist and a record they can read but not change as
 * forbidden (Sprint 17A).
 */
@RestController
@Tag(name = "Records")
class RecordController {

    private static final String RECORDS = ApiPaths.OBJECTS + "/{objectApiName}/records";
    private static final String BIN = ApiPaths.OBJECTS + "/{objectApiName}/recycle-bin";
    private static final String PIPELINE = "The write goes through these stages in this order, and the first stage "
            + "that finds problems answers VALIDATION_ERROR with all of its problems, each with its place, and "
            + "saves nothing: the record type (it exists, is in use and offers the fields written), the field "
            + "permission (every field written must be one the caller may edit; a field the caller may not read is "
            + "answered like a field that does not exist), the type of each value, the required fields (judged on "
            + "the record as it will be), the linked records, the unique fields (no other live record may hold the "
            + "same value; a record in the recycle bin does not count, and a text is compared exactly), the "
            + "validation rules, then the formulas, which are calculated and stored. Defaults and auto-numbers are "
            + "applied on create. Before any of this, a change of an existing record is judged like a read of it: "
            + "NOT_FOUND when the caller cannot read the record, FORBIDDEN when they can read it but may not change it "
            + "(the default of the object, the role hierarchy, sharing rules, shares, modify-all). A link is accepted "
            + "only to a record the caller can read. A refusal of a duplicate says that the value is in use and never "
            + "whose record holds it. ";
    private static final String UNKNOWN = "NOT_FOUND for an object that does not exist, that a platform module owns "
            + "(a user, a profile ...) or that the caller may not read: all three answer alike. ";

    private final Records records;
    private final IndexStatusService indexes;
    private final FormulaRecalculationAdmin recalculation;
    private final RecordSharing sharing;
    private final RecordAccessExplainer explainer;

    RecordController(Records records, IndexStatusService indexes, FormulaRecalculationAdmin recalculation,
            RecordSharing sharing, RecordAccessExplainer explainer) {
        this.records = records;
        this.indexes = indexes;
        this.recalculation = recalculation;
        this.sharing = sharing;
        this.explainer = explainer;
    }

    @PostMapping(RECORDS + "/{id}/access-explanation")
    @Operation(
            operationId = "explainRecordAccess",
            summary = "Why a person does or does not reach a record",
            description = "For whoever may manage sharing and can read the record. Everything that is looked at for "
                    + "the person is listed: modify all and view all with what gives them, the default, the owner, "
                    + "the hierarchy, each record level policy and each share, with what each gives on this record, "
                    + "and the result. Judged with the same statement as the lists. VALIDATION_ERROR for a person who "
                    + "is not a member; FORBIDDEN without the right to manage sharing. " + UNKNOWN
                    + "NOT_FOUND also for a record the caller cannot reach.")
    ApiResponse<AccessExplanationView> explain(@PathVariable String objectApiName, @PathVariable UUID id,
            @Valid @RequestBody ExplainAccessRequest body) {
        return ApiResponse.of(explainer.explain(objectApiName, id, body.userId()));
    }

    @PostMapping(RECORDS)
    @Operation(
            operationId = "createRecord",
            summary = "Create a record of an object",
            description = PIPELINE + UNKNOWN + "FORBIDDEN for a caller who may read the object but not create in "
                    + "it. The caller owns the record. The answer leaves out the fields the caller may not read. "
                    + "Audited and announced by object, identifier, version and field names, never by values.")
    ResponseEntity<ApiResponse<RecordView>> create(@PathVariable String objectApiName,
            @Valid @RequestBody CreateRecordRequest body) {
        RecordView created = view(records.create(objectApiName, body.recordType(), body.fields()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.of(created));
    }

    @GetMapping(RECORDS)
    @Operation(
            operationId = "listRecords",
            summary = "The live records of an object, in identifier order",
            description = "One page at a time by the cursor of the previous page. For a filter, an order or links use "
                    + "the query endpoint. Only the records the caller may reach are listed: the ones they own, the "
                    + "ones below them in the role hierarchy, the ones a sharing rule or an explicit share gives them "
                    + "and, when the object is public, all of them. Fields the caller may not read are left out of "
                    + "every record. " + UNKNOWN)
    ApiPageResponse<RecordView> list(@PathVariable String objectApiName, @ParameterObject PageRequest page) {
        return page(records.list(objectApiName, after(page), page.limit()), page);
    }

    @PostMapping(RECORDS + "/query")
    @Operation(
            operationId = "queryRecords",
            summary = "Ask a question of the records of an object: filter, order, fields, links, one page at a time",
            description = "The body is a query model, never SQL: a tree of conditions (AND, OR, and comparisons by "
                    + "the kind of field), at most two sort keys, the fields to bring and the links to follow (one "
                    + "level). Names are looked up in the metadata and values are data. A field the caller may not "
                    + "read is answered like a field that does not exist, in a filter, an order, a field list or a "
                    + "link, so the answer never reveals what the caller may not see; records leave out such fields. "
                    + "The first stage that finds problems answers VALIDATION_ERROR with all its problems and their "
                    + "places, in the order: shape, fields, operators and values. A filter or an order on a field "
                    + "without a complete index is allowed only on an object with few records; on a larger one the "
                    + "answer is VALIDATION_ERROR at 'query' saying which field to flag as indexed (or which "
                    + "condition to add), never a slow request. A formula field can be used in a filter or an order "
                    + "(it is read from the stored result, without an index, so the same rule applies), but only "
                    + "while the stored results are current for the object's formulas: after a formula is edited "
                    + "the answer is VALIDATION_ERROR saying the results are being brought up to date, until the "
                    + "recalculation has finished (see the formula-recalculation endpoint). Records without a value "
                    + "come last in both directions; ties are broken by the identifier. There is no total: the "
                    + "page says whether another follows and gives a cursor that is good only for the same query. "
                    + "Only the records the caller may reach are searched. " + UNKNOWN)
    ApiPageResponse<QueriedRecordView> query(@PathVariable String objectApiName,
            @Valid @RequestBody QueryRequest body) {
        QueryResult result = records.query(objectApiName, toQuery(body));
        List<QueriedRecordView> items = result.records().stream().map(RecordController::queried).toList();
        Pagination pagination = result.hasMore() ? Pagination.more(result.limit(), result.nextCursor())
                : Pagination.last(result.limit());
        return ApiPageResponse.of(items, pagination);
    }

    @PostMapping(RECORDS + "/search")
    @Operation(
            operationId = "searchRecords",
            summary = "Search the words of the searchable fields of an object",
            description = "A record must have every word of the text (accents and case do not matter); the last word "
                    + "counts as the beginning of a word, so a search can be run while a person types. The best "
                    + "matches come first (a match in the first searchable field counts most), then by identifier, "
                    + "one page at a time. Only the fields flagged as searchable that the caller may read are "
                    + "searched (a record never matches on a field the caller cannot see), and only the records "
                    + "the caller may reach are found; what comes back is shaped like the answer of a query and "
                    + "nothing is highlighted. A field is searched once its words are complete (the index status "
                    + "of the object says when). VALIDATION_ERROR for a text with no word, for an object with no "
                    + "searchable field the caller may read, and for a search whose every word is very common (type "
                    + "more). Search across objects is not offered. " + UNKNOWN)
    ApiPageResponse<QueriedRecordView> search(@PathVariable String objectApiName,
            @Valid @RequestBody SearchRecordsRequest body) {
        QueryResult result = records.search(objectApiName, body.text(), body.limit() == null ? 0 : body.limit(),
                body.cursor());
        List<QueriedRecordView> items = result.records().stream().map(RecordController::queried).toList();
        Pagination pagination = result.hasMore() ? Pagination.more(result.limit(), result.nextCursor())
                : Pagination.last(result.limit());
        return ApiPageResponse.of(items, pagination);
    }

    @GetMapping(ApiPaths.OBJECTS + "/{objectApiName}/index-status")
    @Operation(
            operationId = "getObjectIndexStatus",
            summary = "Where the indexed fields of an object stand",
            description = "For each field flagged as indexed (and each field whose index is being removed): waiting, "
                    + "filling with the number of records done, complete, or clearing. Queries use a field's index "
                    + "only when it is complete. Also, for each unique field and each junction: waiting for the copy "
                    + "of the field to be complete, enforcing (existing records are being checked in; new values "
                    + "are refused already), conflict (two existing records hold the same value: the count is "
                    + "given and the check resumes when the data is fixed) or enforced. Needs the ability to view "
                    + "metadata. Organization hosts only. " + UNKNOWN)
    ApiResponse<ObjectIndexStatusView> indexStatus(@PathVariable String objectApiName) {
        return ApiResponse.of(indexes.statusOf(objectApiName));
    }

    @GetMapping(ApiPaths.OBJECTS + "/{objectApiName}/formula-recalculation")
    @Operation(
            operationId = "getFormulaRecalculation",
            summary = "Whether the stored formula results of an object are current",
            description = "Editing a formula leaves the results stored in existing records as they were; a background "
                    + "pass rewrites the ones that differ, without a new version and without an audit record per "
                    + "record (one audit record per pass, with counts). The state says whether the results belong "
                    + "to the formulas as they are now (CURRENT) or not (NEEDED, PENDING, RUNNING, CLOSING), the "
                    + "progress of the pass in flight and the counts of the last one. While the results are not "
                    + "current a filter or an order on a formula field is refused. There is no screen for this "
                    + "yet. Needs the ability to view metadata. Organization hosts only. " + UNKNOWN)
    ApiResponse<FormulaRecalculationView> formulaRecalculation(@PathVariable String objectApiName) {
        return ApiResponse.of(recalculation.statusOf(objectApiName));
    }

    @PostMapping(ApiPaths.OBJECTS + "/{objectApiName}/formula-recalculation")
    @Operation(
            operationId = "startFormulaRecalculation",
            summary = "Start the recalculation of the stored formula results of an object",
            description = "Starts a pass over the live records of the object even when the results are believed to be "
                    + "current, for example after records were changed by a path that does not calculate formulas. A "
                    + "pass that is already waiting or running does the work: asking again changes nothing. The "
                    + "answer is the state (the pass runs in the background, in batches). CONFLICT for an object "
                    + "without formulas. There is no screen for this yet. Needs the ability to publish metadata. "
                    + "Organization hosts only. " + UNKNOWN)
    ResponseEntity<ApiResponse<FormulaRecalculationView>> startFormulaRecalculation(
            @PathVariable String objectApiName) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(ApiResponse.of(recalculation.start(objectApiName)));
    }

    @GetMapping(RECORDS + "/{id}")
    @Operation(
            operationId = "getRecord",
            summary = "One record",
            description = UNKNOWN + "NOT_FOUND also for a record that does not exist in this organization, or that is "
                    + "in the recycle bin.")
    ApiResponse<RecordView> get(@PathVariable String objectApiName, @PathVariable UUID id) {
        return ApiResponse.of(view(records.get(objectApiName, id)));
    }

    @PatchMapping(RECORDS + "/{id}")
    @Operation(
            operationId = "updateRecord",
            summary = "Change some values of a record",
            description = PIPELINE + "Only the fields named change; a null value or a name in clear removes a value. "
                    + "The request carries the version that was read: CONCURRENT_MODIFICATION (409) when the record "
                    + "has another version now, and nothing is changed. CONFLICT (409) when the record is in the "
                    + "recycle bin. " + UNKNOWN + "FORBIDDEN without permission to update the object.")
    ApiResponse<RecordView> update(@PathVariable String objectApiName, @PathVariable UUID id,
            @Valid @RequestBody UpdateRecordRequest body) {
        // The screen's change: the current approver of the record may fill in what the step opens (ADR-0335).
        return ApiResponse.of(view(records.updateFromScreen(objectApiName, id, body.version(), body.recordType(),
                body.fields(), body.clear())));
    }

    @DeleteMapping(RECORDS + "/{id}")
    @Operation(
            operationId = "deleteRecord",
            summary = "Move a record to the recycle bin",
            description = "The record can be restored for the retention period, then it is removed for good. A second "
                    + "delete of the same record is a CONFLICT (409): it is already in the recycle bin. " + UNKNOWN
                    + "FORBIDDEN without permission to delete in the object, or for a record the caller can read but "
                    + "may not delete; NOT_FOUND for a record the caller cannot read. A master takes its details with "
                    + "it only when the caller may delete them too.")
    ResponseEntity<Void> delete(@PathVariable String objectApiName, @PathVariable UUID id) {
        records.delete(objectApiName, id);
        return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    @GetMapping(RECORDS + "/{id}/shares")
    @Operation(
            operationId = "listRecordShares",
            summary = "Who a record is shared with",
            description = "For whoever may manage the record: may change it for a reason other than being named in "
                    + "it by a record level policy. " + UNKNOWN + "NOT_FOUND also for a record the caller cannot "
                    + "reach; FORBIDDEN for a caller who can read the record but not manage it.")
    ApiResponse<List<RecordShareView>> listShares(@PathVariable String objectApiName, @PathVariable UUID id) {
        return ApiResponse.of(sharing.list(objectApiName, id).stream().map(RecordController::share).toList());
    }

    @GetMapping(RECORDS + "/{id}/share-targets")
    @Operation(
            operationId = "listRecordShareTargets",
            summary = "The roles or public groups a record can be shared with",
            description = "For whoever may share the record (the right to manage it): the names and identifiers of the "
                    + "live roles (kind ROLE) or public groups (kind GROUP) of the organization whose name contains "
                    + "the search text, at most 25, by name. It says nothing about the people in them. "
                    + "VALIDATION_ERROR for another kind or a search text over 80 characters. " + UNKNOWN
                    + "NOT_FOUND also for a record the caller cannot reach; FORBIDDEN for a caller who can read the "
                    + "record but not manage it.")
    ApiResponse<List<ShareTargetView>> shareTargets(@PathVariable String objectApiName, @PathVariable UUID id,
            @RequestParam String kind, @RequestParam(required = false) String search) {
        return ApiResponse.of(sharing.targets(objectApiName, id, kind, search).stream()
                .map(target -> new ShareTargetView(target.id(), target.label())).toList());
    }

    @PutMapping(RECORDS + "/{id}/shares")
    @Operation(
            operationId = "shareRecord",
            summary = "Share a record with a user, a public group or a role",
            description = "ROLE reaches the members whose own role it is; ROLE_AND_SUBORDINATES reaches the members of "
                    + "that role and of every role below it. Sharing again with the same user, group or role "
                    + "changes the level (and for a role the kind). READ lets them read the record, READ_WRITE lets "
                    + "them read and change it; a share never gives the right to delete. Visible at the next "
                    + "question on every instance, and allowed while an approval has the record locked. Needs the "
                    + "right to manage the record. VALIDATION_ERROR for the owner, for someone who is not a "
                    + "member, for a group or role that does not exist; CONFLICT at the most shares a record can "
                    + "have. Audited by kind and level, never by a name or a value. " + UNKNOWN)
    ApiResponse<RecordShareView> share(@PathVariable String objectApiName, @PathVariable UUID id,
            @Valid @RequestBody ShareRecordRequest body) {
        return ApiResponse.of(share(sharing.share(objectApiName, id, body.granteeType(), body.granteeId(),
                body.accessLevel())));
    }

    @DeleteMapping(RECORDS + "/{id}/shares/{granteeId}")
    @Operation(
            operationId = "unshareRecord",
            summary = "Take a share back",
            description = "NOT_FOUND when the record is not shared with that user, group or role (the identifier is "
                    + "the grantee's, whatever its kind). Needs the right to manage the record. Audited. " + UNKNOWN)
    ResponseEntity<Void> unshare(@PathVariable String objectApiName, @PathVariable UUID id,
            @PathVariable UUID granteeId) {
        sharing.unshare(objectApiName, id, granteeId);
        return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    @PostMapping(RECORDS + "/{id}/owner")
    @Operation(
            operationId = "changeRecordOwner",
            summary = "Give a record to another owner",
            description = "The new owner must be an active member. The request carries the version that was read: "
                    + "CONCURRENT_MODIFICATION (409) when the record has another version now. Needs the right to "
                    + "manage the record. The record keeps its shares. Audited and announced like a change of "
                    + "the record. " + UNKNOWN)
    ApiResponse<RecordView> changeOwner(@PathVariable String objectApiName, @PathVariable UUID id,
            @Valid @RequestBody ChangeOwnerRequest body) {
        return ApiResponse.of(view(sharing.changeOwner(objectApiName, id, body.ownerId(), body.version())));
    }

    @GetMapping(BIN)
    @Operation(
            operationId = "listDeletedRecords",
            summary = "The records of an object that are in the recycle bin",
            description = "In identifier order, one page at a time. Needs permission to delete in the object. "
                    + "Shows the records the caller may bring back (those they may delete). "
                    + UNKNOWN)
    ApiPageResponse<RecordView> listDeleted(@PathVariable String objectApiName, @ParameterObject PageRequest page) {
        return page(records.listDeleted(objectApiName, after(page), page.limit()), page);
    }

    @PostMapping(BIN + "/{id}/restore")
    @Operation(
            operationId = "restoreRecord",
            summary = "Take a record out of the recycle bin",
            description = "Needs permission to delete in the object and the right to delete the record: "
                    + "NOT_FOUND for a record the caller cannot read, FORBIDDEN for one they can read but may not "
                    + "delete. CONFLICT (409) for a record that is not in the recycle bin, or whose value in a "
                    + "unique field is in use now. " + UNKNOWN)
    ApiResponse<RecordView> restore(@PathVariable String objectApiName, @PathVariable UUID id) {
        return ApiResponse.of(view(records.restore(objectApiName, id)));
    }

    @DeleteMapping(BIN + "/{id}")
    @Operation(
            operationId = "purgeRecord",
            summary = "Remove a record in the recycle bin for good",
            description = "Needs permission to delete in the object and the right to delete the record: "
                    + "NOT_FOUND for a record the caller cannot read, FORBIDDEN for one they can read but may not "
                    + "delete. CONFLICT (409) for a live record: delete it first. This cannot be undone. "
                    + UNKNOWN)
    ResponseEntity<Void> purge(@PathVariable String objectApiName, @PathVariable UUID id) {
        records.purge(objectApiName, id);
        return ResponseEntity.noContent().header(HttpHeaders.CACHE_CONTROL, "no-store").build();
    }

    /** The identifier a cursor stands for; a cursor this API did not make is the caller's mistake. */
    private static UUID after(PageRequest page) {
        if (page.cursor() == null) {
            return null;
        }
        try {
            return Cursors.decode(page.cursor()).map(UUID::fromString)
                    .orElseThrow(() -> new IllegalArgumentException("not a cursor"));
        } catch (IllegalArgumentException e) {
            throw ApiException.validation("cursor", "Is not a valid cursor");
        }
    }

    private static ApiPageResponse<RecordView> page(RecordSlice slice, PageRequest request) {
        List<RecordView> items = slice.records().stream().map(RecordController::view).toList();
        Pagination pagination = slice.hasMore()
                ? Pagination.more(request.limit(), Cursors.encode(items.get(items.size() - 1).id()))
                : Pagination.last(request.limit());
        return ApiPageResponse.of(items, pagination);
    }

    // ---- the request as a query model ----

    private static RecordQuery toQuery(QueryRequest body) {
        QueryFilter filter = body.filter() == null ? null : node(body.filter(), "filter");
        List<QuerySort> sort = body.sort() == null ? List.of() : body.sort().stream()
                .map(key -> new QuerySort(key.field(), Boolean.TRUE.equals(key.descending()))).toList();
        List<QueryResolve> resolve = body.resolve() == null ? List.of() : body.resolve().stream()
                .map(link -> new QueryResolve(link.field(), link.fields())).toList();
        return new RecordQuery(filter, sort, body.fields(), resolve, body.limit() == null ? 0 : body.limit(),
                body.cursor());
    }

    private static QueryFilter node(QueryFilterNode node, String place) {
        return FilterNodes.toFilter(node, place);
    }

    private static QueriedRecordView queried(QueriedRecord queried) {
        Map<String, LinkedRecordView> linked = new LinkedHashMap<>();
        queried.linked().forEach((field, link) -> linked.put(field,
                new LinkedRecordView(link.id().toString(), link.fields())));
        return new QueriedRecordView(view(queried.record()), linked);
    }

    private static RecordShareView share(RecordSharing.Shared shared) {
        ShareStore.ShareRow row = shared.row();
        return new RecordShareView(row.id(), row.granteeType(), row.granteeId(),
                row.level() == ShareLevel.READ_WRITE.value() ? "READ_WRITE" : "READ", row.sharedAt(), row.sharedBy(),
                shared.label());
    }

    private static RecordView view(DataRecord record) {
        return new RecordView(record.id().toString(), record.objectApiName(), record.recordType(), record.version(),
                record.ownerId().toString(), record.fields(), record.createdAt(), record.updatedAt(),
                record.deletedAt());
    }
}
