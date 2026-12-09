package com.gugugaga233.dysoncubeprojectaddon;

import com.gugugaga233.dysoncubeprojectaddon.block.tile.RayReceiverBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BigNumberEnergyOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.DysonHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.LaserEnergyInputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.IItemHandler;
import sonar.fluxnetworks.api.FluxCapabilities;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

/**
 * Forge 1.20.1 capability bridge for addon block entities.
 *
 * <p>The exact BigNumber capability is exposed first by consumers, followed by
 * Flux long energy and finally Forge's int energy. Every optional is invalidated
 * with the owning block entity so a dynamic output port never leaves a stale
 * capability handle behind.</p>
 */
public final class DCPForgeCapabilities {
    private static final ResourceLocation ID =
            new ResourceLocation(DysonCubeProject.MODID, "block_entity_capabilities");

    private DCPForgeCapabilities() {
    }

    public static void attach(AttachCapabilitiesEvent<BlockEntity> event) {
        BlockEntity blockEntity = event.getObject();
        Provider provider = null;
        if (blockEntity instanceof RayReceiverBlockEntity receiver) {
            provider = new Provider(receiver::getBigEnergyStorage, receiver::getFluxEnergyStorage,
                    receiver::getForgeEnergyStorage, null, null);
        } else if (blockEntity instanceof com.gugugaga233.dysoncubeprojectaddon.bridge.OriginalRayReceiverBridge receiver) {
            provider = new Provider(receiver::dcpAddon$getBigEnergyStorage, receiver::dcpAddon$getFluxEnergyStorage,
                    receiver::dcpAddon$getForgeEnergyStorage, null, null);
        } else if (blockEntity instanceof DysonHubBlockEntity hub) {
            provider = new Provider(hub::getBigEnergyStorage, hub::getFluxEnergyStorage,
                    hub::getForgeEnergyStorage, null, null);
        } else if (blockEntity instanceof CosmicMiningHubBlockEntity hub) {
            provider = new Provider(hub::getBigEnergyStorage, hub::getFluxEnergyStorage,
                    hub::getForgeEnergyStorage, hub::getOutputItems, hub::getOutputFluids);
        } else if (blockEntity instanceof BigNumberEnergyOutputPortBlockEntity port) {
            provider = new Provider(port::getBigEnergyStorage, port::getFluxEnergyStorage,
                    port::getForgeEnergyStorage, null, null);
        } else if (blockEntity instanceof LaserEnergyInputPortBlockEntity port) {
            provider = new Provider(port::getBigEnergyStorage, port::getFluxEnergyStorage,
                    port::getForgeEnergyStorage, null, null);
        } else if (blockEntity instanceof MiningItemOutputPortBlockEntity port) {
            provider = new Provider(null, null, null, port::getOutputHandler, null);
        } else if (blockEntity instanceof MiningFluidOutputPortBlockEntity port) {
            provider = new Provider(null, null, null, null, port::getOutputHandler);
        } else if (blockEntity instanceof OreProcessingHubBlockEntity hub) {
            provider = new Provider(null, null, null, hub::getOutputHandler, null);
        } else if (blockEntity instanceof com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalHubBlockEntity hub) {
            provider = new Provider(hub::getBigEnergyStorage, hub::getFluxEnergyStorage,
                    hub::getForgeEnergyStorage, hub::getOutputHandler, null);
        }
        if (provider != null) {
            event.addCapability(ID, provider);
            Provider attached = provider;
            event.addListener(attached::invalidate);
        }
    }

    private static final class Provider implements ICapabilityProvider {
        private final LazyOptional<IBigNumberEnergyStorage> bigNumber;
        private final LazyOptional<IFNEnergyStorage> flux;
        private final LazyOptional<IEnergyStorage> forgeEnergy;
        private final LazyOptional<IItemHandler> items;
        private final LazyOptional<IFluidHandler> fluids;

        private Provider(Supplier<IBigNumberEnergyStorage> bigNumber, Supplier<IFNEnergyStorage> flux,
                         Supplier<IEnergyStorage> forgeEnergy, Supplier<IItemHandler> items,
                         Supplier<IFluidHandler> fluids) {
            this.bigNumber = optional(bigNumber);
            this.flux = optional(flux);
            this.forgeEnergy = optional(forgeEnergy);
            this.items = optional(items);
            this.fluids = optional(fluids);
        }

        private static <T> LazyOptional<T> optional(Supplier<T> value) {
            return value == null ? LazyOptional.empty() : LazyOptional.of(value::get);
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            if (capability == com.gugugaga233.dysoncubeprojectaddon.DCPFluxCapabilities.BIG_NUMBER_ENERGY) return bigNumber.cast();
            if (capability == FluxCapabilities.FN_ENERGY_STORAGE) return flux.cast();
            if (capability == ForgeCapabilities.ENERGY) return forgeEnergy.cast();
            if (capability == ForgeCapabilities.ITEM_HANDLER) return items.cast();
            if (capability == ForgeCapabilities.FLUID_HANDLER) return fluids.cast();
            return LazyOptional.empty();
        }

        private void invalidate() {
            bigNumber.invalidate();
            flux.invalidate();
            forgeEnergy.invalidate();
            items.invalidate();
            fluids.invalidate();
        }
    }
}
