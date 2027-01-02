package app.platform.data.internal;

import app.platform.data.QueryFilter;
import app.platform.metadata.FieldConfiguration.FormulaConfiguration;
import app.platform.metadata.FieldConfiguration.ReferenceConfiguration;
import app.platform.metadata.FieldDefinition;
import app.platform.metadata.FieldType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The signed-in member who is asking, and the day it is (ADR-0328). Only a query asked on a member's behalf has one;
 * without it, "current user" and "today" are comparisons that do not fit, so a workflow, a sharing condition and the
 * public API refuse them as before. A comparison is turned into an ordinary one before the statement is built, so the
 * statement builder never sees it, and what is saved in a view stays the comparison, never a name or a day.
 *
 * @param user the member's user
 * @param today the day in the deployment's time zone
 */
record Viewer(UUID user, LocalDate today) {

    private static final List<String> ON_A_USER = List.of(QueryFilter.Op.IS_CURRENT_USER.name(),
            QueryFilter.Op.IS_NOT_CURRENT_USER.name());
    private static final List<String> ON_A_DAY = List.of(QueryFilter.Op.BEFORE_TODAY.name(),
            QueryFilter.Op.IS_TODAY.name(), QueryFilter.Op.AFTER_TODAY.name(), QueryFilter.Op.IS_THIS_MONTH.name(),
            QueryFilter.Op.IS_IN_NEXT_7_DAYS.name());

    /** The comparisons without a value the field takes; empty for a field that is neither a user nor a day. */
    static List<String> offered(FieldDefinition field) {
        if (field.configuration() instanceof ReferenceConfiguration link) {
            return link.pointsOnlyTo("User") ? ON_A_USER : List.of();
        }
        FieldType type = field.configuration() instanceof FormulaConfiguration formula ? formula.resultType()
                : field.type();
        return type == FieldType.DATE ? ON_A_DAY : List.of();
    }

    /** The ordinary comparison it stands for on this field, or empty when it does not fit the field. */
    Optional<QueryFilter> meaning(QueryFilter asked, FieldDefinition field) {
        if (!offered(field).contains(asked.op().name())) {
            return Optional.empty();
        }
        if (asked.op() == QueryFilter.Op.IS_THIS_MONTH) {
            return Optional.of(QueryFilter.on(asked.field(), QueryFilter.Op.BETWEEN,
                    today.withDayOfMonth(1).toString(), today.withDayOfMonth(today.lengthOfMonth()).toString()));
        }
        if (asked.op() == QueryFilter.Op.IS_IN_NEXT_7_DAYS) {
            return Optional.of(QueryFilter.on(asked.field(), QueryFilter.Op.BETWEEN, today.toString(),
                    today.plusDays(7).toString()));
        }
        QueryFilter.Op op = switch (asked.op()) {
            case IS_CURRENT_USER, IS_TODAY -> QueryFilter.Op.EQ;
            case IS_NOT_CURRENT_USER -> QueryFilter.Op.NE;
            case BEFORE_TODAY -> QueryFilter.Op.LT;
            case AFTER_TODAY -> QueryFilter.Op.GT;
            default -> throw new IllegalStateException("Not a comparison without a value: " + asked.op());
        };
        boolean onUser = ON_A_USER.contains(asked.op().name());
        return Optional.of(QueryFilter.on(asked.field(), op, onUser ? user.toString() : today.toString()));
    }
}
