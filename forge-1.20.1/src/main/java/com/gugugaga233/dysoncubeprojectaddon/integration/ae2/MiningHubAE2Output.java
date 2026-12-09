package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;
import appeng.blockentity.storage.DriveBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AE2StorageCellTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings.Kind;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.PlanetaryLightning;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2lt.LightningCapability;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.LongUnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;

final class MiningHubAE2Output {
    private static final String CELL_ID = "dysonOutputCellId";

    private MiningHubAE2Output() {
    }

    static void push(CosmicMiningHubBlockEntity hub) {
        var settings = hub.getAE2ExportSettings();
        if (!settings.hasEnabledRules() || !hub.isActiveHub()) return;
        var target = target(hub);
        if (!AE2WirelessTargetResolver.usable(target)) return;
        IGrid grid = target.grid();
        MEStorage network = grid.getStorageService().getInventory();
        if (network == null) return;
        List<Destination> destinations = destinations(grid);
        IActionSource source = DysonTransferActionSource.wrap(IActionSource.ofMachine(target::node));
        List<DysonStorageCellInventory> cells = destinations.stream()
                .map(Destination::exact).filter(java.util.Objects::nonNull).distinct().toList();
        cells.forEach(DysonStorageCellInventory::beginBatch);
        boolean changed = false;
        try {
            changed |= pushKind(hub, settings, Kind.MINED_ITEM, hub.getAbsoluteMiningInventory(),
                    grid, network, destinations, source);
            changed |= pushKind(hub, settings, Kind.FLUID, hub.getAbsoluteMiningInventory(),
                    grid, network, destinations, source);
            for (var processor : hub.getConnectedProcessingHubs()) {
                if (pushKind(hub, settings, Kind.PROCESSED_ITEM, processor.getProductInventory(),
                        grid, network, destinations, source)) {
                    processor.markExternalOutputChanged();
                    changed = true;
                }
            }
        } catch (RuntimeException failure) {
            hub.getConnectedProcessingHubs().forEach(processor -> processor.markExternalOutputChanged());
            hub.markExternalOutputChanged();
            grid.getStorageService().invalidateCache();
            throw failure;
        } finally {
            RuntimeException finalizationFailure = null;
            for (var cell : cells) {
                try {
                    cell.endBatch();
                } catch (RuntimeException failure) {
                    if (finalizationFailure == null) finalizationFailure = failure;
                    else if (finalizationFailure != failure) finalizationFailure.addSuppressed(failure);
                }
            }
            if (changed || finalizationFailure != null) {
                hub.markExternalOutputChanged();
                grid.getStorageService().invalidateCache();
            }
            if (finalizationFailure != null) throw finalizationFailure;
        }
    }

    private static boolean pushKind(CosmicMiningHubBlockEntity hub, OreProcessingExportSettings settings, Kind kind,
                                    AbsoluteMiningInventory ledger, IGrid grid, MEStorage network,
                                    List<Destination> destinations, IActionSource source) {
        boolean item = kind != Kind.FLUID;
        boolean changed = false;
        for (var entry : settings.rules(kind).entrySet()) {
            if (!entry.getValue().enabled()) continue;
            ResourceLocation id = entry.getKey();
            var tier = kind == Kind.MINED_ITEM ? PlanetaryLightning.Tier.byId(id) : null;
            if (tier != null) {
                changed |= pushLightning(hub, settings, grid, network, destinations, source, tier,
                        entry.getValue().cellTarget());
                continue;
            }
            AEKey key = key(id, item);
            if (key == null) continue;
            AE2StorageCellTarget bound = entry.getValue().cellTarget();
            if (bound != null) {
                Destination destination = destinations.stream()
                        .filter(candidate -> candidate.target().equals(bound) && !bound.identity().isEmpty())
                        .findFirst().orElse(null);
                if (destination == null) continue;
                if (destination.exact() != null) {
                    changed |= pushExact(settings, kind, ledger, id, destination.exact());
                    continue;
                }
                changed |= pushFinite(settings, kind, ledger, id, key, grid, destination.visible(), source);
                continue;
            }

            for (Destination destination : destinations) {
                if (destination.exact() == null) continue;
                if (balance(ledger, id, item).signum() <= 0) break;
                changed |= pushExact(settings, kind, ledger, id, destination.exact());
            }
            changed |= pushFinite(settings, kind, ledger, id, key, grid, network, source);
        }
        return changed;
    }

