package app.platformapi;

/**
 * Switches the page service on (CP1, ADR-0323).
 *
 * @param version the version read
 */
public record PageServiceEnableRequest(long version) {
}
