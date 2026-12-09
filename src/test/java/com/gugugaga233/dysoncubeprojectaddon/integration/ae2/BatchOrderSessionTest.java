package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.stacks.AEItemKey;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Request;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Transfer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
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

class BatchOrderSessionTest {
    private static final ResourceLocation BLOCK = ResourceLocation.parse("minecraft:iron_block");
    private static final ResourceLocation INGOT = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation NUGGET = ResourceLocation.parse("minecraft:iron_nugget");
    private static final Gson JSON = new Gson();

    @Test
    void pagesIncludeEveryOwnedTerminalRequestOnceWithoutChangingTheJournal() {
        var fixture = new Fixture();
        Set<String> expected = new LinkedHashSet<>();
        for (int index = 0; index < 13; index++) {
            expected.add(fixture.add(State.OUTPUT_PENDING).id().toString());
        }
        put(fixture.journal, UUID.randomUUID(), fixture.terminal, State.OUTPUT_PENDING);
        put(fixture.journal, fixture.owner, UUID.randomUUID(), State.REFUND_PENDING);
        put(fixture.journal, UUID.randomUUID(), UUID.randomUUID(), State.NEEDS_REVIEW);
        fixture.add(State.COMMITTED);
        fixture.add(State.ROLLED_BACK);
        fixture.add(State.MANUALLY_RESOLVED);
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);
        Set<String> seen = new LinkedHashSet<>();

        for (int pageIndex = 0; pageIndex < 3; pageIndex++) {
            String payload = fixture.session.page(fixture.journal, fixture.owner, fixture.terminal,
                    fixture.network.grid, pageIndex, 100);
            var page = BatchOrderPage.decode(payload);
            assertNotNull(page);
            assertEquals("ready", page.status());
            assertEquals(pageIndex, page.page());
            assertEquals(3, page.pages());
            assertEquals(13, page.total());
            assertEquals(pageIndex == 2 ? 1 : 6, page.rows().size());
            assertTrue(payload.length() <= BatchOrderPage.MAX_JSON_LENGTH);
            assertEquals(page.id(), UUID.fromString(page.id()).toString());
            for (var row : page.rows()) {
                assertTrue(seen.add(row.id()), "An order appeared on more than one page");
                assertTrue(expected.contains(row.id()));
                assertEquals(fixture.journal.get(UUID.fromString(row.id())), fixture.session.select(
                        page.id(), UUID.fromString(row.id()), fixture.journal, fixture.owner,
                        fixture.terminal, fixture.network.grid, 100));
            }
        }

