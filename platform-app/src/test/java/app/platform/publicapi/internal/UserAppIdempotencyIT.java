package app.platform.publicapi.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations.Organization;
import org.junit.jupiter.api.Test;

/**
 * Keyed writes of two applications used by one person do not collide (Sprint 31A, ADR-0273 carried over): the name a
 * keyed write is claimed under is made of the member and the application, so the same key sent by two applications is
 * two
 * different writes, while the same application sending the same key again gets the outcome it had.
 */
@PlatformIntegrationTest
class UserAppIdempotencyIT extends UserAppSupport {

    private static final String BODY = "{\"fields\":{\"name__c\":\"Keyed\",\"department__c\":\"Sales\"}}";

    @Test
    void theSameKeyFromTwoApplicationsOfOnePersonIsTwoWritesAndFromOneApplicationIsOne() {
        Organization organization = organizationWithClients();
        TestBrowser admin = adminOf(organization);
        TestBrowser person = as(organization, memberWithAbilitiesAndMatrix(organization, admin,
                employeeMatrix("read", "create")).member());
        Delegate first = authorise(organization, registerUserApp(admin, ALL_SCOPES), person,
                "records.read records.write");
        Delegate second = authorise(organization, registerUserApp(admin, ALL_SCOPES), person,
                "records.read records.write");
        String key = key();

        Response a1 = first.program().post(EMPLOYEE_RECORDS, BODY, "Idempotency-Key", key);
        Response a2 = first.program().post(EMPLOYEE_RECORDS, BODY, "Idempotency-Key", key);
        Response b1 = second.program().post(EMPLOYEE_RECORDS, BODY, "Idempotency-Key", key);
        Response own = caller(organization.host(), person).post(EMPLOYEE_RECORDS, BODY, "Idempotency-Key", key);

        assertThat(a1.status()).as(a1.body()).isEqualTo(201);
        assertThat(id(a2)).as("the same application and key: the outcome it had").isEqualTo(id(a1));
        assertThat(b1.status()).as(b1.body()).isEqualTo(201);
        assertThat(id(b1)).as("another application of the same person: its own write").isNotEqualTo(id(a1));
        assertThat(own.status()).isEqualTo(201);
        assertThat(id(own)).as("and the person's own token is a third").isNotEqualTo(id(a1)).isNotEqualTo(id(b1));
    }
}
