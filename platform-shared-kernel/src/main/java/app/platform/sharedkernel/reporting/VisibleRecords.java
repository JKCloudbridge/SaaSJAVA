package app.platform.sharedkernel.reporting;

import java.util.List;
import java.util.Optional;

/**
 * Which records of an object the person of the current request may read, as a statement fragment (R1, ADR-0307
 * decision 2). The module that keeps the records ({@code data}) implements it with the very statement builder the
 * lists use, so the identifiers a report counts are the identifiers the same person's lists show: there is no second
 * rule for who may see a record (ADR-0115, ADR-0118).
 *
 * <p>The module that keeps the values to be totalled embeds the fragment in its own statement. Neither names the
 * other's table. Implementations answer for the organization and the member of the thread's tenant context and run in
 * the caller's transaction, which must have been opened after the context.
 */
public interface VisibleRecords {

    /**
     * The identifiers of the live records of the object that the person may read and that meet the conditions.
     *
     * @param object the API name of the object
     * @param platformConditions conditions the platform itself applies (a default such as "approved only"): they are
     *        judged whatever the person may read of the fields, as the condition of a sharing rule is
     * @param viewerConditions conditions the person chose: they count only on fields the person may read
     * @return the fragment, or empty when the person reads none of this object's records, when the object is unknown or
     *         not theirs to read, or when a chosen condition names a field they may not read; the three answer alike
     */
    Optional<RecordFragment> visibleIds(String object, List<HeaderCondition> platformConditions,
            List<HeaderCondition> viewerConditions);
}
