package app.platform.inspection.internal;

import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportColumnView;
import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportRequest;
import app.platform.inspection.internal.ApprovalReportViews.ApprovalReportResultView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportColumnView;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportRequest;
import app.platform.inspection.internal.ObjectReportViews.ObjectReportResultView;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionApprovalQuestion;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionBody;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionObjectQuestion;
import app.platform.inspection.internal.ReportDefinitionViews.ReportDefinitionRun;
import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowed;
import app.platform.inspection.internal.ReportDefinitionViews.ReportNarrowing;
import app.platform.inspection.internal.ReportStages.Refusal;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import app.platform.inspection.internal.ReportViews.ReportResultView;
import app.platformapi.QueryFilterNode;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs a saved report that stands on the records of an object or on its approval requests (R2, ADR-0315), through the
 * very services the endpoints of those datasets use ({@link ReportObjects}, {@link ReportApprovals}), and gives the
 * answer as the one table every dataset kind gives a saved report ({@link ReportResultView}), so a screen holds one
 * code path. This class adds no rule about who may see a record or a request and writes no statement.
 *
 * <p>A refusal of the question is turned into the words of the definition: {@code keys[0]} of the question is
 * {@code definition.objectQuestion.keys[0]}. Nothing typed is repeated, logged or audited.
 */
@Service
@Transactional(readOnly = true)
class ReportDatasetRuns {

    private final ReportObjects objects;
    private final ReportApprovals approvals;
    private final ManagementDataset management;
    private final QualityDataset quality;

    ReportDatasetRuns(ReportObjects objects, ReportApprovals approvals, ManagementDataset management,
            QualityDataset quality) {
        this.management = management;
        this.quality = quality;
        this.objects = objects;
        this.approvals = approvals;
    }

    /**
     * Answers an {@code OBJECT} or {@code APPROVAL} definition for the person asking; a page and a place to continue
     * from come from the run.
     */
    Narrowed run(RecordSet set, ReportDefinitionBody body, ReportDefinitionRun run) {
        return answer(set, body, run == null ? null : run.pageSize(), run == null ? null : run.cursor());
    }

    /** Whether the application of the set has the system dataset (R4, ADR-0318); a dataset not named is none. */
    boolean applies(RecordSet set, String dataset) {
        if (ManagementDataset.NAME.equals(dataset)) {
            return management.appliesTo(set);
        }
        return QualityDataset.NAME.equals(dataset) && quality.appliesTo(set);
    }

    /**
     * What a run gave, what the filters of a dashboard did to it (R3, ADR-0316) and, for each row, the list that shows
     * its records (AP6), or null.
     */
    record Narrowed(ReportResultView view, ReportNarrowed narrowed, List<QueryFilterNode> opens) {

        Narrowed(ReportResultView view, ReportNarrowed narrowed) {
            this(view, narrowed, null);
        }

        private Narrowed with(ReportNarrowed told) {
            return new Narrowed(view, told, opens);
        }
    }

    /**
     * Answers an {@code OBJECT} or {@code APPROVAL} definition with the filters of a dashboard added (R3, ADR-0316).
     * The plant and the months narrow the records of the set's fill-in object when the person can read those fields
     * there; another object and the approval requests have no such dimension, so they are not narrowed and the answer
     * says so. The filters become one more condition of the question, judged by the very stages of the dataset.
     */
    Narrowed runNarrowed(RecordSet set, ReportDefinitionBody body, ReportDefinitionRun run) {
        ReportNarrowing narrowing = run == null ? null : run.narrowing();
        if ("SYSTEM".equals(body.dataset().kind())) {
            // A system dataset takes the plants, the months and the documents itself and judges them against what the
            // person may see; the answer says which filters it used (all that were asked).
            ReportResultView view = QualityDataset.NAME.equals(body.dataset().object())
                    ? quality.run(set, body.systemQuestion().table(), narrowing)
                    : management.run(set, body.systemQuestion().table(), narrowing);
            return new Narrowed(view, DashboardFilters.asked(narrowing) ? DashboardFilters.allApplied(narrowing)
                    : ReportNarrowed.NONE);
        }
        if (!DashboardFilters.asked(narrowing)) {
            return run(set, body, run);
        }
        if (!"OBJECT".equals(body.dataset().kind())) {
            return run(set, body, run).with(DashboardFilters.notNarrowable(narrowing));
        }
        String object = body.dataset().object();
        ReportDefinitionObjectQuestion question = body.objectQuestion();
        // An application of its own objects (AP6): any of them that has the field is narrowed by it.
        boolean narrowable = object.equals(set.fill()) || set.plain();
        Set<String> usable = new HashSet<>();
        if (narrowable) {
            objects.describe(set, object).fields().stream().filter(field -> !"NONE".equals(field.role()))
                    .forEach(field -> usable.add(field.name()));
        }
        DashboardFilters.ForObject combined = DashboardFilters.forObject(question.filter(), narrowing,
                usable.contains(Fills.PLANT), usable.contains(Fills.PERIOD), usable.contains(Fills.TEMPLATE_ID),
                set.plain() ? objects.choices(object, usable) : Map.of());
        ReportDefinitionObjectQuestion narrowed = new ReportDefinitionObjectQuestion(combined.filter(),
                question.keys(), question.totals(), question.order());
        ReportDefinitionBody asked = new ReportDefinitionBody(body.formatVersion(), body.dimensions(),
                body.measures(), body.calculated(), body.conditions(), body.sort(), body.dataset(), narrowed,
                body.approvalQuestion(), body.chart(), body.systemQuestion());
        return run(set, asked, run).with(combined.narrowed());
    }

