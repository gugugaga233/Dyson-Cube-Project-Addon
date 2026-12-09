package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCpuSessionTestSupport.fixture;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.execution.CraftingCpuLogic;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonMultiCraftingCpuLogic.BatchRequestAccess;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonMultiCraftingCpuLogic.NetworkBatchLogic;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchRequestRecovery;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Request;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Uses the shared registered CPU-session test fixture")
class DysonNetworkBatchSessionTest {
    @Test
    void outputSessionRetriesPartialStorageAndCompletesOnlyAfterFullAcceptance() throws Exception {
        var fixture = fixture();
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        var journal = new DysonBatchRequestSavedData();
        Request request = request(requestId, owner, terminal, Items.GOLD_INGOT,
                State.OUTPUT_PENDING, Map.of(), Map.of(Items.GOLD_INGOT, 2L), Map.of());
        journal.put(request);
        var partialStore = new DysonBatchTestSupport.Ordinary(gold, 1, 0);
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(partialStore, 0));
        var access = new Access(journal, requestId, owner, terminal);
        var session = new NetworkBatchLogic(fixture.cpu, owner, requestId,
                new GenericStack(gold, 2), access);

        session.tickCraftingLogic(fixture.network.energy, fixture.network.service);
        assertTrue(session.hasJob());
        assertFalse(session.getLastLink().isDone());
        assertEquals(CraftingQuantity.one(), journal.get(requestId).remaining().get(
                ResourceLocation.parse("minecraft:gold_ingot")));
        assertEquals(1, partialStore.inserted);

        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DysonBatchTestSupport.Ordinary(gold, 1, 0), 1));
        access.time += 10;
        session.tickCraftingLogic(fixture.network.energy, fixture.network.service);
        assertFalse(session.hasJob());
        assertTrue(session.getLastLink().isDone());
        assertEquals(State.COMMITTED, journal.get(requestId).state());
    }

    @Test
    void pauseAndCancelTargetOneBatchSessionWithoutChangingItsNeighbor() throws Exception {
        var fixture = fixture();
        var journal = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        Request firstRequest = request(UUID.randomUUID(), owner, terminal, Items.IRON_INGOT,
                State.EXTRACTING, Map.of(Items.IRON_INGOT, 3L), Map.of(),
                Map.of(Items.IRON_INGOT, 3L));
        Request secondRequest = request(UUID.randomUUID(), owner, terminal, Items.DIAMOND,
                State.OUTPUT_PENDING, Map.of(), Map.of(Items.DIAMOND, 1L), Map.of());
        journal.put(firstRequest);
        journal.put(secondRequest);
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DysonBatchTestSupport.Ordinary(AEItemKey.of(Items.IRON_INGOT), 3, 0), 0));
        var firstAccess = new Access(journal, firstRequest.id(), owner, terminal);
        var secondAccess = new Access(journal, secondRequest.id(), owner, terminal);
        var first = new NetworkBatchLogic(fixture.cpu, owner, firstRequest.id(),
                new GenericStack(AEItemKey.of(Items.IRON_INGOT), 3), firstAccess);
        var second = new NetworkBatchLogic(fixture.cpu, owner, secondRequest.id(),
                new GenericStack(AEItemKey.of(Items.DIAMOND), 1), secondAccess);
        attach(fixture.logic, first, 16);
        attach(fixture.logic, second, 16);

        fixture.logic.setJobSuspended(true);
        assertTrue(first.isJobSuspended());
        assertFalse(second.isJobSuspended());
        fixture.logic.cancel();
        assertEquals(State.ROLLED_BACK, journal.get(firstRequest.id()).state());
        assertEquals(State.OUTPUT_PENDING, journal.get(secondRequest.id()).state());
        assertEquals(List.of(secondRequest.id()), fixture.logic.pending());
    }

    @Test
    void offlineCancellationIntentAndSuspensionSurviveSessionNbtReload() throws Exception {
        var fixture = fixture();
        fixture.connected = false;
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        var journal = new DysonBatchRequestSavedData();
        journal.put(request(requestId, owner, terminal, Items.IRON_INGOT,
                State.EXTRACTING, Map.of(Items.IRON_INGOT, 1L), Map.of(),
                Map.of(Items.IRON_INGOT, 1L)));
        var access = new Access(journal, requestId, owner, terminal);
        var session = new NetworkBatchLogic(fixture.cpu, owner, requestId,
                new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1), access);
        session.setJobSuspended(true);
        session.cancel();

        CompoundTag saved = new CompoundTag();
        session.writeToNBT(saved, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var restored = new NetworkBatchLogic(fixture.cpu, owner, requestId,
                new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1), access);
        restored.readFromNBT(saved, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        assertTrue(restored.isJobSuspended());
        assertTrue(restored.hasJob());
        assertEquals(State.EXTRACTING, journal.get(requestId).state());

        fixture.connected = true;
        restored.setJobSuspended(false);
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                new DysonBatchTestSupport.Ordinary(AEItemKey.of(Items.IRON_INGOT), 1, 0), 0));
        access.time += 10;
        restored.tickCraftingLogic(fixture.network.energy, fixture.network.service);
        assertFalse(restored.hasJob());
        assertEquals(State.ROLLED_BACK, journal.get(requestId).state());
        assertEquals(1, fixture.network.mounts.size());
    }

    @Test
    void cancellingAlreadyProducedOutputKeepsItPendingAndEventuallyDeliversExactlyOnce() throws Exception {
        var fixture = fixture();
        var journal = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        journal.put(request(requestId, owner, terminal, Items.GOLD_INGOT,
                State.OUTPUT_PENDING, Map.of(), Map.of(Items.GOLD_INGOT, 2L), Map.of()));
        var access = new Access(journal, requestId, owner, terminal);
        var session = new NetworkBatchLogic(fixture.cpu, owner, requestId,
                new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 2), access);
        attach(fixture.logic, session, 16);

        session.getLastLink().cancel();
        assertTrue(session.hasJob());
        assertFalse(session.getLastLink().isCanceled());
        assertFalse(session.getLastLink().isDone());
        assertEquals(List.of(requestId), fixture.logic.pending());
        var destination = DysonBatchTestSupport.cell();
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(destination, 0));
        fixture.tick();
        access.time += 10;
        fixture.tick();
        assertEquals(State.COMMITTED, journal.get(requestId).state());
        assertTrue(session.getLastLink().isDone());
        assertEquals(CraftingQuantity.of(2), DysonBatchTestSupport.amount(
                destination, BuiltInRegistries.ITEM.getKey(Items.GOLD_INGOT)));
    }

    @Test
    void pausedFirstBatchDoesNotPauseSecondBatchAndPowerOrGridLossDoesNotDeliver() throws Exception {
        var fixture = fixture();
        var journal = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        journal.put(request(firstId, owner, terminal, Items.GOLD_INGOT, State.OUTPUT_PENDING,
                Map.of(), Map.of(Items.GOLD_INGOT, 2L), Map.of()));
        journal.put(request(secondId, owner, terminal, Items.DIAMOND, State.OUTPUT_PENDING,
                Map.of(), Map.of(Items.DIAMOND, 3L), Map.of()));
        var firstAccess = new Access(journal, firstId, owner, terminal);
        var secondAccess = new Access(journal, secondId, owner, terminal);
        var first = new NetworkBatchLogic(fixture.cpu, owner, firstId,
                new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 2), firstAccess);
        var second = new NetworkBatchLogic(fixture.cpu, owner, secondId,
                new GenericStack(AEItemKey.of(Items.DIAMOND), 3), secondAccess);
        attach(fixture.logic, first, 16);
        attach(fixture.logic, second, 16);
        fixture.logic.setJobSuspended(true);
        var destination = DysonBatchTestSupport.cell();
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(destination, 0));
        fixture.network.powered = false;
        fixture.tick();
        assertEquals(State.OUTPUT_PENDING, journal.get(secondId).state());
        fixture.network.powered = true;
        fixture.connected = false;
        fixture.tick();
        assertEquals(State.OUTPUT_PENDING, journal.get(secondId).state());
        fixture.connected = true;
        fixture.logic.tickCraftingLogic(fixture.network.energy, new DysonCpuSessionTestSupport.Network().service);
        assertEquals(State.OUTPUT_PENDING, journal.get(secondId).state());
        fixture.tick();
        assertEquals(State.COMMITTED, journal.get(secondId).state());
        assertEquals(State.OUTPUT_PENDING, journal.get(firstId).state());
        assertEquals(List.of(firstId), fixture.logic.pending());
        fixture.logic.setJobSuspended(false);
        firstAccess.time += 10;
        fixture.tick();
        assertEquals(State.COMMITTED, journal.get(firstId).state());
        assertEquals(CraftingQuantity.of(2), DysonBatchTestSupport.amount(
                destination, BuiltInRegistries.ITEM.getKey(Items.GOLD_INGOT)));
        assertEquals(CraftingQuantity.of(3), DysonBatchTestSupport.amount(
                destination, BuiltInRegistries.ITEM.getKey(Items.DIAMOND)));
    }

    @Test
    void missingOrReviewJournalNeverClaimsSuccessfulCompletion() throws Exception {
        var fixture = fixture();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        var journal = new DysonBatchRequestSavedData();
        var access = new Access(journal, requestId, owner, terminal);
        var session = new NetworkBatchLogic(fixture.cpu, owner, requestId,
                new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1), access);
        assertTrue(session.hasJob());
        assertFalse(session.getLastLink().isDone());
        journal.put(request(requestId, owner, terminal, Items.GOLD_INGOT,
                State.NEEDS_REVIEW, Map.of(), Map.of(Items.GOLD_INGOT, 1L), Map.of()));
        var destination = DysonBatchTestSupport.cell();
        fixture.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(destination, 0));
        session.tickCraftingLogic(fixture.network.energy, fixture.network.service);
        assertTrue(session.hasJob());
        assertFalse(session.getLastLink().isDone());
        assertEquals(CraftingQuantity.zero(), DysonBatchTestSupport.amount(
                destination, BuiltInRegistries.ITEM.getKey(Items.GOLD_INGOT)));
    }

    @Test
    void cpuOrderViewKeepsLayeredQuantityAndRefusesCancellationAfterOutputCommit() throws Exception {
        var fixture = fixture();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID requestId = UUID.randomUUID();
        var amount = com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput.parse(
                "1e(1e11)");
        var output = BuiltInRegistries.ITEM.getKey(Items.GOLD_INGOT);
        var journal = new DysonBatchRequestSavedData();
        journal.put(new Request(requestId, owner, terminal, output, amount, State.OUTPUT_PENDING,
                Map.of(), Map.of(output, amount), Map.of(), 0, null));
        var access = new Access(journal, requestId, owner, terminal);
        var logic = new NetworkBatchLogic(fixture.cpu, owner, requestId,
                new GenericStack(AEItemKey.of(Items.GOLD_INGOT), Long.MAX_VALUE), access);
        attach(fixture.logic, logic, 16);
        var session = new CpuOrderSession();
        var page = CpuOrderPage.decode(session.page(fixture.network.grid, owner, terminal, 0, 10));
        org.junit.jupiter.api.Assertions.assertNotNull(page);
        var row = page.rows().getFirst();
        assertEquals(BatchPlanPreview.count(amount), row.amount());
        assertFalse(row.cancellable());
        assertEquals("stale_order", session.act(page.id(), UUID.fromString(row.cpu()), requestId,
                "cancel", fixture.network.grid, owner, terminal, 11));
        assertEquals(State.OUTPUT_PENDING, journal.get(requestId).state());
        assertEquals(amount, journal.get(requestId).remaining().get(output));
        assertEquals("updated", session.act(page.id(), UUID.fromString(row.cpu()), requestId,
                "pause", fixture.network.grid, owner, terminal, 12));
        assertTrue(logic.isJobSuspended());
    }

    private static Request request(UUID id, UUID owner, UUID terminal, net.minecraft.world.item.Item output,
                                   State state, Map<net.minecraft.world.item.Item, Long> inputs,
                                   Map<net.minecraft.world.item.Item, Long> remaining,
                                   Map<net.minecraft.world.item.Item, Long> escrow) {
        return new Request(id, owner, terminal, BuiltInRegistries.ITEM.getKey(output), CraftingQuantity.one(),
                state, amounts(inputs), amounts(remaining), amounts(escrow), 0, null);
    }

    private static Map<ResourceLocation, CraftingQuantity> amounts(
            Map<net.minecraft.world.item.Item, Long> values) {
        return values.entrySet().stream().collect(java.util.stream.Collectors.toUnmodifiableMap(
                entry -> BuiltInRegistries.ITEM.getKey(entry.getKey()),
                entry -> CraftingQuantity.of(entry.getValue())));
    }

    private static void attach(DysonMultiCraftingCpuLogic logic, CraftingCpuLogic session, long bytes)
            throws ReflectiveOperationException {
        Field sessionsField = DysonMultiCraftingCpuLogic.class.getDeclaredField("sessions");
        sessionsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<Object> sessions = (List<Object>) sessionsField.get(logic);
        Class<?> entry = Class.forName(DysonMultiCraftingCpuLogic.class.getName() + "$Session");
        Constructor<?> constructor = entry.getDeclaredConstructor(CraftingCpuLogic.class, long.class);
        constructor.setAccessible(true);
        sessions.add(constructor.newInstance(session, bytes));
    }

    private static final class Access implements BatchRequestAccess {
        private final DysonBatchRequestSavedData journal;
        private final UUID requestId;
        private final UUID owner;
        private final UUID terminal;
        private long time;

        private Access(DysonBatchRequestSavedData journal, UUID requestId, UUID owner, UUID terminal) {
            this.journal = journal;
            this.requestId = requestId;
            this.owner = owner;
            this.terminal = terminal;
        }

        @Override
        public Request request() {
            Request current = journal.get(requestId);
            if (current != null && (!current.owner().equals(owner) || !current.terminal().equals(terminal))) {
                throw new IllegalStateException("batch session identity changed");
            }
            return current;
        }

        @Override
        public long gameTime() {
            return time;
        }

        @Override
        public void resume(appeng.api.networking.IGrid grid) {
            DysonWorkbenchBatchExecutor.deliver(grid, SOURCE, journal, requestId);
        }

        @Override
        public void cancel(appeng.api.networking.IGrid grid) {
            Request current = request();
            Request cancelled = BatchRequestRecovery.cancel(current);
            journal.put(cancelled);
            if (cancelled.state() == State.REFUND_PENDING) {
                DysonWorkbenchBatchExecutor.deliver(grid, SOURCE, journal, requestId);
            }
        }
    }
}
