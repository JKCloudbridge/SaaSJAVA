package app.platform.identity.internal;

import java.util.Optional;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

/**
 * The two kinds of connected application (Sprint 31A, ADR-0296).
 *
 * <ul>
 *   <li>{@link #MACHINE} (Sprint 31): the organization's own software. It acts as the member who registered it, for
 *       ever, and obtains its tokens with the client-credentials flow. Its identifier starts with {@code ca_}.</li>
 *   <li>{@link #USER_APP}: software made by someone else that a person lets act for them. It has no fixed member; it
 *       acts as whoever consented, within what they agreed to, until they take it back, and obtains its tokens with the
 *       authorization-code flow (with PKCE) and, when it was allowed, a rotating refresh token. Its identifier starts
 *       with {@code ua_}, so the kind can be told from the identifier alone, before anything is read.</li>
 * </ul>
 *
 * <p>The kind decides which flow an application may use: a machine application can never start an authorization-code
 * flow, and a user application can never ask for client credentials. The database holds the same ties between the kind
 * and the columns (V098); this is the one place the application states them.
 */
enum ClientKind {

    MACHINE("ca_"),
    USER_APP("ua_");

    private final String idPrefix;

    ClientKind(String idPrefix) {
        this.idPrefix = idPrefix;
    }

    /** The start of every client identifier of this kind. */
    String idPrefix() {
        return idPrefix;
    }

    /** Whether the application acts as one member fixed at registration. */
    boolean actsAsFixedMember() {
        return this == MACHINE;
    }

    /** Whether an application of this kind may use the grant type at the token endpoint. */
    boolean mayUse(AuthorizationGrantType grant) {
        return switch (this) {
            case MACHINE -> AuthorizationGrantType.CLIENT_CREDENTIALS.equals(grant);
            case USER_APP -> AuthorizationGrantType.AUTHORIZATION_CODE.equals(grant)
                    || AuthorizationGrantType.REFRESH_TOKEN.equals(grant);
        };
    }

    /** The kind a client identifier says it is, or empty when it is neither shape. */
    static Optional<ClientKind> ofClientId(String clientId) {
        if (clientId == null || clientId.length() > 40) {
            return Optional.empty();
        }
        for (ClientKind kind : values()) {
            if (clientId.startsWith(kind.idPrefix)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }

    /** Reads the stored text of the kind; anything unknown is empty. */
    static Optional<ClientKind> parse(String stored) {
        for (ClientKind kind : values()) {
            if (kind.name().equals(stored)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }

    /**
     * Whether the columns that depend on the kind agree with it (the same rule as the database check
     * {@code oauth_client_kind_shape}): a machine application names its member, is confidential and never refreshes; a
     * user application names no member.
     */
    static boolean consistent(ClientKind kind, boolean namesAMember, boolean confidential, boolean allowsRefresh) {
        return switch (kind) {
            case MACHINE -> namesAMember && confidential && !allowsRefresh;
            case USER_APP -> !namesAMember;
        };
    }
}
