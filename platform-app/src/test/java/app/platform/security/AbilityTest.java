package app.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The ability catalogue (ADR-0039): stable keys, the shape the database accepts, and the key the database knows. */
class AbilityTest {

    private static final String KEY_SHAPE = "[a-z][a-z0-9.-]{0,59}";

    @Test
    void numberingManagementHasItsOwnAbilityRatherThanMetadataManagement() {
        assertThat(Ability.fromKey("numbering.manage")).contains(Ability.NUMBERING_MANAGE);
        assertThat(Ability.NUMBERING_MANAGE).isNotEqualTo(Ability.METADATA_MANAGE);
    }

    @Test
    void theThreeIntegrationAbilitiesAreSeparateSoThatSeeingTestingAndManagingCanBeGivenApart() {
        assertThat(Ability.fromKey("integrations.view")).contains(Ability.INTEGRATIONS_VIEW);
        assertThat(Ability.fromKey("integrations.manage")).contains(Ability.INTEGRATIONS_MANAGE);
        assertThat(Ability.fromKey("integrations.test")).contains(Ability.INTEGRATIONS_TEST);
        assertThat(List.of(Ability.INTEGRATIONS_VIEW, Ability.INTEGRATIONS_MANAGE, Ability.INTEGRATIONS_TEST))
                .doesNotHaveDuplicates();
    }

    @Test
    void theAbilitiesOfCredentialsAreApartFromTheAbilitiesOfIntegrations() {
        assertThat(Ability.fromKey("credentials.view")).contains(Ability.CREDENTIALS_VIEW);
        assertThat(Ability.fromKey("credentials.manage")).contains(Ability.CREDENTIALS_MANAGE);
        assertThat(List.of(Ability.CREDENTIALS_VIEW, Ability.CREDENTIALS_MANAGE)).doesNotContainAnyElementsOf(
                List.of(Ability.INTEGRATIONS_VIEW, Ability.INTEGRATIONS_MANAGE, Ability.INTEGRATIONS_TEST));
        assertThat(Ability.CREDENTIALS_VIEW.description()).as("no ability can show a value")
                .contains("can never be seen");
    }

    @Test
    void theAbilitiesOfConnectedApplicationsAreTheirOwnAndNeverShowASecret() {
        assertThat(Ability.fromKey("clients.view")).contains(Ability.CLIENTS_VIEW);
        assertThat(Ability.fromKey("clients.manage")).contains(Ability.CLIENTS_MANAGE);
        assertThat(List.of(Ability.CLIENTS_VIEW, Ability.CLIENTS_MANAGE)).doesNotContainAnyElementsOf(List.of(
                Ability.INTEGRATIONS_VIEW, Ability.INTEGRATIONS_MANAGE, Ability.CREDENTIALS_VIEW,
                Ability.CREDENTIALS_MANAGE));
        assertThat(Ability.CLIENTS_VIEW.description()).as("no ability can show a secret")
                .contains("can never be seen");
        assertThat(Ability.CLIENTS_MANAGE.description()).contains("it acts as you").contains("view connected");
    }

    @Test
    void theAbilitiesOfWebhooksAndUsageAreTheirOwnAndAReplayIsApartFromManaging() {
        assertThat(Ability.fromKey("webhooks.view")).contains(Ability.WEBHOOKS_VIEW);
        assertThat(Ability.fromKey("webhooks.manage")).contains(Ability.WEBHOOKS_MANAGE);
        assertThat(Ability.fromKey("webhooks.replay")).contains(Ability.WEBHOOKS_REPLAY);
        assertThat(Ability.fromKey("page-service.view")).contains(Ability.PAGE_SERVICE_VIEW);
        assertThat(Ability.fromKey("page-service.manage")).contains(Ability.PAGE_SERVICE_MANAGE);
        assertThat(Ability.fromKey("usage.view")).contains(Ability.USAGE_VIEW);
        assertThat(List.of(Ability.WEBHOOKS_VIEW, Ability.WEBHOOKS_MANAGE, Ability.WEBHOOKS_REPLAY,
                Ability.USAGE_VIEW)).doesNotContainAnyElementsOf(List.of(Ability.INTEGRATIONS_VIEW,
                Ability.INTEGRATIONS_MANAGE, Ability.INTEGRATIONS_REPLAY, Ability.CLIENTS_VIEW,
                Ability.CLIENTS_MANAGE, Ability.CREDENTIALS_VIEW));
        assertThat(Ability.WEBHOOKS_VIEW.description()).as("no ability can show a signing secret")
                .contains("can never be seen");
        assertThat(Ability.WEBHOOKS_MANAGE.description()).contains("it acts as you").contains("view webhooks");
        assertThat(Ability.WEBHOOKS_REPLAY.description()).contains("sent again").contains("view webhooks");
        assertThat(Ability.USAGE_VIEW.description()).contains("Numbers only");
    }

