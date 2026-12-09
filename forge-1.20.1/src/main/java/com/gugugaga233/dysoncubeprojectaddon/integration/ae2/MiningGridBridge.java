package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.networking.IManagedGridNode;
import appeng.api.storage.IStorageMounts;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import appeng.api.util.AECableType;
import appeng.api.networking.ticking.IGridTickable;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningGridBlockEntity;
import java.util.EnumSet;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

final class MiningGridBridge implements MiningGridBlockEntity.GridBridge, IInWorldGridNodeHost,
        IStorageProvider, AE2WirelessGridConnection {
    private final MiningGridBlockEntity owner;
    private final MEStorage storage;
    private final IManagedGridNode node;
    private final AE2WirelessGridLink wirelessLink = new AE2WirelessGridLink();
    private Object scheduled;

    MiningGridBridge(MiningGridBlockEntity owner, MEStorage storage) {
        this.owner = owner;
        this.storage = storage;
        node = GridHelper.createManagedNode(owner, (entity, ignored) -> entity.setChanged())
                .setInWorldNode(true).setExposedOnSides(EnumSet.allOf(Direction.class))
                .setVisualRepresentation(owner.getBlockState().getBlock())
                .setTagName("dyson_mining_node")
                .addService(AE2WirelessGridConnection.class, this)
                .addService(IGridTickable.class, this);
        if (storage != null) node.addService(IStorageProvider.class, this);
    }

    @Override
    public IGridNode getGridNode(Direction direction) {
        return node.getNode();
    }

    @Override
    public AECableType getCableConnectionType(Direction direction) {
        return AE2GridConnectionPolicy.cableType(direction);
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
    public void mountInventories(IStorageMounts mounts) {
        if (storage != null) mounts.mount(storage);
    }

    @Override
    public void scheduleCreation() {
        if (scheduled != null || node.isReady()) return;
        Object ticket = new Object();
        scheduled = ticket;
        GridHelper.onFirstTick(owner, entity -> {
            if (scheduled != ticket) return;
            scheduled = null;
            Level level = entity.getLevel();
            if (level != null && !level.isClientSide && !entity.isRemoved()
                    && level.hasChunkAt(entity.getBlockPos())
                    && level.getBlockEntity(entity.getBlockPos()) == entity) {
                node.create(level, entity.getBlockPos());
            }
        });
    }

    @Override
    public void destroy() {
        scheduled = null;
        wirelessLink.disconnect();
        if (node.isReady()) node.destroy();
    }

    @Override
    public void refreshStorage() {
        node.ifPresent(grid -> grid.getStorageService().invalidateCache());
    }

    @Override
    public void load(CompoundTag tag) {
        if (!node.isReady()) node.loadFromNBT(tag);
    }

    @Override
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        node.saveToNBT(tag);
        return tag;
    }
}