    private static boolean pushLightning(CosmicMiningHubBlockEntity hub, OreProcessingExportSettings settings,
                                         IGrid grid, MEStorage network, List<Destination> destinations,
                                         IActionSource source, PlanetaryLightning.Tier tier,
                                         AE2StorageCellTarget bound) {
        AEKey key = LightningKeys.get(tier);
        if (key == null) return false;
        MEStorage destination = bound == null ? network : destinations.stream()
                .filter(candidate -> !bound.identity().isEmpty() && candidate.target().equals(bound))
                .map(Destination::visible).findFirst().orElse(null);
        if (destination == null) return false;
        var lightning = hub.lightningInventory();
        long available = MiningPortMEStorage.quote(lightning.stored(tier));
        long offered = settings.quote(tier.id(), Kind.MINED_ITEM, available);
        long moved = lightning.export(tier, offered, (amount, simulate) -> simulate
                ? destination.insert(key, amount, Actionable.SIMULATE, source)
                : StorageHelper.poweredInsert(grid.getEnergyService(), destination, key, amount, source));
        settings.recordTransferred(tier.id(), Kind.MINED_ITEM, moved);
        return moved > 0;
    }

    private static final class LightningKeys {
        private static final class Native {
            static final java.util.Map<PlanetaryLightning.Tier, AEKey> KEYS = load();

            private static java.util.Map<PlanetaryLightning.Tier, AEKey> load() {
                var keys = new java.util.EnumMap<PlanetaryLightning.Tier, AEKey>(PlanetaryLightning.Tier.class);
                try {
                    Class<?> nativeKey = Class.forName("com.moakiee.ae2lt.me.key.LightningKey");
                    for (var tier : PlanetaryLightning.Tier.values()) {
                        if (nativeKey.getField(tier.name()).get(null) instanceof AEKey key
                                && tier.id().equals(key.getId())) keys.put(tier, key);
                    }
                } catch (ReflectiveOperationException | LinkageError failure) {
                    com.mojang.logging.LogUtils.getLogger().warn("Cannot resolve Forge AE2 Lightning Tech keys", failure);
                }
                return java.util.Map.copyOf(keys);
            }
        }

        static AEKey get(PlanetaryLightning.Tier tier) {
            return LightningCapability.available() ? Native.KEYS.get(tier) : null;
        }
    }

    private static boolean pushExact(OreProcessingExportSettings settings, Kind kind,
                                     AbsoluteMiningInventory ledger, ResourceLocation id,
                                     DysonStorageCellInventory destination) {
        boolean item = kind != Kind.FLUID;
        BigNumber request = settings.quoteExact(id, kind, balance(ledger, id, item));
        if (request.signum() <= 0) return false;
        DysonStorageAmount moved = DysonExactNetworkTransfer.transferLedgerEntry(
                ledger, item, destination, id, request);
        if (moved.isZero()) return false;
        settings.recordTransferredExact(id, kind, moved.exactNumber());
        return true;
    }

    private static boolean pushFinite(OreProcessingExportSettings settings, Kind kind,
                                      AbsoluteMiningInventory ledger, ResourceLocation id, AEKey key,
                                      IGrid grid, MEStorage destination, IActionSource source) {
        boolean item = kind != Kind.FLUID;
        long visible = MiningPortMEStorage.quote(balance(ledger, id, item));
        long offered = settings.quote(id, kind, visible);
        if (offered <= 0) return false;
        long simulated = destination.insert(key, offered, Actionable.SIMULATE, source);
        long moved = transferFinite(ledger, id, item, Math.min(offered, simulated),
                amount -> StorageHelper.poweredInsert(grid.getEnergyService(), destination, key, amount, source));
        settings.recordTransferred(id, kind, moved);
        return moved > 0;
    }

    static long transferFinite(AbsoluteMiningInventory ledger, ResourceLocation id, boolean item,
                               long offered, LongUnaryOperator insert) {
        if (offered <= 0) return 0;
        long reserved = item ? ledger.extractItem(id, offered, false) : ledger.extractFluid(id, offered, false);
        if (reserved <= 0) return 0;
        long accepted = Math.max(0L, Math.min(reserved, insert.applyAsLong(reserved)));
        if (accepted < reserved && !ledger.restoreMeasured(id, item, BigNumber.valueOf(reserved - accepted))) {
            throw new IllegalStateException("Cannot restore ME export remainder for " + id);
        }
        return accepted;
    }

    private static BigNumber balance(AbsoluteMiningInventory ledger, ResourceLocation id, boolean item) {
        return item ? ledger.getItemAmount(id) : ledger.getFluidAmount(id);
    }

