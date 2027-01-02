package app.platform.solution;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.data.BackgroundWriteException;
import app.platform.data.BackgroundWrites;
import app.platform.data.BackgroundWrites.Assignment;
import app.platform.data.BackgroundWrites.Source;
import app.platform.data.RecordGrouping;
import app.platform.data.Records;
import app.platform.data.internal.SearchSettling;
import app.platform.sharedkernel.ActorId;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * The shipped Audit plan application (ADR-0330 to ADR-0332): what is made with it, who may, who sees an audit because
 * they are named, who reads what belongs to it through the audit, and what the platform keeps in step.
 */
@PlatformIntegrationTest
class AuditPlanIT extends SolutionSupport {

    @Autowired
    private ApplicationContext application;

    private static final String AUDITS = "/api/v1/objects/Audit/records";
    private static final String ROWS = "/api/v1/objects/AuditProcess/records";
    private static final String NCRS = "/api/v1/objects/NonConformity/records";
    private static final String FEATURE = "audit-management";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String CHECKS = "/api/v1/objects/MonthlyCheck/records";

    @Autowired
    private Records records;

    @Autowired
    private BackgroundWrites writes;

    @Autowired
    private TenantContexts contexts;

    @Autowired
    private PlatformTransactionManager transactions;

    private record Person(String userId, TestBrowser browser, UUID membership) {
    }

    private record Team(Organization organization, TestBrowser admin, Person planner, Person auditor, Person auditee,
            Person other) {
    }

    private Team team() {
        Organization organization = organization();
        entitlements.override(organization.id(), FEATURE, true, ActorId.SYSTEM);
        TestBrowser admin = adminOf(organization);
        return new Team(organization, admin, person(organization, admin, "Audit planner"),
                person(organization, admin, "Auditor"), person(organization, admin, "Auditee"),
                person(organization, admin, "Auditee"));
    }

    private Person person(Organization organization, TestBrowser admin, String policy) {
        var member = memberHolding(organization, admin, policy);
        return new Person(member.person().user().id().toString(), as(organization, member), member.membership());
    }

    private static String named(String field, Person person) {
        return ",\"" + field + "\":\"" + person.userId() + "\"";
    }

    private static Response post(Person person, String path, String fields) {
        return person.browser().postJson(path, "{\"fields\":{" + fields + "}}");
    }

    private static String made(Person person, String path, String fields) {
        Response created = post(person, path, fields);
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        return JsonPath.read(created.body(), "$.data.id");
    }

    private static String auditFields(String more) {
        return "\"title\":\"plan\",\"kind\":\"Internal\",\"plant\":\"PLANT1\"" + more;
    }

    /** An audit of the planner with the auditor and the auditee named first. */
    private static String audit(Team team) {
        return made(team.planner(), AUDITS,
                auditFields(named("auditor1Id", team.auditor()) + named("auditee1Id", team.auditee())));
    }

    private static String row(Person person, String audit, String more) {
        return made(person, ROWS, "\"auditId\":\"" + audit + "\",\"process\":\"stores\"" + more);
    }

    private static int status(Person person, String path) {
        return person.browser().get(path).status();
    }

    private static Map<String, Object> fields(Person person, String path) {
        Response read = person.browser().get(path);
        assertThat(read.status()).as(read.body()).isEqualTo(200);
        return JsonPath.read(read.body(), "$.data.fields");
    }

    private static Response change(Person person, String path, String set, String clear) {
        Number version = JsonPath.read(person.browser().get(path).body(), "$.data.version");
        return person.browser().request("PATCH", path,
                "{\"version\":" + version + ",\"fields\":{" + set + "},\"clear\":[" + clear + "]}");
    }

    private static Response delete(Person person, String path) {
        return person.browser().request("DELETE", path, null);
    }

    /** The records a list view that comes with audits shows this person. */
    private static List<String> listed(Person person, String view) {
        Response views = person.browser().get("/api/v1/objects/Audit/views");
        assertThat(views.status()).as(views.body()).isEqualTo(200);
        List<Map<String, Object>> found = JsonPath.read(views.body(), "$.data[?(@.label == '" + view + "')]");
        assertThat(found).as(view).hasSize(1);
        Map<?, ?> definition = (Map<?, ?>) found.get(0).get("definition");
        Map<String, Object> query = new LinkedHashMap<>();
        query.put("filter", definition.get("filter"));
        query.put("sort", definition.get("sort"));
        Response rows = person.browser().postJson(AUDITS + "/query", JSON.writeValueAsString(query));
        assertThat(rows.status()).as(rows.body()).isEqualTo(200);
        return JsonPath.read(rows.body(), "$.data[*].record.id");
    }

