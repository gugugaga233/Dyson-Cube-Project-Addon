package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.stacks.AEItemKey;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Stage;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CookingOrderPageTest {
    private static final Gson JSON = new Gson();
    private static final String IRON = "minecraft:iron_ingot";

    @Test
    void rowsDescribeOutputAmountAndCurrentRemainingWithTheMachineLocationAndSafeItemKey() {
        var fixture = new CookingOrderSessionTest.Fixture();
        var order = fixture.add(Stage.OUTPUT_PENDING);
        fixture.journal.startOutput(order.id(), "", order.output(), CraftingQuantity.of(2), false);
        fixture.journal.settleOutput(order.id(), CraftingQuantity.of(2));
        fixture.journal.acknowledgeOutput(order.id());
        var row = fixture.page(0, 100).rows().getFirst();

        assertEquals(order.id().toString(), row.id());
        assertEquals(IRON, row.item());
        assertEquals("10", row.amount());
        assertEquals("8", row.remaining());
        assertEquals(Stage.OUTPUT_PENDING.name(), row.state());
        assertEquals(order.machineDimension().toString(), row.machineDimension());
        assertEquals(order.machinePosition(), row.machinePosition());
        assertEquals(AEItemKey.of(Items.IRON_INGOT), row.key());
    }

    @ParameterizedTest
    @ValueSource(strings = {"2E30", "2E(1E11)"})
    void hugeOutputAndRemainingUseTheExistingBigNumberDisplayWithoutNarrowing(String input) {
        var fixture = new CookingOrderSessionTest.Fixture();
        CraftingQuantity quantity = BatchQuantityInput.parse(input);
        fixture.add(ResourceLocation.parse(IRON), ResourceLocation.parse("minecraft:the_nether"), quantity);
        var row = fixture.page(0, 100).rows().getFirst();

        assertEquals(BatchPlanPreview.count(quantity), row.amount());
        assertEquals(BatchPlanPreview.count(quantity), row.remaining());
        assertEquals(quantity, BatchQuantityInput.parse(row.amount()));
        assertEquals(quantity, BatchQuantityInput.parse(row.remaining()));
        assertTrue(quantity.compareTo(CraftingQuantity.of(Long.MAX_VALUE)) > 0);
        assertFalse(row.amount().contains("FE"));
        assertFalse(row.amount().contains("..."));
    }

    @Test
    void largeResourceFieldsSplitAtTwentyFourThousandCharactersBeforeSixRowsWithoutLosingOrders() {
        var fixture = new CookingOrderSessionTest.Fixture();
        String prefix = "cooking_order_test:";
        ResourceLocation resource = ResourceLocation.parse(prefix
                + "a".repeat(CookingOrderPage.MAX_FIELD_LENGTH - prefix.length()));
        Set<String> expected = new LinkedHashSet<>();
        for (int index = 0; index < 12; index++) {
            expected.add(fixture.add(resource, resource, CraftingQuantity.one()).id().toString());
        }
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);
        Set<String> seen = new LinkedHashSet<>();
        var first = fixture.page(0, 100);
        assertTrue(first.rows().size() < CookingOrderPage.PAGE_SIZE);
        assertTrue(first.pages() > 2);

        for (int requestedPage = 0; requestedPage < first.pages(); requestedPage++) {
            String payload = fixture.session.page(fixture.journal, fixture.owner, fixture.terminal,
                    fixture.network.grid, requestedPage, 101);
            var page = CookingOrderPage.decode(payload);
            assertNotNull(page);
            assertEquals(requestedPage, page.page());
            assertEquals(first.pages(), page.pages());
            assertEquals(12, page.total());
            assertFalse(page.rows().isEmpty());
            assertTrue(page.rows().size() <= CookingOrderPage.PAGE_SIZE);
            assertTrue(page.rows().stream().mapToInt(row -> JSON.toJson(row).length()).sum() <= 24_000);
            assertTrue(payload.length() <= CookingOrderPage.MAX_JSON_LENGTH);
            for (var row : page.rows()) {
                assertEquals(resource.toString(), row.item());
                assertEquals(resource.toString(), row.machineDimension());
                assertTrue(seen.add(row.id()));
            }
        }

        assertEquals(expected, seen);
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "{", "[", "[]", "null", "true", "\"orders\"", "{\"rows\":null}"})
    void malformedAndIncompleteJsonIsRejected(String payload) {
        assertNull(CookingOrderPage.decode(payload));
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "status", "page", "pages", "total", "rows"})
    void missingNullAndWrongTypeEnvelopeFieldsAreRejected(String field) {
        JsonObject missing = validPage();
        missing.remove(field);
        assertNull(CookingOrderPage.decode(missing.toString()));
        JsonObject nullValue = validPage();
        nullValue.add(field, JsonNull.INSTANCE);
        assertNull(CookingOrderPage.decode(nullValue.toString()));
        JsonObject wrongType = validPage();
        if (Set.of("page", "pages", "total").contains(field)) wrongType.addProperty(field, "0");
        else wrongType.addProperty(field, true);
        assertNull(CookingOrderPage.decode(wrongType.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "item", "amount", "remaining", "state", "machineDimension", "machinePosition"})
    void missingNullAndWrongTypeRowFieldsAreRejected(String field) {
        JsonObject missing = validPage();
        row(missing).remove(field);
        assertNull(CookingOrderPage.decode(missing.toString()));
        JsonObject nullValue = validPage();
        row(nullValue).add(field, JsonNull.INSTANCE);
        assertNull(CookingOrderPage.decode(nullValue.toString()));
        JsonObject wrongType = validPage();
        if (field.equals("machinePosition")) row(wrongType).addProperty(field, "0");
        else row(wrongType).addProperty(field, 10);
        assertNull(CookingOrderPage.decode(wrongType.toString()));
    }

    @ParameterizedTest
    @CsvSource({"page, -1", "page, 1", "pages, 0", "pages, 2", "total, -1", "total, 0", "total, 2", "total, 2147483647"})
    void inconsistentPaginationIsRejected(String field, int value) {
        JsonObject payload = validPage();
        payload.addProperty(field, value);
        assertNull(CookingOrderPage.decode(payload.toString()));
    }

    @ParameterizedTest
    @CsvSource({"id, not-a-uuid", "id, 00000000-0000-0000-0000-000000000000",
            "id, AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA", "item, invalid item", "item, minecraft:",
            "item, iron_ingot", "machineDimension, minecraft:", "machineDimension, overworld",
            "machineDimension, invalid dimension", "state, UNKNOWN", "amount, ''", "amount, ' '",
            "remaining, ''", "remaining, ' '"})
    void badRowIdentitiesResourcesStatesAndEmptyCountsAreRejected(String field, String value) {
        JsonObject payload = validPage();
        row(payload).addProperty(field, value);
        assertNull(CookingOrderPage.decode(payload.toString()));
    }

    @ParameterizedTest
    @EnumSource(Stage.class)
    void decoderAcceptsExactlyThePendingJournalStages(Stage stage) {
        JsonObject payload = validPage();
        row(payload).addProperty("state", stage.name());
        assertEquals(stage.pending(), CookingOrderPage.decode(payload.toString()) != null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "bad", "00000000-0000-0000-0000-000000000000", "AAAAAAAA-AAAA-4AAA-8AAA-AAAAAAAAAAAA"})
    void invalidSnapshotIdsAreRejected(String id) {
        JsonObject payload = validPage();
        payload.addProperty("id", id);
        assertNull(CookingOrderPage.decode(payload.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"item", "amount", "remaining", "machineDimension"})
    void displayFieldBudgetIsInclusiveAndDoesNotApplyTheShorterQuantityInputLimit(String field) {
        JsonObject payload = validPage();
        String prefix = field.equals("item") || field.equals("machineDimension") ? "test:" : "";
        String atLimit = prefix + "7".repeat(CookingOrderPage.MAX_FIELD_LENGTH - prefix.length());
        row(payload).addProperty(field, atLimit);
        assertNotNull(CookingOrderPage.decode(payload.toString()));
        row(payload).addProperty(field, atLimit + "7");
        assertNull(CookingOrderPage.decode(payload.toString()));
    }

    @Test
    void duplicateOrderIdsExcessRowsAndRowsOverThePageBudgetAreRejected() {
        JsonObject duplicate = validPage();
        duplicate.getAsJsonArray("rows").add(row(duplicate).deepCopy());
        duplicate.addProperty("total", 2);
        assertNull(CookingOrderPage.decode(duplicate.toString()));

        JsonObject excess = validPage();
        JsonArray excessRows = excess.getAsJsonArray("rows");
        while (excessRows.size() <= CookingOrderPage.PAGE_SIZE) {
            JsonObject extra = row(excess).deepCopy();
            extra.addProperty("id", UUID.randomUUID().toString());
            excessRows.add(extra);
        }
        excess.addProperty("total", excessRows.size());
        assertNull(CookingOrderPage.decode(excess.toString()));

        JsonObject overBudget = validPage();
        row(overBudget).addProperty("item", "test:" + "a".repeat(CookingOrderPage.MAX_FIELD_LENGTH - 5));
        JsonArray largeRows = overBudget.getAsJsonArray("rows");
        while (largeRows.size() < CookingOrderPage.PAGE_SIZE) {
            JsonObject extra = row(overBudget).deepCopy();
            extra.addProperty("id", UUID.randomUUID().toString());
            largeRows.add(extra);
        }
        overBudget.addProperty("total", largeRows.size());
        assertTrue(largeRows.toString().length() > 24_000);
        assertTrue(overBudget.toString().length() < CookingOrderPage.MAX_JSON_LENGTH);
        assertNull(CookingOrderPage.decode(overBudget.toString()));
    }

    @Test
    void jsonPayloadBudgetIsInclusive() {
        String valid = validPage().toString();
        String atLimit = valid + " ".repeat(CookingOrderPage.MAX_JSON_LENGTH - valid.length());
        assertNotNull(CookingOrderPage.decode(atLimit));
        assertNull(CookingOrderPage.decode(atLimit + " "));
    }

    @Test
    void strictJsonRejectsUnknownDuplicateAndLenientFieldsAndTrailingDocuments() {
        String valid = validPage().toString();
        assertNull(CookingOrderPage.decode(valid + "{}"));
        assertNull(CookingOrderPage.decode("// comment\n" + valid));
        assertNull(CookingOrderPage.decode(valid.replace("\"status\"", "status")));
        assertNull(CookingOrderPage.decode(valid.replace("\"ready\"", "'ready'")));
        assertNull(CookingOrderPage.decode(valid.replace("\"status\":\"ready\"",
                "\"status\":\"ready\",\"status\":\"ready\"")));
        assertNull(CookingOrderPage.decode(valid.replace("\"item\":\"" + IRON + "\"",
                "\"item\":\"" + IRON + "\",\"item\":\"" + IRON + "\"")));
        JsonObject unknown = validPage();
        unknown.addProperty("extra", true);
        assertNull(CookingOrderPage.decode(unknown.toString()));
        unknown = validPage();
        row(unknown).addProperty("extra", true);
        assertNull(CookingOrderPage.decode(unknown.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.5", "1e10000000", "2147483648"})
    void fractionalExponentAndOverflowPageNumbersAreRejected(String number) {
        String payload = validPage().toString().replace("\"page\":0", "\"page\":" + number);
        assertNull(CookingOrderPage.decode(payload));
    }

    @Test
    void machinePositionIsAnExactLongAndCannotBeMissingFractionalOrOverflowed() {
        JsonObject payload = validPage();
        row(payload).addProperty("machinePosition", Long.MAX_VALUE);
        assertEquals(Long.MAX_VALUE, CookingOrderPage.decode(payload.toString()).rows().getFirst().machinePosition());
        row(payload).addProperty("machinePosition", Long.MIN_VALUE);
        assertEquals(Long.MIN_VALUE, CookingOrderPage.decode(payload.toString()).rows().getFirst().machinePosition());
        String encoded = payload.toString();
        for (String invalid : List.of("1.5", "1e10000000", "9223372036854775808")) {
            assertNull(CookingOrderPage.decode(encoded.replace(Long.toString(Long.MIN_VALUE), invalid)));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"network", "invalid", "busy"})
    void errorEnvelopesUseOnlyTheAllowedStatusAndEmptyPageShape(String status) {
        var response = CookingOrderPage.decode(CookingOrderPage.error(status));
        assertNotNull(response);
        assertEquals(status, response.status());
        assertEquals("", response.id());
        assertEquals(0, response.page());
        assertEquals(1, response.pages());
        assertEquals(0, response.total());
        assertTrue(response.rows().isEmpty());

        JsonObject populated = validPage();
        populated.addProperty("status", status);
        assertNull(CookingOrderPage.decode(populated.toString()));
        assertEquals("invalid", CookingOrderPage.decode(CookingOrderPage.error("unknown")).status());
        assertEquals("invalid", CookingOrderPage.decode(CookingOrderPage.error(null)).status());
        populated = JSON.fromJson(CookingOrderPage.error(status), JsonObject.class);
        populated.addProperty("status", "unknown");
        assertNull(CookingOrderPage.decode(populated.toString()));
    }

    @Test
    void preparingPagesRejectsNegativePagesDuplicateIdsAndFinishedOrders() {
        var fixture = new CookingOrderSessionTest.Fixture();
        var pending = fixture.add(Stage.PREPARED);
        assertThrows(IllegalArgumentException.class, () -> CookingOrderPage.prepare(
                List.of(pending), fixture.owner, fixture.terminal, -1));
        assertThrows(IllegalArgumentException.class, () -> CookingOrderPage.prepare(
                List.of(pending, pending), fixture.owner, fixture.terminal, 0));
        var finished = fixture.add(Stage.DELIVERED);
        assertThrows(IllegalArgumentException.class, () -> CookingOrderPage.prepare(
                List.of(finished), fixture.owner, fixture.terminal, 0));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"minecraft:", "invalid item", "iron_ingot", "test:unregistered", "dysoncubeproject_addon:batch_item/not_hex"})
    void itemResolutionReturnsNullForMalformedOrUnknownTokens(String item) {
        var row = new CookingOrderPage.Row(UUID.randomUUID().toString(), item, "1", "1",
                Stage.PREPARED.name(), "minecraft:overworld", 0L);
        assertNull(row.key());
    }

    private static JsonObject validPage() {
        return JSON.toJsonTree(new CookingOrderPage.Response(UUID.randomUUID().toString(), "ready", 0, 1, 1,
                List.of(new CookingOrderPage.Row(UUID.randomUUID().toString(), IRON, "10", "10",
                        Stage.OUTPUT_PENDING.name(), "minecraft:overworld", 0L)))).getAsJsonObject();
    }

    private static JsonObject row(JsonObject page) {
        return page.getAsJsonArray("rows").get(0).getAsJsonObject();
    }
}
