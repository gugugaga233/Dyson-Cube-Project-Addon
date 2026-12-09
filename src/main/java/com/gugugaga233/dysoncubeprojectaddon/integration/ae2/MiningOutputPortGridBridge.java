package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.storage.IStorageMounts;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import appeng.api.util.AECableType;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningPortGridBridge;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

final class MiningOutputPortGridBridge implements MiningPortGridBridge, IInWorldGridNodeHost,
        IStorageProvider, AE2WirelessGridConnection {
    private static final IGridNodeListener<BlockEntity> NODE_LISTENER =
            (owner, ignored) -> owner.setChanged();

    private final BlockEntity owner;
    private final MEStorage storage;
    private final IManagedGridNode node;
    private final AE2NodeCreationSchedule creationSchedule = new AE2NodeCreationSchedule();
    private final AE2WirelessGridLink wirelessLink = new AE2WirelessGridLink();

    MiningOutputPortGridBridge(BlockEntity owner, MEStorage storage,
                               net.minecraft.world.level.ItemLike visualRepresentation) {
        this.owner = owner;
        this.storage = storage;
        this.node = GridHelper.createManagedNode(owner, NODE_LISTENER)
                .setInWorldNode(true)
                .setVisualRepresentation(visualRepresentation)
                .setTagName("mining_output_port")
                .setExposedOnSides(AE2GridConnectionPolicy.exposedSides())
                .addService(AE2WirelessGridConnection.class, this)
                .addService(IGridTickable.class, this)
                .addService(IStorageProvider.class, this);
    }

    @Override
    public Object capability() {
        return this;
    }

    MEStorage storage() {
        return storage;
    }

    @Override
    public IGridNode getGridNode(@Nullable Direction direction) {
        return node.getNode();
    }

    @Override
    public boolean connectWireless(IGridNode target) {
        return wirelessLink.connect(node.getNode(), target);
    }

    @Override
    public boolean hasWirelessConnection() {
        return wirelessLink.isConnected(node.getNode());
    }

    @Override
    public void disconnectWireless() {
        wirelessLink.disconnect();
    }

    @Override
    public AECableType getCableConnectionType(Direction direction) {
        return AE2GridConnectionPolicy.cableType(direction);
    }

    @Override
    public void mountInventories(IStorageMounts mounts) {
        mounts.mount(storage);
    }

    @Override
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        node.saveToNBT(tag);
        return tag;
    }

    @Override
    public void load(CompoundTag tag) {
        node.loadFromNBT(tag);
    }

    @Override
    public void onLoad() {
        Level level = owner.getLevel();
        if (level == null || level.isClientSide) return;
        Object ticket = creationSchedule.schedule();
        if (ticket == null) return;
        GridHelper.onFirstTick(owner, blockEntity -> {
            if (!creationSchedule.isCurrent(ticket)) return;
            Level currentLevel = blockEntity.getLevel();
            if (blockEntity != owner || blockEntity.isRemoved()
                    || currentLevel == null || currentLevel.isClientSide) {
                creationSchedule.cancel(ticket);
                return;
            }
            node.create(currentLevel, blockEntity.getBlockPos());
        });
    }

    @Override
    public void onChunkUnloaded() {
        creationSchedule.cancel();
        wirelessLink.disconnect();
        node.destroy();
    }

    @Override
    public void setRemoved() {
        creationSchedule.cancel();
        wirelessLink.disconnect();
        node.destroy();
    }

    @Override
    public void clearRemoved() {
        onLoad();
    }

    @Override
    public void refreshStorage() {
        IStorageProvider.requestUpdate(node);
    }
}
