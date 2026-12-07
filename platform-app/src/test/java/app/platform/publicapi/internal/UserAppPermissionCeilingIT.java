package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A consenting person's token cannot exceed that person's permissions (Sprint 31A, ADR-0301): scope is necessary, never
 * sufficient. For people with different profiles and rights, the application returns the same records and the same
 * refusals as that person through the public door with their own token; a scope that was not agreed is 403; the object
 * list gives the answer of an object that does not exist; and a change of the person's permissions shows at the next
 * request, because nothing about them is read from the token.
 */
@PlatformIntegrationTest
class UserAppPermissionCeilingIT extends UserAppSupport {

    private static final String SCOPES = "objects.read records.read records.write";

    private record Who(TestBrowser browser, Integrator rights) {
    }

    private Who person(Organization organization, TestBrowser admin, String... actions) {
        Integrator rights = actions.length == 0
                ? memberWithAbilitiesAndMatrix(organization, admin, null)
                : memberWithAbilitiesAndMatrix(organization, admin, employeeMatrix(actions));
        return new Who(as(organization, rights.member()), rights);
    }

    private static List<String> ids(Response query) {
        return JsonPath.read(query.body(), "$.data[*].id");
    }

    @Test
    void theApplicationSeesTheSameRecordsAndTheSameRefusalsAsEachPersonThroughThePublicDoor() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        newEmployee(administrator(organization), "One", "Sales");
        newEmployee(administrator(organization), "Two", "Support");
        UserApp app = registerUserApp(admin, ALL_SCOPES);

        for (Who who : List.of(person(organization, admin, "read"), person(organization, admin, "read", "create"),
                person(organization, admin))) {
            Delegate delegate = authorise(organization, app, who.browser(), SCOPES);
            Caller own = caller(organization.host(), who.browser());

            Response viaApp = delegate.program().post(EMPLOYEE_RECORDS + "/query", "{}");
            Response viaPerson = own.post(EMPLOYEE_RECORDS + "/query", "{}");
            assertThat(viaApp.status()).as("query").isEqualTo(viaPerson.status());
            if (viaApp.status() == 200) {
                assertThat(ids(viaApp)).containsExactlyInAnyOrderElementsOf(ids(viaPerson));
            }
            String body = createBody("{\"name__c\":\"By " + System.nanoTime() + "\",\"department__c\":\"Sales\"}");
            assertThat(delegate.program().post(EMPLOYEE_RECORDS, body).status()).as("create")
                    .isEqualTo(own.post(EMPLOYEE_RECORDS, body).status());
            assertThat(delegate.program().get(EMPLOYEES_API).status()).as("describe")
                    .isEqualTo(own.get(EMPLOYEES_API).status());
        }
    }

    @Test
    void aScopeThatWasNotAgreedIsRefusedWhateverThePersonMayDo() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        Who writer = person(organization, admin, "read", "create");
        UserApp app = registerUserApp(admin, ALL_SCOPES);

        Delegate readOnly = authorise(organization, app, writer.browser(), "records.read");

        assertThat(readOnly.program().post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(200);
        assertThat(readOnly.program().post(EMPLOYEE_RECORDS, createBody("{\"name__c\":\"x\"}")).status())
                .as("the person may, but did not agree").isEqualTo(403);
        assertThat(readOnly.program().get(OBJECTS).status()).as("records.read does not include objects.read")
                .isEqualTo(403);
        assertThat(caller(organization.host(), writer.browser()).post(EMPLOYEE_RECORDS,
                createBody("{\"name__c\":\"By the person\"}")).status()).isEqualTo(201);
    }

    @Test
    void aScopeTheApplicationHoldsNeverGivesARightThePersonDoesNotHave() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        Who readerOnly = person(organization, admin, "read");
        UserApp app = registerUserApp(admin, ALL_SCOPES);

        Delegate delegate = authorise(organization, app, readerOnly.browser(), SCOPES);

        assertThat(delegate.program().post(EMPLOYEE_RECORDS, createBody("{\"name__c\":\"x\"}")).status())
                .as("records.write was agreed, but the person may not create").isEqualTo(403);
    }

    @Test
    void theListOfObjectsGivesTheAnswerOfAnObjectThatDoesNotExist() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        Who reader = person(organization, admin, "read");
        Response created = admin.postJson(CLIENTS, userAppBody("limited", ALL_SCOPES, true, false, CALLBACK)
                .replaceFirst("}$", ",\"objects\":[\"Vehicle__c\"]}"));
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        UserApp app = new UserApp(JsonPath.read(created.body(), "$.data.detail.app.id"),
                JsonPath.read(created.body(), "$.data.detail.app.clientId"),
                JsonPath.read(created.body(), "$.data.clientSecret"), created);

        Delegate delegate = authorise(organization, app, reader.browser(), SCOPES);

        Response limited = delegate.program().post(EMPLOYEE_RECORDS + "/query", "{}");
        Response unknown = delegate.program().post(OBJECTS + "/NoSuch__c/records/query", "{}");
        assertThat(limited.status()).isEqualTo(404);
        assertThat(limited.body()).as("the same words as an object that does not exist").isEqualTo(
                unknown.body().replace("NoSuch__c", "Employee__c"));
    }

    @Test
    void aChangeOfThePersonsPermissionsShowsAtTheNextRequest() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        newEmployee(administrator(organization), "One", "Sales");
        Who who = person(organization, admin, "read");
        Delegate delegate = authorise(organization, registerUserApp(admin, ALL_SCOPES), who.browser(), SCOPES);
        assertThat(delegate.program().post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(200);

        setMatrix(admin, who.rights(), "{\"objects\":[],\"fields\":[]}");

        assertThat(delegate.program().post(EMPLOYEE_RECORDS + "/query", "{}").status())
                .as("the right was taken away: the token did not carry it").isEqualTo(404);

        setMatrix(admin, who.rights(), employeeMatrix("read"));

        assertThat(delegate.program().post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(200);
    }

    @Test
    void twoPeopleUsingTheSameApplicationEachSeeOnlyWhatTheyMaySee() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        newEmployee(administrator(organization), "Shared", "Sales");
        UserApp app = registerUserApp(admin, ALL_SCOPES);
        Who reader = person(organization, admin, "read");
        Who nobody = person(organization, admin);

        Delegate forReader = authorise(organization, app, reader.browser(), "records.read");
        Delegate forNobody = authorise(organization, app, nobody.browser(), "records.read");

        assertThat(forReader.program().post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(200);
        assertThat(forNobody.program().post(EMPLOYEE_RECORDS + "/query", "{}").status()).isEqualTo(404);
        assertThat(JsonPath.<Integer>read(read(admin, app.id()).body(), "$.data.app.authorisedBy")).isEqualTo(2);
    }
}
