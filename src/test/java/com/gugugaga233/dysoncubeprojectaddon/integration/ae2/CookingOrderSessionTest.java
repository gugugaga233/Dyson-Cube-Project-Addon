package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.networking.IGrid;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Order;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Stage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class CookingOrderSessionTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");
    private static final ResourceLocation OVERWORLD = ResourceLocation.parse("minecraft:overworld");

    @Test
    void concurrentOrdersCanBeSelectedAndResolvedIndividuallyWithoutChangingTheirPeer() {
        var fixture = new Fixture();
        Order first = fixture.add(Stage.OUTPUT_PENDING);
        Order second = fixture.add(Stage.OUTPUT_PENDING);
        var page = fixture.page(0, 100);
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);
        fixture.journal.setDirty(false);

        assertEquals(2, page.total());
        assertSame(first, fixture.select(page.id(), first.id(), 101));
        assertSame(second, fixture.select(page.id(), second.id(), 101));
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
        assertFalse(fixture.journal.isDirty());

        fixture.journal.markNeedsReview(first.id());
        assertNull(fixture.select(page.id(), first.id(), 102));
        assertSame(second, fixture.select(page.id(), second.id(), 102));
        var refreshed = fixture.page(0, 103);
        Order selected = fixture.select(refreshed.id(), first.id(), 104);
        assertNotNull(selected);
        fixture.journal.resolveReview(selected.id());

        assertEquals(Stage.MANUALLY_RESOLVED, fixture.journal.get(first.id()).stage());
        assertSame(second, fixture.journal.get(second.id()));
        assertSame(second, fixture.select(refreshed.id(), second.id(), 105));
        assertEquals(0, fixture.network.mountCalls);
        assertEquals(0, fixture.network.cacheInvalidations);
    }

    @Test
    void pagesListEveryOwnedTerminalPendingOrderExactlyOnceWithoutEditingTheJournal() {
        var fixture = new Fixture();
        Set<String> expected = new LinkedHashSet<>();
        for (int index = 0; index < 13; index++) expected.add(fixture.add(Stage.OUTPUT_PENDING).id().toString());
        fixture.journal.prepare(prepared(UUID.randomUUID(), fixture.terminal, IRON, OVERWORLD, CraftingQuantity.of(10)));
        fixture.journal.prepare(prepared(fixture.owner, UUID.randomUUID(), IRON, OVERWORLD, CraftingQuantity.of(10)));
        fixture.add(Stage.DELIVERED);
        fixture.add(Stage.REFUNDED);
        fixture.add(Stage.MANUALLY_RESOLVED);
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);
        fixture.journal.setDirty(false);
        Set<String> seen = new LinkedHashSet<>();

        for (int requestedPage = 0; requestedPage < 3; requestedPage++) {
            var page = fixture.page(requestedPage, 100);
            assertEquals("ready", page.status());
            assertEquals(requestedPage, page.page());
            assertEquals(3, page.pages());
            assertEquals(13, page.total());
            assertEquals(requestedPage == 2 ? 1 : 6, page.rows().size());
            for (var row : page.rows()) {
                assertTrue(seen.add(row.id()));
                UUID orderId = UUID.fromString(row.id());
                assertSame(fixture.journal.get(orderId), fixture.select(page.id(), orderId, 101));
            }
        }

        assertEquals(expected, seen);
        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
        assertFalse(fixture.journal.isDirty());
    }

    @ParameterizedTest
    @EnumSource(Stage.class)
    void onlyPendingJournalStagesAreVisibleAndSelectable(Stage stage) {
        var fixture = new Fixture();
        Order order = fixture.add(stage);
        var page = fixture.page(0, 100);

        assertEquals(stage.pending() ? 1 : 0, page.total());
        assertEquals(stage.pending() ? 1 : 0, page.rows().size());
        assertEquals(stage.pending() ? order : null, fixture.select(page.id(), order.id(), 101));
        if (stage.pending()) assertEquals(stage.name(), page.rows().getFirst().state());
    }

    @ParameterizedTest
    @CsvSource({"-1, false", "0, true", "99, true", "100, true", "101, false"})
    void selectionExpiresAfterOneHundredTicksAndRejectsTimeReversal(int elapsed, boolean accepted) {
        var fixture = new Fixture();
        Order order = fixture.add(Stage.PREPARED);
        var page = fixture.page(0, 1000);

        assertEquals(accepted ? order : null, fixture.select(page.id(), order.id(), 1000 + elapsed));
    }

    @Test
    void tickArithmeticCannotOverflowIntoAcceptingAnOldSelection() {
        var fixture = new Fixture();
        Order order = fixture.add(Stage.PREPARED);
        var page = fixture.page(0, Integer.MIN_VALUE + 1);
        assertNull(fixture.select(page.id(), order.id(), Integer.MAX_VALUE));
        var later = fixture.page(0, Integer.MAX_VALUE - 50);
        assertNull(fixture.select(later.id(), order.id(), Integer.MIN_VALUE + 50));
    }

    @Test
    void unchangedRefreshKeepsTheSnapshotAndExtendsItsMouseSelectionLifetime() {
        var fixture = new Fixture();
        Order order = fixture.add(Stage.OUTPUT_PENDING);
        String initial = fixture.session.page(fixture.journal, fixture.owner, fixture.terminal,
                fixture.network.grid, 0, 100);
        var first = CookingOrderPage.decode(initial);
        assertNotNull(first);

        String refreshed = fixture.session.page(fixture.journal, fixture.owner, fixture.terminal,
                fixture.network.grid, 0, 190);

        assertEquals(initial, refreshed);
        assertSame(order, fixture.select(first.id(), order.id(), 290));
        assertNull(fixture.select(first.id(), order.id(), 291));
    }

    @ParameterizedTest
    @ValueSource(strings = {"owner", "terminal", "network", "journal", "null_owner", "null_terminal", "null_network", "null_journal"})
    void selectionRejectsChangedOrMissingScope(String changed) throws Exception {
        var fixture = new Fixture();
        Order order = fixture.add(Stage.OUTPUT_PENDING);
        var page = fixture.page(0, 100);
        OreProcessingOrderJournal reloaded = reload(fixture.journal);
        CompoundTag before = fixture.journal.save(new CompoundTag(), null);

        assertNull(fixture.session.select(page.id(), order.id(),
                changed.equals("journal") ? reloaded : changed.equals("null_journal") ? null : fixture.journal,
                changed.equals("owner") ? UUID.randomUUID() : changed.equals("null_owner") ? null : fixture.owner,
                changed.equals("terminal") ? UUID.randomUUID() : changed.equals("null_terminal") ? null : fixture.terminal,
                changed.equals("network") ? new DysonBatchTestSupport.Grid().grid
                        : changed.equals("null_network") ? null : fixture.network.grid, 101));

        assertEquals(before, fixture.journal.save(new CompoundTag(), null));
        assertEquals(before, reloaded.save(new CompoundTag(), null));
    }

    @Test
    void switchingNetworkAndRefreshingMakesTheOldSnapshotUnusableOnEitherNetwork() {
        var fixture = new Fixture();
        Order order = fixture.add(Stage.PREPARED);
        var first = fixture.page(0, 100);
        IGrid otherNetwork = new DysonBatchTestSupport.Grid().grid;
        var next = CookingOrderPage.decode(fixture.session.page(fixture.journal, fixture.owner,
                fixture.terminal, otherNetwork, 0, 101));
        assertNotNull(next);

        assertNotEquals(first.id(), next.id());
        assertNull(fixture.select(first.id(), order.id(), 102));
        assertNull(fixture.session.select(first.id(), order.id(), fixture.journal,
                fixture.owner, fixture.terminal, otherNetwork, 102));
        assertSame(order, fixture.session.select(next.id(), order.id(), fixture.journal,
                fixture.owner, fixture.terminal, otherNetwork, 102));
    }

    @ParameterizedTest
    @ValueSource(strings = {"stage", "input", "energy", "parallel", "inFlight", "settled", "accepted", "remaining", "operation"})
    void anyCurrentOrderChangeRejectsTheOldSelectionEvenWhenDisplayFieldsAreUnchanged(String field) {
        var fixture = new Fixture();
        Stage initialStage = switch (field) {
            case "stage" -> Stage.PREPARED;
            case "input", "energy", "parallel" -> Stage.COMMITTING;
            default -> Stage.OUTPUT_PENDING;
        };
        Order order = fixture.add(initialStage);
        if (Set.of("settled", "accepted", "remaining", "operation").contains(field)) {
            fixture.journal.startOutput(order.id(), "", IRON, CraftingQuantity.of(4), false);
        }
        if (field.equals("remaining") || field.equals("operation")) {
            fixture.journal.settleOutput(order.id(), CraftingQuantity.of(field.equals("remaining") ? 2 : 0));
        }
        var original = fixture.page(0, 100);

        switch (field) {
            case "stage" -> fixture.journal.transition(order.id(), Stage.ACQUIRING);
            case "input", "energy", "parallel" -> fixture.journal.confirmSettlement(order.id(), field);
            case "inFlight" -> fixture.journal.startOutput(order.id(), "", IRON, CraftingQuantity.of(4), false);
            case "settled" -> fixture.journal.settleOutput(order.id(), CraftingQuantity.zero());
            case "accepted" -> fixture.journal.settleOutput(order.id(), CraftingQuantity.of(2));
            case "remaining", "operation" -> fixture.journal.acknowledgeOutput(order.id());
            default -> throw new AssertionError(field);
        }

        assertNull(fixture.select(original.id(), order.id(), 101));
        var refreshed = fixture.page(0, 102);
        assertNotEquals(original.id(), refreshed.id());
        assertNull(fixture.select(original.id(), order.id(), 103));
        assertSame(fixture.journal.get(order.id()), fixture.select(refreshed.id(), order.id(), 103));
        if (Set.of("input", "energy", "parallel", "inFlight", "settled", "accepted", "operation").contains(field)) {
            assertEquals(original.rows(), refreshed.rows());
        }
    }

    @Test
    void hiddenOrdersAndEarlierPageSnapshotsCannotBeSelected() {
        var fixture = new Fixture();
        List<Order> orders = new ArrayList<>();
        for (int index = 0; index < 7; index++) orders.add(fixture.add(Stage.PREPARED));
        var first = fixture.page(0, 100);
        assertNull(fixture.select(first.id(), orders.getLast().id(), 101));

        var second = fixture.page(1, 102);
        assertNotEquals(first.id(), second.id());
        assertNull(fixture.select(first.id(), orders.getFirst().id(), 103));
        assertNull(fixture.select(second.id(), orders.getFirst().id(), 103));
        assertSame(orders.getLast(), fixture.select(second.id(), orders.getLast().id(), 103));

        var returned = fixture.page(0, 104);
        assertNotEquals(first.id(), returned.id());
        assertSame(orders.getFirst(), fixture.select(returned.id(), orders.getFirst().id(), 105));
    }

    @Test
    void hiddenOrderChangesAndClampedRefreshKeepTheUnchangedVisibleSnapshot() {
        var fixture = new Fixture();
        for (int index = 0; index < 6; index++) fixture.add(Stage.PREPARED);
        Order hidden = fixture.add(Stage.PREPARED);
        var first = fixture.page(0, 100);
        fixture.journal.markNeedsReview(hidden.id());
        assertEquals(first.id(), fixture.page(0, 101).id());

        var last = fixture.page(Integer.MAX_VALUE, 102);
        var lastAgain = fixture.page(Integer.MAX_VALUE, 103);
        assertEquals(1, last.page());
        assertEquals(last.id(), lastAgain.id());
        assertEquals(last.rows(), lastAgain.rows());
    }

    @Test
    void binaryReloadRequiresARefreshEvenWhenEveryPersistedOrderIsEqual() throws Exception {
        var fixture = new Fixture();
        Order order = fixture.add(Stage.OUTPUT_PENDING);
        var initial = fixture.page(0, 100);
        OreProcessingOrderJournal reloaded = reload(fixture.journal);
        assertEquals(order, reloaded.get(order.id()));
        assertNull(fixture.session.select(initial.id(), order.id(), reloaded, fixture.owner,
                fixture.terminal, fixture.network.grid, 101));

        var refreshed = CookingOrderPage.decode(fixture.session.page(reloaded, fixture.owner,
                fixture.terminal, fixture.network.grid, 0, 102));
        assertNotNull(refreshed);
        assertNotEquals(initial.id(), refreshed.id());
        assertNull(fixture.session.select(initial.id(), order.id(), reloaded, fixture.owner,
                fixture.terminal, fixture.network.grid, 103));
        assertSame(reloaded.get(order.id()), fixture.session.select(refreshed.id(), order.id(),
                reloaded, fixture.owner, fixture.terminal, fixture.network.grid, 103));
        assertNull(new CookingOrderSession().select(refreshed.id(), order.id(), reloaded,
                fixture.owner, fixture.terminal, fixture.network.grid, 103));
    }

    @Test
    void unreadableJournalReturnsInvalidInsteadOfAReadyEmptyPageAndPreservesTheRawData() {
        var fixture = new Fixture();
        Order order = fixture.add(Stage.PREPARED);
        var oldPage = fixture.page(0, 100);
        CompoundTag raw = fixture.journal.save(new CompoundTag(), null);
        raw.putInt("schema", Integer.MAX_VALUE);
        OreProcessingOrderJournal unreadable = OreProcessingOrderJournal.load(raw, null);
        assertFalse(unreadable.isWritable());
        assertTrue(unreadable.pending(fixture.owner, fixture.terminal).isEmpty());

        var invalid = CookingOrderPage.decode(fixture.session.page(unreadable, fixture.owner,
                fixture.terminal, fixture.network.grid, 0, 101));

        assertNotNull(invalid);
        assertEquals("invalid", invalid.status());
        assertFalse(fixture.session.isOpen());
        assertNull(fixture.select(oldPage.id(), order.id(), 102));
        assertEquals(raw, unreadable.save(new CompoundTag(), null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"journal", "owner", "terminal", "network", "page"})
    void invalidPageRequestsClearTheOldSnapshot(String missing) {
        var fixture = new Fixture();
        Order order = fixture.add(Stage.PREPARED);
        var oldPage = fixture.page(0, 100);
        var rejected = CookingOrderPage.decode(fixture.session.page(
                missing.equals("journal") ? null : fixture.journal,
                missing.equals("owner") ? null : fixture.owner,
                missing.equals("terminal") ? null : fixture.terminal,
                missing.equals("network") ? null : fixture.network.grid,
                missing.equals("page") ? -1 : 0, 101));

        assertNotNull(rejected);
        assertEquals(missing.equals("network") ? "network" : "invalid", rejected.status());
        assertFalse(fixture.session.isOpen());
        assertEquals(0, fixture.session.page());
        assertNull(fixture.select(oldPage.id(), order.id(), 102));
    }

    @Test
    void emptyPendingIsReadyAndLifecycleOperationsRequireARefreshedSnapshot() {
        var fixture = new Fixture();
        assertFalse(fixture.session.isOpen());
        var empty = fixture.page(Integer.MAX_VALUE, 100);
        assertEquals("ready", empty.status());
        assertEquals(0, empty.page());
        assertEquals(1, empty.pages());
        assertEquals(0, empty.total());
        assertTrue(empty.rows().isEmpty());
        assertTrue(fixture.session.isOpen());

        Order order = fixture.add(Stage.PREPARED);
        var page = fixture.page(0, 101);
        fixture.session.invalidate();
        assertTrue(fixture.session.isOpen());
        assertNull(fixture.select(page.id(), order.id(), 102));
        var refreshed = fixture.page(0, 103);
        assertNotEquals(page.id(), refreshed.id());
        fixture.session.clear();
        assertFalse(fixture.session.isOpen());
        assertEquals(0, fixture.session.page());
        assertNull(fixture.select(refreshed.id(), order.id(), 104));
        assertNotEquals(refreshed.id(), fixture.page(0, 105).id());
    }

    @Test
    void missingIdsAndUnrecognizedSnapshotsCannotSelectAnOrder() {
        var fixture = new Fixture();
        Order order = fixture.add(Stage.PREPARED);
        var page = fixture.page(0, 100);
        assertNull(fixture.select(null, order.id(), 101));
        assertNull(fixture.select("", order.id(), 101));
        assertNull(fixture.select(UUID.randomUUID().toString(), order.id(), 101));
        assertNull(fixture.select(page.id(), null, 101));
        assertNull(fixture.select(page.id(), UUID.randomUUID(), 101));
    }

    static Order prepared(UUID owner, UUID terminal, ResourceLocation output,
                          ResourceLocation dimension, CraftingQuantity amount) {
        return new Order(UUID.randomUUID(), owner, terminal, dimension, Long.MIN_VALUE, UUID.randomUUID(),
                OVERWORLD, Long.MAX_VALUE, UUID.randomUUID(), ResourceLocation.parse("minecraft:iron_ingot"),
                ResourceLocation.parse("minecraft:raw_iron"), output, CraftingQuantity.one(),
                CraftingQuantity.of(5), CraftingQuantity.zero(), amount, amount, UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), Stage.PREPARED, 0L, null, false, false, false,
                UUID.randomUUID());
    }

    private static void settleAccounts(OreProcessingOrderJournal journal, UUID id) {
        journal.confirmSettlement(id, "input");
        journal.confirmSettlement(id, "energy");
        journal.confirmSettlement(id, "parallel");
    }

    private static OreProcessingOrderJournal reload(OreProcessingOrderJournal journal) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(journal.save(new CompoundTag(), null), new DataOutputStream(bytes));
        CompoundTag saved = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
        return OreProcessingOrderJournal.load(saved, null);
    }

    static final class Fixture {
        final OreProcessingOrderJournal journal = new OreProcessingOrderJournal();
        final CookingOrderSession session = new CookingOrderSession();
        final DysonBatchTestSupport.Grid network = new DysonBatchTestSupport.Grid();
        final UUID owner = UUID.randomUUID();
        final UUID terminal = UUID.randomUUID();

        Order add(Stage stage) {
            Order order = add(IRON, OVERWORLD, CraftingQuantity.of(10));
            switch (stage) {
                case PREPARED -> { }
                case ACQUIRING, COMMITTING, OUTPUT_PENDING, DELIVERED -> {
                    journal.transition(order.id(), Stage.ACQUIRING);
                    if (stage != Stage.ACQUIRING) journal.transition(order.id(), Stage.COMMITTING);
                    if (stage == Stage.OUTPUT_PENDING || stage == Stage.DELIVERED) {
                        settleAccounts(journal, order.id());
                        journal.transition(order.id(), Stage.OUTPUT_PENDING);
                    }
                    if (stage == Stage.DELIVERED) {
                        journal.startOutput(order.id(), "", IRON, order.outputAmount(), false);
                        journal.settleOutput(order.id(), order.outputAmount());
                        journal.acknowledgeOutput(order.id());
                    }
                }
                case REFUNDING, REFUNDED -> {
                    journal.transition(order.id(), Stage.REFUNDING);
                    if (stage == Stage.REFUNDED) {
                        settleAccounts(journal, order.id());
                        journal.transition(order.id(), Stage.REFUNDED);
                    }
                }
                case NEEDS_REVIEW, MANUALLY_RESOLVED -> {
                    journal.markNeedsReview(order.id());
                    if (stage == Stage.MANUALLY_RESOLVED) journal.resolveReview(order.id());
                }
            }
            return journal.get(order.id());
        }

        Order add(ResourceLocation output, ResourceLocation dimension, CraftingQuantity amount) {
            return journal.prepare(prepared(owner, terminal, output, dimension, amount));
        }

        CookingOrderPage.Response page(int requestedPage, int tick) {
            var response = CookingOrderPage.decode(session.page(journal, owner, terminal,
                    network.grid, requestedPage, tick));
            assertNotNull(response);
            return response;
        }

        Order select(String snapshotId, UUID id, int tick) {
            return session.select(snapshotId, id, journal, owner, terminal, network.grid, tick);
        }
    }
}
