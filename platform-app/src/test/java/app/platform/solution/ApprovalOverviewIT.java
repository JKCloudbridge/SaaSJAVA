package app.platform.solution;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.TestOrganizations;
import app.platform.testsupport.TestOrganizations.Organization;
import app.platform.testsupport.TestPlatform;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The approval processes by application, with the applications that ship (AP4, ADR-0336): each shows its own, a pair
 * that can fit one record is warned about, and another organization sees none of them.
 */
@PlatformIntegrationTest
class ApprovalOverviewIT extends SolutionSupport {

    private static final String PROCESSES = "/api/v1/metadata/approvals/";
    private static final String OVERVIEW = "/api/v1/metadata/approvals/overview";

    private Organization withPlan() {
        Organization organization = TestOrganizations.create(users);
        TestPlatform.subscribe(plans, subscriptions, organization.id(), 8, 3, "approvals", "document-management",
                "audit-management", "management-core");
        return organization;
    }

    private static void process(TestBrowser admin, String object, String name, String criteria) {
        // An API name holds no space; the label may.
        Response made = admin.postJson(PROCESSES + object, "{\"name\":\"" + name.replace(" ", "")
                + "\",\"label\":\"" + name + "\",\"description\":\"\",\"active\":true,\"entryCriteria\":"
                + (criteria == null ? "null" : "\"" + criteria + "\"") + ",\"allowSelfApproval\":false,"
                + "\"steps\":[{\"name\":\"Only\",\"label\":\"Only\",\"completion\":\"ANY\","
                + "\"approvers\":[{\"kind\":\"OWNER\"}]}],\"outcomes\":null,\"fallback\":null}");
        assertThat(made.status()).as(made.body()).isEqualTo(201);
    }

    private static List<String> processesOf(String body, String section) {
        return JsonPath.read(body, "$.data.sections[?(@.key=='" + section + "')].processes[*].label");
    }

    @Test
    void eachApplicationShowsItsOwnProcessesAndAnOverlappingPairIsWarnedAbout() {
        TestBrowser admin = adminOf(withPlan());
        process(admin, "InspectionFill", "Documents", "ISBLANK(application)");
        process(admin, "InspectionFill", "Core", "application = 'management-core'");
        process(admin, "InspectionFill", "Core again", "application = 'management-core'");
        process(admin, "Audit", "Audits", null);

        String body = admin.get(OVERVIEW).body();

        assertThat(JsonPath.<List<String>>read(body, "$.data.sections[*].key"))
                .containsExactly("document-management", "audit-management", "management-core");
        assertThat(processesOf(body, "document-management")).containsExactly("Documents");
        assertThat(processesOf(body, "audit-management")).containsExactly("Audits");
        assertThat(processesOf(body, "management-core")).containsExactlyInAnyOrder("Core", "Core again");
        assertThat(JsonPath.<List<String>>read(body,
                "$.data.sections[*].processes[?(@.label=='Core')].overlaps[*].label"))
                .containsExactly("Core again");
        assertThat(JsonPath.<List<Object>>read(body,
                "$.data.sections[*].processes[?(@.label=='Documents')].overlaps[*]")).isEmpty();
        assertThat(JsonPath.<List<String>>read(body,
                "$.data.sections[?(@.key=='management-core')].starts[?(@.objectApiName=='InspectionFill')].criteria"))
                .containsExactly("application = 'management-core'");

        TestBrowser elsewhere = adminOf(withPlan());
        assertThat(JsonPath.<List<Object>>read(elsewhere.get(OVERVIEW).body(), "$.data.sections[*]")).isEmpty();
    }
}
