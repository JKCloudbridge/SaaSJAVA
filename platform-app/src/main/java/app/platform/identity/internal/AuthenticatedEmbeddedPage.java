package app.platform.identity.internal;

import app.platform.sharedkernel.access.EmbeddedPageCaller;
import java.util.Optional;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthentication;
import org.springframework.stereotype.Component;

/**
 * Tells the page service which page a call comes from, from the token the request proved itself with (CP1, ADR-0323).
 * The
 * page was checked when the token was issued; nothing in the request names it.
 */
@Component
class AuthenticatedEmbeddedPage implements EmbeddedPageCaller {

    @Override
    public Optional<String> checkedPage() {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof BearerTokenAuthentication token
                && Boolean.TRUE.equals(token.getTokenAttributes().get(TokenAuthentication.EMBEDDED_ATTRIBUTE))
                && token.getTokenAttributes().get(TokenAuthentication.PAGE_ATTRIBUTE) instanceof String page
                && !page.isEmpty()) {
            return Optional.of(page);
        }
        return Optional.empty();
    }
}
