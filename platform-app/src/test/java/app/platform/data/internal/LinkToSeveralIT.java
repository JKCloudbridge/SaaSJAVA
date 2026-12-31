package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A link that can point to several kinds of record (ADR-0326): setting it up, writing it, what a member who may not
 * read one of the kinds sees and may do, how it is named and searched, and how "the records that point here" is
 * answered from the table of pointers.
 */
@PlatformIntegrationTest
class LinkToSeveralIT extends RecordSecuritySupport {

    private static final String MISSING = "The linked record does not exist.";
    private static final String ALPHAS = "/api/v1/objects/Alpha__c/records";
    private static final String BETAS = "/api/v1/objects/Beta__c/records";
    private static final String GAMMAS = "/api/v1/objects/Gamma__c/records";
    private static final String WHAT = METADATA_OBJECTS + "/Item__c/fields/what__c";
    private static final String LOOKUP = ITEMS + "/lookups/what__c";

    private record Setup(Items items, String alpha, String beta, String gamma) {
    }

    /** {@code Item__c.what__c} points to an Alpha or a Beta; Gamma is another object it does not point to. */
    private Setup setup() {
        Items items = items();
        TestBrowser admin = items.admin();
        for (String name : List.of("Alpha", "Beta", "Gamma")) {
            makeObject(admin, name, name + "s");
            Response field = admin.postJson(METADATA_OBJECTS + "/" + name + "__c/fields",
                    "{\"name\":\"name\",\"label\":\"name\",\"type\":\"TEXT\"}");
            assertThat(field.status()).as(field.body()).isEqualTo(201);
        }
        Response link = admin.postJson(METADATA_OBJECTS + "/Item__c/fields",
                "{\"name\":\"what\",\"label\":\"what\",\"type\":\"LOOKUP\","
                + "\"settings\":{\"targetObjects\":[\"Alpha__c\",\"Beta__c\"]}}");
        assertThat(link.status()).as(link.body()).isEqualTo(201);
        return new Setup(items, named(admin, ALPHAS, "First alpha"), named(admin, BETAS, "Secret beta"),
                named(admin, GAMMAS, "Some gamma"));
    }

