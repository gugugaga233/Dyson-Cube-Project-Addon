package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Account;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Kind;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Snapshot;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Source;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Receipt;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import sonar.fluxnetworks.api.energy.BigNumber;

final class OreProcessingHubEnergySources {
    private OreProcessingHubEnergySources() {
    }

    static List<Snapshot> capture(CosmicMiningHubBlockEntity hub) {
        List<Snapshot> sources = new ArrayList<>();
        Level level = hub.getLevel();
        if (level == null || level.isClientSide) return List.of();
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.getExisting(level);
        String sphereId = hub.previewProcessingEnergySphereId();
        UUID account = data == null ? null : data.processingEnergyAccountId(sphereId);
        if (account != null) {
            sources.add(new Snapshot(new Source(Kind.SPHERE, Level.OVERWORLD.location(), 0, sphereId, account),
                    CraftingQuantity.from(data.getStoredEnergy(sphereId))));
        }
        account = hub.localProcessingEnergyAccountId();
        if (account != null) {
            sources.add(new Snapshot(new Source(Kind.HUB, level.dimension().location(), hub.getBlockPos().asLong(), "", account),
                    CraftingQuantity.from(hub.getLocalUpgradeEnergy())));
        }
        for (Direction direction : Direction.values()) {
            BlockPos position = hub.getBlockPos().relative(direction);
            if (!level.hasChunkAt(position) || !(level.getBlockEntity(position) instanceof LaserEnergyInputPortBlockEntity port)
                    || port.isRemoved() || port.getLevel() != level) continue;
            account = port.processingEnergyAccountId();
            if (account != null) {
                sources.add(new Snapshot(new Source(Kind.PORT, level.dimension().location(), position.asLong(), "", account),
                        CraftingQuantity.from(port.getStoredEnergy())));
            }
        }
        return List.copyOf(sources);
    }

    static Account resolve(CosmicMiningHubBlockEntity hub, Source source) {
        Level level = hub.getLevel();
        if (level == null || level.isClientSide || hub.isRemoved()) return null;
        if (source.kind() == Kind.SPHERE) {
            DysonSphereProgressSavedData data = DysonSphereProgressSavedData.getExisting(level);
            if (data == null || !source.account().equals(data.processingEnergyAccountId(source.sphere()))) return null;
            return account(transaction -> data.processingEnergyReceipt(source.sphere(), source.account(), transaction),
                    (transaction, amount, action) -> data.applyProcessingEnergy(source.sphere(), source.account(), transaction, amount, action),
                    (transaction, protect) -> data.retainProcessingEnergy(source.sphere(), source.account(), transaction, protect));
        }
        if (!level.dimension().location().equals(source.dimension())) return null;
        BlockPos position = BlockPos.of(source.position());
        if (!level.hasChunkAt(position)) return null;
        if (source.kind() == Kind.HUB) {
            if (!position.equals(hub.getBlockPos()) || level.getBlockEntity(position) != hub
                    || !source.account().equals(hub.localProcessingEnergyAccountId())) return null;
            return account(transaction -> hub.localProcessingEnergyReceipt(source.account(), transaction),
                    (transaction, amount, action) -> hub.applyLocalProcessingEnergy(source.account(), transaction, amount, action),
                    (transaction, protect) -> hub.retainLocalProcessingEnergy(source.account(), transaction, protect));
        }
        if (hub.getBlockPos().distManhattan(position) != 1
                || !(level.getBlockEntity(position) instanceof LaserEnergyInputPortBlockEntity port)
                || port.isRemoved() || port.getLevel() != level
                || !source.account().equals(port.processingEnergyAccountId())) return null;
        return account(transaction -> port.processingEnergyReceipt(source.account(), transaction),
                (transaction, amount, action) -> port.applyProcessingEnergy(source.account(), transaction, amount, action),
                (transaction, protect) -> port.retainProcessingEnergy(source.account(), transaction, protect));
    }

    private static Account account(Function<UUID, Receipt> receipts, Apply apply, BiPredicate<UUID, Boolean> retain) {
        return new Account() {
            @Override public Receipt receipt(UUID transaction) { return receipts.apply(transaction); }
            @Override public boolean apply(UUID transaction, BigNumber amount, Action action) {
                return apply.apply(transaction, amount, action);
            }
            @Override public boolean protect(UUID transaction) { return retain.test(transaction, true); }
            @Override public boolean release(UUID transaction) { return retain.test(transaction, false); }
        };
    }

    @FunctionalInterface
    private interface Apply { boolean apply(UUID transaction, BigNumber amount, Action action); }
}
