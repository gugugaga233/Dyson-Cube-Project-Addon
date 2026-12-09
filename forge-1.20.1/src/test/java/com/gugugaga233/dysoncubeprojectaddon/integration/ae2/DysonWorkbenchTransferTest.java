package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import com.gugugaga233.dysoncubeprojectaddon.ForgeVanillaBootstrapExtension;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CompiledWorkbenchPlan;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.NetworkStorageMountsAccessor;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.State;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData.Transfer;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ForgeVanillaBootstrapExtension.class)
class DysonWorkbenchTransferTest {
    private static final IActionSource ACTION = IActionSource.empty();

    @Test
    void consumesIronNuggetsAndPersistsOnlyIronBlocksAcrossRetry() {
        var stack = new ItemStack(Items.PAPER);
        var cell = new DysonStorageCellInventory(stack, null);
        var nuggets = AEItemKey.of(Items.IRON_NUGGET);
        var ironBlocks = AEItemKey.of(Items.IRON_BLOCK);
        cell.insertExact(nuggets.getId(), DysonStorageAmount.finite(162), false);
        var network = new MountedNetwork(cell);
        IGrid grid = grid(network);
        var journal = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        var plan = plan(nuggets, CraftingQuantity.of(162), ironBlocks, CraftingQuantity.of(2));
        var result = DysonWorkbenchBatchExecutor.executePrepared(grid, ACTION, journal, owner, terminal,
                order, plan, DysonNetworkBatchSources.snapshot(grid, ACTION));
        assertEquals("committed", result.status());
        var savedCell = new DysonStorageCellInventory(ItemStack.of(stack.save(new CompoundTag())), null);
        var savedJournal = DysonBatchRequestSavedData.load(journal.save(new CompoundTag()));
        assertEquals(0L, savedCell.extract(nuggets, 162, Actionable.SIMULATE, ACTION));
        assertEquals(0L, savedCell.extract(AEItemKey.of(Items.IRON_INGOT), 18, Actionable.SIMULATE, ACTION));
        assertEquals(2L, savedCell.extract(ironBlocks, 10, Actionable.SIMULATE, ACTION));
        var newGrid = grid(new MountedNetwork(savedCell));
        assertEquals("committed", DysonWorkbenchBatchExecutor.executePrepared(newGrid, ACTION, savedJournal,
                owner, terminal, order, plan, DysonNetworkBatchSources.snapshot(newGrid, ACTION)).status());
        assertEquals(2L, savedCell.extract(ironBlocks, 10, Actionable.SIMULATE, ACTION));
    }

    @Test
    void recognizesLayeredInventoryInsteadOfReadingTheAeProjection() {
        var stock = BatchQuantityInput.parse("1e(1e1000)");
        var stack = new ItemStack(Items.PAPER);
        var cell = new DysonStorageCellInventory(stack, null);
        var input = AEItemKey.of(Items.STONE);
        var output = AEItemKey.of(Items.COBBLESTONE);
        var amount = DysonStorageAmount.layered(stock.toFluxValue());
        cell.insertExact(input.getId(), amount, false);
        var grid = grid(new MountedNetwork(cell));
        var snapshot = DysonNetworkBatchSources.snapshot(grid, ACTION);
        assertEquals(stock, snapshot.available().get(input));
        var journal = new DysonBatchRequestSavedData();
        var result = DysonWorkbenchBatchExecutor.executePrepared(grid, ACTION, journal, UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), plan(input, stock, output, stock), snapshot);
        assertEquals("committed", result.status());
        var reloaded = new DysonStorageCellInventory(ItemStack.of(stack.save(new CompoundTag())), null);
        assertTrue(reloaded.extractExact(input.getId(), amount, true).isZero());
        assertEquals(0, reloaded.extractExact(output.getId(), amount, true).compareTo(amount));
    }

    @Test
    void ambiguousUnrecordedDebitGoesToReviewWithoutDebitingAgain() {
        var stack = new ItemStack(Items.PAPER);
        var cell = new DysonStorageCellInventory(stack, null);
        var input = AEItemKey.of(Items.STONE);
        var output = AEItemKey.of(Items.COBBLESTONE);
        cell.insertExact(input.getId(), DysonStorageAmount.finite(100), false);
        var journal = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        var request = journal.prepare(order, owner, terminal, output.getId(), CraftingQuantity.one(),
                Map.of(input.getId(), CraftingQuantity.of(9)), Map.of(output.getId(), CraftingQuantity.one()));
        var locator = "dyson-cell/" + cell.batchIdentity(true);
        journal.put(request.withState(State.EXTRACTING)
                .start(new Transfer(UUID.randomUUID(), locator, input.getId(), CraftingQuantity.of(9), true)));
        var reloaded = DysonBatchRequestSavedData.load(journal.save(new CompoundTag()));
        var result = DysonWorkbenchBatchExecutor.resume(grid(new MountedNetwork(cell)), ACTION,
                reloaded, owner, terminal, order);
        assertEquals("review", result.status());
        assertEquals(State.NEEDS_REVIEW, reloaded.get(order).state());
        assertEquals(100L, cell.extract(input, 100, Actionable.SIMULATE, ACTION));
    }

    private static CompiledWorkbenchPlan<AEItemKey> plan(AEItemKey input, CraftingQuantity cost,
                                                        AEItemKey output, CraftingQuantity quantity) {
        return new CompiledWorkbenchPlan<>(output, quantity, CraftingQuantity.zero(),
                Map.of(input, cost), Map.of(output, quantity), Map.of(), 2);
    }

    private static IGrid grid(MEStorage network) {
        var storage = proxy(IStorageService.class, Map.of("getInventory", network));
        var energy = proxy(IEnergyService.class, Map.of("isNetworkPowered", true));
        return proxy(IGrid.class, Map.of("getStorageService", storage, "getEnergyService", energy));
    }

    private static <T> T proxy(Class<T> type, Map<String, Object> values) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, args) -> values.get(method.getName())));
    }

    private record MountedNetwork(MEStorage mount) implements MEStorage, NetworkStorageMountsAccessor {
        @Override
        public NavigableMap<Integer, List<MEStorage>> dyson$getMountedInventory() {
            return new TreeMap<>(Map.of(0, List.of(mount)));
        }

        @Override
        public Component getDescription() {
            return Component.empty();
        }
    }
}
