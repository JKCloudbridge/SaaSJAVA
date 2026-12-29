package app.platformapi;

import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Chooses which custom pages may use the page service (CP1, ADR-0323). {@code allPages} true lets every page, those
 * made
 * later too, use it; false limits it to the pages listed (an empty list lets none use it). May be changed while the
 * service is switched on.
 *
 * @param allPages whether every custom page may use the service
 * @param pages the API names of the pages that may, used only when {@code allPages} is false
 * @param version the version read
 */
public record SavePageServicePagesRequest(boolean allPages, @Size(max = 50) List<@Size(max = 80) String> pages,
        long version) {

    public SavePageServicePagesRequest {
        pages = pages == null ? List.of() : List.copyOf(pages);
    }
}
