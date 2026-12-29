package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.GroupResult;
import app.platform.data.RecordGrouping;
import app.platform.data.RecordGrouping.Key;
import app.platform.data.RecordGrouping.Total;
import app.platform.data.Records;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Record level policies that name the current user, the delete level, managers who may change and the explanation of an
 * access (Sprint RS1, ADR-0324), against a real PostgreSQL. {@code Item__c} is private here and gets a link to a user,
 * {@code assignee__c}, flagged as indexed.
 */
@PlatformIntegrationTest
class RecordLevelPolicyIT extends RecordSecuritySupport {

    private static final String ASSIGNEE = "assignee__c";
    private static final String FIELDS = "/Item__c/fields";

    @Autowired
    private Records records;

    @Autowired
    private TenantContexts contexts;

    /**
     * Who is in a test: the owner of the records, the person named in them, their two managers, a member who only
     * reads and one who has nothing to do with anything. Only the first two roles have a manager above.
     */
    private record Crew(Items items, Person owner, Person named, Person ownerManager, Person namedManager,
            Person reader, Person stranger) {

        TestBrowser admin() {
            return items.admin();
        }
    }

    private Crew crew() {
        Items items = items();
        TestBrowser admin = items.admin();
        Response field = admin.postJson(METADATA_OBJECTS + FIELDS, "{\"name\":\"assignee\",\"label\":\"assignee\","
                + "\"type\":\"LOOKUP\",\"indexed\":true,\"settings\":{\"targetObject\":\"User\"}}");
        assertThat(field.status()).as(field.body()).isEqualTo(201);
        flagAll(admin, "stage");
        settle(items.organization(), admin);
        Person owner = workerWith(items.organization(), admin, ASSIGNEE);
        Person named = workerWith(items.organization(), admin, ASSIGNEE);
        Person ownerManager = workerWith(items.organization(), admin, ASSIGNEE);
        Person namedManager = workerWith(items.organization(), admin, ASSIGNEE);
        Person reader = person(items.organization(), admin, "read");
        Person stranger = workerWith(items.organization(), admin, ASSIGNEE);
        String ownerBoss = role(admin, "Owner boss", null);
        String namedBoss = role(admin, "Named boss", null);
        putInRole(admin, ownerManager, ownerBoss);
        putInRole(admin, namedManager, namedBoss);
        putInRole(admin, owner, role(admin, "Owners", ownerBoss));
        putInRole(admin, named, role(admin, "Named", namedBoss));
        share(admin, "PRIVATE", true);
        return new Crew(items, owner, named, ownerManager, namedManager, reader, stranger);
    }

    // ---- helpers ----

