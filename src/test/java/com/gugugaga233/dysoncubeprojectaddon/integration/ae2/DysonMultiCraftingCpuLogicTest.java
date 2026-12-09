package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.SOURCE;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCpuSessionTestSupport.fixture;
import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCpuSessionTestSupport.plan;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.networking.crafting.CraftingSubmitErrorCode;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.CraftingPlan;
import appeng.crafting.execution.CraftingCpuLogic;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Registers CPU fixture blocks and a scoped pattern decoder")
class DysonMultiCraftingCpuLogicTest {
    @Test
    void independentBatchUnitsDoNotRequireAddonSpecificCpuLogic() throws Exception {
        var fixture = fixture();
        DysonCpuSessionTestSupport.field(fixture.cpu, CraftingCPUCluster.class, "craftingLogic",
                new CraftingCpuLogic(fixture.cpu));

        assertTrue(DysonWorkbenchBatchExecutor.hasBatchUnits(fixture.network.grid));
    }

    @Test
    void twoOrdersReserveSharedInputsAndDispatchDifferentProductsWithoutOverselling() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var diamond = AEItemKey.of(Items.DIAMOND);
        var first = pattern(Items.PAPER, iron, 4, gold);
        var second = pattern(Items.MAP, iron, 4, diamond);
        var provider = new DysonCpuSessionTestSupport.Provider(first, second);
        fixture.network.service.addGlobalCraftingProvider(provider);
        fixture.network.inventory.contents.add(iron, 10);

        assertTrue(submit(fixture, crafting(first, 32)).successful());
        assertTrue(submit(fixture, crafting(second, 32)).successful());
        var ids = fixture.logic.pending();
        assertEquals(2, ids.size());
        assertNotEquals(ids.getFirst(), ids.getLast());
        assertEquals(2, fixture.network.inventory.contents.get(iron));
        assertEquals(8, fixture.logic.getStored(iron));
        assertFalse(submit(fixture, plan(iron, 3, gold, 1, 32, true)).successful());
        assertEquals(2, fixture.network.inventory.contents.get(iron));
        assertEquals(ids, fixture.logic.pending());

