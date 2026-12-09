package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonCraftingCPUDisplay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "appeng.client.gui.widgets.InfoBar", remap = false)
public abstract class DysonCPUInfoBarMetricMixin implements DysonCraftingCPUDisplay.MetricTarget {
    @Unique
    private boolean dcpAddon$symbolicMetric;

    @Override
    public boolean dcpAddon$setSymbolicMetric(boolean symbolic) {
        boolean previous = dcpAddon$symbolicMetric;
        dcpAddon$symbolicMetric = symbolic;
        return previous;
    }

    @Override
    public boolean dcpAddon$isSymbolicMetric() {
        return dcpAddon$symbolicMetric;
    }

    @ModifyArg(method = "add(Ljava/lang/String;IFII)V", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/widgets/InfoBar$TextWidget;<init>(Lnet/minecraft/network/chat/Component;IFII)V"),
            index = 0, remap = false)
    private Component dcpAddon$addAlephFontToMetric(Component metric) {
        return DysonCraftingCPUDisplay.metricComponent(metric, this);
    }
}
