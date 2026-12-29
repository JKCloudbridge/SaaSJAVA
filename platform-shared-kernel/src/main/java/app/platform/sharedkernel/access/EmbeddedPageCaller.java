package app.platform.sharedkernel.access;

import java.util.Optional;

/**
 * Which custom page the current request comes from, when it came with the access token of a custom page's script (CP1,
 * ADR-0323). The identity module implements it from the token the request proved itself with, so a module that serves
 * the page service never reads the security framework's holder, and the page is never taken from the request: it was
 * checked when the token was issued and is read back from the token.
 */
public interface EmbeddedPageCaller {

    /**
     * The API name of the page the token was issued for, or empty when the caller did not use the token of a script, or
     * the token was issued without the page being checked.
     */
    Optional<String> checkedPage();
}
