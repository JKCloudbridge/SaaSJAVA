package app.platform.approval.internal;

import app.platform.approval.internal.ApprovalCaller.Member;
import app.platform.security.Ability;
import app.platform.sharedkernel.approval.ApprovalFacts;
import app.platform.sharedkernel.reporting.HeaderCondition;
import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sharedkernel.reporting.VisibleRecords;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The approval dataset (R1D, ADR-0313): one statement over the approval requests, narrowed by the rule of who may see
 * a request (ADR-0146) and nothing else. The rule is that of the list of requests ({@code ApprovalViews.instances}):
 * whoever holds {@code approvals.view-all} or {@code approvals.manage} sees the requests of the records they can read,
 * which the record store says through {@link VisibleRecords} (the fragment is embedded here; this class names no table
 * of another module); everyone else sees the requests they submitted or hold a task of (the clause of
 * {@code ApprovalStore.narrow}). A question that names an application counts
 * only requests whose record the person can read and that belongs to it.
 *
 * <p>Every name in the text is a constant of the closed lists; the object, the states and the person are parameters.
 * Nothing typed, no count and no name reaches a log.
 */
@Component
@Transactional(readOnly = true)
class DefaultApprovalFacts implements ApprovalFacts {

    /** The most groups one question returns; one more is read to tell whether there were more. */
    static final int MAX_GROUPS = 500;
    private static final String WAITING = "extract(epoch from (cast(:now as timestamptz) - i.started_at)) / 86400";
    private static final String DECISION = "extract(epoch from (i.finished_at - i.started_at)) / 86400";

    private final JdbcClient jdbc;
    private final ApprovalCaller callers;
    private final VisibleRecords visible;
    private final Clock clock;

    DefaultApprovalFacts(JdbcClient jdbc, ApprovalCaller callers, VisibleRecords visible, Clock clock) {
        this.jdbc = jdbc;
        this.callers = callers;
        this.visible = visible;
        this.clock = clock;
    }

    @Override
    public Answer ask(Question question) {
        Member member = callers.require();
        Map<String, Object> parameters = new java.util.LinkedHashMap<>();
        parameters.put("viewer", member.userId());
        parameters.put("object", question.object());
        parameters.put("now", java.sql.Timestamp.from(clock.instant()));

        // The rule of the list of requests (ApprovalViews.instances): whoever holds the ability to view every
        // approval, or to manage them, sees the requests of the records they can read; everyone else sees what they
        // submitted or were asked to decide. The application is a fact of the record, so it narrows only the first
        // kind of person (a reviewer cannot read the header, and their own requests are theirs whatever it says).
        String who;
        if (callers.has(member, Ability.APPROVALS_VIEW_ALL) || callers.has(member, Ability.APPROVALS_MANAGE)) {
            List<HeaderCondition> platform = question.application() == null ? List.of()
                    : List.of(new HeaderCondition("application", List.of(question.application())));
            Optional<RecordFragment> readable = visible.visibleIds(question.object(), platform, List.of());
            if (readable.isEmpty()) {
                return new Answer(List.of(), false);
            }
            who = "i.record_id in (" + embed(readable.get(), "v", parameters) + ")";
        } else {
            who = "i.submitted_by = :viewer or exists (select 1 from approval_assignment av "
                    + "where av.instance_id = i.id and av.assignee_id = :viewer and av.deleted_at is null)";
        }
        StringBuilder where = new StringBuilder("i.deleted_at is null and i.object_api_name = :object and (" + who
                + ")");
        if (!question.statuses().isEmpty()) {
            where.append(" and i.status = any(cast(string_to_array(:statuses, ',') as text[]))");
            parameters.put("statuses", String.join(",", question.statuses()));
        }

        List<String> select = new ArrayList<>();
        for (Key key : question.keys()) {
            select.add("cast(" + key(key) + " as text)");
        }
        for (Total total : question.totals()) {
            select.add("cast(" + total(total) + " as text)");
        }
        List<String> positions = new ArrayList<>();
        for (int index = 0; index < question.keys().size(); index++) {
            positions.add(Integer.toString(index + 1));
        }
        String sql = "select " + String.join(", ", select) + " from approval_instance i where " + where
                + (positions.isEmpty() ? "" : " group by " + String.join(", ", positions) + " order by "
                        + String.join(" nulls last, ", positions) + " nulls last") + " limit " + (MAX_GROUPS + 1);
        JdbcClient.StatementSpec spec = jdbc.sql(sql);
        for (Map.Entry<String, Object> parameter : parameters.entrySet()) {
            spec = spec.param(parameter.getKey(), parameter.getValue());
        }
        int width = select.size();
        List<List<String>> rows = spec.query((rs, row) -> {
            List<String> cells = new ArrayList<>();
            for (int index = 1; index <= width; index++) {
                cells.add(rs.getString(index));
            }
            return cells;
        }).list();
        boolean more = rows.size() > MAX_GROUPS;
        return new Answer(more ? rows.subList(0, MAX_GROUPS) : rows, more);
    }

    /** The fragment's text with its parameters renamed under a prefix, so two fragments cannot meet. */
    private static String embed(RecordFragment fragment, String prefix, Map<String, Object> parameters) {
        String text = fragment.sql();
        for (Map.Entry<String, Object> parameter : fragment.parameters().entrySet()) {
            String renamed = prefix + parameter.getKey();
            text = text.replaceAll(":" + parameter.getKey() + "\\b", ":" + renamed);
            parameters.put(renamed, parameter.getValue());
        }
        return text;
    }

    private static String key(Key key) {
        return switch (key) {
            case PROCESS -> "i.process_api_name";
            case STATUS -> "i.status";
            case STEP -> "i.current_step";
            case ATTENTION -> "i.attention";
            case STARTED_MONTH -> "to_char(i.started_at at time zone 'UTC', 'YYYY-MM')";
            case DECIDED_MONTH -> "to_char(i.finished_at at time zone 'UTC', 'YYYY-MM')";
        };
    }

    private static String total(Total total) {
        return switch (total) {
            case COUNT -> "count(*)";
            case RECORDS -> "count(distinct i.record_id)";
            case AVERAGE_WAITING_DAYS -> "round(avg(" + WAITING + ") filter (where i.status = 'PENDING'), 2)";
            case LARGEST_WAITING_DAYS -> "round(max(" + WAITING + ") filter (where i.status = 'PENDING'), 2)";
            case AVERAGE_DECISION_DAYS -> "round(avg(" + DECISION + ") filter (where i.status <> 'PENDING'), 2)";
        };
    }
}
