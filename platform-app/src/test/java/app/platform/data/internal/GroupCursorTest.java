package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import org.junit.jupiter.api.Test;

/**
 * The cursor of a page of groups (R1D, ADR-0311): it comes back exactly, whatever characters the values hold, and
 * nothing that is not one of its own cursors is accepted.
 */
class GroupCursorTest {

    @Provide
    Arbitrary<List<String>> values() {
        return Arbitraries.strings().withCharRange(' ', '~').withChars(';', ':', '~', '\u00e9', '\u4e2d')
                .ofMaxLength(30).injectNull(0.3).list().ofMinSize(1).ofMaxSize(3);
    }

    @Property(tries = 300)
    void aCursorComesBackExactlyWhatWentIn(@ForAll("values") List<String> values, @ForAll int returned) {
        int count = Math.abs(returned % 5000);

        GroupCursor decoded = GroupCursor.decode(new GroupCursor("0123456789abcdef", count, values).encode())
                .orElseThrow();

        assertThat(decoded.signature()).isEqualTo("0123456789abcdef");
        assertThat(decoded.returned()).isEqualTo(count);
        assertThat(decoded.values()).containsExactlyElementsOf(values);
    }

    @Test
    void textThatIsNotACursorIsRefusedWithoutAnError() {
        assertThat(GroupCursor.decode(null)).isEmpty();
        assertThat(GroupCursor.decode("")).isEmpty();
        assertThat(GroupCursor.decode("garbage")).isEmpty();
        assertThat(GroupCursor.decode("!!!")).isEmpty();
        assertThat(GroupCursor.decode("x".repeat(9_000))).isEmpty();
        assertThat(GroupCursor.decode(encoded("3:abc;"))).as("a signature and no count").isEmpty();
        assertThat(GroupCursor.decode(encoded("3:abc;1:x;"))).as("a count that is not a number").isEmpty();
        assertThat(GroupCursor.decode(encoded("3:abc;2:-1;"))).as("a negative count").isEmpty();
        assertThat(GroupCursor.decode(encoded("9:abc;1:1;"))).as("a length beyond the text").isEmpty();
        assertThat(GroupCursor.decode(encoded("~;1:1;"))).as("no signature").isEmpty();
    }

    @Test
    void aCursorOfNothingButTheSignatureAndTheCountIsValid() {
        assertThat(GroupCursor.decode(encoded("3:abc;1:4;"))).isPresent();
    }

    @Test
    void itPrintsNothingOfItsValues() {
        assertThat(new GroupCursor("sig", 1, Arrays.asList("secret-plant", null)).toString())
                .doesNotContain("secret-plant");
    }

    private static String encoded(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
