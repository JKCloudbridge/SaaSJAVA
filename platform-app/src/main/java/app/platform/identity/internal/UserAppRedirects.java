package app.platform.identity.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Where the platform may send the one-time code of a user application (Sprint 31A, ADR-0297): only to an address that
 * <em>exactly equals</em> one the organization's administrator registered, letter for letter. This is the rule that
 * keeps a code away from anybody who is not the application; it replaces, for this kind of client only, the rule of
 * {@link CallbackRedirectValidator} (this host's own callback), which the web client keeps unchanged. The two rules are
 * chosen by the client the request names, never by anything else in the request.
 *
 * <p><strong>What may be registered</strong> (judged by {@link #problemWith}): an {@code https} address with a
 * lower-case
 * host name of at least two labels, an optional port that is not the default, and a path of letters, digits and
 * {@code - . _ ~ /} without an empty or dot segment; or, for a native application, {@code http} with the loopback
 * address {@code 127.0.0.1} or {@code [::1]} and no port. Never a fragment, a query, user information, a wildcard, an
 * escape, a back slash, white space, a character outside printable ASCII, a private-use scheme, an address of more than
 * 2048 characters. A host with a non-ASCII character is registered in its ASCII form, so a look-alike letter is
 * visible.
 *
 * <p><strong>What matches</strong> (judged by {@link #matches}): the text of the request equals a registered address,
 * or
 * it equals a registered loopback address with a port between 1 and 65535 inserted after the host (the port is the one
 * part a native application cannot know in advance and the only part allowed to vary). There is no pattern, no prefix
 * match, no case folding, no normalisation and no decoding: a different case of the host, a trailing dot, another port,
 * a user name, an encoded character, a second parameter, a path that only starts the same, an internationalised
 * look-alike and a registered host's own open redirect are all different text, and different text does not match.
 *
 * <p>No text is ever echoed: a refusal at registration is one fixed sentence, and a refusal at the authorization
 * endpoint is the library's one answer for an address it cannot use, which names no part of it.
 */
final class UserAppRedirects {

    /** The most addresses one application may have (the database holds the same number). */
    static final int MAX_ADDRESSES = 5;

    /** The longest address. */
    static final int MAX_LENGTH = 2048;

    private static final String HTTPS = "https://";
    private static final String LOOPBACK_V4 = "http://127.0.0.1";
    private static final String LOOPBACK_V6 = "http://[::1]";

    private UserAppRedirects() {
    }

    /**
     * Why an address may not be registered, or empty when it may. The words are fixed and quote nothing.
     */
    static Optional<String> problemWith(String address) {
        if (address == null || address.isEmpty()) {
            return Optional.of("Enter an address.");
        }
        if (address.length() > MAX_LENGTH) {
            return Optional.of("An address may have at most 2048 characters.");
        }
        for (int i = 0; i < address.length(); i++) {
            char c = address.charAt(i);
            if (c < 0x21 || c > 0x7e) {
                return Optional.of("An address may hold only printable ASCII characters, with no spaces. Write a "
                        + "host name with letters outside ASCII in its ASCII form.");
            }
        }
        if (address.indexOf('#') >= 0 || address.indexOf('?') >= 0 || address.indexOf('*') >= 0
                || address.indexOf('%') >= 0 || address.indexOf('\\') >= 0) {
            return Optional.of("An address may not hold a fragment, a query, a wildcard, an escape or a back slash.");
        }
        if (address.startsWith(HTTPS)) {
            return problemWithHttps(address);
        }
        if (address.startsWith(LOOPBACK_V4) || address.startsWith(LOOPBACK_V6)) {
            return problemWithLoopback(address);
        }
        return Optional.of("An address must start with https://, or be a loopback address (http://127.0.0.1 or "
                + "http://[::1], with no port) for a native application.");
    }

    private static Optional<String> problemWithHttps(String address) {
        String rest = address.substring(HTTPS.length());
        int slash = rest.indexOf('/');
        if (slash <= 0) {
            return Optional.of("An address needs a path that starts with /.");
        }
        String authority = rest.substring(0, slash);
        String path = rest.substring(slash);
        if (authority.indexOf('@') >= 0) {
            return Optional.of("An address may not hold user information.");
        }
        String host = authority;
        int colon = authority.indexOf(':');
        if (colon >= 0) {
            host = authority.substring(0, colon);
            if (!canonicalPort(authority.substring(colon + 1))) {
                return Optional.of("The port must be a number from 1 to 65535 written without leading zeros, and "
                        + "443 is left out.");
            }
        }
        if (!lowerCaseHost(host)) {
            return Optional.of("The host must be a lower-case name of at least two parts, with no trailing dot, "
                    + "and not a number.");
        }
        return problemWithPath(path);
    }

    private static Optional<String> problemWithLoopback(String address) {
        String prefix = address.startsWith(LOOPBACK_V4) ? LOOPBACK_V4 : LOOPBACK_V6;
        String path = address.substring(prefix.length());
        if (!path.startsWith("/")) {
            return Optional.of("A loopback address has no port and needs a path that starts with /.");
        }
        return problemWithPath(path);
    }

    private static Optional<String> problemWithPath(String path) {
        if (!path.startsWith("/")) {
            return Optional.of("An address needs a path that starts with /.");
        }
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~' || c == '/';
            if (!allowed) {
                return Optional.of("The path may hold only letters, digits and the characters - . _ ~ /.");
            }
        }
        if (path.contains("//")) {
            return Optional.of("The path may not have an empty part.");
        }
        for (String segment : path.split("/", -1)) {
            if (segment.equals(".") || segment.equals("..")) {
                return Optional.of("The path may not hold a part that is only dots.");
            }
        }
        return Optional.empty();
    }

    private static boolean canonicalPort(String port) {
        if (port.isEmpty() || port.length() > 5 || port.charAt(0) == '0') {
            return false;
        }
        for (int i = 0; i < port.length(); i++) {
            if (port.charAt(i) < '0' || port.charAt(i) > '9') {
                return false;
            }
        }
        int number = Integer.parseInt(port);
        return number >= 1 && number <= 65535 && number != 443;
    }

    private static boolean lowerCaseHost(String host) {
        if (host.isEmpty() || host.length() > 253) {
            return false;
        }
        String[] labels = host.split("\\.", -1);
        if (labels.length < 2) {
            return false;
        }
        for (String label : labels) {
            boolean edgeHyphen = !label.isEmpty()
                    && (label.charAt(0) == '-' || label.charAt(label.length() - 1) == '-');
            if (label.isEmpty() || label.length() > 63 || edgeHyphen) {
                return false;
            }
            for (int i = 0; i < label.length(); i++) {
                char c = label.charAt(i);
                if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                    return false;
                }
            }
        }
        // A host whose last part is only digits is a number (an IPv4 form), not a name.
        String last = labels[labels.length - 1];
        return !last.chars().allMatch(ch -> ch >= '0' && ch <= '9');
    }

    /**
     * Whether the address the application asked for may receive the code: it equals a registered address, or a
     * registered
     * loopback address with a port inserted. Null and the empty text never match.
     */
    static boolean matches(Collection<String> registered, String requested) {
        if (requested == null || requested.isEmpty() || requested.length() > MAX_LENGTH + 8 || registered == null) {
            return false;
        }
        for (String address : registered) {
            if (address.equals(requested) || loopbackMatch(address, requested)) {
                return true;
            }
        }
        return false;
    }

    private static boolean loopbackMatch(String registered, String requested) {
        String prefix = registered.startsWith(LOOPBACK_V4 + "/") ? LOOPBACK_V4
                : registered.startsWith(LOOPBACK_V6 + "/") ? LOOPBACK_V6 : null;
        if (prefix == null || !requested.startsWith(prefix + ":")) {
            return false;
        }
        String path = registered.substring(prefix.length());
        int portStart = prefix.length() + 1;
        int slash = requested.indexOf('/', portStart);
        if (slash < 0) {
            return false;
        }
        String port = requested.substring(portStart, slash);
        return canonicalLoopbackPort(port) && requested.substring(slash).equals(path);
    }

    private static boolean canonicalLoopbackPort(String port) {
        if (port.isEmpty() || port.length() > 5 || port.charAt(0) == '0') {
            return false;
        }
        for (int i = 0; i < port.length(); i++) {
            if (port.charAt(i) < '0' || port.charAt(i) > '9') {
                return false;
            }
        }
        int number = Integer.parseInt(port);
        return number >= 1 && number <= 65535;
    }

    /** The host part of an address (no port, no path), for the words of the consent screen; empty when it has none. */
    static String hostOf(String address) {
        if (address == null) {
            return "";
        }
        String rest;
        if (address.startsWith(HTTPS)) {
            rest = address.substring(HTTPS.length());
        } else if (address.startsWith("http://")) {
            rest = address.substring("http://".length());
        } else {
            return "";
        }
        int slash = rest.indexOf('/');
        String authority = slash < 0 ? rest : rest.substring(0, slash);
        if (authority.startsWith("[")) {
            int close = authority.indexOf(']');
            return close < 0 ? "" : authority.substring(0, close + 1);
        }
        int colon = authority.indexOf(':');
        return colon < 0 ? authority : authority.substring(0, colon);
    }

    /** The addresses of a list that may be registered, in order, without repeats. */
    static List<String> distinct(List<String> addresses) {
        return addresses.stream().distinct().toList();
    }
}
