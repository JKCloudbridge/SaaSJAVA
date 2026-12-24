package app.platform.sharedkernel.approval;

import java.util.List;

/**
 * Counts and averages over the approval requests the person of the current request may see (R1D, ADR-0313): the
 * approval dataset of the report engine. The approval module implements it from its own tables, the same inversion as
 * {@link ApprovalDecisions}; the report engine asks and draws.
 *
 * <p><strong>Who may see a request is the approval module's own rule, not a second one</strong> (ADR-0146), the one
 * of the list of requests: whoever holds the ability to view every approval, or to manage them, sees the requests of
 * the records they can read; everyone else sees the requests they submitted or hold a task of. An approval grants no
 * access to the record, so a count never names or reveals one. When a question names an application, it narrows the
 * requests of the records a person can read (the application is a fact of the record, which the approval module does
 * not keep); the requests a person sees only because they submitted them or hold a task of them are theirs whatever
 * the application, as the inbox shows them.
 *
 * <p>The dimensions and totals are closed lists ({@link Key}, {@link Total}): a new one is code, never data. Nothing
 * here is a value, a comment or a name of a person.
 */
public interface ApprovalFacts {

    /** What the requests can be grouped by. */
    enum Key {
        /** The process the request runs under (its API name). */
        PROCESS,
        /** {@code PENDING}, {@code APPROVED}, {@code REJECTED}, {@code RECALLED} or {@code CANCELLED}. */
        STATUS,
        /** The step a pending request waits at, from 1; none for a decided one. */
        STEP,
        /** Why nobody can decide the active step right now (a stable key), or none. */
        ATTENTION,
        /** The month the request was sent, {@code yyyy-MM} (UTC). */
        STARTED_MONTH,
        /** The month the request was decided, {@code yyyy-MM} (UTC); none while it is pending. */
        DECIDED_MONTH
    }

    /** What is worked out for each group. */
    enum Total {
        /** The requests of the group. */
        COUNT,
        /** The different records the requests are about. */
        RECORDS,
        /** The average days the pending requests have waited since they were sent, to two places; none without one. */
        AVERAGE_WAITING_DAYS,
        /** The most days a pending request has waited. */
        LARGEST_WAITING_DAYS,
        /** The average days from sending to the decision of the decided requests, to two decimals. */
        AVERAGE_DECISION_DAYS
    }

    /**
     * A question.
     *
     * @param object the API name of the object the records belong to
     * @param application the application whose records are meant, or null for all the person may see
     * @param statuses only requests in these states, or empty for all
     * @param keys what to group by, none for one row
     * @param totals at least one
     */
    record Question(String object, String application, List<String> statuses, List<Key> keys, List<Total> totals) {

        /** Copies the lists. */
        public Question {
            statuses = List.copyOf(statuses);
            keys = List.copyOf(keys);
            totals = List.copyOf(totals);
        }

        /** Prints the shape only. */
        @Override
        public String toString() {
            return "Question[" + keys.size() + " keys, " + totals.size() + " totals]";
        }
    }

    /**
     * The answer: a row for each group, the keys then the totals, each as text, null for no value.
     *
     * @param rows the groups, in the order of the keys, no value last
     * @param atLeast whether more groups existed than the bound allows (never cut in silence)
     */
    record Answer(List<List<String>> rows, boolean atLeast) {

        /** Copies the rows (a cell may be null). */
        public Answer {
            rows = rows.stream().map(row -> java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(row))).toList();
        }

        /** A copy of the rows, so a caller can never change the answer (a cell may be null). */
        @Override
        public List<List<String>> rows() {
            return rows.stream().map(row -> java.util.Collections.unmodifiableList(
                    new java.util.ArrayList<>(row))).toList();
        }
    }

    /**
     * Asks the question for the member of the thread's tenant context.
     *
     * @throws app.platformapi.ApiException {@code NOT_FOUND} on the platform host and when there is no member
     */
    Answer ask(Question question);
}
