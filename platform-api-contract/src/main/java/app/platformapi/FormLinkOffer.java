package app.platformapi;

import jakarta.validation.constraints.NotNull;

/**
 * A link that offers only some records (AP2, ADR-0333), as its picker needs to know it. Which records are offered is
 * the server's answer; these are the words and what to send.
 *
 * @param by the field whose value the offer depends on
 * @param from the link of this record to the record that holds {@code by}, or null when this record holds it
 * @param optional whether every record is offered while {@code by} is empty
 * @param chooseWords what to say while {@code by} is empty and nothing is offered
 * @param noneWords what to say when nothing is offered
 */
public record FormLinkOffer(@NotNull String by, String from, boolean optional, @NotNull String chooseWords,
        @NotNull String noneWords) {
}
