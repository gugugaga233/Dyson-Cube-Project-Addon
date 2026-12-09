package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.menu.me.crafting.CraftingStatusMenu;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAlephSymbol;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCpuListFlags;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "appeng.client.gui.widgets.CPUSelectionList", remap = false)
public abstract class DysonCPUSelectionListMixin {
    @Shadow @Final
    private CraftingStatusMenu menu;

    @Unique
    private int dcpAddon$rowFlags;

    @ModifyVariable(method = "drawBackgroundLayer", at = @At("STORE"), ordinal = 0)
    private CraftingStatusMenu.CraftingCpuListEntry dcpAddon$readRowFlags(CraftingStatusMenu.CraftingCpuListEntry cpu) {
        dcpAddon$rowFlags = dcpAddon$flags(cpu);
        return cpu;
    }

    @ModifyArg(method = "drawBackgroundLayer", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/widgets/InfoBar;add(Ljava/lang/String;IF)V", ordinal = 1), index = 0)
    private String dcpAddon$displayStorage(String vanilla) {
        return (dcpAddon$rowFlags & DysonCpuListFlags.CRAFTING) != 0 ? DysonAlephSymbol.MARKER : vanilla;
    }

    @ModifyArg(method = "drawBackgroundLayer", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/widgets/InfoBar;add(Ljava/lang/String;IF)V", ordinal = 2), index = 0)
    private String dcpAddon$displayParallelism(String vanilla) {
        return (dcpAddon$rowFlags & DysonCpuListFlags.PARALLEL) != 0 ? DysonAlephSymbol.MARKER : vanilla;
    }

    @Inject(method = "getCpuName", at = @At("RETURN"), cancellable = true)
    private void dcpAddon$identifyCpu(CraftingStatusMenu.CraftingCpuListEntry cpu,
                                    CallbackInfoReturnable<Component> callback) {
        if (dcpAddon$flags(cpu) != 0 && cpu.name() == null) {
            callback.setReturnValue(DysonAlephSymbol.create().copy().append(" ").append(callback.getReturnValue()));
        }
    }

    @Unique
    private int dcpAddon$flags(CraftingStatusMenu.CraftingCpuListEntry cpu) {
        return (Object) menu instanceof DysonCpuListFlags.View view ? view.dcpAddon$getCpuFlags(cpu.serial()) : 0;
    }
}
