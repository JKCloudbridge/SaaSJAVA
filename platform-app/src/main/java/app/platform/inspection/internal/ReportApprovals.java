package app.platform.inspection.internal;

import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportColumnView;
import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportDatasetView;
import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportPartView;
import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportRequest;
import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportResultView;
import app.platform.sharedkernel.approval.ApprovalFacts;
import app.platform.sharedkernel.approval.ApprovalFacts.Key;
import app.platform.sharedkernel.approval.ApprovalFacts.Total;
import app.platformapi.ApiException;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The approval dataset of the report engine (R1D, ADR-0313): counts and averages over the approval requests of one
 * object, asked of {@link ApprovalFacts}, which the approval module implements under its own rule of who may see a
 * request. This class adds no rule of its own about who sees what; it checks the shape of the question in fixed words
 * with stable codes and turns the answer into a table. Nothing typed reaches a log, an audit record or a metric.
 */
@Service
@Transactional(readOnly = true)
class ReportApprovals {

    private static final int MAX_KEYS = 3;
    private static final Set<String> STATUSES = Set.of("PENDING", "APPROVED", "REJECTED", "RECALLED", "CANCELLED");
    private static final Map<Key, String> KEYS = Map.of(Key.PROCESS, "Process", Key.STATUS, "Status",
            Key.STEP, "Step it waits at", Key.ATTENTION, "Why nobody can decide", Key.STARTED_MONTH, "Month sent",
            Key.DECIDED_MONTH, "Month decided");
    private static final Map<Total, String> TOTALS = Map.of(Total.COUNT, "Requests", Total.RECORDS, "Records",
            Total.AVERAGE_WAITING_DAYS, "Average days waiting", Total.LARGEST_WAITING_DAYS, "Most days waiting",
            Total.AVERAGE_DECISION_DAYS, "Average days to decide");

    private final ApprovalFacts facts;
    private final ReportProperties properties;
    private final MeterRegistry meters;

    ReportApprovals(ApprovalFacts facts, ReportProperties properties, MeterRegistry meters) {
        this.facts = facts;
        this.properties = properties;
        this.meters = meters;
    }

    /** What the dataset offers; the same for everyone, because the lists are closed. */
    ApprovalReportDatasetView describe() {
        open();
        List<ApprovalReportPartView> keys = new ArrayList<>();
        for (Key key : Key.values()) {
            keys.add(new ApprovalReportPartView(key.name(), KEYS.get(key), "TEXT"));
        }
        List<ApprovalReportPartView> totals = new ArrayList<>();
        for (Total total : Total.values()) {
            totals.add(new ApprovalReportPartView(total.name(), TOTALS.get(total), "NUMBER"));
        }
        return new ApprovalReportDatasetView(keys, totals, List.of("PENDING", "APPROVED", "REJECTED", "RECALLED",
                "CANCELLED"), MAX_KEYS);
    }

    ApprovalReportResultView run(RecordSet set, String object, ApprovalReportRequest request) {
        long started = System.nanoTime();
        String result = "refused";
        try {
            open();
            ApprovalReportResultView view = work(set, object, request == null
                    ? new ApprovalReportRequest(null, null, null) : request);
            result = "ok";
            return view;
        } finally {
            meters.counter("platform.reports.approvals", "result", result).increment();
            meters.timer("platform.reports.approvals.duration").record(Duration.ofNanos(System.nanoTime() - started));
        }
    }

    private ApprovalReportResultView work(RecordSet set, String object, ApprovalReportRequest request) {
        Map<String, List<String>> problems = new LinkedHashMap<>();
        Set<String> codes = new LinkedHashSet<>();
        List<Key> keys = new ArrayList<>();
        List<String> askedKeys = request.keys() == null ? List.of() : request.keys();
        if (askedKeys.size() > MAX_KEYS) {
            problems.put("keys", List.of("Group by at most " + MAX_KEYS + " things."));
            codes.add("too_many_keys");
        }
        for (int index = 0; index < askedKeys.size(); index++) {
            Key key = parse(Key.class, askedKeys.get(index));
            if (key == null) {
                problems.put("keys[" + index + "]", List.of("Choose something to group by from the list."));
                codes.add("unknown_key");
            } else if (keys.contains(key)) {
                problems.put("keys[" + index + "]", List.of("Each can be used once."));
                codes.add("repeated_key");
            } else {
                keys.add(key);
            }
        }
        List<Total> totals = new ArrayList<>();
        List<String> askedTotals = request.totals() == null ? List.of() : request.totals();
        if (askedTotals.isEmpty()) {
            problems.put("totals", List.of("Ask for at least one total."));
            codes.add("no_total");
        }
        for (int index = 0; index < askedTotals.size(); index++) {
            Total total = parse(Total.class, askedTotals.get(index));
            if (total == null) {
                problems.put("totals[" + index + "]", List.of("Choose a total from the list."));
                codes.add("unknown_total");
            } else if (totals.contains(total)) {
                problems.put("totals[" + index + "]", List.of("Each can be used once."));
                codes.add("repeated_total");
            } else {
                totals.add(total);
            }
        }
        List<String> statuses = request.statuses() == null ? List.of() : request.statuses();
        for (int index = 0; index < statuses.size(); index++) {
            if (statuses.get(index) == null || !STATUSES.contains(statuses.get(index))) {
                problems.put("statuses[" + index + "]", List.of("Choose a state from the list."));
                codes.add("bad_status");
            }
        }
        if (!problems.isEmpty()) {
            problems.put("code", List.copyOf(codes));
            throw ApiException.validation(problems);
        }
        // The application is named only for the sets that narrow their records; the others count every request the
        // person may see.
        ApprovalFacts.Answer answer = facts.ask(new ApprovalFacts.Question(object, narrows(set, object)
                ? set.application() : null, statuses, keys, totals));
        List<ApprovalReportColumnView> columns = new ArrayList<>();
        keys.forEach(key -> columns.add(new ApprovalReportColumnView(key.name(), "KEY", "TEXT")));
        totals.forEach(total -> columns.add(new ApprovalReportColumnView(total.name(), "TOTAL", "NUMBER")));
        return new ApprovalReportResultView(columns, answer.rows(), answer.atLeast());
    }

    private static boolean narrows(RecordSet set, String object) {
        return set.application() != null && (object.equals(set.template()) || object.equals(set.fill())
                || object.equals(set.request()));
    }

    private void open() {
        if (!properties.enabled()) {
            throw ApiException.notFound("This does not exist.");
        }
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String text) {
        try {
            return text == null ? null : Enum.valueOf(type, text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
