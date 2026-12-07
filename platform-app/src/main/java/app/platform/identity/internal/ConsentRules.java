package app.platform.identity.internal;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * When a person must be asked, and who may answer (Sprint 31A, ADR-0299). Pure; the screen shows what the server says
 * and
 * decides nothing.
 *
 * <p><strong>Consent is asked once for a person, an application and a set of scopes, remembered, and asked again only
 * when the application asks for more than was agreed.</strong> It is never skipped for lack of a first consent, not
 * even
 * for an application the same organization registered: there is no "trusted application" and no flag that turns the
 * question off. A consent that covers everything the application now asks for needs no new answer (the person's session
 * and the consent still exist, so the flow is silent); one that covers less is asked about the scopes that are new, and
 * the new consent holds the old scopes and the new ones together.
 *
 * <p>Only an <em>active member</em> of the organization whose host the request arrived on can consent: a person who
 * left, was suspended or was deactivated cannot, and a consent given earlier by such a person stops working with the
 * grants that hang on it.
 */
final class ConsentRules {

    /** What the next request of an application needs from the person. */
    enum Need {
        /** No consent exists: the person is asked. */
        ASK_FIRST,
        /** A consent exists but covers less than is asked: the person is asked again. */
        ASK_MORE,
        /** A consent covers everything that is asked: no question. */
        NONE
    }

    private ConsentRules() {
    }

    /** Whether the consented scopes include every requested scope (and something is requested). */
    static boolean covers(Collection<String> consented, Collection<String> requested) {
        return consented != null && requested != null && !requested.isEmpty() && consented.containsAll(requested);
    }

    /** What is needed, given the live consent of the person for the application (null: none) and the request. */
    static Need need(Collection<String> consentedOrNull, Collection<String> requested) {
        if (consentedOrNull == null) {
            return Need.ASK_FIRST;
        }
        return covers(consentedOrNull, requested) ? Need.NONE : Need.ASK_MORE;
    }

    /** The scopes of the consent a decision makes: what was agreed before and now, in catalogue order. */
    static List<String> after(Collection<String> consentedOrNull, Collection<String> requested) {
        Set<String> union = new LinkedHashSet<>();
        if (consentedOrNull != null) {
            union.addAll(consentedOrNull);
        }
        union.addAll(requested);
        return ClientScopes.normalize(List.copyOf(union)).orElse(List.of());
    }

    /** The requested scopes the person has not agreed to yet. */
    static List<String> added(Collection<String> consentedOrNull, Collection<String> requested) {
        return requested.stream().filter(scope -> consentedOrNull == null || !consentedOrNull.contains(scope))
                .toList();
    }

    /** Whether the person may give or refuse consent: an active user with an active membership of the organization. */
    static boolean mayAnswer(boolean userActive, boolean membershipActive) {
        return userActive && membershipActive;
    }
}
