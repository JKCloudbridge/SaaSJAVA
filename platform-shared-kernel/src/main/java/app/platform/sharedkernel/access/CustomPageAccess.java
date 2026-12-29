package app.platform.sharedkernel.access;

/**
 * Whether the member of the current request may open a custom page (CP1, ADR-0323). The module that knows the member's
 * applications and record pages implements it; the identity module asks it before it hands the script of a page an
 * access token, so a token never names a page its holder could not have opened. It decides nothing about data: the data
 * interface still judges every call by the member's own permissions.
 */
public interface CustomPageAccess {

    /**
     * Whether the signed-in member of the request may open the page: some application they see lists a tab that shows
     * it, or a record page of an object they may read shows it. The same answer for a page that does not exist.
     *
     * @param customPageApiName the API name of the custom page
     */
    boolean mayOpen(String customPageApiName);
}