    private static AEKey key(ResourceLocation id, boolean item) {
        if (item) return BuiltInRegistries.ITEM.containsKey(id) ? AEItemKey.of(BuiltInRegistries.ITEM.get(id)) : null;
        var fluid = BuiltInRegistries.FLUID.get(id);
        return fluid == Fluids.EMPTY ? null : AEFluidKey.of(fluid);
    }

    static List<AE2StorageCellTarget> options(CosmicMiningHubBlockEntity hub) {
        var selected = target(hub);
        return !AE2WirelessTargetResolver.usable(selected) ? List.of()
                : destinations(selected.grid()).stream().map(Destination::target).toList();
    }

    static AE2StorageCellTarget bind(CosmicMiningHubBlockEntity hub, AE2StorageCellTarget requested) {
        var selected = target(hub);
        if (!AE2WirelessTargetResolver.usable(selected)) return null;
        for (var destination : destinations(selected.grid())) {
            if (!destination.target().equals(requested)) continue;
            if (!requested.identity().isEmpty()) return requested;
            UUID identity = UUID.randomUUID();
            destination.stack().getOrCreateTag().putUUID(CELL_ID, identity);
            destination.drive().setChanged();
            return new AE2StorageCellTarget(requested.dimension(), requested.position(), requested.slot(),
                    requested.itemId(), identity.toString());
        }
        return null;
    }

    static List<Destination> destinations(IGrid grid) {
        List<Destination> result = new ArrayList<>();
        for (DriveBlockEntity drive : grid.getActiveMachines(DriveBlockEntity.class)) {
            if (!drive.isPowered() || drive.isRemoved() || !(drive.getLevel() instanceof ServerLevel level)) continue;
            for (int slot = 0; slot < drive.getCellCount(); slot++) {
                MEStorage visible = drive.getCellInventory(slot);
                ItemStack stack = drive.getInternalInventory().getStackInSlot(slot);
                if (visible == null || stack.isEmpty()) continue;
                var storage = drive.getOriginalCellInventory(slot);
                DysonStorageCellInventory exact = storage instanceof DysonStorageCellInventory cell ? cell : null;
                String identity = stack.hasTag() && stack.getTag().hasUUID(CELL_ID)
                        ? stack.getTag().getUUID(CELL_ID).toString() : "";
                var target = new AE2StorageCellTarget(level.dimension().location().toString(),
                        drive.getBlockPos().asLong(), slot, BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
                        identity);
                result.add(new Destination(target, drive, stack, visible, exact));
            }
        }
        result.sort(Comparator.comparingInt((Destination destination) -> destination.drive().getPriority()).reversed()
                .thenComparingLong(destination -> destination.target().position())
                .thenComparingInt(destination -> destination.target().slot()));
        return result;
    }

    static boolean connected(CosmicMiningHubBlockEntity hub) {
        return target(hub) != null;
    }

    private static AE2WirelessTargetResolver.Target target(CosmicMiningHubBlockEntity hub) {
        if (!(hub.getLevel() instanceof ServerLevel level)) return null;
        BlockPos origin = hub.getBlockPos();
        var settings = hub.getAE2ExportSettings();
        if (settings.hasTarget()) {
            if (!level.dimension().location().toString().equals(settings.targetDimension())) return null;
            return AE2WirelessTargetResolver.inspect(level, BlockPos.of(settings.targetPosition()));
        }
        var direct = AE2WirelessTargetResolver.inspect(level, origin);
        if (direct != null && AE2GridConnectionPolicy.networkConnections(direct.node()).wired()) {
            return AE2WirelessTargetResolver.resolveNetwork(level, origin);
        }
        for (Direction direction : Direction.values()) {
            BlockPos pos = origin.relative(direction);
            if (!level.hasChunkAt(pos)) continue;
            var neighbor = level.getBlockEntity(pos);
            boolean ownItemPort = neighbor instanceof MiningItemOutputPortBlockEntity port && port.findHub() == hub;
            boolean ownFluidPort = neighbor instanceof MiningFluidOutputPortBlockEntity port && port.findHub() == hub;
            if (!ownItemPort && !ownFluidPort) continue;
            var adjacent = AE2WirelessTargetResolver.inspect(level, pos);
            if (adjacent != null && AE2GridConnectionPolicy.networkConnections(adjacent.node()).wired()) {
                return AE2WirelessTargetResolver.resolveNetwork(level, pos);
            }
        }
        return AE2WirelessTargetResolver.resolveNetwork(level, origin);
    }

    record Destination(AE2StorageCellTarget target, DriveBlockEntity drive, ItemStack stack,
                               MEStorage visible, DysonStorageCellInventory exact) {
    }
}