    @Test
    void anAuditAndItsRecordsStartWithWhatThePlatformWrites() {
        Team team = team();
        String audit = audit(team);

        assertThat(fields(team.planner(), AUDITS + "/" + audit)).containsEntry("status", "Draft")
                .containsEntry("application", FEATURE).containsKey("auditNumber");

        String row = row(team.planner(), audit, ",\"department\":\"PRD\"");
        assertThat(fields(team.planner(), ROWS + "/" + row)).containsEntry("plant", "PLANT1")
                .containsEntry("status", "Planned").containsEntry("auditorId", team.auditor().userId())
                .containsEntry("auditeeId", team.auditee().userId());

        // Only an auditor of the audit creates an NCR for it, once the audit is in progress (AP5).
        inProgress(team, audit);
        String ncrFields = "\"auditId\":\"" + audit + "\",\"auditProcessId\":\"" + row + "\"";
        assertThat(post(team.planner(), NCRS, ncrFields).status()).isEqualTo(403);
        String ncr = made(team.auditor(), NCRS, ncrFields);
        assertThat(fields(team.auditor(), NCRS + "/" + ncr)).containsEntry("plant", "PLANT1")
                .containsEntry("department", "PRD").containsEntry("auditorId", team.auditor().userId())
                .containsEntry("auditeeId", team.auditee().userId()).containsEntry("status", "Draft")
                .containsEntry("ncrDate", LocalDate.now(ZoneOffset.UTC).toString());

        // A Draft NCR is its auditor's alone, so the copies are read as the auditor.
        assertThat(status(team.planner(), NCRS + "/" + ncr)).isEqualTo(404);

        // The copies follow a change of what they were copied from.
        assertThat(change(team.planner(), AUDITS + "/" + audit, "\"plant\":\"PLANT2\"", "").status()).isEqualTo(200);
        assertThat(change(team.planner(), ROWS + "/" + row, "\"department\":\"QLT\"", "").status()).isEqualTo(200);
        assertThat(fields(team.planner(), ROWS + "/" + row)).containsEntry("plant", "PLANT2");
        assertThat(fields(team.auditor(), NCRS + "/" + ncr)).containsEntry("plant", "PLANT2")
                .containsEntry("department", "QLT");
    }

    @Test
    void thePeopleOfAnAuditAreCheckedInWords() {
        Team team = team();
        Person planner = team.planner();

        Response nobody = post(planner, AUDITS, auditFields(""));
        assertThat(nobody.status()).isEqualTo(400);
        assertThat(nobody.body()).contains("auditor1Id", "auditee1Id", "A value is required.");

        Response twice = post(planner, AUDITS, auditFields(named("auditor1Id", team.auditor())
                + named("auditor3Id", team.auditor()) + named("auditee1Id", team.auditee())));
        assertThat(twice.status()).isEqualTo(400);
        assertThat(twice.body()).contains("auditor3Id", "already named as an auditor");

        // Auditor and auditee of one audit is allowed, of one process it is not: the default leaves the auditee empty.
        String audit = made(planner, AUDITS,
                auditFields(named("auditor1Id", team.auditor()) + named("auditee1Id", team.auditor())));
        String row = row(planner, audit, "");
        assertThat(fields(planner, ROWS + "/" + row)).containsEntry("auditorId", team.auditor().userId())
                .doesNotContainKey("auditeeId");
        Response own = change(planner, ROWS + "/" + row, "\"auditeeId\":\"" + team.auditor().userId() + "\"", "");
        assertThat(own.status()).isEqualTo(400);
        assertThat(own.body()).contains("auditor and auditee of one process");

        Response form = planner.browser().get("/api/v1/objects/Audit/form");
        assertThat(JsonPath.<List<Boolean>>read(form.body(), "$.data.fields[?(@.apiName == 'auditor1Id')].required"))
                .containsExactly(true);
        assertThat(JsonPath.<List<String>>read(form.body(), "$.data.layout.sections[*].label"))
                .contains("Audit", "Meetings", "People");
    }