    private static String assigned(TestBrowser owner, String name, Person to) {
        Response created = owner.postJson(ITEM_RECORDS,
                "{\"fields\":{\"name__c\":\"" + name + "\",\"" + ASSIGNEE + "\":\"" + to.userId() + "\"}}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        return JsonPath.read(created.body(), "$.data.id");
    }

    private static String currentUser(String field) {
        return "{\"op\":\"IS_CURRENT_USER\",\"field\":\"" + field + "\",\"values\":[]}";
    }

    private static String policy(String name, String criterion, String level) {
        return "{\"object\":\"Item__c\",\"name\":\"" + name + "\",\"kind\":\"CRITERIA\",\"criterion\":" + criterion
                + ",\"targetType\":\"EVERYONE\",\"accessLevel\":\"" + level + "\"}";
    }

    private static String assignedPolicy(TestBrowser admin, String level) {
        return rule(admin, policy("assigned", currentUser(ASSIGNEE), level));
    }

    private static long version(TestBrowser browser, String id) {
        return currentVersion(browser, ITEM_RECORDS, id);
    }

    private static Response change(TestBrowser browser, String id, long version, String fieldsJson) {
        return patchIn(browser, ITEM_RECORDS, id, version, fieldsJson);
    }

    private static Response remove(TestBrowser browser, String id) {
        return browser.request("DELETE", ITEM_RECORDS + "/" + id, null);
    }

    private static Response restore(TestBrowser browser, String id) {
        return browser.postJson(ITEM_BIN + "/" + id + "/restore", "{}");
    }

    private static Response purge(TestBrowser browser, String id) {
        return browser.request("DELETE", ITEM_BIN + "/" + id, null);
    }

    private static Response explain(TestBrowser browser, String id, String userId) {
        return browser.postJson(ITEM_RECORDS + "/" + id + "/access-explanation", "{\"userId\":\"" + userId + "\"}");
    }

    private long counted(Crew crew, Person person) {
        TenantContext context = new TenantContext(crew.items().organization().id(),
                person.member().person().user().id(), person.member().membership());
        GroupResult grouped = contexts.call(context, () -> records.group("Item__c",
                new RecordGrouping(null, List.of(new Key("stage__c")), List.of(Total.count()), List.of(), 0, null)));
        return grouped.groups().stream().mapToLong(group -> Long.parseLong(group.totals().get(0))).sum();
    }

    private static void searchableName(Crew crew) {
        long version = fieldVersion(crew.admin(), "Item__c", "name__c");
        Response flagged = crew.admin().request("PUT", METADATA_OBJECTS + FIELDS + "/name__c",
                "{\"label\":\"name\",\"description\":\"\",\"searchable\":true,\"version\":" + version + "}");
        assertThat(flagged.status()).as(flagged.body()).isEqualTo(200);
    }

    private void settleSearch(Crew crew) {
        for (int round = 0; round < 40; round++) {
            backfill.workOn(crew.items().organization().id());
            List<String> states = JsonPath.read(crew.admin().get(ITEM_STATUS).body(), "$.data.search[*].state");
            if (states.stream().allMatch("COMPLETE"::equals)) {
                return;
            }
        }
        throw new AssertionError("search did not settle: " + crew.admin().get(ITEM_STATUS).body());
    }

    // ---- every way of reading agrees ----

    @Test
    void listQueryReadSearchAndTotalsGiveThePersonNamedExactlyWhatIsAssignedToThem() {
        Crew crew = crew();
        searchableName(crew);
        settleSearch(crew);
        String theirs = assigned(crew.owner().browser(), "alpha", crew.named());
        String other = assigned(crew.owner().browser(), "alpha", crew.stranger());
        assertThat(reads(crew.named().browser(), theirs)).as("nothing before the policy").isFalse();

        assignedPolicy(crew.admin(), "READ");

        Map<String, Person> sees = Map.of("owner", crew.owner(), "named", crew.named(), "owner's manager",
                crew.ownerManager());
        sees.forEach((who, person) -> {
            assertThat(listed(person.browser())).as(who).contains(theirs);
            assertThat(queried(person.browser())).as(who).contains(theirs);
            assertThat(reads(person.browser(), theirs)).as(who).isTrue();
        });
        assertThat(listed(crew.named().browser())).containsExactly(theirs);
        assertThat(queried(crew.named().browser())).containsExactly(theirs);
        assertThat(ids(crew.named().browser().postJson(ITEM_RECORDS + "/search", "{\"text\":\"alpha\"}")))
                .containsExactly(theirs);
        assertThat(counted(crew, crew.named())).isEqualTo(1);
        assertThat(reads(crew.named().browser(), other)).isFalse();
        // The person above the one who is named is not above the owner: a policy is not passed up the roles.
        for (Person none : List.of(crew.namedManager(), crew.reader())) {
            assertThat(listed(none.browser())).isEmpty();
            assertThat(reads(none.browser(), theirs)).isFalse();
            assertThat(counted(crew, none)).isZero();
        }
        assertThat(listed(crew.stranger().browser())).as("only what names them").containsExactly(other);
        Crew elsewhere = crew();
        assertThat(elsewhere.named().browser().get(ITEM_RECORDS + "/" + theirs).status()).isEqualTo(404);
        assertThat(listed(elsewhere.admin())).isEmpty();
    }

    // ---- the three kinds of access, with and without the right on the object ----

    @Test
    void readGivesNoChangeAndNoDelete() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        assignedPolicy(crew.admin(), "READ");

        assertThat(reads(crew.named().browser(), id)).isTrue();
        assertThat(change(crew.named().browser(), id, 0, "{\"name__c\":\"x\"}").status()).isEqualTo(403);
        assertThat(remove(crew.named().browser(), id).status()).isEqualTo(403);
    }

    @Test
    void readAndChangeGivesChangeButNoDelete() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        assignedPolicy(crew.admin(), "READ_WRITE");

        Response changed = change(crew.named().browser(), id, 0, "{\"name__c\":\"x\"}");

