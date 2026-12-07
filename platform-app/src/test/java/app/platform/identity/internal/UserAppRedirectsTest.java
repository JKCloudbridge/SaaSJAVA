package app.platform.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.testsupport.HostileRedirects;
import app.platform.testsupport.HostileRedirects.Line;
import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The redirect rule of user applications (Sprint 31A, ADR-0297): a code goes only to an address that equals a
 * registered
 * one letter for letter, a loopback address may carry a port and nothing else may differ. The hostile corpus is a file,
 * one line for each trick; a new trick is one more line.
 */
class UserAppRedirectsTest {

    private static final List<String> REGISTERED = HostileRedirects.REGISTERED;

    private static List<Line> corpus() throws IOException {
        return HostileRedirects.lines();
    }

    @Test
    void everyLineOfTheHostileCorpusIsRefused() throws IOException {
        List<Line> corpus = corpus();

        assertThat(corpus).as("the corpus has real content").hasSizeGreaterThan(80);
        for (Line line : corpus) {
            assertThat(UserAppRedirects.matches(REGISTERED, line.address()))
                    .as("must not match: " + line.trick()).isFalse();
        }
    }

    @Test
    void everyTrickIsDescribedOnceAndNoAddressIsRepeated() throws IOException {
        List<Line> corpus = corpus();

        assertThat(corpus.stream().map(Line::address).distinct().count()).isEqualTo(corpus.size());
        assertThat(corpus).allSatisfy(line -> assertThat(line.trick()).isNotBlank());
    }

    @Test
    void aRegisteredAddressMatchesItselfAndNothingElseRegistered() {
        assertThat(UserAppRedirects.matches(REGISTERED, "https://app.example.test/callback")).isTrue();
        assertThat(UserAppRedirects.matches(REGISTERED, "https://app.example.test:8443/other")).isTrue();
        assertThat(UserAppRedirects.matches(REGISTERED, "http://127.0.0.1/cb")).isTrue();
        assertThat(UserAppRedirects.matches(List.of(), "https://app.example.test/callback")).isFalse();
        assertThat(UserAppRedirects.matches(REGISTERED, null)).isFalse();
        assertThat(UserAppRedirects.matches(null, "https://app.example.test/callback")).isFalse();
    }

    @Test
    void aLoopbackAddressMayCarryAnyPortAndNothingElseMayDiffer() {
        assertThat(UserAppRedirects.matches(REGISTERED, "http://127.0.0.1:1/cb")).isTrue();
        assertThat(UserAppRedirects.matches(REGISTERED, "http://127.0.0.1:8080/cb")).isTrue();
        assertThat(UserAppRedirects.matches(REGISTERED, "http://127.0.0.1:65535/cb")).isTrue();
        assertThat(UserAppRedirects.matches(List.of("http://[::1]/cb"), "http://[::1]:53211/cb")).isTrue();
        assertThat(UserAppRedirects.matches(List.of("http://[::1]/cb"), "http://[::1]:53211/other")).isFalse();
        assertThat(UserAppRedirects.matches(List.of("http://[::1]/cb"), "http://127.0.0.1:53211/cb")).isFalse();
    }

    @Test
    void aWebAddressNeverGainsAPortThroughTheLoopbackRule() {
        assertThat(UserAppRedirects.matches(List.of("https://app.example.test/callback"),
                "https://app.example.test:8080/callback")).isFalse();
    }

    @Test
    void whatMayBeRegisteredIsOnlyTheExactFormsTheRuleCanHold() {
        List<String> fine = List.of("https://app.example.test/callback", "https://app.example.test:8443/cb/done",
                "https://a.b.c.example.test/x-y_z.html", "http://127.0.0.1/cb", "http://[::1]/callback",
                "https://app.example.test/");
        for (String address : fine) {
            assertThat(UserAppRedirects.problemWith(address)).as(address).isEmpty();
        }
    }

    @Test
    void whatMayNotBeRegisteredIsRefusedWithWordsThatQuoteNothing() {
        List<String> refused = List.of("", "app.example.test/callback", "http://app.example.test/callback",
                "https://App.example.test/callback", "https://app.example.test", "https://app.example.test:443/cb",
                "https://app.example.test:0/cb", "https://app.example.test:99999/cb", "https://localhost/cb",
                "https://10.0.0.1/cb", "https://app.example.test/cb?x=1", "https://app.example.test/cb#f",
                "https://*.example.test/cb", "https://user@app.example.test/cb", "https://app.example.test/%63b",
                "https://app.example.test/cb/../x", "https://app.example.test//cb", "https://app.example.test/c b",
                "https://app.example.test/c\\b", "https://app.example.test./cb", "https://-app.example.test/cb",
                "https://аpp.example.test/cb", "http://127.0.0.1:8080/cb", "http://localhost/cb",
                "http://127.0.0.1", "myapp://callback", "javascript:alert(1)", "https://app.example.test/cb*");
        for (String address : refused) {
            assertThat(UserAppRedirects.problemWith(address)).as("must be refused: " + address).isPresent();
            UserAppRedirects.problemWith(address).ifPresent(words -> {
                if (address.length() > 3) {
                    assertThat(words).as("the words never quote the address").doesNotContain(address);
                }
            });
        }
    }

    @Test
    void anAddressOfMoreThanTheMostIsRefused() {
        String longPath = "https://app.example.test/" + "a".repeat(UserAppRedirects.MAX_LENGTH);

        assertThat(UserAppRedirects.problemWith(longPath)).isPresent();
        assertThat(UserAppRedirects.matches(List.of(longPath), longPath)).isFalse();
    }

    @Test
    void theHostIsReadForTheConsentScreenWithoutThePortOrThePath() {
        assertThat(UserAppRedirects.hostOf("https://app.example.test/callback")).isEqualTo("app.example.test");
        assertThat(UserAppRedirects.hostOf("https://app.example.test:8443/cb")).isEqualTo("app.example.test");
        assertThat(UserAppRedirects.hostOf("http://127.0.0.1/cb")).isEqualTo("127.0.0.1");
        assertThat(UserAppRedirects.hostOf("http://[::1]:8080/cb")).isEqualTo("[::1]");
        assertThat(UserAppRedirects.hostOf("nonsense")).isEmpty();
        assertThat(UserAppRedirects.hostOf(null)).isEmpty();
    }

    @Test
    void addressesAreListedOnceEach() {
        assertThat(UserAppRedirects.distinct(List.of("https://a.example.test/x", "https://a.example.test/x",
                "https://b.example.test/x"))).containsExactly("https://a.example.test/x", "https://b.example.test/x");
        assertThat(UserAppRedirects.MAX_ADDRESSES).as("the database holds the same number").isEqualTo(5);
    }
}
