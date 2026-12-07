package app.platform.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

/**
 * The two kinds of connected application (Sprint 31A, ADR-0296): a kind never uses the other's flow, the identifier
 * says
 * the kind before anything is read, and the columns that depend on the kind agree with it.
 */
class ClientKindRulesTest {

    @Test
    void aMachineApplicationUsesClientCredentialsAndNothingElse() {
        assertThat(ClientKind.MACHINE.mayUse(AuthorizationGrantType.CLIENT_CREDENTIALS)).isTrue();
        assertThat(ClientKind.MACHINE.mayUse(AuthorizationGrantType.AUTHORIZATION_CODE)).isFalse();
        assertThat(ClientKind.MACHINE.mayUse(AuthorizationGrantType.REFRESH_TOKEN)).isFalse();
        assertThat(ClientKind.MACHINE.mayUse(new AuthorizationGrantType("password"))).isFalse();
    }

    @Test
    void aUserApplicationUsesTheCodeAndTheRefreshAndNeverClientCredentials() {
        assertThat(ClientKind.USER_APP.mayUse(AuthorizationGrantType.AUTHORIZATION_CODE)).isTrue();
        assertThat(ClientKind.USER_APP.mayUse(AuthorizationGrantType.REFRESH_TOKEN)).isTrue();
        assertThat(ClientKind.USER_APP.mayUse(AuthorizationGrantType.CLIENT_CREDENTIALS)).isFalse();
        assertThat(ClientKind.USER_APP.mayUse(new AuthorizationGrantType("urn:example:grant-type:jwt-bearer")))
                .isFalse();
    }

    @Test
    void theIdentifierSaysTheKind() {
        assertThat(ClientKind.ofClientId("ca_abcdefghijklmnopqrstuvwx")).contains(ClientKind.MACHINE);
        assertThat(ClientKind.ofClientId("ua_abcdefghijklmnopqrstuvwx")).contains(ClientKind.USER_APP);
        assertThat(ClientKind.ofClientId("platform-web")).isEmpty();
        assertThat(ClientKind.ofClientId("UA_abcdefghijklmnopqrstuvwx")).isEmpty();
        assertThat(ClientKind.ofClientId("")).isEmpty();
        assertThat(ClientKind.ofClientId(null)).isEmpty();
        assertThat(ClientKind.ofClientId("ua_" + "x".repeat(60))).isEmpty();
    }

    @Test
    void aNewIdentifierStartsWithTheLettersOfItsKind() {
        assertThat(ClientSecrets.newClientId()).startsWith("ca_").matches("ca_[A-Za-z0-9]{24}");
        assertThat(ClientSecrets.newClientId(ClientKind.MACHINE)).startsWith("ca_");
        assertThat(ClientSecrets.newClientId(ClientKind.USER_APP)).startsWith("ua_").matches("ua_[A-Za-z0-9]{24}");
        assertThat(ClientKind.ofClientId(ClientSecrets.newClientId(ClientKind.USER_APP))).contains(ClientKind.USER_APP);
    }

    @Test
    void theStoredNameIsReadBackOrIsNothing() {
        assertThat(ClientKind.parse("MACHINE")).contains(ClientKind.MACHINE);
        assertThat(ClientKind.parse("USER_APP")).contains(ClientKind.USER_APP);
        assertThat(ClientKind.parse("machine")).isEmpty();
        assertThat(ClientKind.parse(null)).isEmpty();
    }

    @Test
    void aMachineApplicationNamesItsMemberAndANeverASecretlessOneThatRefreshes() {
        assertThat(ClientKind.consistent(ClientKind.MACHINE, true, true, false)).isTrue();
        assertThat(ClientKind.consistent(ClientKind.MACHINE, false, true, false)).isFalse();
        assertThat(ClientKind.consistent(ClientKind.MACHINE, true, false, false)).isFalse();
        assertThat(ClientKind.consistent(ClientKind.MACHINE, true, true, true)).isFalse();
    }

    @Test
    void aUserApplicationNamesNoMember() {
        assertThat(ClientKind.consistent(ClientKind.USER_APP, false, true, false)).isTrue();
        assertThat(ClientKind.consistent(ClientKind.USER_APP, false, false, true)).isTrue();
        assertThat(ClientKind.consistent(ClientKind.USER_APP, true, true, false)).isFalse();
    }

    @Test
    void onlyAMachineApplicationActsAsOneFixedMember() {
        assertThat(ClientKind.MACHINE.actsAsFixedMember()).isTrue();
        assertThat(ClientKind.USER_APP.actsAsFixedMember()).isFalse();
    }
}
