package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.menu.guisync.GuiSync;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.google.common.collect.ImmutableSet;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPU;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPUListStatus;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPUStatus;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPUStatusMenu;
import java.util.HashMap;
import java.util.WeakHashMap;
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
@Mixin(targets = "appeng.menu.me.crafting.CraftingStatusMenu", remap = false)
public abstract class DysonCraftingStatusMenuMixin implements DysonCraftingCPUStatusMenu {
    @Shadow
    @Final
    private WeakHashMap<ICraftingCPU, Integer> cpuSerialMap;
    @Shadow
    private ImmutableSet<ICraftingCPU> lastCpuSet;
    @Shadow
    public CraftingStatusMenu.CraftingCpuList cpuList;

    @Unique
    @GuiSync(DysonCraftingCPUListStatus.SYNC_ID)
    public DysonCraftingCPUListStatus dcpAddon$cpuStatus = DysonCraftingCPUListStatus.EMPTY;

    @Inject(method = "createCpuList", at = @At("RETURN"), remap = false)
    private void dcpAddon$syncDysonUnits(
            CallbackInfoReturnable<CraftingStatusMenu.CraftingCpuList> cir) {
        var statuses = new HashMap<Integer, DysonCraftingCPUStatus>();
        for (ICraftingCPU cpu : lastCpuSet) {
            if (cpu instanceof DysonCraftingCPU dyson) {
                Integer serial = cpuSerialMap.get(cpu);
                DysonCraftingCPUStatus status = dyson.dcpAddon$craftingCPUStatus();
                if (serial != null && (status.crafting() || status.parallel())) {
                    statuses.put(serial, status);
                }
            }
        }
        dcpAddon$cpuStatus = new DysonCraftingCPUListStatus(statuses);
    }

    @Inject(method = "broadcastChanges", at = @At(value = "INVOKE",
            target = "Lappeng/menu/me/crafting/CraftingCPUMenu;broadcastChanges()V"), remap = false)
    private void dcpAddon$clearDisconnectedUnits(CallbackInfo ci) {
        if (cpuList.cpus().isEmpty()) {
            dcpAddon$cpuStatus = DysonCraftingCPUListStatus.EMPTY;
        }
    }

    @Override
    public DysonCraftingCPUStatus dcpAddon$craftingCPUStatus(int serial) {
        return dcpAddon$cpuStatus == null ? DysonCraftingCPUStatus.NONE : dcpAddon$cpuStatus.get(serial);
    }
}
