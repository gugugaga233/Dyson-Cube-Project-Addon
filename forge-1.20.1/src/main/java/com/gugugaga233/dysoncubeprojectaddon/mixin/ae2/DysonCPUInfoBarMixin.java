package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAlephSymbol;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "appeng.client.gui.widgets.InfoBar", remap = false)
public abstract class DysonCPUInfoBarMixin {
    @ModifyArg(method = "add(Ljava/lang/String;IF)V", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/widgets/InfoBar$TextWidget;<init>(Lnet/minecraft/network/chat/Component;IF)V"),
            index = 0)
    private Component dcpAddon$styleCpuMetric(Component text) {
        return DysonAlephSymbol.MARKER.equals(text.getString()) ? DysonAlephSymbol.create() : text;
    }
}
