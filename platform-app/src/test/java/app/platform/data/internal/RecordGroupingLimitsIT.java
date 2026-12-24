package app.platform.data.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.platform.data.GroupResult;
import app.platform.data.QueryFilter;
import app.platform.data.QueryFilter.Op;
import app.platform.data.RecordGrouping;
import app.platform.data.RecordGrouping.Key;
import app.platform.data.RecordGrouping.Total;
import app.platform.data.Records;
import app.platform.tenant.TenantContext;
import app.platform.tenant.TenantContexts;
import app.platform.testsupport.PlatformIntegrationTest;
import app.platform.testsupport.TestHttp.Response;
import app.platformapi.ApiException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

/**
 * The bounds of a grouping question (R1D, ADR-0311, ADR-0105): with the scan limit at 5 and at most 4 groups over all
 * pages, a question that would read every record of a larger object without an index is refused with the fields to
 * flag, the same question is allowed once they are flagged or an indexed condition narrows it, and a question that
 * reaches the bound on groups says "at least" and gives no cursor: nothing is cut in silence.
 */
@PlatformIntegrationTest
@TestPropertySource(properties = {"platform.data.query.unindexed-scan-limit=5",
    "platform.data.query.max-groups=4"})
class RecordGroupingLimitsIT extends RecordSecuritySupport {

    @Autowired
    private Records records;

    @Autowired
    private TenantContexts contexts;

    private Items itemsWithRecords() {
        Items items = items();
        String[][] rows = {{"alpha", "a", "x1"}, {"alpha", "a", "x2"}, {"beta", "b", "x1"}, {"gamma", null, "x3"},
            {"gamma", "c", "x1"}, {"delta", "c", "x4"}, {"alpha", "a", "x5"}};
        for (String[] row : rows) {
            String stage = row[1] == null ? "" : ",\"stage__c\":\"" + row[1] + "\"";
            Response created = items.admin().postJson(ITEM_RECORDS, "{\"fields\":{\"name__c\":\"" + row[0]
                    + "\",\"code__c\":\"" + row[2] + "\"" + stage + "}}");
            assertThat(created.status()).as(created.body()).isEqualTo(201);
        }
        return items;
    }

    private GroupResult group(Items items, RecordGrouping grouping) {
        TenantContext context = new TenantContext(items.organization().id(),
                items.organization().admin().person().user().id(), items.organization().admin().membership());
        return contexts.call(context, () -> records.group("Item__c", grouping));
    }

    private static RecordGrouping count(QueryFilter filter, int limit, String cursor, String... keys) {
        List<Key> list = new ArrayList<>();
        for (String key : keys) {
            list.add(new Key(key));
        }
        return new RecordGrouping(filter, list, List.of(Total.count()), List.of(), limit, cursor);
    }

    @Test
    void aQuestionThatReadsEveryRecordOfALargeObjectWithoutAnIndexIsRefusedWithTheFieldToFlag() {
        Items items = itemsWithRecords();

        assertThatThrownBy(() -> group(items, count(null, 0, null, "name__c"))).isInstanceOf(ApiException.class)
                .satisfies(error -> {
                    ApiException refused = (ApiException) error;
                    assertThat(refused.fields().get("code")).containsExactly("too_many_records");
                    assertThat(String.join(" ", refused.fields().get("query"))).contains("name__c")
                            .contains("flag");
                });
        assertThatThrownBy(() -> group(items, count(QueryFilter.on("name__c", Op.CONTAINS, "a"), 0, null,
                "name__c"))).isInstanceOf(ApiException.class);
    }

    @Test
    void theSameQuestionIsAllowedOnceTheFieldsAreFlaggedAndTheirIndexIsComplete() {
        Items items = itemsWithRecords();
        flagAll(items.admin(), "name", "stage");
        settle(items.organization(), items.admin());

        assertThat(group(items, count(null, 0, null, "name__c", "stage__c")).groups()).isNotEmpty();
    }

    @Test
    void anIndexedConditionNarrowsTheRecordsFirstSoAnUnindexedKeyIsAllowed() {
        Items items = itemsWithRecords();
        flagAll(items.admin(), "code");
        settle(items.organization(), items.admin());

        GroupResult narrowed = group(items, count(QueryFilter.on("code__c", Op.EQ, "x1"), 0, null, "name__c"));

        assertThat(narrowed.groups()).hasSize(3);
    }

    @Test
    void aQuestionThatReachesTheBoundOnGroupsSaysAtLeastAndGivesNoCursor() {
        Items items = itemsWithRecords();
        flagAll(items.admin(), "name", "stage");
        settle(items.organization(), items.admin());

        GroupResult first = group(items, count(null, 3, null, "name__c", "stage__c"));
        assertThat(first.groups()).hasSize(3);
        assertThat(first.nextCursor()).as("more exist and the bound is not reached yet").isNotNull();
        assertThat(first.atLeast()).isFalse();

        GroupResult second = group(items, count(null, 3, first.nextCursor(), "name__c", "stage__c"));
        assertThat(second.groups()).as("the bound of four groups over all pages").hasSize(1);
        assertThat(second.atLeast()).isTrue();
        assertThat(second.nextCursor()).isNull();
    }

    @Test
    void aQuestionWithFewerGroupsThanTheBoundIsNeverMarked() {
        Items items = itemsWithRecords();
        flagAll(items.admin(), "name");
        settle(items.organization(), items.admin());

        GroupResult all = group(items, count(null, 0, null, "name__c"));

        assertThat(all.groups()).hasSize(3 + 1);
        assertThat(all.atLeast()).as("exactly the bound is not past it").isFalse();
        assertThat(all.nextCursor()).isNull();
    }

    @Test
    void aMadeUpCursorIsRefusedWithItsCode() {
        Items items = itemsWithRecords();
        flagAll(items.admin(), "name");
        settle(items.organization(), items.admin());

        assertThatThrownBy(() -> group(items, count(null, 0, "garbage", "name__c"))).isInstanceOf(ApiException.class)
                .satisfies(error -> assertThat(((ApiException) error).fields().get("code")).containsExactly(
                        "bad_cursor"));
    }
}
