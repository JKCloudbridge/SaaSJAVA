package app.platform.integration.internal;

/**
 * The shape of the path a custom page may ask for below the address of the organization's page service (CP1, ADR-0323).
 * A path is never registered: any short relative path is passed on, so the shape is the whole defence. It is a plain
 * path and nothing else: it starts with one slash; each segment is made of letters, digits, dash, underscore and dot,
 * is
 * not empty and not made of dots alone; and there is no query, fragment, escape, colon, at sign, backslash, space or
 * host.
 * A path that is not exactly that is refused, never repaired.
 */
final class PageServicePaths {

    /** What the check found. */
    record Check(boolean ok, String problem) {

        static Check accepted() {
            return new Check(true, null);
        }

        static Check refused(String problem) {
            return new Check(false, problem);
        }
    }

    private static final int MAX_SEGMENT = 80;

    private PageServicePaths() {
    }

    /** Whether the path is acceptable, with the platform's own words when it is not. */
    static Check check(String path, int maxChars) {
        if (path == null || path.isEmpty() || path.charAt(0) != '/') {
            return Check.refused("The path must start with a slash, for example /orders/total.");
        }
        if (path.length() < 2 || path.length() > maxChars) {
            return Check.refused("The path must have between 2 and " + maxChars + " characters.");
        }
        int start = 1;
        while (start <= path.length()) {
            int end = path.indexOf('/', start);
            String segment = path.substring(start, end < 0 ? path.length() : end);
            if (segment.isEmpty()) {
                return Check.refused("The path must not have an empty part: no two slashes in a row and no slash at "
                        + "the end.");
            }
            if (segment.length() > MAX_SEGMENT) {
                return Check.refused("A part of the path is longer than " + MAX_SEGMENT + " characters.");
            }
            if (segment.chars().allMatch(c -> c == '.')) {
                return Check.refused("The path must not have a part made of dots only.");
            }
            for (int i = 0; i < segment.length(); i++) {
                char c = segment.charAt(i);
                boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                        || c == '-' || c == '_' || c == '.';
                if (!allowed) {
                    return Check.refused("The path may use letters, digits, dash, underscore, dot and slash only: "
                            + "no query, no escape, no space and no address.");
                }
            }
            if (end < 0) {
                break;
            }
            start = end + 1;
        }
        return Check.accepted();
    }

    /** Whether the identifier a page gives its request has the shape of one. */
    static boolean isRequestId(String value) {
        return value != null && value.length() >= 1 && value.length() <= 64 && value.chars().allMatch(
                c -> (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-'
                        || c == '_');
    }
}
