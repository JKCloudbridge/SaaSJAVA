package app.platform.data.internal;

import app.platform.sharedkernel.notice.NoticeDestination;
import app.platformapi.LookupLinkView;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Where a link to a record leads (ADR-0326). A record that has a screen of its own, such as a template or a fill-in,
 * is opened there: the module that owns it says where through {@link NoticeDestination}, asking the caller's own read
 * right again. Every other record is opened on its ordinary page, which the browser knows.
 *
 * <p>Called with no transaction open: a destination opens its own, and a refusal inside it must not mark another one
 * rollback-only.
 */
@Component
class LinkAddresses {

    private final ObjectProvider<NoticeDestination> destinations;

    LinkAddresses(ObjectProvider<NoticeDestination> destinations) {
        this.destinations = destinations;
    }

    /**
     * @param objects each record the caller may read, with the API name of its object
     */
    Map<String, LookupLinkView> of(Map<String, String> objects) {
        Map<String, LookupLinkView> links = new LinkedHashMap<>();
        objects.forEach((id, object) -> {
            String path = destinations.orderedStream().filter(destination -> destination.serves(object)).findFirst()
                    .flatMap(destination -> destination.readablePath(object, UUID.fromString(id), Map.of()))
                    .orElse(null);
            links.put(id, new LookupLinkView(object, path));
        });
        return links;
    }
}
