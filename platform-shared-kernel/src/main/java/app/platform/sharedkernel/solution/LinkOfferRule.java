package app.platform.sharedkernel.solution;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Which records a link may offer for the value of another field (AP2, ADR-0333): an object's file names a rule on a
 * link, and the module that knows the linked records answers it. The record store asks the same question when it
 * offers the choices and when a link is saved, so a record that is not offered cannot be linked by hand either.
 *
 * <p>The rule only narrows. Who may read a record stays the record store's own question, asked besides this one.
 * Nothing asked or answered is ever logged.
 */
public interface LinkOfferRule {

    /** The name an object's file gives this rule. */
    String rule();


    /**
     * The candidates the rule admits, in the organization of the thread's tenant context.
     *
     * @param object the object of the linked records
     * @param value the value of the field the offer depends on, never blank
     * @param candidates the identifiers asked about
     * @return those admitted; empty when none is
     */
    Set<UUID> admitted(String object, String value, Collection<UUID> candidates);
}
