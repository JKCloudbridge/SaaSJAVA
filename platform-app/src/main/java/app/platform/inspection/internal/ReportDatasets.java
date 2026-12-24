package app.platform.inspection.internal;

import app.platform.data.ObjectDescriptions;
import app.platform.inspection.internal.ApprovalReportViews.ReportDatasetEntryView;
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
    enum Kind { TEMPLATE, OBJECT, APPROVAL }

    private static final String BASE = "/api/v1/reports";

    private final ObjectDescriptions descriptions;
    private final ReportProperties properties;

    ReportDatasets(ObjectDescriptions descriptions, ReportProperties properties) {
        this.descriptions = descriptions;
        this.properties = properties;
    }

    List<ReportDatasetEntryView> describe() {
        if (!properties.enabled()) {
            throw ApiException.notFound("This does not exist.");
        }
        List<ReportDatasetEntryView> entries = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            switch (kind) {
                case TEMPLATE -> entries.add(new ReportDatasetEntryView("TEMPLATE", null,
                        "The values the labels of one template keep", BASE + "/templates/{templateId}/dataset",
                        BASE + "/templates/{templateId}/query"));
                case OBJECT -> descriptions.readable().forEach(object -> entries.add(new ReportDatasetEntryView(
                        "OBJECT", object.apiName(), object.pluralLabel(),
                        BASE + "/objects/" + object.apiName() + "/dataset",
                        BASE + "/objects/" + object.apiName() + "/query")));
                case APPROVAL -> entries.add(new ReportDatasetEntryView("APPROVAL", null,
                        "The approval requests of an object", BASE + "/approvals/dataset",
                        BASE + "/approvals/{object}/query"));
                default -> throw new IllegalStateException("A kind of dataset without a description");
            }
        }
        return entries;
    }
}