    /**
     * What the question would be refused for, as the stages of the dataset say it: the question is asked for one
     * group, so nothing more than the stages and one small page is read. Empty when it passes. An object the person may
     * not read is {@code NOT_FOUND}, as everywhere.
     */
    List<Refusal> check(RecordSet set, ReportDefinitionBody body) {
        if ("SYSTEM".equals(body.dataset().kind())) {
            // The table was checked by the shape stages; here only whether the application has such a dataset. What
            // a person sees of it is judged at every run by the dataset itself, never at save.
            return applies(set, body.dataset().object()) ? List.of() : List.of(new Refusal("dataset_unavailable",
                    "definition.dataset", "This application has no such dataset."));
        }
        try {
            answer(set, body, 1, null);
            return List.of();
        } catch (ApiException e) {
            List<Refusal> refusals = inWords(e, body);
            if (refusals.isEmpty()) {
                throw e;
            }
            return refusals;
        }
    }

    private Narrowed answer(RecordSet set, ReportDefinitionBody body, Integer pageSize, String cursor) {
        if (set.plain() && !"OBJECT".equals(body.dataset().kind())) {
            throw ApiException.notFound("This does not exist.");
        }
        try {
            if ("OBJECT".equals(body.dataset().kind())) {
                ReportDefinitionObjectQuestion question = body.objectQuestion();
                ObjectReportResultView counted = objects.run(set, body.dataset().object(), new ObjectReportRequest(
                        question.filter(), question.keys(), question.totals(), question.order(), pageSize, cursor));
                return new Narrowed(fromObject(counted), ReportNarrowed.NONE, counted.opens());
            }
            ReportDefinitionApprovalQuestion question = body.approvalQuestion();
            return new Narrowed(fromApproval(approvals.run(set, body.dataset().object(), new ApprovalReportRequest(
                    question.statuses(), question.keys(), question.totals()))), ReportNarrowed.NONE);
        } catch (ApiException e) {
            List<Refusal> refusals = inWords(e, body);
            if (refusals.isEmpty()) {
                throw e;
            }
            throw ReportEngine.refusal(refusals);
        }
    }

    /** The places of a validation refusal in the words of the definition; empty for any other refusal. */
    private static List<Refusal> inWords(ApiException e, ReportDefinitionBody body) {
        if (e.code() != ErrorCode.VALIDATION_ERROR || e.fields().isEmpty()) {
            return List.of();
        }
        String prefix = "OBJECT".equals(body.dataset().kind()) ? "definition.objectQuestion"
                : "definition.approvalQuestion";
        List<String> codes = e.fields().getOrDefault("code", List.of());
        List<Refusal> refusals = new ArrayList<>();
        int at = 0;
        for (Map.Entry<String, List<String>> field : e.fields().entrySet()) {
            if ("code".equals(field.getKey())) {
                continue;
            }
            for (String words : field.getValue()) {
                String code = at < codes.size() ? codes.get(at) : "invalid";
                at++;
                refusals.add(new Refusal(code, place(prefix, field.getKey()), words));
            }
        }
        return refusals;
    }

    private static String place(String prefix, String place) {
        return place.startsWith("cursor") || place.startsWith("limit") || place.startsWith("pageSize") ? place
                : prefix + "." + place;
    }

    // ---- one table for every kind ----

    /** An object's answer as the table of a saved report: keys are dimensions, a month cut is typed {@code MONTH}. */
    static ReportResultView fromObject(ObjectReportResultView view) {
        List<DatasetColumnView> columns = new ArrayList<>();
        for (ObjectReportColumnView column : view.columns()) {
            if ("KEY".equals(column.role())) {
                columns.add(new DatasetColumnView(column.name(), "DIMENSION", "MONTH".equals(column.grain())
                        ? "MONTH" : "TEXT", column.field(), null, null));
            } else {
                columns.add(new DatasetColumnView(column.name(), "TOTAL", "NUMBER", column.field(), null,
                        column.aggregate()));
            }
        }
        return new ReportResultView(columns, view.rows(), view.more(), view.next(), view.atLeast());
    }

    /** The approval answer as the table of a saved report: the keys are dimensions, the two month keys are months. */
    static ReportResultView fromApproval(ApprovalReportResultView view) {
        List<DatasetColumnView> columns = new ArrayList<>();
        for (ApprovalReportColumnView column : view.columns()) {
            if ("KEY".equals(column.role())) {
                columns.add(new DatasetColumnView(column.name(), "DIMENSION",
                        column.name().endsWith("_MONTH") ? "MONTH" : "TEXT", null, null, null));
            } else {
                columns.add(new DatasetColumnView(column.name(), "TOTAL", "NUMBER", null, null, null));
            }
        }
        return new ReportResultView(columns, view.rows(), false, null, view.atLeast());
    }
}
