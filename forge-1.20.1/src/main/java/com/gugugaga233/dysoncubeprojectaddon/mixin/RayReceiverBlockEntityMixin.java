package com.gugugaga233.dysoncubeprojectaddon.mixin;

import com.gugugaga233.dysoncubeprojectaddon.bridge.OriginalRayReceiverBridge;
import com.gugugaga233.dysoncubeprojectaddon.util.RayReceiverEnergy;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.IBigNumberEnergyStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.energy.IEnergyStorage;
import org.mob.dysoncubeproject.block.entity.RayReceiverBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

@Mixin(value = RayReceiverBlockEntity.class, remap = false)
public abstract class RayReceiverBlockEntityMixin implements OriginalRayReceiverBridge {
    @Shadow
    private float currentPitch;

    @Unique
    private static final String DCP_ENERGY_TAG = "dcpAddonRayEnergy";
    @Unique
    private RayReceiverEnergy dcpAddon$energy;

    @Unique
    private RayReceiverEnergy dcpAddon$energy() {
        if (dcpAddon$energy == null) {
            RayReceiverBlockEntity receiver = (RayReceiverBlockEntity) (Object) this;
            dcpAddon$energy = new RayReceiverEnergy(() -> {
                dcpAddon$energy.buffer().save(receiver.getPersistentData(), DCP_ENERGY_TAG);
                receiver.setChanged();
            });
            dcpAddon$energy.buffer().load(receiver.getPersistentData(), DCP_ENERGY_TAG);
        }
        return dcpAddon$energy;
    }

    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true)
    private void dcpAddon$serverTick(Level level, BlockPos pos, BlockState state,
                                     RayReceiverBlockEntity blockEntity, CallbackInfo ci) {
        RayReceiverEnergy energy = dcpAddon$energy();
        energy.collectAndPush(level, pos, blockEntity.getDysonSphereId());
        blockEntity.getEnergyStorageComponent().setEnergyStored(energy.forge.getEnergyStored());

        float targetPitch = level.getTimeOfDay(1.0F) * 360.0F;
        if (targetPitch >= 90.0F && targetPitch <= 270.0F) targetPitch = 270.0F;
        if (this.currentPitch % 360.0F <= targetPitch) {
            this.currentPitch = Math.min((this.currentPitch + 1.0F) % 360.0F, targetPitch);
        } else {
            this.currentPitch = Math.max(this.currentPitch - 1.0F, targetPitch);
        }
        blockEntity.syncObject(this.currentPitch);
        ci.cancel();
    }

    @Override public IBigNumberEnergyStorage dcpAddon$getBigEnergyStorage() { return dcpAddon$energy(); }
    @Override public IFNEnergyStorage dcpAddon$getFluxEnergyStorage() { return dcpAddon$energy().flux; }
    @Override public IEnergyStorage dcpAddon$getForgeEnergyStorage() { return dcpAddon$energy().forge; }
}
