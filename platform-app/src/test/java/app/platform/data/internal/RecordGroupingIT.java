package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.data.GroupResult;
import app.platform.data.QueryFilter;
import app.platform.data.QueryFilter.Op;
import app.platform.data.RecordGrouping;
import app.platform.data.RecordGrouping.Aggregate;
import app.platform.data.RecordGrouping.Grain;
import app.platform.data.RecordGrouping.Key;
import app.platform.data.RecordGrouping.Order;
import app.platform.data.RecordGrouping.Total;
import app.platform.data.Records;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestBrowser;
import app.platform.testsupport.TestHttp.Response;
import app.platformapi.ApiException;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The grouping question of the record store against a real PostgreSQL (R1D, ADR-0311).
 *
 * <ul>
 * <li>For every kind of viewer (view-all, the hierarchy, a share to a group, a share to one person) the grouped counts
 * and totals equal what is worked out, in the test, from the list the same person sees; a record shared and taken back,
 * and a change of the organization's default, change the next answer.
 * <li>A record in the recycle bin and a record of another organization are never counted; a group with no records does
 * not exist; the group with no value is last.
 * <li>A field the person may not read answers like a field that does not exist.
 * <li>Random questions, answered page by page, equal a reference interpreter over the records the administrator lists:
 * once with no index (the records are read from their values) and once with the fields flagged as indexed (read from
 * the typed copies).
 * </ul>
 */
@PlatformIntegrationTest
class RecordGroupingIT extends RecordSecuritySupport {

    @Autowired
    private Records records;

    @Autowired
    private TenantContexts contexts;

    private record Team(Items items, Person admin, Person manager, Person alice, Person carol, Person dave,
            Person nobody, String aliceFirst, String carolFirst) {
    }

