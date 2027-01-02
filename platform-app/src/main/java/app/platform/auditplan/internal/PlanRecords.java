package app.platform.auditplan.internal;

import app.platform.data.BackgroundRecords;
import app.platform.data.BackgroundWriteException;
import app.platform.data.BackgroundWrites;
import app.platform.data.BackgroundWrites.Assignment;
import app.platform.data.BackgroundWrites.Source;
import app.platform.data.BackgroundWrites.Value;
import app.platform.data.DataRecord;
import app.platform.data.RecordShares;
import app.platform.data.RecordWriteRule.Changes;
import app.platformapi.ApiException;
import app.platformapi.ErrorCode;
import app.platformapi.QueryFilterNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * How the rules read the records a record belongs to, bring the copies below up to date and keep who may read an
 * audit because a process names them: the one place of the module that takes the platform's doors to records.
 */
@Component
class PlanRecords {

    private static final int PAGE = 200;

    private final BackgroundRecords records;
    private final BackgroundWrites writes;

    private final RecordShares shares;

    PlanRecords(BackgroundRecords records, BackgroundWrites writes, RecordShares shares) {
        this.shares = shares;
        this.records = records;
        this.writes = writes;
    }

    /** The identifier a field holds, or empty when it holds none (or not yet a usable one). */
    static Optional<UUID> id(Object value) {
        if (!(value instanceof String text) || text.length() != 36) {
            return Optional.empty();
        }
        try {
            return Optional.of(UUID.fromString(text));
        } catch (IllegalArgumentException notAnIdentifier) {
            return Optional.empty();
        }
    }

    /** The record of the object a field's value names. */
    Optional<DataRecord> find(String object, Object value) {
        return id(value).flatMap(found -> records.find(object, found));
    }

    /** The live records of the object whose field names the parent. */
    List<DataRecord> of(String object, String field, UUID parent) {
        QueryFilterNode selection = new QueryFilterNode("EQ", null, field, List.of(parent.toString()));
        List<DataRecord> all = new ArrayList<>();
        List<DataRecord> page = records.scan(object, selection, null, PAGE);
        while (!page.isEmpty()) {
            all.addAll(page);
            page = page.size() < PAGE ? List.of() : records.scan(object, selection, page.get(page.size() - 1).id(),
                    PAGE);
        }
        return all;
    }

    /** The audit, held for the rest of the transaction. */
    Optional<DataRecord> hold(UUID planId) {
        return records.findAndHold(PlanNames.PLAN, planId);
    }

    /** Writes values the platform decided into a record, through the whole write pipeline. */
    void set(DataRecord record, Map<String, Object> values) {
        bring(record, values);
    }

    /**
     * Writes copied values into a record below, through the whole write pipeline; nothing is written where it already
     * holds them.
     */
    void bring(DataRecord record, Map<String, Object> copies) {
        Map<String, Object> different = new LinkedHashMap<>();
        copies.forEach((field, value) -> {
            if (!Objects.equals(record.fields().get(field), value)) {
                different.put(field, value);
            }
        });
        if (different.isEmpty()) {
            return;
        }
        List<Assignment> assignments = different.entrySet().stream()
                .map(entry -> new Assignment(entry.getKey(), new Value.Copied(entry.getValue()))).toList();
        try {
            writes.update(Source.solution("plan.copy", record.id()), record.objectApiName(), record.id(),
                    assignments);
        } catch (BackgroundWriteException refused) {
            throw new ApiException(ErrorCode.CONFLICT, "A record that belongs to this one could not be brought up "
                    + "to date. It may be waiting for an approval.");
        }
    }

    /**
     * Keeps the people the processes of an audit name able to read it: a read share for each, taken back when their
     * last process goes. The audit's row is held first, so two processes saved at the same moment are counted one
     * after the other and neither share is lost or made twice.
     */
    void shareWithRowPeople(Object planId, UUID actor) {
        id(planId).flatMap(found -> records.findAndHold(PlanNames.PLAN, found)).ifPresent(plan -> {
            Set<UUID> people = new HashSet<>();
            of(PlanNames.ROW, PlanNames.PLAN_ID, plan.id()).forEach(row -> {
                id(row.fields().get(PlanNames.AUDITOR)).ifPresent(people::add);
                id(row.fields().get(PlanNames.AUDITEE)).ifPresent(people::add);
            });
            shares.keepReaders(PlanNames.PLAN, plan.id(), people, actor);
        });
    }

    /**
     * What a rule contributes so that the record being saved holds the copies: only what differs, and an empty value
     * empties the field.
     *
     * @param merged the record as the save makes it
     * @param copies the value each field has to have, null for none
     */
    static Changes contribute(Map<String, Object> merged, Map<String, Object> copies) {
        Map<String, Object> set = new LinkedHashMap<>();
        List<String> clear = new ArrayList<>();
        copies.forEach((field, value) -> {
            if (value == null) {
                if (merged.containsKey(field)) {
                    clear.add(field);
                }
            } else if (!value.equals(merged.get(field))) {
                set.put(field, value);
            }
        });
        return new Changes(set, clear);
    }

    /** Whether a save changed the field's value. */
    static boolean changed(DataRecord before, DataRecord after, String field) {
        return before != null && !Objects.equals(before.fields().get(field), after.fields().get(field));
    }
}
