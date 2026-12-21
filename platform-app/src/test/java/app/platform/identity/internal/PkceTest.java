package app.platform.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** The check of a PKCE verifier where the library no longer makes it (Sprint 31A, ADR-0298). */
class PkceTest {

    /** The example of RFC 7636, appendix B. */
    private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

    @Test
    void theExampleOfTheStandardVerifies() {
        assertThat(Pkce.verifies(CHALLENGE, VERIFIER)).isTrue();
    }

    @Test
    void aVerifierMadeNowVerifiesAgainstItsOwnChallenge() throws Exception {
        String verifier = Hashes.randomSecret();
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));

        assertThat(Pkce.verifies(challenge, verifier)).isTrue();
    }

    @Test
    void aWrongMissingOrMisshapenVerifierDoesNotVerify() {
        assertThat(Pkce.verifies(CHALLENGE, "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXl")).isFalse();
        assertThat(Pkce.verifies(CHALLENGE, null)).isFalse();
        assertThat(Pkce.verifies(CHALLENGE, "")).isFalse();
        assertThat(Pkce.verifies(CHALLENGE, "short")).isFalse();
        assertThat(Pkce.verifies(CHALLENGE, VERIFIER + "!")).isFalse();
        assertThat(Pkce.verifies(CHALLENGE, "a".repeat(129))).isFalse();
        assertThat(Pkce.verifies(CHALLENGE, VERIFIER.toUpperCase())).isFalse();
    }

    @Test
    void theChallengeItselfIsNeverAcceptedAsTheVerifier() {
        assertThat(Pkce.verifies(CHALLENGE, CHALLENGE)).isFalse();
    }

    @Test
    void aMisshapenOrMissingChallengeNeverVerifiesAnything() {
        assertThat(Pkce.verifies(null, VERIFIER)).isFalse();
        assertThat(Pkce.verifies("", VERIFIER)).isFalse();
        assertThat(Pkce.verifies(CHALLENGE.substring(1), VERIFIER)).isFalse();
        assertThat(Pkce.verifies(CHALLENGE + "=", VERIFIER)).isFalse();
        assertThat(Pkce.verifies(VERIFIER, VERIFIER)).isFalse();
    }

    @Test
    void theShapesAreTheOnesOfTheStandard() {
        assertThat(Pkce.challengeShaped(CHALLENGE)).isTrue();
        assertThat(Pkce.challengeShaped("plain-text-challenge")).isFalse();
        assertThat(Pkce.verifierShaped(VERIFIER)).isTrue();
        assertThat(Pkce.verifierShaped("a".repeat(43))).isTrue();
        assertThat(Pkce.verifierShaped("a".repeat(42))).isFalse();
        assertThat(Pkce.verifierShaped("a~._-".repeat(9))).isTrue();
        assertThat(Pkce.verifierShaped("a".repeat(42) + " ")).isFalse();
    }
}
