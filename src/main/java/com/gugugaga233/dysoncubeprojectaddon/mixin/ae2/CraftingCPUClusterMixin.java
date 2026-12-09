package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import java.util.List;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.blockentity.crafting.CraftingBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCapacity;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAlephSymbol;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPU;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPUStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "appeng.me.cluster.implementations.CraftingCPUCluster", remap = false)
public abstract class CraftingCPUClusterMixin implements DysonCraftingCPU {
    @Unique
    private static final ResourceLocation dcpAddon$craftingUnit =
            ResourceLocation.fromNamespaceAndPath("dysoncubeproject_addon", "dyson_crafting_unit");
    @Unique
    private static final ResourceLocation dcpAddon$parallelUnit =
            ResourceLocation.fromNamespaceAndPath("dysoncubeproject_addon", "dyson_parallel_unit");
    @Unique
    private boolean dcpAddon$hasCraftingUnit;

    @Unique
    private boolean dcpAddon$hasParallelUnit;

    @Shadow
    @Final
    private List<?> blockEntities;

    @Shadow
    private int accelerator;

    @Inject(method = "addBlockEntity", at = @At("TAIL"), remap = false)
    private void dcpAddon$trackCraftingCapacity(CraftingBlockEntity blockEntity, CallbackInfo ci) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock());
        dcpAddon$hasCraftingUnit |= dcpAddon$craftingUnit.equals(blockId);
        dcpAddon$hasParallelUnit |= dcpAddon$parallelUnit.equals(blockId);
        accelerator = DysonCraftingCapacity.reportAcceleratorTotal(accelerator, dcpAddon$hasParallelUnit);
    }

    @Inject(method = "getAvailableStorage", at = @At("RETURN"), cancellable = true, remap = false)
    private void dcpAddon$reportMaximumCraftingCapacity(CallbackInfoReturnable<Long> cir) {
        cir.setReturnValue(DysonCraftingCapacity.reportStorage(cir.getReturnValue(), dcpAddon$hasCraftingUnit));
    }

    @Override
    public DysonCraftingCPUStatus dcpAddon$craftingCPUStatus() {
        boolean crafting = false;
        boolean parallel = false;
        for (Object entity : blockEntities) {
            if (entity instanceof BlockEntity blockEntity) {
                ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock());
                crafting |= dcpAddon$craftingUnit.equals(blockId);
                parallel |= dcpAddon$parallelUnit.equals(blockId);
            }
            if (crafting && parallel) {
                break;
            }
        }
        CraftingCPUCluster cluster = (CraftingCPUCluster) (Object) this;
        boolean enabled = dcpAddon$isBatchEnabled();
        boolean available = enabled && crafting && parallel && !cluster.isDestroyed()
                && cluster.isActive() && cluster.getGrid() != null;
        return new DysonCraftingCPUStatus(crafting, parallel, enabled, available);
    }

    @Unique
    private static boolean dcpAddon$isBatchEnabled() {
        try {
            return DCPConfig.AE_NETWORK_ENABLED.get();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    @Inject(method = "getName", at = @At("RETURN"), cancellable = true, remap = false)
    private void dcpAddon$appendSymbolicCapability(CallbackInfoReturnable<Component> cir) {
        DysonCraftingCPUStatus status = dcpAddon$craftingCPUStatus();
        if (!status.crafting() && !status.parallel()) {
            return;
        }
        Component name = cir.getReturnValue();
        if (name == null) {
            name = Component.translatable("gui.dysoncubeproject_addon.dyson_cpu");
        }
        cir.setReturnValue(Component.empty().append(name).append(DysonAlephSymbol.bracketed()));
    }
}
