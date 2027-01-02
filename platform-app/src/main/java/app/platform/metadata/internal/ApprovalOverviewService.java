package app.platform.metadata.internal;

import app.platform.expression.Conditions;
import app.platform.expression.ExpressionException;
import app.platform.metadata.ApplicationDefinition;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.sharedkernel.solution.ShippedObjectApplications;
import app.platform.sharedkernel.solution.ShippedObjectApplications.ObjectApplication;
import app.platformapi.ApprovalOverviewView;
import app.platformapi.ApprovalOverviewView.ApprovalListedView;
import app.platformapi.ApprovalOverviewView.ApprovalOverlapView;
import app.platformapi.ApprovalOverviewView.ApprovalSectionView;
import app.platformapi.ApprovalOverviewView.ApprovalStartView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * The approval processes of the organization by application, with the warnings about processes that can fit the same
 * record (AP4, ADR-0336). It only reads: how a process is chosen when a record is submitted is not touched here.
 */
@Service
class ApprovalOverviewService {

    private final ApprovalProcessStore store;
    private final Metadata metadata;
    private final ExpressionSupport support;
    private final ObjectProvider<ShippedObjectApplications> shipped;

    ApprovalOverviewService(ApprovalProcessStore store, Metadata metadata, ExpressionSupport support,
            ObjectProvider<ShippedObjectApplications> shipped) {
        this.store = store;
        this.metadata = metadata;
        this.support = support;
        this.shipped = shipped;
    }

    private record Read(ApprovalProcessStore.Row row, Conditions conditions) {
    }

    ApprovalOverviewView overview() {
        // The order of the tiles: the organization's own applications, then the shipped ones.
        List<ObjectApplication> applications = new ArrayList<>();
        metadata.applications().forEach(own -> applications.add(of(own)));
        ShippedObjectApplications source = shipped.getIfAvailable();
        if (source != null) {
            applications.addAll(source.available());
        }
        List<Read> processes = store.all().stream().map(row -> new Read(row, conditions(row.entryCriteria())))
                .toList();

        Map<String, List<ApprovalListedView>> listed = new LinkedHashMap<>();
        for (Read process : processes) {
            ObjectDefinition object = metadata.object(process.row().objectApiName()).orElse(null);
            // A process of an object the organization does not have now is not listed by application.
            if (object == null) {
                continue;
            }
            listed.computeIfAbsent(ApprovalGrouping.applicationOf(object.apiName(), process.conditions(),
                    applications), key -> new ArrayList<>())
                    .add(new ApprovalListedView(object.apiName(), object.label(), process.row().apiName(),
                            process.row().label(), process.row().active(), process.row().entryCriteria(),
                            overlaps(process, processes, object)));
        }

        List<ApprovalSectionView> sections = new ArrayList<>();
        for (ObjectApplication application : applications) {
            List<ApprovalListedView> found = listed.remove(application.key());
            if (found != null) {
                sections.add(new ApprovalSectionView(application.key(), application.label(),
                        starts(application, applications), found));
            }
        }
        addRest(sections, listed, ApprovalGrouping.SEVERAL, "Several applications");
        addRest(sections, listed, ApprovalGrouping.OTHER, "Other");
        return new ApprovalOverviewView(sections);
    }

    private static void addRest(List<ApprovalSectionView> sections, Map<String, List<ApprovalListedView>> listed,
            String key, String label) {
        List<ApprovalListedView> found = listed.get(key);
        if (found != null) {
            sections.add(new ApprovalSectionView(key, label, List.of(), found));
        }
    }

    private static ObjectApplication of(ApplicationDefinition application) {
        return new ObjectApplication(application.apiName(), application.label(), application.items().stream()
                .map(ApplicationDefinition.NavigationItem::objectApiName)
                .filter(name -> name != null && !name.isEmpty()).distinct().toList(), false);
    }

    private List<Read> others(Read process, List<Read> processes) {
        return processes.stream().filter(other -> other.row().active()
                && other.row().objectApiName().equals(process.row().objectApiName())
                && !other.row().apiName().equals(process.row().apiName())).toList();
    }

    private List<ApprovalOverlapView> overlaps(Read process, List<Read> processes, ObjectDefinition object) {
        if (!process.row().active()) {
            return List.of();
        }
        return others(process, processes).stream().map(other -> {
            ApprovalGrouping.Overlap overlap = ApprovalGrouping.overlap(process.conditions(), other.conditions(),
                    object::field);
            return overlap == ApprovalGrouping.Overlap.NONE ? null
                    : new ApprovalOverlapView(other.row().label(), overlap == ApprovalGrouping.Overlap.BOTH);
        }).filter(Objects::nonNull).toList();
    }

    /** The objects of an application that can have a process, each with the criterion a shared one starts with. */
    private List<ApprovalStartView> starts(ObjectApplication application, List<ObjectApplication> applications) {
        return application.objects().stream().map(metadata::object).flatMap(java.util.Optional::stream)
                .filter(RecordTypeRules::allowedOn)
                .map(object -> new ApprovalStartView(object.apiName(), object.label(),
                        startCriteria(application, object, applications)))
                .toList();
    }

    private static String startCriteria(ObjectApplication application, ObjectDefinition object,
            List<ObjectApplication> applications) {
        List<ObjectApplication> claiming = ApprovalGrouping.claiming(object.apiName(), applications);
        if (claiming.size() <= 1 || object.field(ApprovalGrouping.APPLICATION_FIELD).isEmpty()) {
            return null;
        }
        if (application.narrowed()) {
            // The key is a permanent name of the platform's own files: letters, digits and hyphens.
            return ApprovalGrouping.APPLICATION_FIELD + " = '" + application.key() + "'";
        }
        boolean first = claiming.stream().filter(other -> !other.narrowed()).findFirst()
                .map(other -> other.key().equals(application.key())).orElse(false);
        return first ? "ISBLANK(" + ApprovalGrouping.APPLICATION_FIELD + ")" : null;
    }

    /** The simple parts of the criteria; criteria that cannot be read say nothing and are not complete. */
    private Conditions conditions(String criteria) {
        if (criteria == null || criteria.isBlank()) {
            return Conditions.NONE;
        }
        try {
            return support.engine().conditions(criteria);
        } catch (ExpressionException unreadable) {
            return new Conditions(List.of(), false);
        }
    }
}
