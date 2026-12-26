package app.platform.inspection.internal;

import app.platform.data.QueriedRecord;
import app.platform.data.QueryFilter;
import app.platform.data.QueryResult;
import app.platform.data.RecordQuery;
import app.platform.data.Records;
import app.platform.inspection.internal.ManagementNumbers.Row;
import app.platform.inspection.internal.PlantBoardNumbers.Judgement;
import app.platform.inspection.internal.PlantBoardNumbers.Status;
import app.platform.inspection.internal.ReportQuery.ReportFilters;
import app.platform.sharedkernel.solution.ApplicationSettings;
import app.platformapi.ApiException;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The words under a score for the plan of a month, when a template report adds the template that holds the plans
 * (Data Structuring): "Plan owed", "Plan submitted" and so on, one for each plant and month.
 *
 * <p>It is the plant board's own judgement, not a second one: the fill-ins and plans are read as headers through the
 * record store (so a person sees only what they may read), a month that needs a plan is judged by
 * {@link PlantBoardNumbers#judge} with the due days the application declares, and the word is
 * {@link BoardTables#planWords}. A month with several fill-ins that need a plan takes the most urgent state, as the
 * board does. A plant and month that needs no plan has no word. The words are fixed English text of the code, never a
 * value a person typed; no plant, month, score or word reaches a log or a metric.
 */
@Service
@Transactional(readOnly = true)
class PlanStates {

    private static final int PAGE = 200;
    private static final String DUE_DAYS = "actionPlanDueDays";

    private final Records records;
    private final ApplicationSettings settings;
    private final QualityHomeProperties properties;
    private final Clock clock;

    PlanStates(Records records, ApplicationSettings settings, QualityHomeProperties properties, Clock clock) {
        this.records = records;
        this.settings = settings;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * The word of each plant and month.
     *
     * @param set the records of the application
     * @param scored the template whose fill-ins carry the score and say whether a plan is needed
     * @param plans the template of the plans
     * @param filters the plants and months the report asked for (the others are left out)
     * @return the word of each plant and month that has one, keyed by {@link ReportJoins#key}; empty when the person
     *         cannot read the fill-ins
     */
    Map<String, String> words(RecordSet set, UUID scored, UUID plans, ReportFilters filters) {
        List<Row> fills;
        List<Row> planRows;
        try {
            fills = scan(set, QueryFilter.on(Fills.TEMPLATE_ID, QueryFilter.Op.EQ, scored.toString()));
            planRows = scan(set, QueryFilter.and(List.of(
                    QueryFilter.on(Fills.TEMPLATE_ID, QueryFilter.Op.EQ, plans.toString()),
                    QueryFilter.on(Fills.PARENT_FILL, QueryFilter.Op.IS_NOT_EMPTY))));
        } catch (ApiException e) {
            return Map.of();
        }
        java.util.OptionalInt due = settings.value(set.application(), DUE_DAYS);
        Integer dueDays = due.isPresent() ? due.getAsInt() : null;
        java.time.LocalDate today = clock.instant().atZone(ZoneOffset.UTC).toLocalDate();
        Map<java.util.UUID, Row> planOf = new HashMap<>();
        for (Row plan : planRows) {
            if (plan.parent() != null) {
                planOf.put(plan.parent(), plan);
            }
        }
        Map<String, Status> worst = new HashMap<>();
        for (Row fill : fills) {
            if (!fill.scored() || !"ACTION_PLAN".equals(fill.result()) || !asked(filters, fill)) {
                continue;
            }
            Judgement judgement = PlantBoardNumbers.judge(fill, planOf.get(fill.id()), dueDays, today);
            worst.merge(ReportJoins.key(fill.plant(), fill.period()), judgement.status(),
                    (one, other) -> one.urgency() <= other.urgency() ? one : other);
        }
        Map<String, String> words = new HashMap<>();
        worst.forEach((key, status) -> {
            String word = BoardTables.planWords(status.name());
            if (!word.isEmpty()) {
                words.put(key, word);
            }
        });
        return words;
    }

    private static boolean asked(ReportFilters filters, Row fill) {
        if (!filters.plants().isEmpty() && !filters.plants().contains(fill.plant())) {
            return false;
        }
        return (filters.fromMonth() == null || fill.period().compareTo(filters.fromMonth()) >= 0)
                && (filters.toMonth() == null || fill.period().compareTo(filters.toMonth()) <= 0);
    }

    private List<Row> scan(RecordSet set, QueryFilter filter) {
        List<Row> rows = new ArrayList<>();
        String cursor = null;
        while (rows.size() < properties.maxScanned()) {
            QueryResult page = records.query(set.fill(), new RecordQuery(set.narrow(filter), List.of(),
                    ManagementDataset.BOARD_FIELDS, List.of(), PAGE, cursor));
            for (QueriedRecord one : page.records()) {
                rows.add(ManagementDataset.row(one.record()));
            }
            cursor = page.nextCursor();
            if (cursor == null) {
                break;
            }
        }
        return rows;
    }
}
