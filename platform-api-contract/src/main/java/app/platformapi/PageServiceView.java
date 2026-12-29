package app.platformapi;

import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The page service of an organization as an administrator sees it (CP1, ADR-0323): the one address its custom pages
 * call
 * through the platform. The address is the organization's own data and appears only here, on its own screen. It never
 * carries a secret.
 *
 * @param id the identifier of the service
 * @param address the https address calls are sent to
 * @param state {@code DISABLED}, {@code ACTIVE} or {@code FAILING}
 * @param running whether calls are made now (it is switched on, the plan has the feature and the kill switch is on)
 * @param disabledReason why it is switched off: {@code new}, {@code switched_off}, {@code changed}, or null
 * @param verified whether the address answered a signed test as it stands now
 * @param verifiedAt when it did, or null
 * @param secretNumber the number of the signing secret in use
 * @param secretMadeAt when that secret was made
 * @param previousSecretUntil while a replaced secret still signs too, when it stops; otherwise null
 * @param allPages whether every custom page of the organization, later ones included, may use the service
 * @param pages the pages that may use it: every page that exists when {@code allPages}, else the chosen ones that exist
 * @param circuit {@code CLOSED}, {@code OPEN} or {@code HALF_OPEN}: whether the platform is holding calls back
 * @param lastSuccessAt when a call was last answered, or null
 * @param lastFailureAt when a call last failed, or null
 * @param lastFailureReason the stable reason of that failure, or null
 * @param lastFailureWords the platform's own sentence for it, or null
 * @param createdAt when it was made
 * @param version the version read; a change carries it back
 */
public record PageServiceView(@NotNull UUID id, @NotNull String address, @NotNull String state, boolean running,
        String disabledReason, boolean verified, Instant verifiedAt, int secretNumber, @NotNull Instant secretMadeAt,
        Instant previousSecretUntil, boolean allPages, @NotNull List<PageServicePageView> pages,
        @NotNull String circuit, Instant lastSuccessAt, Instant lastFailureAt, String lastFailureReason,
        String lastFailureWords, @NotNull Instant createdAt, long version) {

    public PageServiceView {
        pages = List.copyOf(pages);
    }

    /** Prints nothing: the address is the organization's own words and must not reach a log. */
    @Override
    public String toString() {
        return "PageServiceView[redacted]";
    }
}
