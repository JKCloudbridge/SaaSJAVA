package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;

import app.platform.data.QueryFilter;
import app.platform.metadata.TitlePart;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The name of a record made of several parts (ADR-0326): how it is written and how a typed text is looked for. */
class CompositeTitleTest {

    private static final Map<String, String> PLANTS = new LinkedHashMap<>(Map.of("PL1", "North plant"));

    private static final CompositeTitle PERSON = new CompositeTitle(
            List.of(new TitlePart("firstName"), new TitlePart("lastName")), part -> Map.of());

    private static final CompositeTitle FILL = new CompositeTitle(List.of(new TitlePart("name"),
            new TitlePart("plant", "DepartmentGroup.location", false), new TitlePart("period", null, true)),
            part -> PLANTS);

    @Test
    void plainPartsAreOneNameAndOtherPartsAreSetApart() {
        assertThat(PERSON.of(Map.of("firstName", "Given", "lastName", "Family"))).isEqualTo("Given Family");
        assertThat(PERSON.of(Map.of("lastName", "Family"))).isEqualTo("Family");
        assertThat(PERSON.of(Map.of())).isNull();
        assertThat(FILL.of(Map.of("name", "Daily check", "plant", "PL1", "period", "2026-05")))
                .isEqualTo("Daily check \u00b7 North plant \u00b7 May 2026");
        assertThat(FILL.of(Map.of("name", "Daily check", "plant", "PL9", "period", "soon")))
                .as("a code without a label and a month that is not one are written as stored")
                .isEqualTo("Daily check \u00b7 PL9 \u00b7 soon");
    }

    @Test
    void everyWordMustBeInSomePartInTheCasesPeopleType() {
        assertThat(PERSON.matching(" ")).isNull();
        QueryFilter one = PERSON.matching("family");
        assertThat(one.op()).isEqualTo(QueryFilter.Op.OR);
        assertThat(one.items()).extracting(item -> item.values().get(0))
                .containsExactly("family", "FAMILY", "Family", "family", "FAMILY", "Family");
        assertThat(PERSON.matching("given family").op()).isEqualTo(QueryFilter.Op.AND);
        assertThat(PERSON.matching("a b c d e f").items()).as("bounded").hasSize(4);
    }

    @Test
    void aListedPartIsLookedForByItsLabelAndAMonthByItsName() {
        assertThat(FILL.matching("north").toString()).contains("OR");
        assertThat(FILL.matching("north").items()).filteredOn(item -> item.field().equals("plant"))
                .singleElement().satisfies(item -> assertThat(item.values()).containsExactly("PL1"));
        assertThat(FILL.matching("may").items()).filteredOn(item -> item.values().contains("-05")).hasSize(1);
        assertThat(FILL.matching("ma").items()).as("too short for a month")
                .noneMatch(item -> item.values().contains("-03"));
    }
}
