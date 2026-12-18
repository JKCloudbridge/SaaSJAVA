package app.platform.identity.internal;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/**
 * The check of a PKCE verifier (RFC 7636) for the one place the library no longer makes it: the code exchange of a
 * <em>confidential</em> user application, whose client check is ours (Sprint 31A, ADR-0298). The library still makes
 * the
 * check for a public client. Only the {@code S256} method exists: the plain method adds nothing against an attacker who
 * can see the request, and the authorization endpoint refuses it before a code is ever made.
 *
 * <p>A verifier is 43 to 128 characters of {@code A-Z a-z 0-9 - . _ ~}; the challenge the application sent is 43
 * characters of URL-safe Base64 (a SHA-256 hash). The comparison takes the same time whatever the first difference is.
 */
final class Pkce {

    private static final int MIN_VERIFIER = 43;
    private static final int MAX_VERIFIER = 128;

    private Pkce() {
    }

    /** Whether the text has the shape of a challenge: 43 URL-safe Base64 characters, no padding. */
    static boolean challengeShaped(String challenge) {
        if (challenge == null || challenge.length() != 43) {
            return false;
        }
        for (int i = 0; i < challenge.length(); i++) {
            char c = challenge.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-'
                    || c == '_';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /** Whether the verifier has the shape RFC 7636 gives it. */
    static boolean verifierShaped(String verifier) {
        if (verifier == null || verifier.length() < MIN_VERIFIER || verifier.length() > MAX_VERIFIER) {
            return false;
        }
        for (int i = 0; i < verifier.length(); i++) {
            char c = verifier.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-'
                    || c == '.' || c == '_' || c == '~';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    /** Whether the verifier belongs to the challenge: the SHA-256 of the verifier, URL-safe Base64, equals it. */
    static boolean verifies(String challenge, String verifier) {
        if (!challengeShaped(challenge) || !verifierShaped(verifier)) {
            return false;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            String expected = Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
            return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                    challenge.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
