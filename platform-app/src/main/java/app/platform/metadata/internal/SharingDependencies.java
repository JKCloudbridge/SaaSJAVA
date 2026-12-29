package app.platform.metadata.internal;

import app.platform.security.SharingRules;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * What the criteria-based sharing rules of the security module need (Sprint 17, ADR-0116): every field their condition
 * names. Each becomes an edge of the dependency graph, so removing a field that a rule tests is refused before
 * publication with the rule named, live and in a change set. A rule of an object that is itself removed is not an edge:
 * the rules go with their object (the security module ends them when the object is removed).
 *
 * <p>A field a rule tests also cannot <em>lose</em> its index (ADR-0324): the rule's condition is part of the statement
 * of every list it reaches, and an unindexed field would turn them into scans of the object. Only the change that takes
 * the index away is refused, so a field that already had none blocks nothing else.
 *
 * <p>The rules are read from the current rows of the organization in the caller's transaction, which is the same one
 * that applies and checks a change set, so the check sees the rules as they are now.
 */
@Component
class SharingDependencies implements DependencyGraph.Contributor {

    private final SharingRules rules;

    SharingDependencies(SharingRules rules) {
        this.rules = rules;
    }

    @Override
    public void contribute(MetadataSnapshot before, MetadataSnapshot after, DependencyGraph.Sink sink) {
        contribute(after, sink);
        for (Map.Entry<String, Map<String, Set<String>>> object : rules.criterionFields().entrySet()) {
            for (Map.Entry<String, Set<String>> rule : object.getValue().entrySet()) {
                for (String field : rule.getValue()) {
                    if (indexed(before, object.getKey(), field) && present(after, object.getKey(), field)
                            && !indexed(after, object.getKey(), field)) {
                        sink.violation(DependencyGraph.Node.sharingRule(object.getKey(), rule.getKey()),
                                DependencyGraph.Node.field(object.getKey(), field),
                                        "Record level policy " + rule.getKey()
                                        + " of " + object.getKey() + " tests the field " + object.getKey() + "."
                                        + field + ", which must stay indexed. Change or remove the policy first.");
                    }
                }
            }
        }
    }

    private static boolean present(MetadataSnapshot snapshot, String object, String field) {
        return snapshot.object(object).flatMap(found -> found.field(field)).isPresent();
    }

    private static boolean indexed(MetadataSnapshot snapshot, String object, String field) {
        return snapshot.object(object).flatMap(found -> found.field(field))
                .map(found -> found.indexed() || found.unique() || found.externalId()).orElse(false);
    }

    @Override
    public void contribute(MetadataSnapshot snapshot, DependencyGraph.Sink sink) {
        for (Map.Entry<String, Map<String, Set<String>>> object : rules.criterionFields().entrySet()) {
            if (snapshot.object(object.getKey()).isEmpty()) {
                continue;
            }
            for (Map.Entry<String, Set<String>> rule : object.getValue().entrySet()) {
                DependencyGraph.Node self = DependencyGraph.Node.sharingRule(object.getKey(), rule.getKey());
                for (String field : rule.getValue()) {
                    sink.edge(self, "tests", DependencyGraph.Node.field(object.getKey(), field));
                }
            }
        }
    }
}