    @Test
    void theAbilitiesOfDashboardsAreApartFromTheAbilitiesOfReportsAndSharingNeedsBuilding() {
        assertThat(Ability.fromKey("dashboards.build")).contains(Ability.DASHBOARDS_BUILD);
        assertThat(Ability.fromKey("dashboards.share")).contains(Ability.DASHBOARDS_SHARE);
        assertThat(List.of(Ability.DASHBOARDS_BUILD, Ability.DASHBOARDS_SHARE))
                .doesNotContainAnyElementsOf(List.of(Ability.REPORTS_BUILD, Ability.REPORTS_SHARE));
        assertThat(Ability.DASHBOARDS_SHARE.description()).contains("Save a dashboard for everyone");
    }

    @Test
    void everyKeyIsUniqueDocumentedAndHasTheShapeTheDatabaseAccepts() {
        List<String> keys = Arrays.stream(Ability.values()).map(Ability::key).toList();

        assertThat(keys).doesNotHaveDuplicates().allMatch(key -> key.matches(KEY_SHAPE));
        assertThat(Arrays.stream(Ability.values()).map(Ability::title)).allMatch(title -> !title.isBlank());
        assertThat(Arrays.stream(Ability.values()).map(Ability::description)).allMatch(text -> !text.isBlank());
    }

    @Test
    void aKeyFindsItsAbilityAndAnUnknownKeyIsIgnoredNotAnError() {
        for (Ability ability : Ability.values()) {
            assertThat(Ability.fromKey(ability.key())).contains(ability);
            assertThat(Ability.fromKey("  " + ability.key().toUpperCase(java.util.Locale.ROOT) + " "))
                    .contains(ability);
        }
        assertThat(Ability.fromKey("no.such.ability")).isEmpty();
        assertThat(Ability.fromKey(null)).isEmpty();
        assertThat(Ability.knownAmong(List.of("members.view", "dropped.in.a.later.release", "access.manage")))
                .containsExactlyInAnyOrder(Ability.MEMBERS_VIEW, Ability.ACCESS_MANAGE);
    }

    @Test
    void theKeysAreReturnedSortedAndWithoutDuplicates() {
        assertThat(Ability.keysOf(Set.of(Ability.SESSIONS_MANAGE, Ability.ACCESS_MANAGE, Ability.MEMBERS_VIEW)))
                .containsExactly("access.manage", "members.view", "sessions.manage");
    }

    /** The database guard names the ability by its key; the two must never drift apart (V022, ADR-0044). */
    @Test
    void theKeyThatTheDatabaseGuardKnowsIsTheKeyOfAccessManage() throws IOException {
        Path migration = Path.of("src/main/resources/db/migration/V022__last_access_manager_guard.sql");
        String sql = Files.readString(migration, StandardCharsets.UTF_8);

        long occurrences = sql.lines().filter(line -> !line.strip().startsWith("--"))
                .filter(line -> line.contains("'" + Ability.ACCESS_MANAGE.key() + "'")).count();

        assertThat(occurrences).as("the guard counts holders of exactly this key").isGreaterThanOrEqualTo(2);
        Set<String> otherKeysInSql = Arrays.stream(Ability.values()).filter(a -> a != Ability.ACCESS_MANAGE)
                .map(Ability::key).filter(key -> sql.contains("'" + key + "'")).collect(Collectors.toSet());
        assertThat(otherKeysInSql).as("the guard protects one ability only").isEmpty();
    }
}
