package com.gugugaga233.dysoncubeprojectaddon.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Screen.class, priority = 2000)
public abstract class DcpScreenRenderFlushMixin {
    @Inject(method = "renderWithTooltip", at = @At("TAIL"))
    private void dcpAddon$flushBeforeExternalScreenCapture(
            GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen != null && screen.getClass().getName().startsWith(
                "com.gugugaga233.dysoncubeprojectaddon.")) {
            graphics.flush();
        }
    }
}
