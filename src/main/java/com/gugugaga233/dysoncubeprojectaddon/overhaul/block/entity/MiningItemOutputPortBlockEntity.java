package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import java.util.UUID;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;
import sonar.fluxnetworks.api.energy.BigNumber;

public class MiningItemOutputPortBlockEntity extends BlockEntity {
    private static final String AE2_NODE_TAG = "ae2GridNode";
    private final IItemHandler outputHandler = new PortItemHandler();
    private CompoundTag ae2NodeData = new CompoundTag();
    private MiningPortGridBridge ae2GridBridge;
    private final MiningHubLookupCache<CosmicMiningHubBlockEntity> hubCache = new MiningHubLookupCache<>();

    public MiningItemOutputPortBlockEntity(BlockPos pos, BlockState state) {
        super(OverhaulContent.getMiningItemOutputPortBEType(), pos, state);
    }

    public IItemHandler getOutputHandler() {
        return outputHandler;
    }

    public void refreshExternalStorage() {
        invalidateHubCache();
        invalidateCapabilities();
        if (ae2GridBridge != null) ae2GridBridge.refreshStorage();
        if (level != null && !level.isClientSide) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }
    }

    public void setAE2GridBridge(MiningPortGridBridge bridge) {
        if (bridge == null || ae2GridBridge != null) return;
        ae2GridBridge = bridge;
        bridge.load(ae2NodeData.copy());
        if (level != null && !level.isClientSide) bridge.onLoad();
    }

    public MiningPortGridBridge getAE2GridBridge() {
        return ae2GridBridge;
    }

    public Object getAE2GridNodeHost() {
        return ae2GridBridge == null ? null : ae2GridBridge.capability();
    }

    @Override
    public void onLoad() {
        super.onLoad();
        invalidateHubCache();
        if (ae2GridBridge != null) ae2GridBridge.onLoad();
        else AE2GridBridgeLifecycle.initialize(this);
    }

    @Override
    public void onChunkUnloaded() {
        invalidateHubCache();
        if (ae2GridBridge != null) ae2GridBridge.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        invalidateHubCache();
        if (ae2GridBridge != null) ae2GridBridge.setRemoved();
        super.setRemoved();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        invalidateHubCache();
        if (ae2GridBridge != null) ae2GridBridge.clearRemoved();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        CompoundTag savedNode = ae2GridBridge == null ? ae2NodeData.copy() : ae2GridBridge.save();
        if (!savedNode.isEmpty()) tag.put(AE2_NODE_TAG, savedNode);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        ae2NodeData = tag.contains(AE2_NODE_TAG, Tag.TAG_COMPOUND)
                ? tag.getCompound(AE2_NODE_TAG).copy() : new CompoundTag();
        if (ae2GridBridge != null) ae2GridBridge.load(ae2NodeData.copy());
    }

    public boolean isConnected() {
        return findHub() != null;
    }

    public CosmicMiningHubBlockEntity findHubForOwner(UUID ownerUuid) {
        if (level == null) return null;
        return hubCache.get(level.getGameTime(), ownerUuid,
                requestedOwner -> MiningConnectionResolver.findHub(this, requestedOwner));
    }

    private void invalidateHubCache() {
        hubCache.invalidate();
    }

    public String getStoredItemCount() {
        CosmicMiningHubBlockEntity hub = findHub();
        return hub == null ? "0" : display(hub.getStoredItemAmount());
    }

    private static String display(BigNumber amount) {
        return NumberUtils.getCompactBigNumber(amount);
    }

    @Nullable
    public CosmicMiningHubBlockEntity findHub() {
        return findHubForOwner(null);
    }

    @Nullable
    private IItemHandler findHandler() {
        CosmicMiningHubBlockEntity hub = findHub();
        return hub == null ? null : hub.getOutputItems();
    }

    private final class PortItemHandler implements IItemHandler {
        @Override
        public int getSlots() {
            IItemHandler handler = findHandler();
            return handler == null ? 0 : handler.getSlots();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            IItemHandler handler = findHandler();
            return handler == null || slot < 0 || slot >= handler.getSlots()
                    ? ItemStack.EMPTY : handler.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return stack;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            IItemHandler handler = findHandler();
            return handler == null || slot < 0 || slot >= handler.getSlots() || amount <= 0
                    ? ItemStack.EMPTY : handler.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            IItemHandler handler = findHandler();
            return handler == null || slot < 0 || slot >= handler.getSlots() ? 0 : handler.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return false;
        }
    }
}

