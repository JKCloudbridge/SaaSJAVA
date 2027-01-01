package app.platform.inspection.internal;

import app.platform.data.ObjectDescriptions;
import app.platform.inspection.internal.ApprovalReportViews.ReportDatasetEntryView;
import app.platform.inspection.internal.ReportViews.DatasetColumnView;
import app.platform.inspection.internal.SystemReportViews.SystemReportDatasetView;
import app.platform.inspection.internal.SystemReportViews.SystemReportTableView;
import app.platformapi.ApiException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The closed registry of dataset kinds of the report engine (R1D, ADR-0313): what a screen that builds a report is told
 * it can ask. A new kind of dataset is code (a case here, an endpoint, a provider), never data. {@code describe} lists,
 * in one answer, the datasets the signed-in member can ask: one kind for the values labels keep (one dataset for each
 * template, named by identifier), one for each object the member may read, and the approval requests. It decides no
 * access: each endpoint it points at does, in its own words.
 */
@Service
@Transactional(readOnly = true)
class ReportDatasets {

    /** The kinds, and nothing else. */
    enum Kind { TEMPLATE, OBJECT, APPROVAL, SYSTEM }

    private static final String BASE = "/api/v1/reports";

    private final ObjectDescriptions descriptions;
    private final ReportProperties properties;
    private final ReportDatasetRuns runs;

    ReportDatasets(ObjectDescriptions descriptions, ReportProperties properties, ReportDatasetRuns runs) {
        this.descriptions = descriptions;
        this.properties = properties;
        this.runs = runs;
    }

    /**
     * What the system dataset offers, when the application has it (R4 follow-up): the tables with their words and the
     * columns each answer has. Nothing about a person: what they see is decided when a table is run.
     */
    SystemReportDatasetView system(RecordSet set, String dataset) {
        if (!properties.enabled() || !runs.applies(set, dataset)) {
            throw ApiException.notFound("This does not exist.");
        }
        List<SystemReportTableView> tables = SystemDatasets.tables(dataset).stream()
                .map(table -> new SystemReportTableView(table, SystemDatasets.words(table),
                        SystemDatasets.columns(dataset, table).orElseThrow().stream()
                                .map(column -> new DatasetColumnView(column.name(), column.role(), column.type(),
                                        SystemDatasets.words(column.name()), null, null)).toList())).toList();
        return new SystemReportDatasetView(dataset, SystemDatasets.label(dataset).orElseThrow(), tables);
    }

    List<ReportDatasetEntryView> describe(RecordSet set) {
        if (!properties.enabled()) {
            throw ApiException.notFound("This does not exist.");
        }
        List<ReportDatasetEntryView> entries = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            if (set.plain() && kind != Kind.OBJECT) {
                continue;
            }
            switch (kind) {
                case TEMPLATE -> entries.add(new ReportDatasetEntryView("TEMPLATE", null,
                        "The values the labels of one template keep", BASE + "/templates/{templateId}/dataset",
                        BASE + "/templates/{templateId}/query"));
                case OBJECT -> descriptions.readable().stream()
                        .filter(object -> !set.plain() || set.own().contains(object.apiName()))
                        .forEach(object -> entries.add(new ReportDatasetEntryView("OBJECT", object.apiName(),
                                object.pluralLabel(), BASE + "/objects/" + object.apiName() + "/dataset",
                                BASE + "/objects/" + object.apiName() + "/query")));
                case APPROVAL -> entries.add(new ReportDatasetEntryView("APPROVAL", null,
                        "The approval requests of an object", BASE + "/approvals/dataset",
                        BASE + "/approvals/{object}/query"));
                case SYSTEM -> SystemDatasets.names().stream().filter(name -> runs.applies(set, name))
                        .forEach(name -> entries.add(new ReportDatasetEntryView("SYSTEM", name,
                                SystemDatasets.label(name).orElseThrow(), BASE + "/system/" + name + "/dataset",
                                BASE + "/definitions/preview")));
                default -> throw new IllegalStateException("A kind of dataset without a description");
            }
        }
        return entries;
    }
}
