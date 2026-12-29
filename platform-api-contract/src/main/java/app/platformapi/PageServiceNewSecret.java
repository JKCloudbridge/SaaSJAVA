package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * What the calls that make a signing secret answer: the service and the secret, shown this once and never again (CP1,
 * ADR-0323). The platform keeps the secret sealed, because it must sign with it, and gives it to nobody; a secret
 * that was
 * not copied is replaced, not read back. The value prints as redacted and is never logged or audited.
 *
 * @param detail the service after the change
 * @param secret the signing secret, for the service to verify calls with
 */
public record PageServiceNewSecret(@NotNull PageServiceView detail, @NotNull String secret) {

    @Override
    public String toString() {
        return "PageServiceNewSecret[redacted]";
    }
}
