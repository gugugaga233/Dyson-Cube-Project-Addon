package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.client.gui.widgets.InfoBar;
import appeng.menu.me.crafting.CraftingStatusMenu;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPUDisplay;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPUStatus;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPUStatusMenu;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "appeng.client.gui.widgets.CPUSelectionList", priority = 1000, remap = false)
public abstract class DysonCPUSelectionListMixin {
    @Shadow
    @Final
    private CraftingStatusMenu menu;

    @Inject(method = "formatStorage", at = @At("RETURN"), cancellable = true, remap = false)
    private void dcpAddon$showSymbolicStorage(
            CraftingStatusMenu.CraftingCpuListEntry cpu,
            CallbackInfoReturnable<String> cir) {
        cir.setReturnValue(DysonCraftingCPUDisplay.storageText(dcpAddon$status(cpu), cir.getReturnValue()));
    }

    @ModifyExpressionValue(
            method = "drawBackgroundLayer",
            at = @At(value = "INVOKE", target = "Ljava/lang/String;valueOf(I)Ljava/lang/String;"),
            remap = false)
    private String dcpAddon$showSymbolicParallelism(
            String displayedValue,
            @Local CraftingStatusMenu.CraftingCpuListEntry cpu) {
        return DysonCraftingCPUDisplay.parallelismText(dcpAddon$status(cpu), displayedValue);
    }

    @WrapOperation(
            method = "drawBackgroundLayer",
            at = @At(value = "INVOKE",
                    target = "Lappeng/client/gui/widgets/InfoBar;add(Ljava/lang/String;IFII)V",
                    ordinal = 1),
            remap = false)
    private void dcpAddon$preserveSymbolicStorageMetric(
            InfoBar bar, String displayedValue, int color, float scale, int x, int y,
            Operation<Void> original, @Local CraftingStatusMenu.CraftingCpuListEntry cpu) {
        DysonCraftingCPUDisplay.withSymbolicMetric(
                (DysonCraftingCPUDisplay.MetricTarget) bar, dcpAddon$status(cpu).crafting(),
                () -> original.call(bar, displayedValue, color, scale, x, y));
    }

    @WrapOperation(
            method = "drawBackgroundLayer",
            at = @At(value = "INVOKE",
                    target = "Lappeng/client/gui/widgets/InfoBar;add(Ljava/lang/String;IFII)V",
                    ordinal = 2),
            remap = false)
    private void dcpAddon$preserveSymbolicParallelismMetric(
            InfoBar bar, String displayedValue, int color, float scale, int x, int y,
            Operation<Void> original, @Local CraftingStatusMenu.CraftingCpuListEntry cpu) {
        DysonCraftingCPUDisplay.withSymbolicMetric(
                (DysonCraftingCPUDisplay.MetricTarget) bar, dcpAddon$status(cpu).parallel(),
                () -> original.call(bar, displayedValue, color, scale, x, y));
    }

    @ModifyArg(
            method = "getTooltip",
            at = @At(value = "INVOKE", target = "Lappeng/client/gui/Tooltip;<init>(Ljava/util/List;)V"),
            index = 0,
            remap = false)
    private List<Component> dcpAddon$showSymbolicTooltip(List<Component> lines,
            @Local CraftingStatusMenu.CraftingCpuListEntry cpu) {
        return DysonCraftingCPUDisplay.symbolizeTooltip(
                dcpAddon$status(cpu), cpu.storage(), cpu.coProcessors(), lines);
    }

    @ModifyArg(
            method = "drawBackgroundLayer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;IIIZ)I"),
            index = 1,
            remap = false)
    private Component dcpAddon$animateAlephName(Component name) {
        return DysonCraftingCPUDisplay.animateCpuName(name);
    }

    @Unique
    private DysonCraftingCPUStatus dcpAddon$status(CraftingStatusMenu.CraftingCpuListEntry cpu) {
        return (Object) menu instanceof DysonCraftingCPUStatusMenu dyson
                ? dyson.dcpAddon$craftingCPUStatus(cpu.serial()) : DysonCraftingCPUStatus.NONE;
    }
}
