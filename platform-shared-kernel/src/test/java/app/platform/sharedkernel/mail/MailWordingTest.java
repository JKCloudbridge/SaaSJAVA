package app.platform.sharedkernel.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

/** The rules of a mail text an organization writes. */
class MailWordingTest {

    @Test
    void aValueEntersOnlyThroughAPlaceholderAndAMissingOneIsADash() {
        assertThat(MailWording.names("{title} on {startDate} and {title}, {note__c}"))
                .containsExactly("title", "startDate", "note__c");
        assertThat(MailWording.fill("{title} on {startDate}.", Map.of("title", "A $1 audit")))
                .isEqualTo("A $1 audit on -.");
    }

    @Test
    void aLinkAnAddressMarkupAndAStrayBraceAreRefused() {
        assertThat(MailWording.problem("Tomorrow: {title}.")).isEmpty();
        assertThat(MailWording.problem("See www.example.test")).isPresent();
        assertThat(MailWording.problem("Write to user-a@example.test")).isPresent();
        assertThat(MailWording.problem("<b>now</b>")).isPresent();
        assertThat(MailWording.problem("{title")).isPresent();
    }
}