    @Test
    void whoeverIsNamedOnTheAuditReadsItAndStopsWhenTheyAreTakenOff() {
        Team team = team();
        String audit = audit(team);
        String path = AUDITS + "/" + audit;

        assertThat(status(team.auditor(), path)).isEqualTo(200);
        assertThat(status(team.auditee(), path)).isEqualTo(200);
        assertThat(status(team.other(), path)).isEqualTo(404);
        assertThat(listed(team.auditor(), "My audits")).containsExactly(audit);
        assertThat(listed(team.other(), "My audits")).isEmpty();
        assertThat(listed(team.planner(), "My audits")).containsExactly(audit);
        assertThat(change(team.auditor(), path, "\"title\":\"x\"", "").status()).isEqualTo(403);

        assertThat(change(team.planner(), path, named("auditee1Id", team.other()).substring(1), "").status())
                .isEqualTo(200);
        assertThat(status(team.auditee(), path)).isEqualTo(404);
        assertThat(status(team.other(), path)).isEqualTo(200);
    }

    @Test
    void somebodyNamedOnlyOnAProcessReadsTheAuditWhileTheProcessNamesThem() {
        Team team = team();
        String audit = audit(team);
        String path = AUDITS + "/" + audit;
        String first = row(team.planner(), audit, named("auditeeId", team.other()));
        String second = row(team.planner(), audit, named("auditeeId", team.other()));

        assertThat(status(team.other(), path)).isEqualTo(200);
        assertThat(delete(team.planner(), ROWS + "/" + first).status()).isEqualTo(204);
        assertThat(status(team.other(), path)).as("still named on the second").isEqualTo(200);
        assertThat(change(team.planner(), ROWS + "/" + second, "", "\"auditeeId\"").status()).isEqualTo(200);
        assertThat(status(team.other(), path)).isEqualTo(404);

        // A share made by hand is not the platform's to take back.
        Response shared = team.planner().browser().request("PUT", path + "/shares", "{\"granteeType\":\"USER\","
                + "\"granteeId\":\"" + team.other().userId() + "\",\"accessLevel\":\"READ\"}");
        assertThat(shared.status()).as(shared.body()).isIn(200, 201);
        String third = row(team.planner(), audit, named("auditeeId", team.other()));
        assertThat(delete(team.planner(), ROWS + "/" + third).status()).isEqualTo(204);
        assertThat(status(team.other(), path)).isEqualTo(200);
    }

    @Test
    void aProcessIsAddedAndAnAuditRemovedOnlyByThoseWhoMay() {
        Team team = team();
        String audit = audit(team);
        String fields = "\"auditId\":\"" + audit + "\",\"process\":\"stores\"";

        assertThat(post(team.auditor(), ROWS, fields).status()).isEqualTo(403);
        assertThat(delete(team.auditor(), AUDITS + "/" + audit).status()).isEqualTo(403);

        String row = row(team.planner(), audit, "");
        assertThat(delete(team.planner(), AUDITS + "/" + audit).status()).isEqualTo(204);
        assertThat(status(team.planner(), ROWS + "/" + row)).isEqualTo(404);
    }

    @Test
    void thePickerOffersThePeopleOfTheAuditFirst() {
        Team team = team();
        String audit = audit(team);

        Response options = team.planner().browser().postJson(
                "/api/v1/objects/AuditProcess/lookups/auditeeId/options", "{\"master\":\"" + audit + "\"}");

        assertThat(options.status()).as(options.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(options.body(), "$.data[*].id"))
                .startsWith(team.auditor().userId(), team.auditee().userId()).doesNotHaveDuplicates()
                .contains(team.other().userId());
    }

    /** Whether the person finds the record in every place that shows records, or in none of them. */
    private void sees(Team team, Person person, boolean expected, String object, String record) {
        String path = "/api/v1/objects/" + object + "/records";
        assertThat(status(person, path + "/" + record)).as("read " + object).isEqualTo(expected ? 200 : 404);
        assertThat(status(person, path + "/" + record + "/files")).as("files " + object)
                .isEqualTo(expected ? 200 : 404);
        Response list = person.browser().postJson(path + "/query", "{}");
        assertThat(list.status()).as(list.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(list.body(), "$.data[*].record.id").contains(record))
                .as("list " + object).isEqualTo(expected);
        // A report counts through the same condition as the list.
        TenantContext context = new TenantContext(team.organization().id(), UUID.fromString(person.userId()),
                person.membership());
        RecordGrouping counted = new RecordGrouping(null, List.of(new RecordGrouping.Key("status")),
                List.of(RecordGrouping.Total.count()), List.of(), 0, null);
        assertThat(contexts.call(context, () -> records.group(object, counted)).groups().isEmpty())
                .as("report " + object).isEqualTo(!expected);
    }

    private static List<String> matching(Person person, String path, String body) {
        Response rows = person.browser().postJson(path, body);
        assertThat(rows.status()).as(rows.body()).isEqualTo(200);
        return JsonPath.read(rows.body(), "$.data[*].record.id");
    }

