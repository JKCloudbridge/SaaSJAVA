package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * A custom page of the organization that may be chosen as one that uses the page service (CP1, ADR-0323).
 *
 * @param apiName the API name of the page
 * @param label what the page is called
 * @param allowed whether it may use the service now
 */
public record PageServicePageView(@NotNull String apiName, @NotNull String label, boolean allowed) {

    /** Prints the API name only: a label is text a person chose. */
    @Override
    public String toString() {
        return "PageServicePageView[" + apiName + "]";
    }
}
