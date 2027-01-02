package app.platform.inspection.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.DataRecord;
import app.platform.sharedkernel.solution.LinkOfferRule;
import app.platform.sheets.SheetLifecycle;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The rule {@code published-forms} of a link to a document (AP2, ADR-0333): a document published to the location, with
 * a Revision in use, not retired and not view only. Whether the person may read it is the record store's own question.
 */
@Component
class PublishedForms implements LinkOfferRule {

    private final RecordSets sets;
    private final PublicationStore publications;
    private final SheetLifecycle sheets;
    private final TemplateOptionStore options;
    private final BackgroundRecords records;

    PublishedForms(RecordSets sets, PublicationStore publications, SheetLifecycle sheets, TemplateOptionStore options,
            BackgroundRecords records) {
        this.sets = sets;
        this.publications = publications;
        this.sheets = sheets;
        this.options = options;
        this.records = records;
    }

    @Override
    public String rule() {
        return "published-forms";
    }

    @Override
    public Set<UUID> admitted(String object, String location, Collection<UUID> candidates) {
        Set<UUID> admitted = new LinkedHashSet<>();
        if (sets.ofTemplate(object).isEmpty()) {
            return admitted;
        }
        Set<UUID> published = publications.publishedTo(location, candidates);
        Map<UUID, SheetLifecycle.Summary> versions = sheets.summaries(object, published);
        for (UUID id : published) {
            SheetLifecycle.Summary version = versions.get(id);
            if (version != null && version.active() > 0 && !options.find(id).viewOnly() && !retired(object, id)) {
                admitted.add(id);
            }
        }
        return admitted;
    }

    private boolean retired(String object, UUID id) {
        return records.find(object, id).map(DataRecord::fields)
                .map(fields -> Boolean.TRUE.equals(fields.get(Templates.RETIRED))).orElse(true);
    }
}
