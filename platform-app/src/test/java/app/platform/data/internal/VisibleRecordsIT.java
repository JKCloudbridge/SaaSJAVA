package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.sharedkernel.reporting.HeaderCondition;
import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sharedkernel.reporting.VisibleRecords;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platform.testsupport.tenancy.TenantFixtures;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The seam of the report engine against a real PostgreSQL (R1, ADR-0307 decision 2): the identifiers the fragment of
 * {@link VisibleRecords} selects are exactly the identifiers the same person's list shows, for every kind of viewer
 * (view-all, the hierarchy, a share to a group, a share to one person, a person who reads nothing) and for a person
 * whose list changed (a record shared, then taken back). The fragment is run as the application role with the
 * organization set, so row level security is in force. A condition on a field the person may not read, and an object
 * that does not exist, answer like a person who reads nothing.
 */
@PlatformIntegrationTest
class VisibleRecordsIT extends RecordSecuritySupport {

    private static final Pattern PARAMETER = Pattern.compile(":(q[0-9]+)");

    @Autowired
    private VisibleRecords visible;

    @Autowired
    private TenantContexts contexts;

    private record Team(Items items, Person manager, Person alice, Person carol, Person dave, Person nobody,
            String byAlice, String byCarol, String byDave) {
    }

    private Team team() {
        Items items = items();
        TestBrowser admin = items.admin();
        Person manager = worker(items.organization(), admin);
        Person alice = worker(items.organization(), admin);
        Person carol = worker(items.organization(), admin);
        Person dave = worker(items.organization(), admin);
        Holder none = holderWithMatrix(items.organization(), admin, null);
        Person nobody = new Person(none.member(), as(items.organization(), none.member()));
        String boss = role(admin, "Boss", null);
        String workers = role(admin, "Worker", boss);
        putInRole(admin, manager, boss);
        putInRole(admin, alice, workers);
        putInRole(admin, carol, workers);
        share(admin, "PRIVATE", true);
        return new Team(items, manager, alice, carol, dave, nobody, newItem(alice.browser(), "alice-1"),
                newItem(carol.browser(), "carol-1"), newItem(dave.browser(), "dave-1"));
    }

    private static void shareWith(Person owner, String record, String type, String grantee) {
        Response shared = owner.browser().request("PUT", ITEM_RECORDS + "/" + record + "/shares",
                "{\"granteeType\":\"" + type + "\",\"granteeId\":\"" + grantee + "\",\"accessLevel\":\"READ\"}");
        assertThat(shared.status()).as(shared.body()).isEqualTo(200);
    }

    /** What the fragment selects for the person, run as the application role in the organization. */
    private List<String> fragmentIds(Team team, Person person, List<HeaderCondition> platform,
            List<HeaderCondition> viewer) throws SQLException {
        TenantContext context = new TenantContext(team.items().organization().id(),
                person.member().person().user().id(), person.member().membership());
        Optional<RecordFragment> fragment = contexts.call(context,
                () -> visible.visibleIds("Item__c", platform, viewer));
        return fragment.isEmpty() ? List.of() : run(team, fragment.get());
    }

    private static List<String> run(Team team, RecordFragment fragment) throws SQLException {
        List<Object> values = new ArrayList<>();
        Matcher matcher = PARAMETER.matcher(fragment.sql());
        StringBuilder positional = new StringBuilder();
        while (matcher.find()) {
            values.add(fragment.parameters().get(matcher.group(1)));
            matcher.appendReplacement(positional, "?");
        }
        matcher.appendTail(positional);
        return TenantFixtures.asTenant(team.items().organization().id(), connection -> {
            try (PreparedStatement statement = connection.prepareStatement(positional.toString())) {
                for (int index = 0; index < values.size(); index++) {
                    Object value = values.get(index);
                    // The identifiers travel as text and are cast in the statement, like the application's driver.
                    statement.setObject(index + 1, value);
                }
                List<String> ids = new ArrayList<>();
                try (ResultSet rs = statement.executeQuery()) {
                    while (rs.next()) {
                        ids.add(rs.getString(1));
                    }
                }
                return ids;
            }
        });
    }

    private void agrees(Team team, Person person) throws SQLException {
        assertThat(fragmentIds(team, person, List.of(), List.of()))
                .as("the fragment selects what the person's list shows")
                .containsExactlyInAnyOrderElementsOf(new TreeSet<>(listed(person.browser())));
    }

