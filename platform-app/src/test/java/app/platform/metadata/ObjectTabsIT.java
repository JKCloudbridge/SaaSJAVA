package app.platform.metadata;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A tab that opens the list of one object (CP1, ADR-0323) through the real application: what may be made and changed,
 * what the menu answers, that the object it opens cannot be removed, that a record page refuses it, and that a change
 * set and its rollback carry it.
 */
@PlatformIntegrationTest
class ObjectTabsIT extends DefinitionsSupport {

    private static final String TABS = "/api/v1/metadata/tabs";

    private static String objectTab(String object) {
        return "{\"kind\":\"OBJECT\",\"object\":\"" + object + "\"}";
    }

    private static Response createObjectTab(TestBrowser admin, String name, String object) {
        return admin.postJson(TABS, layoutRequest(name, objectTab(object)));
    }

    private static String tabItem(String tab) {
        return "{\"type\":\"TAB\",\"tab\":\"" + tab + "__c\"}";
    }

    private static String all(String items) {
        return applicationDefinition("[]", items);
    }

    private static List<String> labels(Response mine) {
        return JsonPath.read(mine.body(), "$.data[0].items[*].label");
    }

    // ---- making and changing ----

    @Test
    void anObjectTabRoundTripsAndItsKindNeverChanges() {
        TestBrowser admin = adminWithDealAndContact();

        Response made = createObjectTab(admin, "Deals", "Deal__c");
        Response changeKind = admin.request("PUT", TABS + "/Deals__c",
                layoutUpdate("Deals", "{\"kind\":\"CUSTOM\",\"customPage\":\"X__c\"}", versionOf(made)));
        Response relabel = admin.request("PUT", TABS + "/Deals__c",
                layoutUpdate("Pipeline", objectTab("Deal__c"), versionOf(made)));

        assertThat(made.status()).as(made.body()).isEqualTo(201);
        assertThat(definitionOf(made)).isEqualTo(JsonPath.parse(objectTab("Deal__c")).json());
        assertThat(changeKind.status()).isEqualTo(400);
        assertThat(places(changeKind)).containsExactly("definition.kind");
        assertThat(relabel.status()).as(relabel.body()).isEqualTo(200);
    }

    @Test
    void anObjectTabNeedsAnObjectThatExistsAndTheObjectCannotBeRemovedWhileItIsUsed() {
        TestBrowser admin = adminWithDealAndContact();

        Response ghost = createObjectTab(admin, "Ghost", "Nothing__c");
        Response made = createObjectTab(admin, "Contacts", "Contact__c");
        Response removeObject = admin.request("DELETE", OBJECTS + "/Contact__c", null);

        assertThat(ghost.status()).isEqualTo(409);
        assertThat(json(ghost, "$.error.message")).contains("tab Ghost__c opens object Nothing__c, which does not "
                + "exist");
        assertThat(made.status()).as(made.body()).isEqualTo(201);
        assertThat(removeObject.status()).isEqualTo(409);
        assertThat(json(removeObject, "$.error.message")).contains("tab Contacts__c opens object Contact__c");
        assertThat(admin.request("DELETE", TABS + "/Contacts__c", null).status()).isEqualTo(204);
        assertThat(admin.request("DELETE", OBJECTS + "/Contact__c", null).status()).isEqualTo(204);
    }

    @Test
    void aRecordPageRefusesAnObjectTab() {
        TestBrowser admin = adminWithDealAndContact();
        layoutExists(admin, "Deal__c", "DealLayout", DEAL_LAYOUT_TWO);
        assertThat(createObjectTab(admin, "Contacts", "Contact__c").status()).isEqualTo(201);

        Response page = createRecordPage(admin, "Deal__c", "Overview", "{\"layout\":\"DealLayout__c\","
                + "\"components\":[{\"key\":\"more\",\"type\":\"TABS\",\"tabs\":[{\"label\":\"More\",\"components\":["
                + "{\"key\":\"contacts\",\"type\":\"TAB\",\"tab\":\"Contacts__c\"}]}]}]}");

        assertThat(page.status()).as(page.body()).isEqualTo(409);
        assertThat(json(page, "$.error.message")).contains("shows the tab Contacts__c, which opens an object");
    }

    // ---- the menu ----

    @Test
    void theMenuAnswersAnObjectTabAsAnOrdinaryObjectEntryOnce() {
        Organization organization = organization();
        TestBrowser admin = adminWithDealAndContact(organization);
        assertThat(createObjectTab(admin, "Deals", "Deal__c").status()).isEqualTo(201);
        assertThat(createObjectTab(admin, "Contacts", "Contact__c").status()).isEqualTo(201);
        createApplication(admin, "Tabs", all("[" + tabItem("Deals") + "," + tabItem("Contacts") + ","
                + "{\"type\":\"OBJECT\",\"object\":\"Contact__c\"}]"));

        Response mine = admin.get(MY_APPLICATIONS);

        assertThat(labels(mine)).as("the direct entry wins; the object tab of it is left out")
                .containsExactly("Deals", "Contacts");
        assertThat(JsonPath.<List<String>>read(mine.body(), "$.data[0].items[*].type"))
                .containsExactly("OBJECT", "OBJECT");
        assertThat(JsonPath.<List<String>>read(mine.body(), "$.data[0].items[*].objectApiName"))
                .containsExactly("Deal__c", "Contact__c");
    }

    @Test
    void aMemberWhoMayNotReadTheObjectAndAnotherOrganizationSeeNothingOfTheTab() {
        Organization organization = organization();
        TestBrowser admin = adminWithDealAndContact(organization);
        assertThat(createObjectTab(admin, "Deals", "Deal__c").status()).isEqualTo(201);
        assertThat(createObjectTab(admin, "Contacts", "Contact__c").status()).isEqualTo(201);
        createApplication(admin, "Mixed", all("[" + tabItem("Deals") + "," + tabItem("Contacts") + "]"));
        Holder reader = holderOf(organization, admin);
        allowReading(admin, reader.profileId(), "Deal__c");
        TestBrowser other = adminOf(organization());

        Response mine = as(organization, reader.member()).get(MY_APPLICATIONS);

        assertThat(labels(mine)).containsExactly("Deals");
        assertThat(mine.body()).doesNotContain("Contact__c");
        assertThat(JsonPath.<List<String>>read(other.get(TABS).body(), "$.data[*].apiName")).isEmpty();
        assertThat(other.get(TABS + "/Deals__c").status()).isEqualTo(404);
    }

    // ---- the lifecycle ----

    @Test
    void aSetWithAnObjectTabIsPublishedAndRolledBack() {
        TestBrowser admin = adminWithDealAndContact();
        String set = createSet(admin, "Object tab");
        for (String change : List.of(
                change("CREATE_TAB", "", null, "createTab", layoutRequest("Deals", objectTab("Deal__c"))),
                change("CREATE_APPLICATION", "", null, "createApplication", layoutRequest("Sales",
                        all("[" + tabItem("Deals") + "]"))))) {
            Response added = addChange(admin, set, change);
            assertThat(added.status()).as(added.body()).isEqualTo(201);
        }

        assertThat(publish(admin, set).status()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(admin.get(TABS).body(), "$.data[*].apiName"))
                .containsExactly("Deals__c");
        Response rolledBack = admin.postJson(RELEASES + "/latest/rollback", "{}");

        assertThat(rolledBack.status()).as(rolledBack.body()).isEqualTo(200);
        assertThat(JsonPath.<List<String>>read(admin.get(TABS).body(), "$.data[*].apiName")).isEmpty();
    }
}