        fixture.tick();
        assertEquals(Map.of(gold, 1L, diamond, 1L), provider.dispatched);
        assertEquals(1, fixture.logic.getWaitingFor(gold));
        assertEquals(1, fixture.logic.getWaitingFor(diamond));
        assertEquals(0, fixture.logic.getStored(iron));
        returnOutput(fixture, gold, 1);
        assertEquals(List.of(ids.getLast()), fixture.logic.pending());
        returnOutput(fixture, diamond, 1);
        fixture.tick();
        assertFalse(fixture.logic.hasJob());
        assertEquals(1, fixture.network.inventory.contents.get(gold));
        assertEquals(1, fixture.network.inventory.contents.get(diamond));
        assertEquals(2, fixture.network.inventory.contents.get(iron));
    }

    @Test
    void oneReturnedStandaloneProductCannotCompleteTwoOrdersForTheSameKey() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        fixture.network.inventory.contents.add(iron, 2);
        ICraftingPlan plan = plan(iron, 1, gold, 1, 16, true);
        assertTrue(submit(fixture, plan).successful());
        assertTrue(submit(fixture, plan).successful());
        var ids = fixture.logic.pending();

        assertEquals(0, fixture.logic.insert(gold, 1, Actionable.SIMULATE));
        assertEquals(ids, fixture.logic.pending());
        assertEquals(2, fixture.logic.getWaitingFor(gold));
        returnOutput(fixture, gold, 1);
        assertEquals(List.of(ids.getLast()), fixture.logic.pending());
        assertEquals(1, fixture.logic.getWaitingFor(gold));
        assertEquals(1, fixture.network.inventory.contents.get(gold));
        returnOutput(fixture, gold, 1);
        fixture.tick();
        assertFalse(fixture.logic.hasJob());
        assertEquals(2, fixture.network.inventory.contents.get(gold));
    }

    @Test
    void cancelOneOrderRefundsOnlyItsReservationWhileOtherOrderCompletes() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var diamond = AEItemKey.of(Items.DIAMOND);
        var first = pattern(Items.PAPER, iron, 4, gold);
        var second = pattern(Items.MAP, iron, 4, diamond);
        var provider = new DysonCpuSessionTestSupport.Provider(first, second);
        fixture.network.service.addGlobalCraftingProvider(provider);
        fixture.network.inventory.contents.add(iron, 8);
        assertTrue(submit(fixture, crafting(first, 24)).successful());
        assertTrue(submit(fixture, crafting(second, 24)).successful());
        var ids = fixture.logic.pending();

        assertTrue(fixture.logic.cancel(ids.getFirst()));
        assertEquals(List.of(ids.getLast()), fixture.logic.pending());
        assertEquals(4, fixture.network.inventory.contents.get(iron));
        assertEquals(4, fixture.logic.getStored(iron));
        fixture.tick();
        assertEquals(Map.of(diamond, 1L), provider.dispatched);
        returnOutput(fixture, diamond, 1);
        fixture.tick();
        assertFalse(fixture.logic.hasJob());
        assertEquals(0, fixture.network.inventory.contents.get(gold));
        assertEquals(1, fixture.network.inventory.contents.get(diamond));
        assertEquals(4, fixture.network.inventory.contents.get(iron));
    }

    @Test
    void fullNetworkRetainsCancelledInputsUntilStorageReturns() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        fixture.network.inventory.contents.add(iron, 7);
        assertTrue(submit(fixture, plan(iron, 7, gold, 1, 48, true)).successful());
        fixture.network.inventory.accepting = false;

        assertTrue(fixture.logic.cancel(fixture.logic.pending().getFirst()));
        fixture.tick();
        assertTrue(fixture.logic.pending().isEmpty());
        assertTrue(fixture.logic.hasJob());
        assertTrue(fixture.logic.isCantStoreItems());
        assertEquals(7, fixture.logic.getStored(iron));
        assertEquals(0, fixture.network.inventory.contents.get(iron));
        assertEquals(fixture.cpu.getAvailableStorage() - 48, fixture.logic.availableSessionBytes());
        fixture.network.inventory.accepting = true;
        fixture.tick();
        fixture.tick();
        assertFalse(fixture.logic.hasJob());
        assertEquals(7, fixture.network.inventory.contents.get(iron));
        assertEquals(fixture.cpu.getAvailableStorage(), fixture.logic.availableSessionBytes());
    }

    @Test
    void powerLossAndDisconnectedGridPauseDispatchAndRejectNewSubmission() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var pattern = pattern(Items.PAPER, iron, 1, gold);
        var provider = new DysonCpuSessionTestSupport.Provider(pattern);
        fixture.network.service.addGlobalCraftingProvider(provider);
        fixture.network.inventory.contents.add(iron, 2);
        assertTrue(submit(fixture, crafting(pattern, 16)).successful());
        var ids = fixture.logic.pending();
        fixture.network.powered = false;
        fixture.tick();
        assertTrue(provider.dispatched.isEmpty());
        assertEquals(CraftingSubmitErrorCode.CPU_OFFLINE, submit(fixture, crafting(pattern, 16)).errorCode());
        fixture.network.powered = true;
        fixture.connected = false;
        fixture.tick();
        assertTrue(provider.dispatched.isEmpty());
        assertEquals(ids, fixture.logic.pending());
        fixture.connected = true;
        fixture.tick();
        assertEquals(Map.of(gold, 1L), provider.dispatched);
        returnOutput(fixture, gold, 1);
        fixture.tick();
        assertFalse(fixture.logic.hasJob());
    }

    @Test
    void nativeRequesterLinksReattachIndependentlyAndCancelDoesNotAffectOtherRequester() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var diamond = AEItemKey.of(Items.DIAMOND);
        fixture.network.inventory.contents.add(iron, 2);
        var first = new DysonCpuSessionTestSupport.Requester(fixture);
        var second = new DysonCpuSessionTestSupport.Requester(fixture);
        var firstResult = fixture.logic.trySubmitJob(fixture.network.grid,
                plan(iron, 1, gold, 1, 16, true), SOURCE, first);
        var secondResult = fixture.logic.trySubmitJob(fixture.network.grid,
                plan(iron, 1, diamond, 1, 16, true), SOURCE, second);
        assertTrue(firstResult.successful());
        assertTrue(secondResult.successful());
        assertNotNull(firstResult.link());
        assertNotNull(secondResult.link());
        first.jobs.add(firstResult.link());
        second.jobs.add(secondResult.link());
        fixture.tick();
        fixture.connected = false;
        fixture.tick();
        var oldNetwork = fixture.network;
        var destination = new DysonCpuSessionTestSupport.Network();
        fixture.moveTo(destination);
        destination.service.addLink((appeng.crafting.CraftingLink) firstResult.link());
        destination.service.addLink((appeng.crafting.CraftingLink) secondResult.link());
        fixture.tick();
        assertEquals(4, destination.linkAttachments);

        assertTrue(fixture.logic.cancel(firstResult.link().getCraftingID()));
        assertTrue(firstResult.link().isCanceled());
        assertFalse(secondResult.link().isCanceled());
        assertEquals(1, destination.inventory.contents.get(iron));
        assertEquals(0, oldNetwork.inventory.contents.get(iron));
        assertEquals(1, fixture.logic.insert(diamond, 1, Actionable.MODULATE));
        assertEquals(1, second.received.get(diamond));
        assertEquals(0, first.received.get(gold));
        assertTrue(secondResult.link().isDone());
        fixture.tick();
        assertFalse(fixture.logic.hasJob());
        assertEquals(4, destination.linkAttachments);
    }

    @Test
    void nbtRoundTripPreservesIndependentIdsTasksInputsAndOneSuspendedOrder() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var diamond = AEItemKey.of(Items.DIAMOND);
        var first = pattern(Items.PAPER, iron, 2, gold);
        var second = pattern(Items.MAP, iron, 3, diamond);
        DysonCpuSessionTestSupport.registerPatterns(List.of(first, second));
        var provider = new DysonCpuSessionTestSupport.Provider(first, second);
        fixture.network.service.addGlobalCraftingProvider(provider);
        fixture.network.inventory.contents.add(iron, 5);
        assertTrue(submit(fixture, crafting(first, 32)).successful());
        assertTrue(submit(fixture, crafting(second, 48)).successful());
        fixture.logic.setJobSuspended(true);
        var ids = fixture.logic.pending();
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        CompoundTag saved = new CompoundTag();
        fixture.logic.writeToNBT(saved, registries);
        fixture.network.cpus().remove(fixture.cpu);
        fixture.active = false;
        var restored = fixture();
        restored.moveTo(fixture.network);
        restored.logic.readFromNBT(saved, registries);

        assertEquals(ids, restored.logic.pending());
        assertTrue(restored.logic.isJobSuspended());
        assertEquals(5, restored.logic.getStored(iron));
        assertEquals(restored.cpu.getAvailableStorage() - 80, restored.logic.availableSessionBytes());
        restored.tick();
        assertEquals(Map.of(diamond, 1L), provider.dispatched);
        assertEquals(2, restored.logic.getStored(iron));
        returnOutput(restored, diamond, 1);
        assertEquals(List.of(ids.getFirst()), restored.logic.pending());
        restored.logic.setJobSuspended(false);
        restored.tick();
        assertEquals(Map.of(gold, 1L, diamond, 1L), provider.dispatched);
        returnOutput(restored, gold, 1);
        restored.tick();
        assertFalse(restored.logic.hasJob());
        assertEquals(1, restored.network.inventory.contents.get(gold));
        assertEquals(1, restored.network.inventory.contents.get(diamond));
    }

    @Test
    void processingPlanFallsBackToNativePrimaryAndKeepsMachineRequester() throws Exception {
        var fixture = fixture(plan -> false);
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        var pattern = pattern(Items.PAPER, iron, 2, gold);
        var provider = new DysonCpuSessionTestSupport.Provider(pattern);
        var requester = new DysonCpuSessionTestSupport.Requester(fixture);
        fixture.network.service.addGlobalCraftingProvider(provider);
        fixture.network.inventory.contents.add(iron, 4);

        var result = fixture.logic.trySubmitJob(fixture.network.grid, crafting(pattern, 32), SOURCE, requester);
        assertTrue(result.successful());
        assertNotNull(result.link());
        requester.jobs.add(result.link());
        assertFalse(fixture.logic.canSubmit(crafting(pattern, 32)));
        assertEquals(CraftingSubmitErrorCode.CPU_BUSY, submit(fixture, crafting(pattern, 32)).errorCode());
        fixture.tick();
        assertEquals(Map.of(gold, 1L), provider.dispatched);
        assertEquals(1, fixture.logic.insert(gold, 1, Actionable.MODULATE));
        assertEquals(1, requester.received.get(gold));
        assertTrue(result.link().isDone());
        assertFalse(result.link().isCanceled());
        assertFalse(fixture.logic.hasJob());
        assertEquals(2, fixture.network.inventory.contents.get(iron));
    }

    @Test
    void refusingRequesterKeepsItsOrderPendingWhileAnotherRequesterAcceptsTheSameProduct() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        fixture.network.inventory.contents.add(iron, 2);
        var first = new DysonCpuSessionTestSupport.Requester(fixture);
        var second = new DysonCpuSessionTestSupport.Requester(fixture);
        first.capacity = 0;
        var plan = plan(iron, 1, gold, 2, 16, true);
        var firstResult = fixture.logic.trySubmitJob(fixture.network.grid, plan, SOURCE, first);
        var secondResult = fixture.logic.trySubmitJob(fixture.network.grid, plan, SOURCE, second);
        assertTrue(firstResult.successful());
        assertTrue(secondResult.successful());

        assertEquals(2, fixture.logic.insert(gold, 2, Actionable.MODULATE));
        assertEquals(0, first.received.get(gold));
        assertEquals(2, second.received.get(gold));
        assertFalse(firstResult.link().isDone());
        assertTrue(secondResult.link().isDone());
        assertEquals(List.of(firstResult.link().getCraftingID()), fixture.logic.pending());
        first.capacity = 1;
        assertEquals(1, fixture.logic.insert(gold, 2, Actionable.MODULATE));
        assertFalse(firstResult.link().isDone());
        assertEquals(1, fixture.logic.getWaitingFor(gold));
        first.capacity = 2;
        assertEquals(1, fixture.logic.insert(gold, 1, Actionable.MODULATE));
        assertTrue(firstResult.link().isDone());
        assertEquals(2, first.received.get(gold));
    }

    @Test
    void nativePrimaryRefusingRequesterCannotFalselyComplete() throws Exception {
        var fixture = fixture(plan -> false);
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        fixture.network.inventory.contents.add(iron, 1);
        var requester = new DysonCpuSessionTestSupport.Requester(fixture);
        requester.capacity = 0;
        var result = fixture.logic.trySubmitJob(fixture.network.grid,
                plan(iron, 1, gold, 1, 16, true), SOURCE, requester);
        assertTrue(result.successful());
        assertEquals(0, fixture.logic.insert(gold, 1, Actionable.MODULATE));
        assertFalse(result.link().isDone());
        assertTrue(fixture.logic.hasJob());
        assertEquals(1, fixture.logic.getWaitingFor(gold));
        requester.capacity = 1;
        assertEquals(1, fixture.logic.insert(gold, 1, Actionable.MODULATE));
        assertTrue(result.link().isDone());
        assertEquals(1, requester.received.get(gold));
    }

    @Test
    void sessionCeilingRejectsOnlyNewOrderAndCapacityReturnsAfterCancellation() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        fixture.network.inventory.contents.add(iron, 65);
        var plan = plan(iron, 1, gold, 1, 16, true);
        for (int index = 0; index < DysonMultiCraftingCpuLogic.MAX_SESSIONS; index++) {
            assertTrue(submit(fixture, plan).successful());
        }
        var ids = fixture.logic.pending();
        assertEquals(64, Set.copyOf(ids).size());
        assertFalse(fixture.logic.canSubmit(plan));
        assertEquals(CraftingSubmitErrorCode.CPU_BUSY, submit(fixture, plan).errorCode());
        assertEquals(1, fixture.network.inventory.contents.get(iron));
        assertTrue(fixture.logic.cancel(ids.getFirst()));
        fixture.tick();
        assertTrue(fixture.logic.canSubmit(plan));
        assertTrue(submit(fixture, plan).successful());
        assertEquals(64, fixture.logic.pending().size());
        assertEquals(1, fixture.network.inventory.contents.get(iron));
    }

    @Test
    void invalidOrOversizedPlansDoNotTakeInputsOrDisturbActiveOrder() throws Exception {
        var fixture = fixture();
        var iron = AEItemKey.of(Items.IRON_INGOT);
        var gold = AEItemKey.of(Items.GOLD_INGOT);
        fixture.network.inventory.contents.add(iron, 5);
        var plan = plan(iron, 1, gold, 1, 3000, true);
        assertTrue(submit(fixture, plan).successful());
        var ids = fixture.logic.pending();
        var oversized = plan(iron, 1, gold, 1, 6000, true);
        assertFalse(fixture.logic.canSubmit(oversized));
        assertEquals(CraftingSubmitErrorCode.CPU_BUSY, submit(fixture, oversized).errorCode());
        assertFalse(submit(fixture, null).successful());
        assertFalse(fixture.logic.trySubmitJob(fixture.network.grid, plan, null, null).successful());
        assertEquals(ids, fixture.logic.pending());
        assertEquals(4, fixture.network.inventory.contents.get(iron));
    }

    private static appeng.api.networking.crafting.ICraftingSubmitResult submit(
            DysonCpuSessionTestSupport.Fixture fixture, ICraftingPlan plan) {
        return fixture.logic.trySubmitJob(fixture.network.grid, plan, SOURCE, null);
    }

    private static DysonCpuSessionTestSupport.Pattern pattern(net.minecraft.world.item.Item definition,
                                                               AEItemKey input, long amount, AEItemKey output) {
        ItemStack definitionStack = new ItemStack(definition);
        definitionStack.set(DataComponents.CUSTOM_NAME,
                Component.literal("Dyson CPU session regression " + java.util.UUID.randomUUID()));
        return new DysonCpuSessionTestSupport.Pattern(AEItemKey.of(definitionStack),
                new GenericStack(input, amount), new GenericStack(output, 1));
    }

    private static CraftingPlan crafting(DysonCpuSessionTestSupport.Pattern pattern, long bytes) {
        KeyCounter used = new KeyCounter();
        used.add(pattern.input.what(), pattern.input.amount());
        return new CraftingPlan(pattern.output, bytes, false, false, used,
                new KeyCounter(), new KeyCounter(), Map.of(pattern, 1L));
    }

    private static void returnOutput(DysonCpuSessionTestSupport.Fixture fixture, AEItemKey key, long amount) {
        long accepted = fixture.network.service.insertIntoCpus(key, amount, Actionable.MODULATE);
        fixture.network.inventory.insert(key, amount - accepted, Actionable.MODULATE, SOURCE);
    }
}