        assertThat(changed.status()).as(changed.body()).isEqualTo(200);
        assertThat(remove(crew.named().browser(), id).status()).isEqualTo(403);
    }

    @Test
    void deleteGivesTheRecycleBinAndRestoreButNeverRemovalForGood() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        assignedPolicy(crew.admin(), "READ_WRITE_DELETE");

        Response removed = remove(crew.named().browser(), id);
        assertThat(removed.status()).as(removed.body()).isEqualTo(204);
        assertThat(JsonPath.<List<String>>read(crew.named().browser().get(ITEM_BIN).body(), "$.data[*].id"))
                .contains(id);
        assertThat(purge(crew.named().browser(), id).status()).isEqualTo(403);
        Response restored = restore(crew.named().browser(), id);
        assertThat(restored.status()).as(restored.body()).isEqualTo(200);
    }

    @Test
    void aPolicyNeverGivesMoreThanTheAccessPoliciesAllow() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.reader());
        assignedPolicy(crew.admin(), "READ_WRITE_DELETE");

        assertThat(reads(crew.reader().browser(), id)).isTrue();
        assertThat(change(crew.reader().browser(), id, 0, "{\"name__c\":\"x\"}").status()).isEqualTo(403);
        assertThat(remove(crew.reader().browser(), id).status()).isEqualTo(403);
    }

    @Test
    void theHigherAccessWinsWhicheverPolicyWasMadeOrChangedLast() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        rule(crew.admin(), policy("may delete", currentUser(ASSIGNEE), "READ_WRITE_DELETE"));
        rule(crew.admin(), policy("may read", currentUser(ASSIGNEE), "READ"));

        Response removed = remove(crew.named().browser(), id);

        assertThat(removed.status()).as(removed.body()).isEqualTo(204);
    }

    // ---- what being named never gives ----

    @Test
    void thePersonNamedMayNeverChangeTheOwnerOrShareWhateverTheAccess() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        assignedPolicy(crew.admin(), "READ_WRITE_DELETE");

        Response owner = crew.named().browser().postJson(ITEM_RECORDS + "/" + id + "/owner",
                "{\"ownerId\":\"" + crew.named().userId() + "\",\"version\":0}");
        Response share = crew.named().browser().request("PUT", ITEM_RECORDS + "/" + id + "/shares",
                "{\"granteeType\":\"USER\",\"granteeId\":\"" + crew.stranger().userId()
                        + "\",\"accessLevel\":\"READ\"}");
        Response page = crew.named().browser().get(ITEMS + "/record-page?recordId=" + id);

        assertThat(owner.status()).as(owner.body()).isEqualTo(403);
        assertThat(share.status()).as(share.body()).isEqualTo(403);
        assertThat(JsonPath.<List<String>>read(page.body(), "$.data.actions[*].action")).doesNotContain("SHARE");
    }

    @Test
    void aShareByHandNeverGivesDeleteAndCannotBeGivenThatLevel() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        String shares = ITEM_RECORDS + "/" + id + "/shares";
        String to = "{\"granteeType\":\"USER\",\"granteeId\":\"" + crew.stranger().userId() + "\",\"accessLevel\":";

        Response tooMuch = crew.owner().browser().request("PUT", shares, to + "\"READ_WRITE_DELETE\"}");
        Response shared = crew.owner().browser().request("PUT", shares, to + "\"READ_WRITE\"}");

        assertThat(tooMuch.status()).as(tooMuch.body()).isEqualTo(400);
        assertThat(shared.status()).as(shared.body()).isEqualTo(200);
        assertThat(remove(crew.stranger().browser(), id).status()).isEqualTo(403);
    }

    // ---- when the field changes ----

    @Test
    void reassigningMovesTheAccessAtTheNextQuestion() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        assignedPolicy(crew.admin(), "READ_WRITE");

        Response moved = change(crew.owner().browser(), id, 0,
                "{\"" + ASSIGNEE + "\":\"" + crew.stranger().userId() + "\"}");

        assertThat(moved.status()).as(moved.body()).isEqualTo(200);
        assertThat(reads(crew.named().browser(), id)).isFalse();
        assertThat(reads(crew.stranger().browser(), id)).isTrue();
    }

    @Test
    void aPersonMaySaveAChangeThatEndsTheirOwnAccess() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        assignedPolicy(crew.admin(), "READ_WRITE");

        Response saved = change(crew.named().browser(), id, 0, "{\"" + ASSIGNEE + "\":null}");

        assertThat(saved.status()).as(saved.body()).isEqualTo(200);
        assertThat(reads(crew.named().browser(), id)).isFalse();
    }

    @Test
    void aConditionMayCombineTheCurrentUserWithAnotherField() {
        Crew crew = crew();
        String open = assigned(crew.owner().browser(), "open", crew.named());
        String closed = assigned(crew.owner().browser(), "closed", crew.named());
        change(crew.owner().browser(), open, 0, "{\"stage__c\":\"a\"}");
        change(crew.owner().browser(), closed, 0, "{\"stage__c\":\"c\"}");

        rule(crew.admin(), policy("open ones", "{\"op\":\"AND\",\"items\":[" + currentUser(ASSIGNEE)
                + ",{\"op\":\"IN\",\"field\":\"stage__c\",\"values\":[\"a\",\"b\"]}]}", "READ"));

        assertThat(listed(crew.named().browser())).containsExactly(open);
    }

    // ---- the administrator's side ----

    @Test
    void theCurrentUserIsComparedOnlyWithALinkToAUserAndTakesNoValue() {
        Crew crew = crew();

        Response onText = crew.admin().postJson(SHARING + "/rules", policy("a", currentUser("stage__c"), "READ"));
        Response withValue = crew.admin().postJson(SHARING + "/rules", policy("b", "{\"op\":\"IS_CURRENT_USER\","
                + "\"field\":\"" + ASSIGNEE + "\",\"values\":[\"" + crew.named().userId() + "\"]}", "READ"));
        Response everyoneWithTarget = crew.admin().postJson(SHARING + "/rules", "{\"object\":\"Item__c\","
                + "\"name\":\"c\",\"kind\":\"CRITERIA\",\"criterion\":" + currentUser(ASSIGNEE)
                + ",\"targetType\":\"EVERYONE\",\"targetId\":\"" + missing() + "\",\"accessLevel\":\"READ\"}");

        for (Response refused : List.of(onText, withValue, everyoneWithTarget)) {
            assertThat(refused.status()).as(refused.body()).isEqualTo(400);
        }
        assertThat(withValue.body()).doesNotContain(crew.named().userId());
    }

    @Test
    void aFieldAPolicyTestsKeepsItsIndexAndCannotBeRemovedUntilThePolicyIsGone() {
        Crew crew = crew();
        String policy = assignedPolicy(crew.admin(), "READ");
        String path = METADATA_OBJECTS + FIELDS + "/" + ASSIGNEE;
        String settings = "\"settings\":{\"targetObject\":\"User\"},\"version\":";

        Response unindexed = crew.admin().request("PUT", path, "{\"label\":\"assignee\",\"description\":\"\","
                + "\"indexed\":false," + settings + fieldVersion(crew.admin(), "Item__c", ASSIGNEE) + "}");
        Response removed = crew.admin().request("DELETE", path, null);

        assertThat(unindexed.status()).as(unindexed.body()).isIn(400, 409);
        assertThat(unindexed.body()).contains("must stay indexed");
        assertThat(removed.status()).as(removed.body()).isIn(400, 409);
        assertThat(crew.admin().request("DELETE", SHARING + "/rules/" + policy, null).status()).isEqualTo(204);
        Response afterwards = crew.admin().request("PUT", path, "{\"label\":\"assignee\",\"description\":\"\","
                + "\"indexed\":false," + settings + fieldVersion(crew.admin(), "Item__c", ASSIGNEE) + "}");
        assertThat(afterwards.status()).as(afterwards.body()).isEqualTo(200);
    }

    // ---- managers who may change ----

    @Test
    void managersReadOnlyUnlessTheSettingSaysReadAndChangeAndNeverDelete() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        TestBrowser manager = crew.ownerManager().browser();
        assertThat(change(manager, id, 0, "{\"name__c\":\"x\"}").status()).isEqualTo(403);

        for (String byDefault : List.of("PRIVATE", "PUBLIC_READ")) {
            Response current = crew.admin().get(SHARING + "/objects/Item__c");
            Response set = crew.admin().request("PUT", SHARING + "/objects/Item__c", "{\"defaultAccess\":\""
                    + byDefault + "\",\"grantViaHierarchy\":true,\"hierarchyAccess\":\"READ_WRITE\",\"version\":"
                    + JsonPath.<Number>read(current.body(), "$.data.version") + "}");
            assertThat(set.status()).as(set.body()).isEqualTo(200);

            Response changed = change(manager, id, version(manager, id), "{\"name__c\":\"" + byDefault + "\"}");

            assertThat(changed.status()).as(byDefault + " " + changed.body()).isEqualTo(200);
            assertThat(remove(manager, id).status()).as(byDefault).isEqualTo(403);
        }
    }

    // ---- the explanation ----

    @Test
    void theExplanationAgreesWithWhatEachPersonCanReallyDo() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        assignedPolicy(crew.admin(), "READ_WRITE_DELETE");
        Response shared = crew.owner().browser().request("PUT", ITEM_RECORDS + "/" + id + "/shares",
                "{\"granteeType\":\"USER\",\"granteeId\":\"" + crew.namedManager().userId()
                        + "\",\"accessLevel\":\"READ\"}");
        assertThat(shared.status()).as(shared.body()).isEqualTo(200);
        List<Person> people = List.of(crew.owner(), crew.named(), crew.ownerManager(), crew.namedManager(),
                crew.reader(), crew.stranger());

        for (Person person : people) {
            Response answer = explain(crew.admin(), id, person.userId());
            assertThat(answer.status()).as(answer.body()).isEqualTo(200);
            boolean read = JsonPath.read(answer.body(), "$.data.result.read");
            boolean change = JsonPath.read(answer.body(), "$.data.result.change");
            boolean delete = JsonPath.read(answer.body(), "$.data.result.delete");

            assertThat(read).isEqualTo(reads(person.browser(), id));
            if (!read) {
                continue;
            }
            Response changed = change(person.browser(), id, version(crew.admin(), id), "{\"stage__c\":\"a\"}");
            assertThat(changed.status() == 200).as(changed.body()).isEqualTo(change);
            Response removed = remove(person.browser(), id);
            assertThat(removed.status() == 204).as(removed.body()).isEqualTo(delete);
            if (delete) {
                assertThat(restore(crew.admin(), id).status()).isEqualTo(200);
            }
        }
    }

    @Test
    void theExplanationNamesEachReasonAndIsForThoseWhoMayManageSharing() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        assignedPolicy(crew.admin(), "READ_WRITE");

        Response answer = explain(crew.admin(), id, crew.named().userId());

        assertThat(answer.status()).as(answer.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(answer.body(),
                "$.data.reasons[?(@.status=='APPLIES')].name")).containsExactly("assigned");
        assertThat(JsonPath.<List<String>>read(answer.body(), "$.data.reasons[*].kind"))
                .contains("MODIFY_ALL", "VIEW_ALL", "DEFAULT", "OWNER", "HIERARCHY", "POLICY", "SHARE");
        assertThat(explain(crew.owner().browser(), id, crew.named().userId()).status()).isEqualTo(403);
        assertThat(explain(crew.stranger().browser(), id, crew.named().userId()).status()).isEqualTo(404);
        Crew elsewhere = crew();
        assertThat(explain(elsewhere.admin(), id, crew.named().userId()).status()).isEqualTo(404);
        Response outsider = explain(crew.admin(), id, elsewhere.named().userId());
        assertThat(outsider.status()).as(outsider.body()).isEqualTo(400);
        assertThat(outsider.body()).doesNotContain(elsewhere.named().userId());
        String[] forged = {"X-Tenant-Id", crew.items().organization().id().value().toString()};
        assertThat(elsewhere.admin().request("POST", ITEM_RECORDS + "/" + id + "/access-explanation",
                "{\"userId\":\"" + crew.named().userId() + "\"}", forged).status()).isEqualTo(404);
        TestBrowser nobody = new TestBrowser(port, crew.items().organization().host());
        assertThat(explain(nobody, id, crew.named().userId()).status()).isEqualTo(401);
    }

    // ---- a stored rule this release cannot read ----

    @Test
    void aStoredComparisonThatIsNotKnownGivesNothingAndBreaksNoList() {
        Crew crew = crew();
        String id = assigned(crew.owner().browser(), "alpha", crew.named());
        String policy = assignedPolicy(crew.admin(), "READ_WRITE_DELETE");
        assertThat(reads(crew.named().browser(), id)).isTrue();

        // The same thing a release that does not know IS_CURRENT_USER meets after a rollback.
        owner("update sharing_rule set criterion = cast(? as jsonb), version = version + 1 where id = ? returning id",
                "{\"op\":\"SOMETHING_NEWER\",\"field\":\"" + ASSIGNEE + "\",\"values\":[]}", UUID.fromString(policy));

        assertThat(reads(crew.named().browser(), id)).isFalse();
        assertThat(listed(crew.named().browser())).isEmpty();
        assertThat(listed(crew.owner().browser())).contains(id);
    }
}
