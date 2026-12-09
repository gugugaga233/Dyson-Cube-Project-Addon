package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.menu.guisync.GuiSync;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.google.common.collect.ImmutableSet;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCpuListFlags;
import java.util.HashMap;
import java.util.WeakHashMap;
import org.objectweb.asm.Opcodes;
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
public abstract class DysonCraftingStatusMenuMixin implements DysonCpuListFlags.View {
    @Shadow @Final
    private WeakHashMap<ICraftingCPU, Integer> cpuSerialMap;
    @Shadow
    private ImmutableSet<ICraftingCPU> lastCpuSet;

    @Unique @GuiSync(DysonCpuListFlags.SYNC_ID)
    public DysonCpuListFlags dcpAddon$cpuFlags = DysonCpuListFlags.EMPTY;

    @Inject(method = "createCpuList", at = @At("RETURN"))
    private void dcpAddon$updateCpuFlags(CallbackInfoReturnable<CraftingStatusMenu.CraftingCpuList> callback) {
        var flags = new HashMap<Integer, Integer>();
        for (var cpu : lastCpuSet) {
            Integer serial = cpuSerialMap.get(cpu);
            int units = DysonCpuListFlags.forCpu(cpu);
            if (serial != null && units != 0) flags.put(serial, units);
        }
        dcpAddon$cpuFlags = new DysonCpuListFlags(flags);
    }

    @Inject(method = {"broadcastChanges", "m_38946_"}, at = @At(value = "FIELD",
            target = "Lappeng/menu/me/crafting/CraftingStatusMenu;cpuList:Lappeng/menu/me/crafting/CraftingStatusMenu$CraftingCpuList;",
            opcode = Opcodes.PUTFIELD, ordinal = 1, shift = At.Shift.AFTER))
    private void dcpAddon$clearCpuFlags(CallbackInfo callback) {
        dcpAddon$cpuFlags = DysonCpuListFlags.EMPTY;
    }

    @Override
    public int dcpAddon$getCpuFlags(int serial) {
        return dcpAddon$cpuFlags == null ? 0 : dcpAddon$cpuFlags.get(serial);
    }
}
