package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.implementations.blockentities.IChestOrDrive;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.menu.me.common.MEStorageMenu;
import appeng.parts.storagebus.StorageBusPart;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundAE2ExactAmountsPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import sonar.fluxnetworks.api.energy.BigNumber;

public final class AE2ExactAmountSync {
    private static final TimedGridSnapshotCache<IGrid, Snapshot> GRID_SNAPSHOTS =
            new TimedGridSnapshotCache<>(10L);

    private AE2ExactAmountSync() {
    }

    public static String synchronize(MEStorageMenu menu, String previousSignature) {
        if (!(menu instanceof DysonAETerminalMenu)
                || !(menu.getPlayer() instanceof ServerPlayer player)
                || player.containerMenu != menu) return previousSignature;
        IGridNode terminalNode = menu.getGridNode();
        IGrid grid = terminalNode == null || !menu.getLinkStatus().connected()
                ? null : terminalNode.getGrid();
        Snapshot snapshot = grid == null
                ? createSnapshot(Map.of())
                : GRID_SNAPSHOTS.get(grid, player.serverLevel().getGameTime(),
                        () -> collectSnapshot(grid));
        if (snapshot.signature().equals(previousSignature)) return previousSignature;
        DysonCubeProject.NETWORK.sendTo(
                new ClientboundAE2ExactAmountsPacket(menu.containerId, snapshot.payload().copy()), player);
        return snapshot.signature();
    }

    private static Snapshot collectSnapshot(IGrid grid) {
        if (!(grid.getStorageService().getInventory() instanceof AE2ExactAmountStorageView view)) {
            return createSnapshot(Map.of());
        }
        List<MEStorage> mounted = view.dcpAddon$amountStorages();
        Map<MEStorage, ExactSource> sources = new IdentityHashMap<>();
        for (IGridNode node : grid.getNodes()) {
            if (!node.isActive() || node.getGrid() != grid
                    || !(node.getOwner() instanceof IChestOrDrive drive)) continue;
            for (int slot = 0; slot < drive.getCellCount(); slot++) {
                MEStorage visible = drive.getCellInventory(slot);
                if (visible != null
                        && drive.getOriginalCellInventory(slot) instanceof DysonStorageCellInventory cell) {
                    sources.put(visible, cellSource(cell));
                }
            }
        }
        for (StorageBusPart bus : grid.getActiveMachines(StorageBusPart.class)) {
            BlockEntity busBlock = bus.getBlockEntity();
            if (busBlock == null || bus.getSide() == null || busBlock.getLevel() == null) continue;
            BlockEntity target = busBlock.getLevel().getBlockEntity(
                    busBlock.getBlockPos().relative(bus.getSide()));
            if (target instanceof MiningItemOutputPortBlockEntity port) {
                CosmicMiningHubBlockEntity hub = port.findHub();
                if (hub != null) {
                    registerBusSource(sources, bus, hub, "item",
                            hub.getAbsoluteMiningInventory().itemEntries());
                }
            } else if (target instanceof MiningFluidOutputPortBlockEntity port) {
                CosmicMiningHubBlockEntity hub = port.findHub();
                if (hub != null) {
                    registerBusSource(sources, bus, hub, "fluid",
                            hub.getAbsoluteMiningInventory().fluidEntries());
                }
            } else if (target instanceof OreProcessingHubBlockEntity hub) {
                registerBusSource(sources, bus, hub, "item", hub.getProductInventory().itemEntries());
            }
        }
        return createSnapshot(collectMountedAmounts(mounted, sources));
    }

    private static void registerBusSource(Map<MEStorage, ExactSource> sources, StorageBusPart bus,
                                          Object identity, String kind,
                                          Iterable<AbsoluteMiningInventory.ExactEntry> entries) {
        Map<ExactKey, BigNumber> amounts = new HashMap<>();
        addEntries(amounts, kind, entries);
        ExactSource source = new ExactSource(identity, amounts);
        bus.mountInventories((storage, priority) -> sources.put(storage, source));
    }

    private static ExactSource cellSource(DysonStorageCellInventory cell) {
        Map<ExactKey, BigNumber> amounts = new HashMap<>();
        for (DysonStorageCellInventory.ExactEntry entry : cell.exactEntries()) {
            addEntry(amounts, DysonStorageKeyResolver.amountKind(entry.id(), cell.kind().id()),
                    entry.id().toString(), entry.amount());
        }
        return new ExactSource(cell, amounts);
    }