    private static String item(TestBrowser browser, String name, String stage, String price) {
        StringBuilder fields = new StringBuilder("\"name__c\":\"" + name + "\"");
        if (stage != null) {
            fields.append(",\"stage__c\":\"").append(stage).append('"');
        }
        if (price != null) {
            fields.append(",\"price__c\":").append(price);
        }
        Response created = browser.postJson(ITEM_RECORDS, "{\"fields\":{" + fields + "}}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        return JsonPath.read(created.body(), "$.data.id");
    }

    private Team team() {
        Items items = items();
        TestBrowser admin = items.admin();
        Person manager = worker(items.organization(), admin);
        Person alice = worker(items.organization(), admin);
        Person carol = worker(items.organization(), admin);
        Person dave = worker(items.organization(), admin);
        Holder none = holderWithMatrix(items.organization(), admin, null);
        Person nobody = new Person(none.member(), as(items.organization(), none.member()));
        String boss = role(admin, "Boss", null);
        String workers = role(admin, "Worker", boss);
        putInRole(admin, manager, boss);
        putInRole(admin, alice, workers);
        putInRole(admin, carol, workers);
        share(admin, "PRIVATE", true);
        String first = item(alice.browser(), "alpha", "a", "1.5");
        item(alice.browser(), "alpha", "a", "2.5");
        item(alice.browser(), "beta", "b", "10");
        item(alice.browser(), "gamma", null, null);
        String carolsFirst = item(carol.browser(), "beta", "b", "3");
        item(carol.browser(), "gamma", "c", "4");
        item(carol.browser(), "gamma", "c", "5");
        item(dave.browser(), "alpha", "a", "7");
        item(dave.browser(), "delta", "c", null);
        return new Team(items, new Person(items.organization().admin(), admin), manager, alice, carol, dave, nobody,
                first, carolsFirst);
    }

    private static void shareWith(Person owner, String record, String type, String grantee) {
        Response shared = owner.browser().request("PUT", ITEM_RECORDS + "/" + record + "/shares",
                "{\"granteeType\":\"" + type + "\",\"granteeId\":\"" + grantee + "\",\"accessLevel\":\"READ\"}");
        assertThat(shared.status()).as(shared.body()).isEqualTo(200);
    }

    private GroupResult group(Team team, Person person, RecordGrouping grouping) {
        TenantContext context = new TenantContext(team.items().organization().id(),
                person.member().person().user().id(), person.member().membership());
        return contexts.call(context, () -> records.group("Item__c", grouping));
    }

    private static RecordGrouping byStage() {
        return new RecordGrouping(null, List.of(new Key("stage__c")), List.of(Total.count(),
                new Total("price__c", Aggregate.SUM), new Total("name__c", Aggregate.COUNT_DISTINCT)), List.of(), 0,
                null);
    }

    // ---- what a person's list holds, worked out in Java ----

    private static List<Map<String, Object>> listedFields(TestBrowser browser) {
        List<Map<String, Object>> found = new ArrayList<>();
        String cursor = null;
        do {
            Response page = browser.get(ITEM_RECORDS + "?limit=100" + (cursor == null ? "" : "&cursor=" + cursor));
            assertThat(page.status()).as(page.body()).isEqualTo(200);
            found.addAll(JsonPath.<List<Map<String, Object>>>read(page.body(), "$.data[*].fields"));
            cursor = JsonPath.<Boolean>read(page.body(), "$.pagination.hasMore")
                    ? JsonPath.<String>read(page.body(), "$.pagination.nextCursor") : null;
        } while (cursor != null);
        return found;
    }

    private static BigDecimal number(Object value) {
        return value == null ? null : new BigDecimal(String.valueOf(value));
    }

    /** Stage to {count, sum of price (null when none), distinct names}: what the byStage question must answer. */
    private static Map<String, Object[]> expectedByStage(List<Map<String, Object>> listed) {
        Map<String, List<Map<String, Object>>> byStage = new LinkedHashMap<>();
        listed.forEach(fields -> byStage.computeIfAbsent((String) fields.get("stage__c"), key -> new ArrayList<>())
                .add(fields));
        Map<String, Object[]> expected = new LinkedHashMap<>();
        byStage.forEach((stage, rows) -> {
            BigDecimal sum = null;
            for (Map<String, Object> row : rows) {
                BigDecimal price = number(row.get("price__c"));
                if (price != null) {
                    sum = sum == null ? price : sum.add(price);
                }
            }
            Set<Object> names = new HashSet<>();
            rows.forEach(row -> names.add(row.get("name__c")));
            expected.put(stage, new Object[] {(long) rows.size(), sum, (long) names.size()});
        });
        return expected;
    }

    private void agrees(Team team, Person person) {
        Map<String, Object[]> expected = expectedByStage(listedFields(person.browser()));
        GroupResult answer = group(team, person, byStage());
        assertThat(answer.groups()).as("one group for each stage the person's list holds")
                .hasSize(expected.size());
        for (GroupResult.Group one : answer.groups()) {
            Object[] want = expected.get(one.keys().get(0));
            assertThat(want).as("a group the list does not hold: " + one.keys()).isNotNull();
            assertThat(one.totals().get(0)).isEqualTo(String.valueOf(want[0]));
            if (want[1] == null) {
                assertThat(one.totals().get(1)).as("a sum of nothing is no value, never zero").isNull();
            } else {
                assertThat(new BigDecimal(one.totals().get(1))).isEqualByComparingTo((BigDecimal) want[1]);
            }
            assertThat(one.totals().get(2)).isEqualTo(String.valueOf(want[2]));
        }
        if (expected.containsKey(null)) {
            assertThat(answer.groups().get(answer.groups().size() - 1).keys().get(0))
                    .as("the group with no value comes last").isNull();
        }
    }

    @Test
    void forEveryKindOfViewerTheGroupedNumbersEqualWhatTheirListHolds() {
        Team team = team();
        String friends = group(team.items().admin(), "friends", team.carol());
        shareWith(team.alice(), team.aliceFirst(), "GROUP", friends);
        shareWith(team.carol(), team.carolFirst(), "USER", team.dave().userId());

        agrees(team, team.admin());
        assertThat(group(team, team.admin(), byStage()).groups().stream().mapToLong(one -> Long.parseLong(
                one.totals().get(0))).sum()).isEqualTo(9);
        agrees(team, team.manager());
        agrees(team, team.alice());
        agrees(team, team.carol());
        agrees(team, team.dave());
    }

    @Test
    void aPersonWhoMayNotReadTheObjectIsRefusedAsForAList() {
        Team team = team();

        assertThatThrownBy(() -> group(team, team.nobody(), byStage())).isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).code().name()).isEqualTo("NOT_FOUND"));
    }

    @Test
    void aRecordSharedAndTakenBackChangesTheNextAnswer() {
        Team team = team();
        assertThat(total(group(team, team.dave(), byStage()))).isEqualTo(2);

        shareWith(team.alice(), team.aliceFirst(), "USER", team.dave().userId());
        assertThat(total(group(team, team.dave(), byStage()))).isEqualTo(3);

        Response taken = team.alice().browser().request("DELETE",
                ITEM_RECORDS + "/" + team.aliceFirst() + "/shares/" + team.dave().userId(), null);
        assertThat(taken.status()).isEqualTo(204);
        assertThat(total(group(team, team.dave(), byStage()))).isEqualTo(2);
    }

    @Test
    void aChangeOfTheOrganizationsDefaultChangesTheNextAnswer() {
        Team team = team();
        assertThat(total(group(team, team.dave(), byStage()))).isEqualTo(2);

        share(team.items().admin(), "PUBLIC_READ", true);

        assertThat(total(group(team, team.dave(), byStage()))).isEqualTo(9);
        agrees(team, team.dave());
    }

    private static long total(GroupResult answer) {
        return answer.groups().stream().mapToLong(one -> Long.parseLong(one.totals().get(0))).sum();
    }

    @Test
    void aRecordInTheRecycleBinIsNotCountedAndAGroupWithNoRecordsDoesNotExist() {
        Team team = team();
        GroupResult before = group(team, team.admin(), byStage());
        assertThat(total(before)).isEqualTo(9);

        String extra = item(team.admin().browser(), "omega", "a", "100");
        assertThat(total(group(team, team.admin(), byStage()))).isEqualTo(10);
        Response deleted = team.admin().browser().request("DELETE", ITEM_RECORDS + "/" + extra, null);
        assertThat(deleted.status()).isEqualTo(204);
        assertThat(group(team, team.admin(), byStage()).groups()).as("the record in the bin is not counted")
                .isEqualTo(before.groups());

        RecordGrouping onlyDelta = new RecordGrouping(QueryFilter.on("name__c", Op.EQ, "delta"),
                List.of(new Key("stage__c")), List.of(Total.count()), List.of(), 0, null);
        assertThat(group(team, team.admin(), onlyDelta).groups()).hasSize(1);
        RecordGrouping nothing = new RecordGrouping(QueryFilter.on("name__c", Op.EQ, "nobody-has-this"),
                List.of(new Key("stage__c")), List.of(Total.count()), List.of(), 0, null);
        assertThat(group(team, team.admin(), nothing).groups()).isEmpty();
    }

    private static Set<String> stages(GroupResult answer) {
        Set<String> found = new HashSet<>();
        answer.groups().forEach(one -> found.add(one.keys().get(0)));
        return found;
    }

    @Test
    void theGroupWithNoValueIsLastInBothDirectionsAndPagesContinueExactly() {
        Team team = team();
        for (boolean descending : new boolean[] {false, true}) {
            RecordGrouping question = new RecordGrouping(null, List.of(new Key("stage__c")),
                    List.of(Total.count()), List.of(new Order(false, 0, descending)), 1, null);
            List<String> seen = new ArrayList<>();
            String cursor = null;
            do {
                GroupResult page = group(team, team.admin(), new RecordGrouping(null, question.keys(),
                        question.totals(), question.order(), 1, cursor));
                assertThat(page.groups()).hasSize(1);
                seen.add(page.groups().get(0).keys().get(0));
                cursor = page.nextCursor();
            } while (cursor != null);
            assertThat(seen).as(descending ? "descending" : "ascending")
                    .containsExactlyElementsOf(descending ? java.util.Arrays.asList("c", "b", "a", null)
                            : java.util.Arrays.asList("a", "b", "c", null));
        }
    }

    @Test
    void aFieldThePersonMayNotReadAnswersLikeOneThatDoesNotExist() {
        Team team = team();
        Holder holder = holderWith(team.items().organization(), team.items().admin(), "Item__c",
                "[{\"key\":\"Item__c.code__c\",\"actions\":[\"read\"]}]", "view-all");
        Person viewer = new Person(holder.member(), as(team.items().organization(), holder.member()));

        Map<String, List<String>> unreadable = refusal(team, viewer, new Key("name__c"));
        Map<String, List<String>> missing = refusal(team, viewer, new Key("nothing__c"));

        assertThat(unreadable).isEqualTo(missing);
        assertThat(unreadable.get("code")).contains("unknown_key_field");
        assertThat(group(team, viewer, new RecordGrouping(null, List.of(new Key("code__c")),
                List.of(Total.count()), List.of(), 0, null)).groups()).hasSize(1);
    }

    private Map<String, List<String>> refusal(Team team, Person person, Key key) {
        try {
            group(team, person, new RecordGrouping(null, List.of(key), List.of(Total.count()), List.of(), 0, null));
        } catch (ApiException refused) {
            return refused.fields();
        }
        throw new AssertionError("the question was accepted");
    }

    @Test
    void anotherOrganizationsRecordsAreNeverCounted() {
        Team team = team();
        Items other = items();
        item(other.admin(), "zeta", "a", "100");

        GroupResult mine = group(team, team.admin(), byStage());
        assertThat(total(mine)).isEqualTo(9);
        TenantContext context = new TenantContext(other.organization().id(),
                other.organization().admin().person().user().id(), other.organization().admin().membership());
        GroupResult theirs = contexts.call(context, () -> records.group("Item__c", byStage()));
        assertThat(total(theirs)).isEqualTo(1);
    }

    @Test
    void aTimeWithNoGrainIsWrittenInUtcAndADayAndAMonthAsTheyAreRead() {
        Team team = team();
        TestBrowser admin = team.admin().browser();
        Response created = admin.postJson(ITEM_RECORDS, "{\"fields\":{\"name__c\":\"timed\","
                + "\"seen__c\":\"2026-03-04T10:30:00Z\",\"due__c\":\"2026-03-04\"}}");
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        QueryFilter timed = QueryFilter.on("name__c", Op.EQ, "timed");

        assertThat(group(team, team.admin(), new RecordGrouping(timed, List.of(new Key("seen__c")),
                List.of(Total.count()), List.of(), 0, null)).groups().get(0).keys())
                .containsExactly("2026-03-04T10:30:00.000000Z");
        assertThat(group(team, team.admin(), new RecordGrouping(timed, List.of(new Key("due__c", Grain.MONTH),
                new Key("due__c", Grain.YEAR), new Key("due__c")), List.of(Total.count()), List.of(), 0, null))
                .groups().get(0).keys()).containsExactly("2026-03", "2026", "2026-03-04");
    }

    // ---- the oracle: random questions against a reference interpreter ----

    private static final String[] NAMES = {"alpha", "beta", "gamma"};
    private static final String[] STAGES = {"a", "b", "c"};

    /** A record as the reference interpreter sees it: what the list of the administrator returned. */
    private record Row(String name, String stage, BigDecimal qty, BigDecimal price, Boolean done, String due,
            String seen) {
    }

    private static List<String> randomRecord(Random random, int index) {
        List<String> parts = new ArrayList<>();
        if (random.nextInt(10) != 0) {
            parts.add("\"name__c\":\"" + NAMES[random.nextInt(3)] + "\"");
        }
        if (random.nextInt(8) != 0) {
            parts.add("\"stage__c\":\"" + STAGES[random.nextInt(3)] + "\"");
        }
        if (random.nextInt(5) != 0) {
            parts.add("\"qty__c\":" + random.nextInt(21));
        }
        if (random.nextInt(4) != 0) {
            parts.add("\"price__c\":" + (random.nextInt(40) / 2.0));
        }
        if (random.nextInt(6) != 0) {
            parts.add("\"done__c\":" + random.nextBoolean());
        }
        if (random.nextInt(5) != 0) {
            parts.add(String.format("\"due__c\":\"%s-%02d-%02d\"", 2025 + random.nextInt(2), 1 + random.nextInt(12),
                    1 + random.nextInt(28)));
        }
        if (random.nextInt(3) != 0) {
            parts.add(String.format("\"seen__c\":\"2026-%02d-%02dT10:00:00Z\"", 1 + random.nextInt(6),
                    1 + random.nextInt(28)));
        }
        return parts;
    }

    private static List<Row> rowsOf(TestBrowser admin) {
        List<Row> rows = new ArrayList<>();
        for (Map<String, Object> fields : listedFields(admin)) {
            String seen = (String) fields.get("seen__c");
            rows.add(new Row((String) fields.get("name__c"), (String) fields.get("stage__c"),
                    number(fields.get("qty__c")), number(fields.get("price__c")), (Boolean) fields.get("done__c"),
                    (String) fields.get("due__c"), seen == null ? null : seen.substring(0, 10)));
        }
        return rows;
    }

    /** The keys the oracle can group by, each with how it reads a row. */
    private record KeyKind(String field, Grain grain, boolean number, java.util.function.Function<Row, String> read) {
        Key key() {
            return new Key(field, grain);
        }
    }

    private static final List<KeyKind> KEYS = List.of(
            new KeyKind("stage__c", null, false, Row::stage), new KeyKind("name__c", null, false, Row::name),
            new KeyKind("done__c", null, false, row -> row.done() == null ? null : row.done().toString()),
            new KeyKind("qty__c", null, true, row -> row.qty() == null ? null
                    : row.qty().stripTrailingZeros().toPlainString()),
            new KeyKind("due__c", Grain.MONTH, false, row -> row.due() == null ? null : row.due().substring(0, 7)),
            new KeyKind("due__c", Grain.YEAR, false, row -> row.due() == null ? null : row.due().substring(0, 4)),
            new KeyKind("seen__c", Grain.MONTH, false, row -> row.seen() == null ? null : row.seen().substring(0, 7)),
            new KeyKind("seen__c", Grain.DAY, false, Row::seen));

    /** A total the oracle can work out. */
    private record TotalKind(Total total, java.util.function.Function<List<Row>, BigDecimal> work) {
    }

    private static BigDecimal sumOf(List<Row> rows, java.util.function.Function<Row, BigDecimal> read) {
        BigDecimal sum = null;
        for (Row row : rows) {
            BigDecimal value = read.apply(row);
            if (value != null) {
                sum = sum == null ? value : sum.add(value);
            }
        }
        return sum;
    }

    private static final List<TotalKind> TOTALS = List.of(
            new TotalKind(Total.count(), rows -> BigDecimal.valueOf(rows.size())),
            new TotalKind(new Total("qty__c", Aggregate.SUM), rows -> sumOf(rows, Row::qty)),
            new TotalKind(new Total("price__c", Aggregate.AVERAGE), rows -> {
                List<BigDecimal> values = rows.stream().map(Row::price).filter(value -> value != null).toList();
                return values.isEmpty() ? null : sumOf(rows, Row::price).divide(BigDecimal.valueOf(values.size()),
                        10, RoundingMode.HALF_UP);
            }),
            new TotalKind(new Total("qty__c", Aggregate.SMALLEST), rows -> rows.stream().map(Row::qty)
                    .filter(value -> value != null).min(Comparator.naturalOrder()).orElse(null)),
            new TotalKind(new Total("price__c", Aggregate.LARGEST), rows -> rows.stream().map(Row::price)
                    .filter(value -> value != null).max(Comparator.naturalOrder()).orElse(null)),
            new TotalKind(new Total("name__c", Aggregate.COUNT_DISTINCT), rows -> BigDecimal.valueOf(rows.stream()
                    .map(Row::name).filter(value -> value != null).distinct().count())),
            new TotalKind(new Total("stage__c", Aggregate.COUNT_DISTINCT), rows -> BigDecimal.valueOf(rows.stream()
                    .map(Row::stage).filter(value -> value != null).distinct().count())));

    private record Expected(List<String> keys, List<BigDecimal> totals) {
    }

    private static List<Expected> interpret(List<Row> rows, List<KeyKind> keys, List<TotalKind> totals,
            List<Order> order) {
        Map<List<String>, List<Row>> groups = new LinkedHashMap<>();
        for (Row row : rows) {
            groups.computeIfAbsent(keys.stream().map(key -> key.read().apply(row)).toList(), key -> new ArrayList<>())
                    .add(row);
        }
        List<Expected> result = new ArrayList<>();
        groups.forEach((key, members) -> result.add(new Expected(key,
                totals.stream().map(total -> total.work().apply(members)).toList())));
        List<Order> whole = new ArrayList<>(order);
        for (int index = 0; index < keys.size(); index++) {
            int at = index;
            if (whole.stream().noneMatch(term -> !term.total() && term.index() == at)) {
                whole.add(new Order(false, index, false));
            }
        }
        result.sort((left, right) -> {
            for (Order term : whole) {
                int compared = compareTerm(term, left, right, keys);
                if (compared != 0) {
                    return compared;
                }
            }
            return 0;
        });
        return result;
    }

    private static int compareTerm(Order term, Expected left, Expected right, List<KeyKind> keys) {
        Object first = term.total() ? left.totals().get(term.index()) : left.keys().get(term.index());
        Object second = term.total() ? right.totals().get(term.index()) : right.keys().get(term.index());
        if (first == null || second == null) {
            return first == second ? 0 : first == null ? 1 : -1;
        }
        int compared;
        if (term.total()) {
            compared = ((BigDecimal) first).compareTo((BigDecimal) second);
        } else if (keys.get(term.index()).number()) {
            compared = new BigDecimal((String) first).compareTo(new BigDecimal((String) second));
        } else {
            compared = ((String) first).compareTo((String) second);
        }
        return term.descending() ? -compared : compared;
    }

    private void oracle(Team team, List<Row> rows, long seed, int questions) {
        Random random = new Random(seed);
        for (int question = 0; question < questions; question++) {
            List<KeyKind> keys = new ArrayList<>(KEYS);
            java.util.Collections.shuffle(keys, random);
            keys = new ArrayList<>(keys.subList(0, 1 + random.nextInt(3)));
            // The same field may not be a key twice with the same grain; different fields and grains are fine.
            List<TotalKind> totals = new ArrayList<>(TOTALS);
            java.util.Collections.shuffle(totals, random);
            totals = new ArrayList<>(totals.subList(0, 1 + random.nextInt(4)));
            List<Order> order = new ArrayList<>();
            Set<String> used = new HashSet<>();
            for (int term = random.nextInt(3); term > 0; term--) {
                boolean onTotal = random.nextBoolean();
                int index = random.nextInt(onTotal ? totals.size() : keys.size());
                if (used.add(onTotal + ":" + index)) {
                    order.add(new Order(onTotal, index, random.nextBoolean()));
                }
            }
            int page = 1 + random.nextInt(4);
            List<Expected> expected = interpret(rows, keys, totals, order);

            List<GroupResult.Group> got = new ArrayList<>();
            String cursor = null;
            int guard = 0;
            do {
                GroupResult answer = group(team, team.admin(), new RecordGrouping(null,
                        keys.stream().map(KeyKind::key).toList(), totals.stream().map(TotalKind::total).toList(),
                        order, page, cursor));
                assertThat(answer.groups().size()).isLessThanOrEqualTo(page);
                assertThat(answer.atLeast()).isFalse();
                got.addAll(answer.groups());
                cursor = answer.nextCursor();
                assertThat(++guard).as("the pages never end").isLessThan(500);
            } while (cursor != null);

            String where = "question " + question + " of seed " + seed + ": " + keys.size() + " keys, "
                    + totals.size() + " totals";
            assertThat(got).as(where).hasSize(expected.size());
            for (int index = 0; index < expected.size(); index++) {
                assertThat(got.get(index).keys()).as(where + ", group " + index)
                        .containsExactlyElementsOf(expected.get(index).keys());
                for (int total = 0; total < totals.size(); total++) {
                    String value = got.get(index).totals().get(total);
                    BigDecimal want = expected.get(index).totals().get(total);
                    if (want == null) {
                        assertThat(value).as(where + ", group " + index + ", total " + total).isNull();
                    } else {
                        assertThat(new BigDecimal(value)).as(where + ", group " + index + ", total " + total)
                                .isEqualByComparingTo(want);
                    }
                }
            }
        }
    }

    @Test
    void randomQuestionsAnswerLikeAReferenceInterpreterBeforeAndAfterTheFieldsAreIndexed() {
        Team team = team();
        TestBrowser admin = team.admin().browser();
        Random random = new Random(7);
        for (int index = 0; index < 36; index++) {
            Response created = admin.postJson(ITEM_RECORDS, "{\"fields\":{"
                    + String.join(",", randomRecord(random, index)) + "}}");
            assertThat(created.status()).as(created.body()).isEqualTo(201);
        }
        List<Row> rows = rowsOf(admin);
        assertThat(rows).hasSize(45);

        oracle(team, rows, 11, 60);

        flagAll(admin, "name", "stage", "qty", "price", "due", "seen", "done");
        settle(team.items().organization(), admin);
        oracle(team, rows, 12, 60);
    }

    @Test
    void aSecondQuestionOfTheSameKindGivesTheSameAnswerAndACursorIsGoodOnlyForItsQuestion() {
        Team team = team();
        RecordGrouping first = new RecordGrouping(null, List.of(new Key("name__c")), List.of(Total.count()),
                List.of(), 1, null);
        GroupResult page = group(team, team.admin(), first);
        assertThat(page.nextCursor()).isNotNull();
        assertThat(group(team, team.admin(), first).groups()).isEqualTo(page.groups());

        RecordGrouping other = new RecordGrouping(null, List.of(new Key("stage__c")), List.of(Total.count()),
                List.of(), 1, page.nextCursor());
        assertThatThrownBy(() -> group(team, team.admin(), other)).isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).fields().get("code"))
                        .contains("cursor_other_question"));
    }
}