    private <T> T asPlatform(Team team, Supplier<T> work) {
        return contexts.call(TenantContext.of(team.organization().id()),
                () -> new TransactionTemplate(transactions).execute(ignored -> work.get()));
    }

    /** The status the platform gives an audit once its work has begun. */
    private void inProgress(Team team, String audit) {
        asPlatform(team, () -> writes.update(Source.solution("test.move", UUID.fromString(audit)), "Audit",
                UUID.fromString(audit), List.of(set("status", "InProgress"))));
    }

    private static Assignment set(String field, Object value) {
        return new Assignment(field, new BackgroundWrites.Value.Copied(value));
    }

    @Test
    void whoeverReadsTheAuditReadsWhatBelongsToItAndADraftNcrIsItsAuditorsAlone() {
        Team team = team();
        Person planner = team.planner();
        Person lead = team.auditor();
        Person auditee = team.auditee();
        Person observer = person(team.organization(), team.admin(), "Audit viewer");
        Person rowOnly = person(team.organization(), team.admin(), "Auditee");
        Person other = team.other();
        String audit = made(planner, AUDITS, auditFields(named("auditor1Id", lead) + named("auditee1Id", auditee)
                + named("observer1Id", observer)));
        String row = row(planner, audit, "");
        String own = row(planner, audit, named("auditeeId", rowOnly));
        inProgress(team, audit);
        String ncr = made(lead, NCRS, "\"auditId\":\"" + audit + "\",\"auditProcessId\":\"" + row
                + "\",\"statement\":\"unlabelled shelf\"");

        // Rows are read through the audit; a Draft NCR by its auditor and nobody else.
        for (Person reader : List.of(planner, lead, auditee, observer, rowOnly)) {
            assertThat(status(reader, ROWS + "/" + row)).isEqualTo(200);
            sees(team, reader, reader == lead, "NonConformity", ncr);
        }
        assertThat(status(other, ROWS + "/" + row)).isEqualTo(404);

        Source source = Source.solution("test.move", UUID.fromString(ncr));
        asPlatform(team, () -> writes.update(source, "NonConformity", UUID.fromString(ncr),
                List.of(set("status", "Sent"))));
        String check = asPlatform(team, () -> writes.create(source, "MonthlyCheck",
                team.organization().admin().person().user().id(), List.of(set("nonConformityId", ncr))))
                .id().toString();

        String ofAudit = "{\"filter\":{\"op\":\"EQ\",\"field\":\"auditId\",\"values\":[\"" + audit + "\"]}}";
        String label = "/api/v1/objects/MonthlyCheck/lookups/nonConformityId/labels";
        // Search reads only words the background work has finished.
        SearchSettling.settle(application, team.organization().id());
        for (Person person : List.of(planner, lead, auditee, observer, rowOnly, other)) {
            boolean reads = person != other;
            sees(team, person, reads, "NonConformity", ncr);
            sees(team, person, reads, "MonthlyCheck", check);
            assertThat(matching(person, NCRS + "/query", ofAudit)).as("related list").hasSize(reads ? 1 : 0);
            assertThat(matching(person, NCRS + "/search", "{\"text\":\"unlabelled\"}")).as("search")
                    .hasSize(reads ? 1 : 0);
            Response names = person.browser().postJson(label, "{\"ids\":[\"" + ncr + "\"]}");
            assertThat(names.status()).as(names.body()).isEqualTo(200);
            assertThat(JsonPath.<Map<String, String>>read(names.body(), "$.data.labels").containsKey(ncr))
                    .as("lookup").isEqualTo(reads);
        }

        // Read only: the change rights are the NCR's and the check's own people's.
        String ncrPath = NCRS + "/" + ncr;
        assertThat(change(auditee, ncrPath, "\"rootCause\":\"no label\"", "").status()).isEqualTo(200);
        // Once sent, the finding is fixed (AP5), and no platform write but a solution's own reaches a part.
        assertThat(change(lead, ncrPath, "\"clause\":\"7.1\"", "").status()).isEqualTo(400);
        assertThatThrownBy(() -> asPlatform(team, () -> writes.update(
                new Source("w", UUID.randomUUID(), null), "NonConformity",
                UUID.fromString(ncr), List.of(set("rootCause", "by a workflow")))))
                .isInstanceOf(BackgroundWriteException.class);
        assertThat(change(rowOnly, ncrPath, "\"rootCause\":\"x\"", "").status()).isEqualTo(403);
        assertThat(change(auditee, CHECKS + "/" + check, "\"result\":\"Holds\"", "").status()).isEqualTo(200);
        assertThat(change(rowOnly, CHECKS + "/" + check, "\"result\":\"Holds\"", "").status()).isEqualTo(403);

        // Taken off the only row, or off the audit: gone at once, with everything below.
        assertThat(delete(planner, ROWS + "/" + own).status()).isEqualTo(204);
        assertThat(change(planner, AUDITS + "/" + audit, "", "\"observer1Id\"").status()).isEqualTo(200);
        for (Person gone : List.of(rowOnly, observer)) {
            assertThat(status(gone, AUDITS + "/" + audit)).isEqualTo(404);
            assertThat(status(gone, ROWS + "/" + row)).isEqualTo(404);
            sees(team, gone, false, "NonConformity", ncr);
            sees(team, gone, false, "MonthlyCheck", check);
        }
    }