    static Map<ExactKey, BigNumber> collectMountedAmounts(
            List<MEStorage> mounted, Map<MEStorage, ExactSource> sources) {
        Map<ExactKey, BigNumber> totals = new HashMap<>();
        Set<ExactKey> exactKeys = new HashSet<>();
        Map<Object, Set<ExactKey>> counted = new IdentityHashMap<>();
        Set<MEStorage> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (MEStorage storage : mounted) {
            if (!seen.add(storage)) continue;
            ExactSource source = sources.get(storage);
            if (source == null && storage instanceof DysonStorageCellInventory cell) {
                source = cellSource(cell);
            }
            KeyCounter visible = new KeyCounter();
            storage.getAvailableStacks(visible);
            for (var entry : visible) {
                ExactKey key = key(entry.getKey());
                if (key == null || entry.getLongValue() <= 0) continue;
                BigNumber exact = source == null ? null : source.amounts().get(key);
                if (exact != null && exact.signum() > 0) {
                    exactKeys.add(key);
                    if (!counted.computeIfAbsent(source.identity(), ignored -> new HashSet<>()).add(key)) {
                        continue;
                    }
                }
                addEntry(totals, key.kind(), key.id(), exact == null
                        ? BigNumber.valueOf(entry.getLongValue()) : exact);
            }
        }
        totals.keySet().retainAll(exactKeys);
        return totals;
    }

    static ExactKey key(AEKey key) {
        String kind = DysonStorageKeyResolver.amountKind(key);
        return kind == null ? null : new ExactKey(kind, DysonStorageKeyResolver.amountId(key).toString());
    }

    static Snapshot createSnapshot(Map<ExactKey, BigNumber> totals) {
        String signature = signature(totals);
        ListTag entries = new ListTag();
        totals.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    CompoundTag tag = new CompoundTag();
                    tag.putString("kind", entry.getKey().kind());
                    tag.putString("id", entry.getKey().id());
                    int amountPerUnit = entry.getKey().kind().equals("fluid") ? 1000 : 1;
                    String exact = AE2ExactAmountDisplay.formatExpanded(entry.getValue(), amountPerUnit)
                            + (amountPerUnit == 1000 ? " B" : "");
                    String compact = AE2ExactAmountDisplay.format(entry.getValue(), amountPerUnit, 3);
                    tag.putString("exact", exact);
                    tag.putString("compact", compact);
                    tag.putString("storage", entry.getValue().toCalculationString());
                    entries.add(tag);
                });
        CompoundTag payload = new CompoundTag();
        payload.put("entries", entries);
        return new Snapshot(signature, payload);
    }

    static void addEntries(Map<ExactKey, BigNumber> totals,
                           String kind,
                           Iterable<AbsoluteMiningInventory.ExactEntry> entries) {
        for (AbsoluteMiningInventory.ExactEntry entry : entries) {
            addEntry(totals, DysonStorageKeyResolver.amountKind(entry.id(), kind),
                    entry.id().toString(), entry.amount());
        }
    }

    private static void addEntry(Map<ExactKey, BigNumber> totals,
                                 String kind,
                                 String id,
                                 BigNumber amount) {
        ExactKey key = new ExactKey(kind, id);
        totals.computeIfAbsent(key, ignored -> new BigNumber(0)).add(amount.deepCopy());
    }

    private static String signature(Map<ExactKey, BigNumber> totals) {
        StringBuilder result = new StringBuilder();
        totals.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> result
                .append(entry.getKey().kind()).append(':').append(entry.getKey().id()).append('=')
                .append(entry.getValue().toCalculationString()).append(';'));
        return result.toString();
    }

    record ExactKey(String kind, String id) implements Comparable<ExactKey> {
        @Override
        public int compareTo(ExactKey other) {
            int byKind = kind.compareTo(other.kind);
            return byKind != 0 ? byKind : id.compareTo(other.id);
        }
    }

    record ExactSource(Object identity, Map<ExactKey, BigNumber> amounts) {
    }

    record Snapshot(String signature, CompoundTag payload) {
    }
}

