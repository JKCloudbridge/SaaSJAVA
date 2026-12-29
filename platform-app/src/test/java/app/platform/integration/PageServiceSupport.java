package app.platform.integration;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.identity.Users;
import app.platform.licensing.Plans;
import app.platform.licensing.Subscriptions;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp;
import app.platform.testsupport.TestHttp.BytesResponse;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations;
import app.platform.testsupport.TestOrganizations.Organization;
import app.platform.testsupport.TestPlatform;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * What the tests of the page service share (CP1): an organization on a plan that has the feature {@code integrations},
 * a custom page that a member may open, the short ways to register, test and switch on the service through the real
 * management API, to get the token of a script for a page and to make the one call with it, the way a page does.
 * Names and addresses are generic: the service is a small web service the test starts on this machine.
 */
abstract class PageServiceSupport {

    protected static final String SERVICE = "/api/v1/page-service";
    protected static final String CALLS = SERVICE + "/calls";
    protected static final String TOKENS = "/api/v1/embedded-tokens";
    private static final String ASSETS = "/api/v1/metadata/custom-page-assets";
    private static final String PAGES = "/api/v1/metadata/custom-pages";
    private static final String TABS = "/api/v1/metadata/tabs";
    private static final String APPLICATIONS = "/api/v1/metadata/applications";
    protected static final String SCRIPT = "platform.ready.then(function () { document.body.textContent = 'hello'; });";

    @LocalServerPort
    protected int serverPort;

    @Autowired
    protected Users users;

    @Autowired
    private Plans plans;

    @Autowired
    private Subscriptions subscriptions;

    /** What registering the service answered: its signing secret, shown this once. */
    protected record Live(String secret) {

        /** Prints nothing: the secret must never reach a log. */
        @Override
        public String toString() {
            return "Live[redacted]";
        }
    }

    /** An organization on a plan that has the feature {@code integrations}. */
    protected Organization organization() {
        Organization organization = TestOrganizations.create(users);
        TestPlatform.subscribe(plans, subscriptions, organization.id(), 8, 3, "integrations");
        return organization;
    }

    protected TestBrowser adminOf(Organization organization) {
        return TestOrganizations.signedIn(serverPort, organization.host(), organization.admin().person());
    }

    /** A custom page and a tab that shows it in an application every member sees; returns the page's API name. */
    protected String page(TestBrowser admin, String name) {
        BytesResponse asset = admin.bytes("POST", ASSETS, SCRIPT.getBytes(StandardCharsets.UTF_8), "Content-Type",
                "text/javascript");
        assertThat(asset.status()).isIn(200, 201);
        String text = new String(asset.body(), StandardCharsets.UTF_8);
        String definition = "{\"frontend\":{\"assetId\":\"" + JsonPath.read(text, "$.data.id") + "\",\"sha256\":\""
                + JsonPath.read(text, "$.data.sha256") + "\",\"size\":" + JsonPath.<Number>read(text, "$.data.size")
                + "}}";
        assertThat(admin.postJson(PAGES, request(name, definition)).status()).isEqualTo(201);
        Response tab = admin.postJson(TABS, request(name + "Tab", "{\"kind\":\"CUSTOM\",\"customPage\":\"" + name
                + "__c\"}"));
        assertThat(tab.status()).as(tab.body()).isEqualTo(201);
        Response application = admin.postJson(APPLICATIONS, request(name + "App", "{\"iconKey\":\"briefcase\","
                + "\"profiles\":[],\"items\":[{\"type\":\"TAB\",\"tab\":\"" + name + "Tab__c\"}]}"));
        assertThat(application.status()).as(application.body()).isEqualTo(201);
        return name + "__c";
    }

    private static String request(String name, String definition) {
        return "{\"name\":\"" + name + "\",\"label\":\"" + name + "\",\"description\":\"\",\"definition\":"
                + definition + "}";
    }

    /** The token of a script for a page, issued to the person behind the browser. */
    protected static String tokenFor(TestBrowser browser, String page) {
        Response issued = browser.postJson(TOKENS, "{\"customPage\":\"" + page + "\"}");
        assertThat(issued.status()).as(issued.body()).isEqualTo(201);
        return JsonPath.read(issued.body(), "$.data.token");
    }

    /** Registers the service at the address, tests it and switches it on; the test's own call is forgotten. */
    protected Live live(TestBrowser admin, PageServiceReceiver receiver) {
        Response created = admin.postJson(SERVICE, "{\"address\":\"" + receiver.address("/service") + "\","
                + "\"version\":0}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String secret = JsonPath.read(created.body(), "$.data.secret");
        Response tested = admin.postJson(SERVICE + "/test", "{}");
        assertThat(tested.status()).as(tested.body()).isEqualTo(200);
        assertThat(JsonPath.<Boolean>read(tested.body(), "$.data.passed")).as(tested.body()).isTrue();
        Response on = admin.postJson(SERVICE + "/enable", "{\"version\":" + version(admin) + "}");
        assertThat(on.status()).as(on.body()).isEqualTo(200);
        receiver.clear();
        return new Live(secret);
    }

    protected static long version(TestBrowser admin) {
        return JsonPath.<Number>read(admin.get(SERVICE).body(), "$.data.version").longValue();
    }

    /** A call as a page makes it: the token of its script and a body. */
    protected Response call(Organization organization, String token, String body) {
        return new TestHttp(serverPort).request("POST", CALLS, body, "Host", organization.host(), "Authorization",
                "Bearer " + token, "Content-Type", "application/json");
    }

    protected Response call(Organization organization, String token, String path, String inputJson) {
        return call(organization, token, "{\"path\":\"" + path + "\",\"input\":" + inputJson + "}");
    }

    /** Any request with the token of a script. */
    protected Response bearer(Organization organization, String token, String method, String path, String body) {
        return new TestHttp(serverPort).request(method, path, body, "Host", organization.host(), "Authorization",
                "Bearer " + token, "Content-Type", "application/json");
    }

    protected static String unique(String what) {
        return what + "-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