    private static List<String> offered(Person person, String jsonPath) {
        Response form = person.browser().get("/api/v1/objects/Audit/form");
        assertThat(form.status()).as(form.body()).isEqualTo(200);
        return JsonPath.read(form.body(), jsonPath);
    }

    @Test
    void newStartsWithThePartyAndTheKindAndThePartyIsTheOrganizationsOwn() {
        Team team = team();
        Person planner = team.planner();
        String parties = "$.data.recordTypes[*].label";
        String types = "/api/v1/metadata/objects/Audit/record-types";

        Response form = planner.browser().get("/api/v1/objects/Audit/form");
        assertThat(JsonPath.<String>read(form.body(), "$.data.newBoxField")).isEqualTo("kind");
        assertThat(JsonPath.<String>read(form.body(), "$.data.recordType")).isEqualTo("FirstParty__c");
        assertThat(offered(planner, parties)).containsExactly("First party");
        assertThat(offered(planner, "$.data.fields[?(@.apiName == 'kind')].values[*].value"))
                .containsExactly("Internal", "Process", "Product", "Other");

        // The administrator switches Second party on; only a First party audit needs people of the organization.
        String settings = "{\"version\":0,\"label\":\"Second party\",\"active\":true,\"defaultType\":false,"
                + "\"picklistSubsets\":[{\"field\":\"kind\",\"values\":[\"Customer\",\"Supplier\",\"Other\"]}]}";
        Response on = team.admin().request("PUT", types + "/SecondParty__c", settings);
        assertThat(on.status()).as(on.body()).isEqualTo(200);
        assertThat(offered(planner, parties)).containsExactly("First party", "Second party");
        Response second = planner.browser().postJson(AUDITS, "{\"recordType\":\"SecondParty__c\",\"fields\":{"
                + "\"title\":\"visit\",\"kind\":\"Customer\",\"plant\":\"PLANT1\"}}");
        assertThat(second.status()).as(second.body()).isEqualTo(201);

        // A removed starting type stays removed.
        assertThat(team.admin().request("DELETE", types + "/ThirdParty__c", null).status()).isIn(200, 204);
        assertThat(JsonPath.<List<String>>read(team.admin().get(types).body(), "$.data[*].apiName"))
                .containsExactly("FirstParty__c", "SecondParty__c");

        // Once the audit is no longer a draft, its party and kind are fixed.
        String audit = audit(team);
        asPlatform(team, () -> writes.update(Source.solution("test.move", UUID.fromString(audit)), "Audit",
                UUID.fromString(audit), List.of(set("status", "Scheduled"))));
        Number version = JsonPath.read(planner.browser().get(AUDITS + "/" + audit).body(), "$.data.version");
        assertThat(planner.browser().request("PATCH", AUDITS + "/" + audit, "{\"version\":" + version
                + ",\"fields\":{},\"recordType\":\"SecondParty__c\"}").status()).isEqualTo(400);
        assertThat(change(planner, AUDITS + "/" + audit, "\"kind\":\"Process\"", "").status()).isEqualTo(400);
    }

    @Test
    void withoutThePlanFeatureThereIsNoAuditAndItComesBack() {
        Team team = team();
        String audit = audit(team);

        entitlements.override(team.organization().id(), FEATURE, false, ActorId.SYSTEM);
        assertThat(status(team.planner(), AUDITS + "/" + audit)).isEqualTo(404);
        entitlements.override(team.organization().id(), FEATURE, true, ActorId.SYSTEM);
        assertThat(status(team.planner(), AUDITS + "/" + audit)).isEqualTo(200);

        Team another = team();
        assertThat(status(another.planner(), AUDITS + "/" + audit)).isEqualTo(404);
    }
}
