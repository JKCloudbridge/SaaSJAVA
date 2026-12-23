package app.platform.data.internal;

import app.platform.data.QueryFilter;
import app.platform.data.QueryPlan;
import app.platform.data.QueryPlan.Group;
import app.platform.data.RecordQuery;
import app.platform.metadata.Metadata;
import app.platform.metadata.ObjectDefinition;
import app.platform.security.Decisions;
import app.platform.security.ObjectAccess;
import app.platform.security.ObjectAction;
import app.platform.security.RecordAction;
import app.platform.sharedkernel.reporting.HeaderCondition;
import app.platform.sharedkernel.reporting.RecordFragment;
import app.platform.sharedkernel.reporting.VisibleRecords;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platformapi.ApiException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * The records of an object that the person of the request may read, as a fragment of a statement (R1, ADR-0307
 * decision 2). It is made by the same classes as a list: the object and field permissions of {@link Decisions}, the
 * record-level security of {@link RecordVisibility} (which asks {@link AdmissionPlans}), the stages of a query
 * ({@link QueryAnalyzer}), the plan ({@link QueryPlanner}) and the one builder of conditions ({@link JsonbQuerySql}).
 * It writes no rule of its own about who may see a record (ADR-0115, ADR-0118).
 *
 * <p>The person is the member of the thread's tenant context; the platform host and a thread with no member read
 * nothing. An unknown object, one the member may not read and a condition on a field they may not read all give the
 * same empty answer.
 */
@Component
class DefaultVisibleRecords implements VisibleRecords {

    private static final Pattern PARAMETER = Pattern.compile(":([A-Za-z][A-Za-z0-9_]*)");
    private static final String HEAD = "select r.id from object_record r where r.tenant_id = :tenant "
            + "and r.object_api_name = :object and r.deleted_at is null";

    private final Metadata metadata;
    private final Decisions decisions;
    private final TenantContexts contexts;
    private final RecordVisibility visibility;
    private final QueryAnalyzer analyzer;
    private final QueryPlanner planner;
    private final IndexPolicy policy;

    DefaultVisibleRecords(Metadata metadata, Decisions decisions, TenantContexts contexts,
            RecordVisibility visibility, QueryAnalyzer analyzer, QueryPlanner planner, IndexPolicy policy) {
        this.metadata = metadata;
        this.decisions = decisions;
        this.contexts = contexts;
        this.visibility = visibility;
        this.analyzer = analyzer;
        this.planner = planner;
        this.policy = policy;
    }

    @Override
    public Optional<RecordFragment> visibleIds(String objectApiName, List<HeaderCondition> platformConditions,
            List<HeaderCondition> viewerConditions) {
        TenantContext context = contexts.current().filter(current -> current.membershipId() != null).orElse(null);
        ObjectDefinition object = objectApiName == null ? null
                : metadata.object(objectApiName).filter(found -> found.managedBy() == null).orElse(null);
        if (context == null || object == null) {
            return Optional.empty();
        }
        ObjectAccess access = decisions.accessTo(context.membershipId(), object.apiName());
        if (!access.can(ObjectAction.READ)) {
            return Optional.empty();
        }
        List<QueryPlan.Node> parts = new ArrayList<>();
        try {
            addConditions(parts, object, access, viewerConditions);
            addConditions(parts, object, AdmissionPlans.readableEverything(object), platformConditions);
        } catch (ApiException e) {
            // A field the person may not read does not exist for them, in a condition too (ADR-0100).
            return Optional.empty();
        }
        visibility.constraintFor(object, context.membershipId(), access, RecordAction.READ).ifPresent(parts::add);
        return Optional.of(fragment(object.apiName(), context.tenantId().value(), parts));
    }

    private void addConditions(List<QueryPlan.Node> parts, ObjectDefinition object, ObjectAccess access,
            List<HeaderCondition> conditions) {
        if (conditions == null || conditions.isEmpty()) {
            return;
        }
        List<QueryFilter> filters = conditions.stream()
                .map(condition -> QueryFilter.on(condition.field(), QueryFilter.Op.IN,
                        condition.values().toArray()))
                .toList();
        QueryFilter filter = filters.size() == 1 ? filters.get(0) : QueryFilter.and(filters);
        QueryAnalyzer.Analyzed analyzed = analyzer.analyze(object, access,
                new RecordQuery(filter, List.of(), null, List.of(), 0, null));
        QueryPlan.Node node = planner.plan(analyzed, policy.completeSlots(object.apiName()), null, null, 1).plan()
                .where();
        if (node != null) {
            parts.add(node);
        }
    }

    /** The select, with every parameter numbered; also what the test compares with the list's own condition. */
    static RecordFragment fragment(String object, java.util.UUID tenant, List<QueryPlan.Node> parts) {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("tenant", tenant);
        source.put("object", object);
        String text = HEAD;
        if (!parts.isEmpty()) {
            JsonbQuerySql.Condition condition = JsonbQuerySql.condition(parts.size() == 1 ? parts.get(0)
                    : new Group(true, parts));
            text = HEAD + " and (" + condition.sql() + ")";
            source.putAll(condition.params());
        }
        return numbered(object, text, source);
    }

    /** Renames the parameters {@code q1}, {@code q2}, ... in the order they appear, so they cannot meet another's. */
    private static RecordFragment numbered(String object, String text, Map<String, Object> source) {
        Map<String, String> names = new LinkedHashMap<>();
        Matcher matcher = PARAMETER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = names.computeIfAbsent(matcher.group(1), key -> "q" + (names.size() + 1));
            matcher.appendReplacement(out, ":" + name);
        }
        matcher.appendTail(out);
        Map<String, Object> parameters = new LinkedHashMap<>();
        names.forEach((old, renamed) -> parameters.put(renamed, source.get(old)));
        return new RecordFragment(object, out.toString(), parameters);
    }
}