    private static String named(TestBrowser browser, String records, String name) {
        Response created = browser.postJson(records, "{\"fields\":{\"name__c\":\"" + name + "\"}}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        return idOf(created);
    }

    private static Response linked(TestBrowser browser, String target) {
        return browser.postJson(ITEM_RECORDS,
                "{\"fields\":{\"name__c\":\"linked\",\"what__c\":\"" + target + "\"}}");
    }

    private static Response change(TestBrowser admin, String settings) {
        long version = fieldVersion(admin, "Item__c", "what__c");
        return admin.request("PUT", METADATA_OBJECTS + "/Item__c/fields/what__c",
                "{\"label\":\"what\",\"description\":\"\",\"settings\":" + settings + ",\"version\":" + version + "}");
    }

    private static Response labels(TestBrowser browser, String... ids) {
        return browser.postJson(LOOKUP + "/labels", "{\"ids\":[" + String.join(",",
                java.util.Arrays.stream(ids).map(id -> "\"" + id + "\"").toList()) + "]}");
    }

    private static List<String> pointingAt(TestBrowser browser, String target) {
        Response page = browser.postJson(ITEM_QUERY,
                "{\"filter\":{\"op\":\"EQ\",\"field\":\"what__c\",\"values\":[\"" + target + "\"]}}");
        assertThat(page.status()).as(page.body()).isEqualTo(200);
        return JsonPath.read(page.body(), "$.data[*].record.id");
    }

    /** A member who works with items and may read Alpha, not Beta. */
    private TestBrowser alphaOnly(Items items) {
        Holder holder = holderWithMatrix(items.organization(), items.admin(), "{\"objects\":["
                + "{\"key\":\"Item__c\",\"actions\":[\"read\",\"create\",\"update\"]},"
                + "{\"key\":\"Alpha__c\",\"actions\":[\"read\"]}],\"fields\":["
                + "{\"key\":\"Item__c.name__c\",\"actions\":[\"edit\"]},"
                + "{\"key\":\"Item__c.what__c\",\"actions\":[\"edit\"]},"
                + "{\"key\":\"Alpha__c.name__c\",\"actions\":[\"read\"]}]}");
        return as(items.organization(), holder.member());
    }

    @Test
    void objectsCanBeAddedLaterButNotTakenAwayAndTheFieldCannotBeUniqueOrPointToPeople() {
        Setup setup = setup();
        TestBrowser admin = setup.items().admin();

        Response removed = change(admin, "{\"targetObjects\":[\"Alpha__c\"]}");
        Response people = change(admin, "{\"targetObjects\":[\"Alpha__c\",\"Beta__c\",\"User\"]}");
        Response added = change(admin, "{\"targetObjects\":[\"Alpha__c\",\"Beta__c\",\"Gamma__c\"]}");

        assertThat(removed.status()).as(removed.body()).isEqualTo(400);
        assertThat(people.status()).as(people.body()).isEqualTo(400);
        assertThat(added.status()).as(added.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(added.body(), "$.data.settings.targetObjects"))
                .containsExactly("Alpha__c", "Beta__c", "Gamma__c");
        assertThat(linked(admin, setup.gamma()).status()).as("the added kind is accepted").isEqualTo(201);
    }

    @Test
    void aLinkIsAcceptedToARecordOfOneOfTheObjectsOnly() {
        Setup setup = setup();
        TestBrowser admin = setup.items().admin();

        assertThat(linked(admin, setup.alpha()).status()).isEqualTo(201);
        assertThat(linked(admin, setup.beta()).status()).isEqualTo(201);
        Response other = linked(admin, setup.gamma());
        Response nothing = linked(admin, missing());

        assertThat(other.status()).as(other.body()).isEqualTo(400);
        assertThat(problemAt(other, "what__c")).isEqualTo(MISSING).isEqualTo(problemAt(nothing, "what__c"));
    }

    @Test
    void aMemberWhoMayNotReadOneObjectLearnsNothingOfItsRecordsAndCanStillSaveTheRest() {
        Setup setup = setup();
        TestBrowser admin = setup.items().admin();
        String item = idOf(linked(admin, setup.beta()));
        TestBrowser member = alphaOnly(setup.items());

        Response form = member.get(ITEMS + "/form");
        Response names = labels(member, setup.alpha(), setup.beta());
        Response search = member.postJson(LOOKUP + "/options", "{\"targetObject\":\"Beta__c\"}");
        Response link = linked(member, setup.beta());
        Response rest = member.request("PATCH", ITEM_RECORDS + "/" + item,
                "{\"version\":0,\"fields\":{\"name__c\":\"renamed\"}}");

        assertThat(form.status()).as(form.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(form.body(),
                "$.data.fields[?(@.apiName=='what__c')].targets[*].object")).containsExactly("Alpha__c");
        assertThat(JsonPath.<Map<String, String>>read(names.body(), "$.data.labels"))
                .containsOnlyKeys(setup.alpha());
        assertThat(JsonPath.<Map<String, Object>>read(names.body(), "$.data.links"))
                .containsOnlyKeys(setup.alpha());
        assertThat(names.body()).doesNotContain("Secret beta").doesNotContain("Beta__c");
        assertThat(JsonPath.<List<Object>>read(search.body(), "$.data")).isEmpty();
        assertThat(link.status()).isEqualTo(400);
        assertThat(problemAt(link, "what__c")).isEqualTo(MISSING);
        assertThat(rest.status()).as(rest.body()).isEqualTo(200);
        assertThat(fieldsOf(admin.get(ITEM_RECORDS + "/" + item)).get("what__c")).isEqualTo(setup.beta());
    }

    @Test
    void namesSayWhichObjectARecordIsOfAndTheSearchIsOfOneKindAtATime() {
        Setup setup = setup();
        TestBrowser admin = setup.items().admin();

        Response names = labels(admin, setup.alpha(), setup.beta(), setup.gamma());
        Response betas = admin.postJson(LOOKUP + "/options", "{\"targetObject\":\"Beta__c\"}");
        Response first = admin.postJson(LOOKUP + "/options", "{}");
        Response gamma = admin.postJson(LOOKUP + "/options", "{\"targetObject\":\"Gamma__c\"}");

        assertThat(JsonPath.<Map<String, String>>read(names.body(), "$.data.labels"))
                .containsOnly(Map.entry(setup.alpha(), "First alpha"), Map.entry(setup.beta(), "Secret beta"));
        assertThat(JsonPath.<String>read(names.body(), "$.data.links['" + setup.beta() + "'].object"))
                .isEqualTo("Beta__c");
        assertThat(JsonPath.<List<String>>read(betas.body(), "$.data[*].label")).containsExactly("Secret beta");
        assertThat(JsonPath.<List<String>>read(first.body(), "$.data[*].label")).containsExactly("First alpha");
        assertThat(gamma.status()).as("not a kind of this link").isEqualTo(400);
    }

    @Test
    void theRecordsThatPointHereAreFoundBeforeAndAfterThePointersAreNotedAndFollowTheRecords() {
        Setup setup = setup();
        TestBrowser admin = setup.items().admin();
        String toAlpha = idOf(linked(admin, setup.alpha()));
        String toBeta = idOf(linked(admin, setup.beta()));

        assertThat(pointingAt(admin, setup.alpha())).containsExactly(toAlpha);
        backfill.workOn(setup.items().organization().id());
        assertThat(pointingAt(admin, setup.alpha())).containsExactly(toAlpha);
        assertThat(pointingAt(admin, setup.beta())).containsExactly(toBeta);
        assertThat(pointingAt(admin, missing())).isEmpty();

        Response gone = admin.request("DELETE", BETAS + "/" + setup.beta(), null);
        assertThat(gone.status()).as(gone.body()).isIn(200, 204);
        assertThat(pointingAt(admin, setup.beta())).isEmpty();
        assertThat(fieldsOf(admin.get(ITEM_RECORDS + "/" + toBeta))).doesNotContainKey("what__c");
    }

    @Test
    void theLinkedObjectHasTheListOfWhatPointsToIt() {
        Setup setup = setup();
        TestBrowser admin = setup.items().admin();

        for (String object : List.of("Alpha__c", "Beta__c")) {
            Response relationships = admin.get(METADATA_OBJECTS + "/" + object + "/relationships");
            assertThat(relationships.status()).as(relationships.body()).isEqualTo(200);
            assertThat(JsonPath.<List<String>>read(relationships.body(), "$.data.children[*].field"))
                    .as(object).containsExactly("what__c");
        }
    }

    @Test
    void aContactIsNamedByFirstAndLastNameAndFoundByEitherInAnyCase() {
        Items items = items();
        TestBrowser admin = items.admin();
        Response link = admin.postJson(METADATA_OBJECTS + "/Item__c/fields",
                "{\"name\":\"who\",\"label\":\"who\",\"type\":\"LOOKUP\","
                + "\"settings\":{\"targetObject\":\"Contact\"}}");
        assertThat(link.status()).as(link.body()).isEqualTo(201);
        Response created = admin.postJson("/api/v1/objects/Contact/records",
                "{\"fields\":{\"firstName\":\"Given\",\"lastName\":\"Family\"}}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String contact = idOf(created);
        String lookup = ITEMS + "/lookups/who__c";

        Response names = admin.postJson(lookup + "/labels", "{\"ids\":[\"" + contact + "\"]}");

        assertThat(JsonPath.<Map<String, String>>read(names.body(), "$.data.labels"))
                .containsOnly(Map.entry(contact, "Given Family"));
        for (String typed : List.of("Given", "family", "given FAMILY", "amil")) {
            Response found = admin.postJson(lookup + "/options", "{\"text\":\"" + typed + "\"}");
            assertThat(JsonPath.<List<String>>read(found.body(), "$.data[*].label")).as(typed)
                    .containsExactly("Given Family");
        }
    }
}
