package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCpuSessionTestSupport.fixture;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCpuSessionTestSupport.plan;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.CraftingPlan;
import appeng.crafting.execution.CraftingCpuLogic;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Registers CPU fixture blocks and uses real independent crafting sessions")
class CpuOrderSessionTest {
    private static final UUID OWNER = UUID.fromString("1f9b466a-3894-4bc2-8976-95ac2672f36e");
    private static final UUID TERMINAL = UUID.fromString("cddcbfca-9ab2-429e-94bd-df88a0769c47");

    @Test
    void listingAndSuspendingSecondOrderDoesNotTouchFirstOrItsReservation() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 20);
        assertEquals(2, page.total());
        assertEquals(2, page.rows().size());
        var second = row(page, fixture.logic.pending().getLast());
        assertEquals("updated", act(session, fixture, page, second, "pause", 21));
        assertFalse(fixture.logic.orders().getFirst().suspended());
        assertTrue(fixture.logic.orders().getLast().suspended());
        assertEquals(7, fixture.logic.getStored(AEItemKey.of(Items.IRON_INGOT)));
        assertEquals(0, fixture.network.inventory.contents.get(AEItemKey.of(Items.IRON_INGOT)));
        var refreshed = page(session, fixture, 0, 22);
        assertEquals("updated", act(session, fixture, refreshed, row(refreshed, UUID.fromString(second.id())),
                "resume", 23));
        assertTrue(fixture.logic.orders().stream().noneMatch(DysonMultiCraftingCpuLogic.Order::suspended));
    }

    @Test
    void onlySelectedSessionStopsDispatchingAndResumesWithoutReallocatingMaterials() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var diamond = AEItemKey.of(Items.DIAMOND);
        var first = new DysonCpuSessionTestSupport.Pattern(AEItemKey.of(new ItemStack(Items.PAPER)),
                new GenericStack(iron, 3), new GenericStack(gold, 1));
        var second = new DysonCpuSessionTestSupport.Pattern(AEItemKey.of(new ItemStack(Items.MAP)),
                new GenericStack(iron, 4), new GenericStack(diamond, 1));
        var provider = new DysonCpuSessionTestSupport.Provider(first, second);
        fixture.network.service.addGlobalCraftingProvider(provider);
        fixture.network.inventory.contents.add(iron, 7);
        for (var pattern : List.of(first, second)) {
            KeyCounter used = new KeyCounter();
            used.add(iron, pattern.input.amount());
            var plan = new CraftingPlan(pattern.output, 16, false, false, used,
                    new KeyCounter(), new KeyCounter(), Map.of(pattern, 1L));
            assertTrue(fixture.logic.trySubmitJob(fixture.network.grid, plan, SOURCE, null).successful());
        }
        var secondId = fixture.logic.pending().getLast();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 10);
        assertEquals("updated", act(session, fixture, page, row(page, secondId), "pause", 11));
        fixture.tick();
        assertEquals(Map.of(gold, 1L), provider.dispatched);
        assertEquals(4, fixture.logic.getStored(iron));
        var fresh = page(session, fixture, 0, 20);
        assertEquals("updated", act(session, fixture, fresh, row(fresh, secondId), "resume", 21));
        fixture.tick();
        assertEquals(Map.of(gold, 1L, diamond, 1L), provider.dispatched);
        assertEquals(0, fixture.logic.getStored(iron));
        assertEquals(0, fixture.network.inventory.contents.get(iron));
    }

    @Test
    void primaryNativeJobAndAdditionalSessionRemainSeparatelyControllable() throws Exception {
        AtomicBoolean additional = new AtomicBoolean();
        var fixture = fixture(plan -> additional.get());
        var iron = AEItemKey.of(Items.IRON_INGOT);
        fixture.network.inventory.contents.add(iron, 7);
        assertTrue(fixture.logic.trySubmitJob(fixture.network.grid,
                plan(iron, 3, AEItemKey.of(Items.GOLD_INGOT), 1, 16, true), SOURCE, null).successful());
        additional.set(true);
        assertTrue(fixture.logic.trySubmitJob(fixture.network.grid,
                plan(iron, 4, AEItemKey.of(Items.DIAMOND), 1, 16, true), SOURCE, null).successful());
        var primary = fixture.logic.pending().getFirst();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 10);
        assertEquals("updated", act(session, fixture, page, row(page, primary), "pause", 11));
        assertTrue(fixture.logic.orders().getFirst().suspended());
        assertFalse(fixture.logic.orders().getLast().suspended());
        var fresh = page(session, fixture, 0, 12);
        assertEquals("updated", act(session, fixture, fresh, row(fresh, primary), "cancel", 13));
        assertEquals(1, fixture.logic.pending().size());
        assertEquals(4, fixture.logic.getStored(iron));
        assertEquals(3, fixture.network.inventory.contents.get(iron));
    }

    @Test
    void cancellingSelectedSecondOrderRefundsOnlyThatOrderAndFirstCanFinish() throws Exception {
        var fixture = twoOrders();
        var ids = fixture.logic.pending();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 30);
        assertEquals("updated", act(session, fixture, page, row(page, ids.getLast()), "cancel", 31));
        assertEquals(List.of(ids.getFirst()), fixture.logic.pending());
        assertEquals(4, fixture.network.inventory.contents.get(AEItemKey.of(Items.IRON_INGOT)));
        assertEquals(3, fixture.logic.getStored(AEItemKey.of(Items.IRON_INGOT)));
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        long accepted = fixture.network.service.insertIntoCpus(gold, 1, Actionable.MODULATE);
        fixture.network.inventory.insert(gold, 1 - accepted, Actionable.MODULATE, SOURCE);
        fixture.tick();
        assertTrue(fixture.logic.pending().isEmpty());
        assertEquals(1, fixture.network.inventory.contents.get(gold));
        assertEquals(0, fixture.network.inventory.contents.get(AEItemKey.of(Items.DIAMOND)));
    }

    @Test
    void unchangedRefreshKeepsIdentityButConsumedSnapshotCannotBeReplayed() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var original = page(session, fixture, 0, 20);
        var refreshed = page(session, fixture, 0, 25);
        assertEquals(original, refreshed);
        var selected = refreshed.rows().getFirst();
        assertEquals("updated", act(session, fixture, refreshed, selected, "pause", 26));
        assertEquals("stale_order", act(session, fixture, refreshed, selected, "cancel", 27));
        assertEquals(2, fixture.logic.pending().size());
        assertEquals(7, fixture.logic.getStored(AEItemKey.of(Items.IRON_INGOT)));
    }

    @Test
    void differentPlayerTerminalOrNetworkCannotReuseVisibleIdentity() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 10);
        var selected = page.rows().getFirst();
        UUID cpu = UUID.fromString(selected.cpu());
        UUID request = UUID.fromString(selected.id());
        assertEquals("stale_order", session.act(page.id(), cpu, request, "cancel", fixture.network.grid,
                UUID.randomUUID(), TERMINAL, 11));
        assertEquals("stale_order", session.act(page.id(), cpu, request, "cancel", fixture.network.grid,
                OWNER, UUID.randomUUID(), 11));
        var other = new DysonCpuSessionTestSupport.Network();
        assertEquals("stale_order", session.act(page.id(), cpu, request, "cancel", other.grid,
                OWNER, TERMINAL, 11));
        assertEquals(2, fixture.logic.pending().size());
    }

    @Test
    void completedSelectionCannotCancelRemainingOrder() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 10);
        var completed = row(page, fixture.logic.pending().getFirst());
        assertTrue(fixture.logic.cancel(UUID.fromString(completed.id())));
        assertEquals("stale_order", act(session, fixture, page, completed, "cancel", 11));
        assertEquals(1, fixture.logic.pending().size());
        assertEquals(4, fixture.logic.getStored(AEItemKey.of(Items.IRON_INGOT)));
    }

    @Test
    void externalPauseInvalidatesOldRowUntilItIsRefreshed() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 10);
        var selected = page.rows().getFirst();
        assertTrue(fixture.logic.setSuspended(UUID.fromString(selected.id()), true));
        assertEquals("stale_order", act(session, fixture, page, selected, "cancel", 11));
        var fresh = page(session, fixture, 0, 12);
        assertNotEquals(page.id(), fresh.id());
        assertEquals("updated", act(session, fixture, fresh, row(fresh, UUID.fromString(selected.id())),
                "resume", 13));
    }

    @Test
    void closeAndReopenInvalidatesOldPageEvenWithSamePendingOrders() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var original = page(session, fixture, 0, 10);
        session.clear();
        assertEquals("stale_order", act(session, fixture, original, original.rows().getFirst(), "cancel", 11));
        var fresh = page(session, fixture, 0, 12);
        assertNotEquals(original.id(), fresh.id());
        assertNotEquals(original.rows().getFirst().cpu(), fresh.rows().getFirst().cpu());
        assertEquals(2, fixture.logic.pending().size());
    }

    @Test
    void expiredAndBackwardsTickRejectWithoutAffectingCurrentReservation() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 40);
        assertEquals("stale_order", act(session, fixture, page, page.rows().getFirst(), "cancel", 39));
        assertEquals("stale_order", act(session, fixture, page, page.rows().getFirst(), "cancel", 141));
        assertEquals("updated", act(session, fixture, page, page.rows().getFirst(), "pause", 140));
        assertEquals(2, fixture.logic.pending().size());
    }

    @Test
    void pagesExposeOnlyVisibleOrdersAndChangingPageInvalidatesOldButtons() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        fixture.network.inventory.contents.add(iron, 8);
        for (int index = 0; index < 8; index++) {
            assertTrue(fixture.logic.trySubmitJob(fixture.network.grid,
                    plan(iron, 1, AEItemKey.of(Items.GOLD_INGOT), 1, 16, true), SOURCE, null).successful());
        }
        var session = new CpuOrderSession();
        var first = page(session, fixture, 0, 10);
        assertEquals(6, first.rows().size());
        assertEquals(2, first.pages());
        var hidden = fixture.logic.pending().stream().filter(id -> first.rows().stream()
                .noneMatch(row -> row.id().equals(id.toString()))).findFirst().orElseThrow();
        assertEquals("stale_order", session.act(first.id(), UUID.fromString(first.rows().getFirst().cpu()),
                hidden, "cancel", fixture.network.grid, OWNER, TERMINAL, 11));
        var second = page(session, fixture, 1, 12);
        assertEquals(2, second.rows().size());
        assertNotEquals(first.id(), second.id());
        assertEquals("stale_order", act(session, fixture, first, first.rows().getFirst(), "cancel", 13));
        assertEquals("updated", act(session, fixture, second, second.rows().getFirst(), "cancel", 14));
        assertEquals(7, fixture.logic.pending().size());
    }

    @Test
    void detachedOrOfflineCpuCannotUseAnEarlierSnapshot() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 10);
        fixture.network.cpus().remove(fixture.cpu);
        assertEquals("stale_order", act(session, fixture, page, page.rows().getFirst(), "cancel", 11));
        fixture.network.cpus().add(fixture.cpu);
        fixture.active = false;
        assertEquals("stale_order", act(session, fixture, page, page.rows().getFirst(), "cancel", 12));
        fixture.active = true;
        fixture.connected = false;
        assertEquals("stale_order", act(session, fixture, page, page.rows().getFirst(), "cancel", 13));
        assertEquals(2, fixture.logic.pending().size());
    }

    @Test
    void replacingCpuLogicRejectsOldSnapshotRatherThanControllingAnotherSession() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 10);
        DysonCpuSessionTestSupport.field(fixture.cpu, CraftingCPUCluster.class, "craftingLogic",
                new CraftingCpuLogic(fixture.cpu));
        assertEquals("stale_order", act(session, fixture, page, page.rows().getFirst(), "cancel", 11));
        assertEquals(2, fixture.logic.pending().size());
    }

    @Test
    void pendingIdsAndIndividualPauseStateSurviveBinaryPersistence() throws Exception {
        var fixture = twoOrders();
        var secondId = fixture.logic.pending().getLast();
        assertTrue(fixture.logic.setSuspended(secondId, true));
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        CompoundTag saved = new CompoundTag();
        fixture.logic.writeToNBT(saved, registries);
        var bytes = new ByteArrayOutputStream();
        try (var output = new DataOutputStream(bytes)) {
            NbtIo.write(saved, output);
        }
        var restored = fixture();
        try (var input = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored.logic.readFromNBT(NbtIo.read(input), registries);
        }
        assertEquals(fixture.logic.orders(), restored.logic.orders());
        var session = new CpuOrderSession();
        var page = page(session, restored, 0, 20);
        assertTrue(row(page, secondId).suspended());
        assertEquals("updated", act(session, restored, page, row(page, secondId), "resume", 21));
        assertFalse(restored.logic.orders().getLast().suspended());
        assertFalse(restored.logic.orders().getFirst().suspended());
    }

    @Test
    void malformedPayloadsAndWrongCpuCannotSelectAnotherPendingOrder() throws Exception {
        var fixture = twoOrders();
        var session = new CpuOrderSession();
        var page = page(session, fixture, 0, 10);
        var selected = page.rows().getFirst();
        assertEquals("invalid", DysonAETerminalMenu.performCpuOrderAction(fixture.network.grid,
                OWNER, TERMINAL, session, "x".repeat(129), 11));
        assertEquals("invalid", DysonAETerminalMenu.performCpuOrderAction(fixture.network.grid,
                OWNER, TERMINAL, session, page.id() + "|" + selected.cpu() + "|"
                        + selected.id() + "|unknown", 11));
        assertEquals("stale_order", session.act(page.id(), UUID.randomUUID(), UUID.fromString(selected.id()),
                "cancel", fixture.network.grid, OWNER, TERMINAL, 11));
        assertEquals("invalid", session.act(page.id(), UUID.fromString(selected.cpu()),
                UUID.fromString(selected.id()), null, fixture.network.grid, OWNER, TERMINAL, 11));
        assertEquals(2, fixture.logic.pending().size());
    }

    @Test
    void emptyNetworkHasOneEmptyPageAndOrdinaryCpuIsNotManaged() throws Exception {
        var fixture = twoOrders();
        DysonCpuSessionTestSupport.field(fixture.cpu, CraftingCPUCluster.class, "craftingLogic",
                new CraftingCpuLogic(fixture.cpu));
        var page = page(new CpuOrderSession(), fixture, Integer.MAX_VALUE, 10);
        assertEquals(0, page.page());
        assertEquals(1, page.pages());
        assertEquals(0, page.total());
        assertTrue(page.rows().isEmpty());
    }

    @Test
    void pageCodecRejectsDuplicateRowsInvalidCountMalformedIdentityAndOversizedText() {
        var row = new CpuOrderPage.Row(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                "CPU", "Iron block", "2", false, true);
        var valid = CpuOrderPage.encode(UUID.randomUUID().toString(), 0, 1, 1, List.of(row));
        assertNotNull(CpuOrderPage.decode(valid));
        assertNull(CpuOrderPage.decode(valid.replace("\"total\":1", "\"total\":2")));
        assertNull(CpuOrderPage.decode(valid.replace(row.id(), "bad")));
        assertNull(CpuOrderPage.decode(valid.replace("Iron block", "x".repeat(1025))));
        String duplicate = new com.google.gson.Gson().toJson(new CpuOrderPage.Response(
                UUID.randomUUID().toString(), "ready", 0, 1, 2, List.of(row, row)));
        assertNull(CpuOrderPage.decode(duplicate));
        assertNull(CpuOrderPage.decode("x".repeat(CpuOrderPage.MAX_JSON_LENGTH + 1)));
        for (String status : List.of("network", "invalid", "busy", "limit")) {
            assertEquals(status, CpuOrderPage.decode(CpuOrderPage.error(status)).status());
        }
    }

    private static DysonCpuSessionTestSupport.Fixture twoOrders() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        fixture.network.inventory.contents.add(iron, 7);
        assertTrue(fixture.logic.trySubmitJob(fixture.network.grid,
                plan(iron, 3, AEItemKey.of(Items.GOLD_INGOT), 1, 16, true), SOURCE, null).successful());
        assertTrue(fixture.logic.trySubmitJob(fixture.network.grid,
                plan(iron, 4, AEItemKey.of(Items.DIAMOND), 1, 16, true), SOURCE, null).successful());
        return fixture;
    }

    private static CpuOrderPage.Response page(CpuOrderSession session, DysonCpuSessionTestSupport.Fixture fixture,
                                               int number, int tick) {
        var decoded = CpuOrderPage.decode(session.page(fixture.network.grid, OWNER, TERMINAL, number, tick));
        assertNotNull(decoded);
        assertEquals("ready", decoded.status());
        return decoded;
    }

    private static CpuOrderPage.Row row(CpuOrderPage.Response page, UUID id) {
        return page.rows().stream().filter(row -> row.id().equals(id.toString())).findFirst().orElseThrow();
    }

    private static String act(CpuOrderSession session, DysonCpuSessionTestSupport.Fixture fixture,
                              CpuOrderPage.Response page, CpuOrderPage.Row row, String action, int tick) {
        return session.act(page.id(), UUID.fromString(row.cpu()), UUID.fromString(row.id()), action,
                fixture.network.grid, OWNER, TERMINAL, tick);
    }
}
