package com.gugugaga233.dysoncubeprojectaddon.bridge;

import com.buuz135.dysoncubeproject.block.tile.MultiblockStructureBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.util.RayReceiverEnergySource;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

public interface OriginalRayReceiverBridge {
    @Nullable
    static OriginalRayReceiverBridge find(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        BlockEntity adjacent = level.getBlockEntity(pos);
        return resolve(adjacent instanceof OriginalRayReceiverBridge receiver ? receiver : null,
                adjacent instanceof MultiblockStructureBlockEntity part ? part.getControllerPos() : null,
                controllerPos -> level.hasChunkAt(controllerPos)
                        && level.getBlockEntity(controllerPos) instanceof OriginalRayReceiverBridge receiver
                        ? receiver : null);
    }

    @Nullable
    static OriginalRayReceiverBridge resolve(@Nullable OriginalRayReceiverBridge adjacent,
                                             @Nullable BlockPos controllerPos,
                                             Function<BlockPos, OriginalRayReceiverBridge> controllerLookup) {
        return adjacent != null ? adjacent : controllerPos == null ? null : controllerLookup.apply(controllerPos);
    }

    @Nullable
    default IBigNumberEnergyStorage dcpAddon$getOutputStorage(Direction side) {
        if (side != Direction.DOWN) return null;
        IBigNumberEnergyStorage storage = dcpAddon$getBigEnergyStorage();
        return storage != null && storage.canExtract() ? storage : null;
    }

    default List<RayReceiverEnergySource.Source> dcpAddon$getOutputSources(Direction side) {
        IBigNumberEnergyStorage storage = dcpAddon$getOutputStorage(side);
        return storage == null ? List.of()
                : List.of(new RayReceiverEnergySource.Source(this, storage, null));
    }

    IBigNumberEnergyStorage dcpAddon$getBigEnergyStorage();

    IFNEnergyStorage dcpAddon$getFluxEnergyStorage();

    IEnergyStorage dcpAddon$getForgeEnergyStorage();
}
