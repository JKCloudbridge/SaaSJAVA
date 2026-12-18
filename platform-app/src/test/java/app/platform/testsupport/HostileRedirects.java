package app.platform.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The hostile corpus of the redirect rule of user applications (Sprint 31A, ADR-0297), read from the one file the unit
 * test of the rule and the integration test of the authorization endpoint share. A line is
 * {@code <address the application sends>|<the trick>}; every address must be refused against the registered set below.
 */
public final class HostileRedirects {

    /** The addresses the corpus is judged against: what an administrator registered. */
    public static final List<String> REGISTERED = List.of("https://app.example.test/callback",
            "https://app.example.test:8443/other", "http://127.0.0.1/cb");

    /** One line: the address as the application sends it, and the trick. */
    public record Line(String address, String trick) {
    }

    private HostileRedirects() {
    }

    public static List<Line> lines() throws IOException {
        List<Line> lines = new ArrayList<>();
        try (InputStream in = HostileRedirects.class.getResourceAsStream("/identity/hostile-redirects.txt")) {
            assertThat(in).as("the corpus file").isNotNull();
            for (String raw : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (raw.isBlank() || raw.startsWith("#")) {
                    continue;
                }
                int bar = raw.lastIndexOf('|');
                assertThat(bar).as("a line is  address|trick: " + raw).isGreaterThanOrEqualTo(0);
                lines.add(new Line(unescape(raw.substring(0, bar)), raw.substring(bar + 1).strip()));
            }
        }
        return lines;
    }

    /** Escapes of the file: \s a space, \0 a null character, \t a tab, а the Cyrillic letter that looks like a. */
    private static String unescape(String text) {
        return text.replace("\\s", " ").replace("\\0", "\u0000").replace("\\t", "\t").replace("\\u0430", "а");
    }
}
