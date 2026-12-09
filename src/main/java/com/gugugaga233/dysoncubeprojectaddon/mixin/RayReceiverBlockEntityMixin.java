package com.gugugaga233.dysoncubeprojectaddon.mixin;

import com.buuz135.dysoncubeproject.block.tile.RayReceiverBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.Config;
import com.gugugaga233.dysoncubeprojectaddon.bridge.OriginalRayReceiverBridge;
import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import com.gugugaga233.dysoncubeprojectaddon.util.RayReceiverEnergySource;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import com.hrznstudio.titanium.block.BasicTileBlock;
import com.hrznstudio.titanium.block.tile.BasicTile;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;
import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

@Mixin(RayReceiverBlockEntity.class)
public abstract class RayReceiverBlockEntityMixin extends BasicTile<RayReceiverBlockEntity>
        implements OriginalRayReceiverBridge {
    @Shadow
    private float currentPitch;

    @Unique
    private final BigNumberEnergyBuffer dcpAddon$bigEnergyBuffer = new BigNumberEnergyBuffer(this::setChanged);
    @Unique
    private final RayReceiverEnergySource dcpAddon$energySource =
            new RayReceiverEnergySource(this.dcpAddon$bigEnergyBuffer, this::dcpAddon$sharedEnergySource);
    @Unique
    private IBigNumberEnergyStorage dcpAddon$bigStorage;
    @Unique
    private IFNEnergyStorage dcpAddon$fluxStorage;
    @Unique
    private IEnergyStorage dcpAddon$forgeStorage;

    protected RayReceiverBlockEntityMixin(BasicTileBlock<RayReceiverBlockEntity> block, BlockEntityType<?> type,
                                           BlockPos pos, BlockState state) {
        super(block, type, pos, state);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        this.dcpAddon$bigEnergyBuffer.save(tag, "dcpAddonBigEnergyBuffer");
    }

    @Override
    public void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        this.dcpAddon$bigEnergyBuffer.load(tag, "dcpAddonBigEnergyBuffer",
                dcpAddon$self().getEnergyStorageComponent().getEnergyStored());
    }

    @Unique
    private RayReceiverBlockEntity dcpAddon$self() {
        return (RayReceiverBlockEntity) (Object) this;
    }

    @Inject(method = "serverTick", at = @At("HEAD"), cancellable = true)
    private void dcpAddon$serverTick(Level level, BlockPos pos, BlockState state,
                                     RayReceiverBlockEntity blockEntity, CallbackInfo ci) {
        dcpAddon$pushEnergy(level, pos);
        blockEntity.getEnergyStorageComponent().setEnergyStored((int) Math.min(
                Integer.MAX_VALUE, this.dcpAddon$bigEnergyBuffer.getEnergyStored().getEnergyStoredLong()));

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

    @Unique
    private void dcpAddon$pushEnergy(Level level, BlockPos pos) {
        this.dcpAddon$energySource.tick(level, pos, Config.RAY_RECEIVER_EXTRACT_POWER);
    }

    @Unique
    private RayReceiverEnergySource.Source dcpAddon$sharedEnergySource() {
        if (level == null || isRemoved() || !level.isDay() || level.isRaining()
                || !level.canSeeSky(worldPosition.above())) return null;
        DysonSphereProgressSavedData data = DysonSphereProgressSavedData.get(level);
        if (data == null) return null;
        String sphereId = dcpAddon$self().getDysonSphereId();
        DysonSphereStructure sphere = data.getSpheres().get(sphereId);
        if (sphere == null) return null;
        return RayReceiverEnergySource.sphereSource("hub/" + sphereId, null, sphere, data::setDirty,
                () -> !isRemoved() && level.isDay() && !level.isRaining()
                        && level.canSeeSky(worldPosition.above())
                        && sphereId.equals(dcpAddon$self().getDysonSphereId())
                        && data.getSpheres().get(sphereId) == sphere);
    }

    @Override
    public IBigNumberEnergyStorage dcpAddon$getBigEnergyStorage() {
        if (this.dcpAddon$bigStorage == null) {
            this.dcpAddon$bigStorage = this.dcpAddon$energySource;
        }
        return this.dcpAddon$bigStorage;
    }

    @Override
    public List<RayReceiverEnergySource.Source> dcpAddon$getOutputSources(Direction side) {
        return side == Direction.DOWN ? this.dcpAddon$energySource.outputSources(this) : List.of();
    }

    @Override
    public IFNEnergyStorage dcpAddon$getFluxEnergyStorage() {
        if (this.dcpAddon$fluxStorage == null) {
            this.dcpAddon$fluxStorage = new IFNEnergyStorage() {
                @Override public long receiveEnergyL(long maximum, boolean simulate) {
                    if (maximum <= 0L) return 0L;
                    return dcpAddon$bigEnergyBuffer.receiveEnergy(BigNumber.valueOf(maximum), simulate)
                            .getEnergyStoredLong();
                }
                @Override public long extractEnergyL(long maximum, boolean simulate) {
                    return dcpAddon$energySource.extractEnergy(BigNumber.valueOf(maximum), simulate)
                            .getEnergyStoredLong();
                }
                @Override public long getEnergyStoredL() {
                    return dcpAddon$energySource.getEnergyStored().getEnergyStoredLong();
                }
                @Override public long getMaxEnergyStoredL() { return Long.MAX_VALUE; }
                @Override public boolean canExtract() { return true; }
                @Override public boolean canReceive() { return true; }
            };
        }
        return this.dcpAddon$fluxStorage;
    }

    @Override
    public IEnergyStorage dcpAddon$getForgeEnergyStorage() {
        if (this.dcpAddon$forgeStorage == null) {
            this.dcpAddon$forgeStorage = new IEnergyStorage() {
                @Override public int receiveEnergy(int maximum, boolean simulate) {
                    if (maximum <= 0) return 0;
                    return (int) dcpAddon$bigEnergyBuffer.receiveEnergy(BigNumber.valueOf(maximum), simulate)
                            .getEnergyStoredLong();
                }
                @Override public int extractEnergy(int maximum, boolean simulate) {
                    long amount = dcpAddon$energySource.extractEnergy(BigNumber.valueOf(maximum), simulate)
                            .getEnergyStoredLong();
                    return (int) Math.min(Integer.MAX_VALUE, amount);
                }
                @Override public int getEnergyStored() {
                    return (int) Math.min(Integer.MAX_VALUE,
                            dcpAddon$energySource.getEnergyStored().getEnergyStoredLong());
                }
                @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
                @Override public boolean canExtract() { return true; }
                @Override public boolean canReceive() { return true; }
            };
        }
        return this.dcpAddon$forgeStorage;
    }
}
