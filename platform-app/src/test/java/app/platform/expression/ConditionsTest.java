package app.platform.expression;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.expression.Conditions.Condition;
import app.platform.expression.Conditions.Kind;
import org.junit.jupiter.api.Test;

/** The simple parts read off a condition (AP4, ADR-0336). */
class ConditionsTest {

    private final ExpressionEngine engine = new ExpressionEngine(Limits.standard());

    @Test
    void readsEqualNotEqualAndEmptyInEitherOrderJoinedByAnd() {
        Conditions read = engine.conditions("application = 'core' AND 'x' != kind AND ISBLANK(parent) "
                + "AND NOT(ISBLANK(owner)) AND note = NULL");

        assertThat(read.complete()).isTrue();
        assertThat(read.all()).containsExactly(new Condition("application", Kind.EQUALS, "core"),
                new Condition("kind", Kind.NOT_EQUALS, "x"), new Condition("parent", Kind.BLANK, null),
                new Condition("owner", Kind.NOT_BLANK, null), new Condition("note", Kind.BLANK, null));
    }

    @Test
    void whatItCannotReadMakesTheAnswerIncompleteAndKeepsTheRest() {
        Conditions read = engine.conditions("application = 'core' AND amount > 10");

        assertThat(read.complete()).isFalse();
        assertThat(read.all()).containsExactly(new Condition("application", Kind.EQUALS, "core"));
        assertThat(engine.conditions("a = 'x' OR b = 'y'").all()).isEmpty();
        assertThat(engine.conditions("a = 'x' OR b = 'y'").complete()).isFalse();
    }
}
