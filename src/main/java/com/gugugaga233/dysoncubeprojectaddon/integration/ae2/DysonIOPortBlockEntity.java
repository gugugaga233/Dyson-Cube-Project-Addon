package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.config.OperationMode;
import appeng.api.config.Settings;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.orientation.BlockOrientation;
import appeng.api.util.AECableType;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageCells;
import appeng.api.storage.StorageHelper;
import appeng.api.storage.cells.StorageCell;
import appeng.blockentity.storage.IOPortBlockEntity;
import appeng.core.definitions.AEItems;
import appeng.me.helpers.MachineSource;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import java.util.EnumSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public final class DysonIOPortBlockEntity extends IOPortBlockEntity {
    private static final int INPUT_SLOTS = 6;
    private static final long NORMAL_CELL_BASE_OPERATIONS = 1L << 20;
    private static final int NORMAL_CELL_MAX_KEYS_PER_TICK = 8192;
    private static final ResourceLocation SUPER_SPEED_CARD_ID =
            ResourceLocation.fromNamespaceAndPath("makeae2better", "super_speed_card");
    private final IActionSource actionSource = new MachineSource(this);
    private final ItemStack[] cachedCellStacks = new ItemStack[INPUT_SLOTS];
    private final ItemStack[] cachedCellReferences = new ItemStack[INPUT_SLOTS];
    private final DysonCellStorage[] cachedCellViews = new DysonCellStorage[INPUT_SLOTS];
    private final DysonNormalCellCache[] cachedNormalCells = new DysonNormalCellCache[INPUT_SLOTS];

    public DysonIOPortBlockEntity(BlockPos pos, BlockState state) {
        this(AE2Integration.DYSON_IO_PORT_BLOCK_ENTITY.get(), pos, state);
    }

    public DysonIOPortBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        exposeAllGridSides();
    }

    @Override
    public Set<Direction> getGridConnectableSides(BlockOrientation orientation) {
        return EnumSet.allOf(Direction.class);
    }

    @Override
    public IGridNode getGridNode(Direction direction) {
        return getMainNode().getNode();
    }

    @Override
    public AECableType getCableConnectionType(Direction direction) {
        return AECableType.SMART;
    }

    @Override
    protected void onOrientationChanged(BlockOrientation orientation) {
        super.onOrientationChanged(orientation);
        exposeAllGridSides();
    }

    @Override
    public void onReady() {
        super.onReady();
        exposeAllGridSides();
    }

    @Override
    public void loadTag(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadTag(tag, provider);
        // Repair old saves whose node exposure was persisted as a single face.
        exposeAllGridSides();
    }

    private void exposeAllGridSides() {
        getMainNode().setExposedOnSides(EnumSet.allOf(Direction.class));
        onGridConnectableSidesChanged();
    }

    @Override
    public TickRateModulation tickingRequest(IGridNode node, int ticksSinceLastCall) {
        IGrid grid = getMainNode().getGrid();
        if (grid == null || !getMainNode().isActive()) {
            return TickRateModulation.IDLE;
        }

        boolean exactTransfer = false;
        boolean cellPresent = false;
        DysonExactNetworkTransfer.TickContext exactTransferContext =
                new DysonExactNetworkTransfer.TickContext(grid);
        InternalInventory inventory = getInternalInventory();
        OperationMode operation = getConfigManager().getSetting(Settings.OPERATION_MODE);
        for (int slot = 0; slot < INPUT_SLOTS; slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            DysonCellStorage dysonCell = getCachedDysonCell(slot, stack);
            if (dysonCell != null) {
                cellPresent = true;
                boolean moved = DysonExactNetworkTransfer.transferPortCell(
                        exactTransferContext, dysonCell, operation,
                        grid.getEnergyService(), actionSource).changed();
                exactTransfer |= moved;
                if (dysonCell instanceof StorageCell storageCell
                        && matchesFullnessMode(storageCell) && moveToOutput(inventory, slot)) {
                    exactTransfer = true;
                }
            }
        }

        boolean normalTransfer = false;
        boolean normalCellPresent = false;
        long normalOperations = getNormalOperationsPerTick();
        int normalKeysRemaining = NORMAL_CELL_MAX_KEYS_PER_TICK;
        MEStorage networkInventory = grid.getStorageService().getInventory();
        IEnergyService energy = grid.getEnergyService();
        KeyCounter networkEntries = operation == OperationMode.FILL
                ? grid.getStorageService().getCachedInventory() : null;
        for (int slot = 0; slot < INPUT_SLOTS; slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (DysonStorageCellRules.isDysonCell(stack)) {
                clearNormalCellCache(slot);
                continue;
            }
            StorageCell cell = getCachedNormalCell(slot, stack);

            if (cell == null) {
                if (moveToOutput(inventory, slot)) normalTransfer = true;
                continue;
            }

            cellPresent = true;
            if (normalOperations > 0 && normalKeysRemaining > 0) {
                NormalTransferResult result = transferNormalCell(
                        networkInventory, energy, cell, operation == OperationMode.FILL,
                        operation == OperationMode.FILL ? networkEntries : cell.getAvailableStacks(),
                        normalOperations, normalKeysRemaining);
                normalOperations = result.remainingOperations();
                normalKeysRemaining = result.remainingKeys();
                normalTransfer |= result.moved();
            }
            if (matchesFullnessMode(cell) && moveToOutput(inventory, slot)) {
                normalTransfer = true;
            }
        }

        return nextTickRate(exactTransfer, normalTransfer, cellPresent);
    }

    static TickRateModulation nextTickRate(boolean exactTransfer, boolean normalTransfer,
                                           boolean cellPresent) {
        if (exactTransfer || normalTransfer) return TickRateModulation.URGENT;
        if (cellPresent) return TickRateModulation.IDLE;
        return TickRateModulation.SLEEP;
    }

    private DysonCellStorage getCachedDysonCell(int slot, ItemStack stack) {
        if (stack.isEmpty() || !DysonStorageCellRules.isDysonCell(stack)) {
            cachedCellStacks[slot] = ItemStack.EMPTY;
            cachedCellReferences[slot] = ItemStack.EMPTY;
            cachedCellViews[slot] = null;
            return null;
        }
        if (cachedCellViews[slot] == null) {
            cachedCellViews[slot] = createDysonCellView(stack);
            cachedCellStacks[slot] = stack.copy();
        } else if (DysonCellStackIdentity.changed(
                cachedCellStacks[slot], cachedCellReferences[slot], stack)) {
            boolean sameContents = DysonCellStackIdentity.same(cachedCellStacks[slot], stack);
            if (DysonStorageCellRules.samePortCellType(cachedCellStacks[slot], stack)) {
                cachedCellViews[slot].rebindStack(stack, !sameContents);
            } else {
                cachedCellViews[slot] = createDysonCellView(stack);
            }
            cachedCellStacks[slot] = stack.copy();
        }
        cachedCellReferences[slot] = stack;
        return cachedCellViews[slot];
    }

    private DysonCellStorage createDysonCellView(ItemStack stack) {
        return (DysonCellStorage) DysonStorageCellHandler.INSTANCE.getCellInventory(
                stack, this::saveChanges);
    }

    private StorageCell getCachedNormalCell(int slot, ItemStack stack) {
        DysonNormalCellCache cache = cachedNormalCells[slot];
        if (cache == null) {
            cache = new DysonNormalCellCache();
            cachedNormalCells[slot] = cache;
        }
        return cache.get(stack, candidate -> StorageCells.getCellInventory(candidate, null));
    }

    private void clearNormalCellCache(int slot) {
        if (cachedNormalCells[slot] != null) cachedNormalCells[slot].clear();
    }

    private long getNormalOperationsPerTick() {
        int speedCards = getUpgrades().getInstalledUpgrades(AEItems.SPEED_CARD);
        var superSpeedCard = BuiltInRegistries.ITEM.get(SUPER_SPEED_CARD_ID);
        boolean superSpeedInstalled = superSpeedCard != null
                && getUpgrades().getInstalledUpgrades(superSpeedCard) > 0;
        return normalOperationsForSpeedCards(speedCards, superSpeedInstalled);
    }

    static long normalOperationsForSpeedCards(int speedCards, boolean superSpeedInstalled) {
        if (superSpeedInstalled) return Long.MAX_VALUE;
        int shift = Math.min(10, Math.max(0, speedCards));
        return NORMAL_CELL_BASE_OPERATIONS << shift;
    }

    private NormalTransferResult transferNormalCell(
            MEStorage networkInventory,
            IEnergyService energy,
            StorageCell cell,
            boolean fill,
            Iterable<Object2LongMap.Entry<AEKey>> entries,
            long operations,
            int keysRemaining) {
        MEStorage source = fill ? networkInventory : cell;
        MEStorage destination = fill ? cell : networkInventory;
        boolean moved = false;

        for (Object2LongMap.Entry<AEKey> entry : entries) {
            if (operations <= 0 || keysRemaining <= 0) break;
            keysRemaining--;

            AEKey what = entry.getKey();
            long available = entry.getLongValue();
            if (available <= 0) continue;

            long amountPerOperation = Math.max(1L, what.getAmountPerOperation());
            long maxAmount = operations > Long.MAX_VALUE / amountPerOperation
                    ? Long.MAX_VALUE : operations * amountPerOperation;
            long possible = Math.min(available,
                    destination.insert(what, maxAmount, Actionable.SIMULATE, actionSource));
            if (possible <= 0) continue;

            long extracted = source.extract(what, possible, Actionable.MODULATE, actionSource);
            if (extracted <= 0) continue;

            long inserted = StorageHelper.poweredInsert(
                    energy, destination, what, extracted, actionSource);
            if (inserted < extracted) {
                source.insert(what, extracted - inserted, Actionable.MODULATE, actionSource);
            }
            if (inserted <= 0) continue;

            operations -= Math.min(operations,
                    Math.max(1L, inserted / amountPerOperation));
            moved = true;
        }

        return new NormalTransferResult(operations, keysRemaining, moved);
    }

    private record NormalTransferResult(long remainingOperations, int remainingKeys, boolean moved) {
    }

    private static boolean moveToOutput(InternalInventory inventory, int inputSlot) {
        ItemStack stack = inventory.getStackInSlot(inputSlot);
        if (stack.isEmpty()) return false;
        InternalInventory outputs = inventory.getSubInventory(INPUT_SLOTS, INPUT_SLOTS * 2);
        if (!outputs.addItems(stack).isEmpty()) return false;
        inventory.setItemDirect(inputSlot, ItemStack.EMPTY);
        return true;
    }
}
