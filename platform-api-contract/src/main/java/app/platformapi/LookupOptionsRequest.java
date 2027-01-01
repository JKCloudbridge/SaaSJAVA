package app.platformapi;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Asks which records a link field could point to (Sprint 19, ADR-0129). The text is part of a name a person typed, so
 * it travels in the body, never in the address (an address is written into the logs of every proxy on the way), and
 * the request never prints.
 *
 * @param text part of the name to look for; left out or empty, the first records in name order
 * @param limit how many to return at most, 1 to 25; left out, 10
 * @param targetObject for a link that can point to several kinds of object: the one to search (ADR-0326); left out, the
 *        first one the member may read
 * @param master for a link to a user on a record that belongs to another: the identifier of that record, whose named
 *        people are offered before everybody else; left out, nobody is put first
 * @param by for a link that offers only some records (ADR-0333): the value the form holds now of the field the offer
 *        depends on, when that field is on this record. It only narrows what is offered; saving asks again with the
 *        value saved
 */
public record LookupOptionsRequest(@Size(max = 200) String text, @Min(0) @Max(100) Integer limit,
        @Size(max = 60) String targetObject, @Size(max = 36) String master, @Size(max = 200) String by) {

    /** A request for a link that points to one object. */
    public LookupOptionsRequest(String text, Integer limit) {
        this(text, limit, null, null, null);
    }

    @Override
    public String toString() {
        return "LookupOptionsRequest[redacted]";
    }
}