        assertEquals(expected, seen);
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
        assertEquals(0, fixture.network.mountCalls);
        assertEquals(0, fixture.network.cacheInvalidations);
    }

    @Test
    void largeItemTokensSplitPagesBeforeTheRowLimitWithoutDroppingOrders() {
        var fixture = new Fixture();
        ResourceLocation output = ResourceLocation.fromNamespaceAndPath("dyson_order_test", "a".repeat(4000));
        Set<String> expected = new LinkedHashSet<>();
        for (int index = 0; index < 12; index++) {
            UUID requestId = UUID.randomUUID();
            Request request = fixture.journal.prepare(requestId, fixture.owner, fixture.terminal,
                    output, CraftingQuantity.one(), Map.of(), Map.of(output, CraftingQuantity.one()));
            fixture.journal.put(request.withState(State.OUTPUT_PENDING));
            expected.add(requestId.toString());
        }
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);
        Set<String> seen = new LinkedHashSet<>();
        var first = fixture.page(0, 100);
        assertTrue(first.rows().size() < BatchOrderPage.PAGE_SIZE);
        assertTrue(first.pages() > 2);

        for (int pageIndex = 0; pageIndex < first.pages(); pageIndex++) {
            String payload = fixture.session.page(fixture.journal, fixture.owner, fixture.terminal,
                    fixture.network.grid, pageIndex, 100);
            var page = BatchOrderPage.decode(payload);
            assertNotNull(page);
            assertEquals(pageIndex, page.page());
            assertEquals(first.pages(), page.pages());
            assertEquals(12, page.total());
            assertFalse(page.rows().isEmpty());
            assertTrue(page.rows().size() <= BatchOrderPage.PAGE_SIZE);
            assertTrue(payload.length() <= BatchOrderPage.MAX_JSON_LENGTH);
            for (var row : page.rows()) {
                assertEquals(output.toString(), row.item());
                assertTrue(seen.add(row.id()));
            }
        }

        assertEquals(expected, seen);
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
    }

    @ParameterizedTest
    @EnumSource(State.class)
    void onlyPendingStatesAreSelectable(State state) {
        var fixture = new Fixture();
        Request request = fixture.add(state);
        var page = fixture.page(0, 100);

        assertEquals(state.pending() ? 1 : 0, page.total());
        assertEquals(state.pending() ? 1 : 0, page.rows().size());
        assertEquals(state.pending() ? request : null, fixture.session.select(page.id(), request.id(),
                fixture.journal, fixture.owner, fixture.terminal, fixture.network.grid, 101));
        if (state.pending()) assertEquals(state.name(), page.rows().getFirst().state());
    }

    @Test
    void emptyPagesAndExcessivePageNumbersStayWithinBounds() {
        var fixture = new Fixture();
        var empty = fixture.page(Integer.MAX_VALUE, 100);
        assertEquals(0, empty.page());
        assertEquals(1, empty.pages());
        assertEquals(0, empty.total());
        assertTrue(empty.rows().isEmpty());

        for (int index = 0; index < 7; index++) fixture.add(State.OUTPUT_PENDING);
        var last = fixture.page(Integer.MAX_VALUE, 101);
        assertEquals(1, last.page());
        assertEquals(2, last.pages());
        assertEquals(7, last.total());
        assertEquals(1, last.rows().size());

        CompoundTag before = fixture.journal.save(new CompoundTag(), null);
        var invalid = fixture.page(-1, 102);
        assertEquals("invalid", invalid.status());
        assertEquals(0, invalid.page());
        assertEquals(1, invalid.pages());
        assertEquals(0, invalid.total());
        assertTrue(invalid.rows().isEmpty());
        assertNull(fixture.session.select(last.id(), UUID.fromString(last.rows().getFirst().id()),
                fixture.journal, fixture.owner, fixture.terminal, fixture.network.grid, 103));
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2E30", "2E(1E11)"})
    void rowsPreserveHugeRequestedAndRemainingCountsAndResolveTheActualOutput(String quantity) {
        var fixture = new Fixture();
        CraftingQuantity requested = BatchQuantityInput.parse(quantity);
        Request request = new Request(UUID.randomUUID(), fixture.owner, fixture.terminal,
                BLOCK, requested, State.OUTPUT_PENDING, Map.of(NUGGET, requested),
                Map.of(BLOCK, requested, INGOT, CraftingQuantity.one()),
                Map.of(NUGGET, requested, INGOT, CraftingQuantity.of(9)), 2, null);
        fixture.journal.put(request);
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);

        var row = fixture.page(0, 100).rows().getFirst();

        assertEquals(request.id().toString(), row.id());
        assertEquals(BLOCK.toString(), row.item());
        assertEquals(AEItemKey.of(Items.IRON_BLOCK), row.key());
        assertEquals(requested, BatchQuantityInput.parse(row.amount()));
        assertEquals(requested, BatchQuantityInput.parse(row.remaining()));
        assertTrue(requested.compareTo(CraftingQuantity.of(Long.MAX_VALUE)) > 0);
        assertFalse(row.amount().contains("FE"));
        assertFalse(row.amount().contains("..."));
        assertFalse(row.remaining().contains("..."));
        assertEquals(2, row.outputKinds());
        assertEquals(2, row.refundKinds());
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
    }

    @ParameterizedTest
    @CsvSource({"-1, false", "0, true", "99, true", "100, true", "101, false"})
    void selectionHonorsTheInclusiveHundredTickLifetime(int elapsed, boolean accepted) {
        var fixture = new Fixture();
        Request request = fixture.add(State.OUTPUT_PENDING);
        var page = fixture.page(0, 1000);
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);

        assertEquals(accepted ? request : null, fixture.session.select(page.id(), request.id(),
                fixture.journal, fixture.owner, fixture.terminal, fixture.network.grid, 1000 + elapsed));
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
    }

    @Test
    void tickSubtractionCannotOverflowIntoAValidSelection() {
        var fixture = new Fixture();
        Request request = fixture.add(State.OUTPUT_PENDING);
        var page = fixture.page(0, Integer.MIN_VALUE + 1);

        assertNull(fixture.session.select(page.id(), request.id(), fixture.journal, fixture.owner,
                fixture.terminal, fixture.network.grid, Integer.MAX_VALUE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"owner", "terminal", "journal", "network", "null_owner", "null_terminal", "null_network"})
    void selectionRejectsDifferentOrMissingScopeWithoutChangingAnyRequest(String changed) {
        var fixture = new Fixture();
        Request request = fixture.add(State.OUTPUT_PENDING);
        var page = fixture.page(0, 100);
        var otherJournal = DysonBatchRequestSavedData.load(fixture.journal.save(new CompoundTag(), null), null);
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);

        assertNull(fixture.session.select(page.id(), request.id(),
                changed.equals("journal") ? otherJournal : fixture.journal,
                changed.equals("owner") ? UUID.randomUUID() : changed.equals("null_owner") ? null : fixture.owner,
                changed.equals("terminal") ? UUID.randomUUID() : changed.equals("null_terminal") ? null : fixture.terminal,
                changed.equals("network") ? new DysonBatchTestSupport.Grid().grid
                        : changed.equals("null_network") ? null : fixture.network.grid, 101));

        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
        assertEquals(before, otherJournal.save(new CompoundTag(), null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"state", "requested", "output", "inputs", "remaining", "escrow", "operation", "inFlight"})
    void changingAnySelectedRequestTransactionFieldRejectsTheOldSnapshot(String field) {
        var fixture = new Fixture();
        Request original = fixture.add(State.OUTPUT_PENDING);
        var page = fixture.page(0, 100);
        Request changed = new Request(original.id(), original.owner(), original.terminal(),
                field.equals("output") ? INGOT : original.output(),
                field.equals("requested") ? CraftingQuantity.of(3) : original.requested(),
                field.equals("state") ? State.REFUND_PENDING : original.state(),
                field.equals("inputs") ? Map.of(NUGGET, CraftingQuantity.of(163)) : original.inputs(),
                field.equals("remaining") ? Map.of(BLOCK, CraftingQuantity.one()) : original.remaining(),
                field.equals("escrow") ? Map.of(NUGGET, CraftingQuantity.of(81)) : original.escrow(),
                field.equals("operation") ? original.operation() + 1 : original.operation(),
                field.equals("inFlight") ? new Transfer(UUID.randomUUID(), "dyson-cell/test",
                        BLOCK, CraftingQuantity.one(), false) : original.inFlight());
        fixture.journal.put(changed);
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);

        assertNull(fixture.session.select(page.id(), original.id(), fixture.journal, fixture.owner,
                fixture.terminal, fixture.network.grid, 101));
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
        var refreshed = fixture.page(0, 102);
        assertNotEquals(page.id(), refreshed.id());
        assertEquals(changed, fixture.session.select(refreshed.id(), changed.id(), fixture.journal,
                fixture.owner, fixture.terminal, fixture.network.grid, 103));
    }

    @Test
    void turningPagesRejectsOldSnapshotsAndOrdersThatWereNotVisible() {
        var fixture = new Fixture();
        List<Request> requests = new ArrayList<>();
        for (int index = 0; index < 7; index++) requests.add(fixture.add(State.OUTPUT_PENDING));
        var first = fixture.page(0, 100);
        UUID firstRequest = UUID.fromString(first.rows().getFirst().id());
        UUID hiddenRequest = requests.stream().map(Request::id)
                .filter(id -> first.rows().stream().noneMatch(row -> row.id().equals(id.toString())))
                .findFirst().orElseThrow();
        assertNull(fixture.session.select(first.id(), hiddenRequest, fixture.journal, fixture.owner,
                fixture.terminal, fixture.network.grid, 101));

        var second = fixture.page(1, 102);
        assertNotEquals(first.id(), second.id());
        assertNull(fixture.session.select(first.id(), firstRequest, fixture.journal, fixture.owner,
                fixture.terminal, fixture.network.grid, 103));
        assertNull(fixture.session.select(second.id(), firstRequest, fixture.journal, fixture.owner,
                fixture.terminal, fixture.network.grid, 103));

        var returned = fixture.page(0, 104);
        assertNotEquals(first.id(), returned.id());
        assertEquals(fixture.journal.get(firstRequest), fixture.session.select(returned.id(), firstRequest,
                fixture.journal, fixture.owner, fixture.terminal, fixture.network.grid, 105));
        fixture.session.clear();
        assertNull(fixture.session.select(returned.id(), firstRequest, fixture.journal, fixture.owner,
                fixture.terminal, fixture.network.grid, 106));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "{", "[", "[]", "null", "true", "\"orders\"", "{\"rows\":null}"})
    void decoderRejectsMalformedOrIncompleteJson(String payload) {
        assertNull(BatchOrderPage.decode(payload));
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "status", "rows"})
    void decoderRejectsMissingOrNullEnvelopeFields(String field) {
        JsonObject missing = validPage();
        missing.remove(field);
        assertNull(BatchOrderPage.decode(missing.toString()));
        JsonObject nullField = validPage();
        nullField.add(field, JsonNull.INSTANCE);
        assertNull(BatchOrderPage.decode(nullField.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "item", "amount", "state", "remaining"})
    void decoderRejectsMissingOrNullRowFields(String field) {
        JsonObject missing = validPage();
        missing.getAsJsonArray("rows").get(0).getAsJsonObject().remove(field);
        assertNull(BatchOrderPage.decode(missing.toString()));
        JsonObject nullField = validPage();
        nullField.getAsJsonArray("rows").get(0).getAsJsonObject().add(field, JsonNull.INSTANCE);
        assertNull(BatchOrderPage.decode(nullField.toString()));
    }

    @ParameterizedTest
    @CsvSource({"page, -1", "page, 1", "pages, 0", "pages, 2", "total, -1", "total, 0"})
    void decoderRejectsInconsistentPagination(String field, int value) {
        JsonObject payload = validPage();
        payload.addProperty(field, value);
        assertNull(BatchOrderPage.decode(payload.toString()));
    }

    @ParameterizedTest
    @CsvSource({"id, not-a-uuid", "item, invalid item", "state, UNKNOWN", "state, COMMITTED",
            "state, ROLLED_BACK", "state, MANUALLY_RESOLVED", "amount, ' '", "remaining, ' '"})
    void decoderRejectsInvalidRowIdentitiesStatesAndEmptyCounts(String field, String value) {
        JsonObject payload = validPage();
        payload.getAsJsonArray("rows").get(0).getAsJsonObject().addProperty(field, value);
        assertNull(BatchOrderPage.decode(payload.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"outputKinds", "refundKinds"})
    void decoderRejectsNegativeKindCounts(String field) {
        JsonObject payload = validPage();
        payload.getAsJsonArray("rows").get(0).getAsJsonObject().addProperty(field, -1);
        assertNull(BatchOrderPage.decode(payload.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"item", "amount", "remaining"})
    void decoderRejectsFieldsBeyondTheirBudget(String field) {
        JsonObject payload = validPage();
        String oversized = field.equals("item") ? "minecraft:" + "a".repeat(BatchOrderPage.MAX_FIELD_LENGTH)
                : "7".repeat(BatchOrderPage.MAX_FIELD_LENGTH + 1);
        payload.getAsJsonArray("rows").get(0).getAsJsonObject().addProperty(field, oversized);
        assertTrue(payload.toString().length() < BatchOrderPage.MAX_JSON_LENGTH);
        assertNull(BatchOrderPage.decode(payload.toString()));
    }

    @Test
    void decoderEnforcesRowAndWholePayloadBudgets() {
        JsonObject payload = validPage();
        JsonArray rows = payload.getAsJsonArray("rows");
        JsonObject row = rows.get(0).getAsJsonObject().deepCopy();
        while (rows.size() <= BatchOrderPage.PAGE_SIZE) rows.add(row.deepCopy());
        payload.addProperty("total", rows.size());
        assertNull(BatchOrderPage.decode(payload.toString()));

        String valid = validPage().toString();
        String atLimit = valid + " ".repeat(BatchOrderPage.MAX_JSON_LENGTH - valid.length());
        assertNotNull(BatchOrderPage.decode(atLimit));
        assertNull(BatchOrderPage.decode(atLimit + " "));

        JsonObject largeRows = validPage();
        JsonObject large = largeRows.getAsJsonArray("rows").get(0).getAsJsonObject();
        large.addProperty("amount", "7".repeat(BatchOrderPage.MAX_FIELD_LENGTH));
        large.addProperty("remaining", "7".repeat(BatchOrderPage.MAX_FIELD_LENGTH));
        for (int index = 1; index < BatchOrderPage.PAGE_SIZE; index++) {
            largeRows.getAsJsonArray("rows").add(large.deepCopy());
        }
        largeRows.addProperty("total", BatchOrderPage.PAGE_SIZE);
        assertTrue(largeRows.toString().length() > BatchOrderPage.MAX_JSON_LENGTH);
        assertNull(BatchOrderPage.decode(largeRows.toString()));
    }

    private static JsonObject validPage() {
        return JSON.toJsonTree(new BatchOrderPage.Response(UUID.randomUUID().toString(), "ready", 0, 1, 1,
                List.of(new BatchOrderPage.Row(UUID.randomUUID().toString(), BLOCK.toString(), "2",
                        State.OUTPUT_PENDING.name(), "2", 1, 0)))).getAsJsonObject();
    }

    private static Request put(DysonBatchRequestSavedData journal, UUID owner, UUID terminal, State state) {
        Request request = journal.prepare(UUID.randomUUID(), owner, terminal, BLOCK, CraftingQuantity.of(2),
                Map.of(NUGGET, CraftingQuantity.of(162)), Map.of(BLOCK, CraftingQuantity.of(2)));
        journal.put(request.withState(state));
        return journal.get(request.id());
    }

    private static final class Fixture {
        final DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        final BatchOrderSession session = new BatchOrderSession();
        final DysonBatchTestSupport.Grid network = new DysonBatchTestSupport.Grid();
        final UUID owner = UUID.randomUUID();
        final UUID terminal = UUID.randomUUID();

        Request add(State state) {
            return put(journal, owner, terminal, state);
        }

        BatchOrderPage.Response page(int requestedPage, int tick) {
            var page = BatchOrderPage.decode(session.page(journal, owner, terminal,
                    network.grid, requestedPage, tick));
            assertNotNull(page);
            return page;
        }
    }
}