    @Test
    void forEveryKindOfViewerTheFragmentSelectsExactlyWhatTheListShows() throws SQLException {
        Team team = team();
        String friends = group(team.items().admin(), "friends", team.carol());
        shareWith(team.alice(), team.byAlice(), "GROUP", friends);
        shareWith(team.carol(), team.byCarol(), "USER", team.dave().userId());

        Person admin = new Person(team.items().organization().admin(), team.items().admin());
        agrees(team, admin);
        assertThat(fragmentIds(team, admin, List.of(), List.of())).hasSize(3);
        agrees(team, team.manager());
        assertThat(fragmentIds(team, team.manager(), List.of(), List.of()))
                .containsExactlyInAnyOrder(team.byAlice(), team.byCarol());
        agrees(team, team.carol());
        assertThat(fragmentIds(team, team.carol(), List.of(), List.of()))
                .containsExactlyInAnyOrder(team.byAlice(), team.byCarol());
        agrees(team, team.dave());
        assertThat(fragmentIds(team, team.dave(), List.of(), List.of()))
                .containsExactlyInAnyOrder(team.byDave(), team.byCarol());
        agrees(team, team.alice());
    }

    @Test
    void aPersonWhoMayNotReadTheObjectIsGivenNothing() throws SQLException {
        Team team = team();

        TenantContext context = new TenantContext(team.items().organization().id(),
                team.nobody().member().person().user().id(), team.nobody().member().membership());
        assertThat(contexts.call(context, () -> visible.visibleIds("Item__c", List.of(), List.of()))).isEmpty();
        assertThat(contexts.call(context, () -> visible.visibleIds("Nothing__c", List.of(), List.of()))).isEmpty();
        assertThat(contexts.call(TenantContext.of(team.items().organization().id()),
                () -> visible.visibleIds("Item__c", List.of(), List.of()))).as("no member behind the call").isEmpty();
    }

    @Test
    void aShareGivenOrTakenBackIsSeenByTheNextQuestion() throws SQLException {
        Team team = team();
        assertThat(fragmentIds(team, team.dave(), List.of(), List.of())).containsExactly(team.byDave());

        shareWith(team.alice(), team.byAlice(), "USER", team.dave().userId());
        assertThat(fragmentIds(team, team.dave(), List.of(), List.of()))
                .containsExactlyInAnyOrder(team.byDave(), team.byAlice());

        Response taken = team.alice().browser().request("DELETE",
                ITEM_RECORDS + "/" + team.byAlice() + "/shares/" + team.dave().userId(), null);
        assertThat(taken.status()).isEqualTo(204);
        assertThat(fragmentIds(team, team.dave(), List.of(), List.of())).containsExactly(team.byDave());
    }

    @Test
    void aConditionNarrowsWhatThePersonReadsAndNeverWidensIt() throws SQLException {
        Team team = team();
        HeaderCondition names = new HeaderCondition("name__c", List.of("alice-1", "dave-1"));

        Person admin = new Person(team.items().organization().admin(), team.items().admin());
        assertThat(fragmentIds(team, admin, List.of(names), List.of()))
                .containsExactlyInAnyOrder(team.byAlice(), team.byDave());
        assertThat(fragmentIds(team, admin, List.of(), List.of(names)))
                .containsExactlyInAnyOrder(team.byAlice(), team.byDave());
        assertThat(fragmentIds(team, team.dave(), List.of(names), List.of())).containsExactly(team.byDave());
        assertThat(fragmentIds(team, team.carol(), List.of(), List.of(names))).isEmpty();
    }

    @Test
    void aConditionOnAFieldThePersonMayNotReadIsNotOneTheyCanMakeButThePlatformsOwnIsKept() throws SQLException {
        Team team = team();
        // A person who views every record but may read only the code of an item, not its name.
        Holder holder = holderWith(team.items().organization(), team.items().admin(), "Item__c",
                "[{\"key\":\"Item__c.code__c\",\"actions\":[\"read\"]}]", "view-all");
        Person viewer = new Person(holder.member(), as(team.items().organization(), holder.member()));
        HeaderCondition byName = new HeaderCondition("name__c", List.of("dave-1"));

        assertThat(fragmentIds(team, viewer, List.of(), List.of())).hasSize(3);
        assertThat(fragmentIds(team, viewer, List.of(), List.of(byName)))
                .as("a field they may not read does not exist for them, in a condition too").isEmpty();
        assertThat(fragmentIds(team, viewer, List.of(byName), List.of()))
                .as("the platform's own condition holds whatever they may read").containsExactly(team.byDave());
        assertThat(fragmentIds(team, viewer, List.of(), List.of(new HeaderCondition("unknown__c", List.of("x")))))
                .as("a field that does not exist answers the same way").isEmpty();
    }

    @Test
    void anotherOrganizationNeverSeesTheseRecordsThroughAFragment() throws SQLException {
        Team team = team();
        Team other = team();
        UUID otherDave = UUID.fromString(other.byDave());

        assertThat(fragmentIds(team, new Person(team.items().organization().admin(), team.items().admin()),
                List.of(), List.of())).doesNotContain(other.byDave()).doesNotContain(otherDave.toString());
    }
}
