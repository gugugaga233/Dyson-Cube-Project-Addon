package com.gugugaga233.dysoncubeprojectaddon.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets = "com.corosus.watut.client.screen.RenderHelper", remap = false)
public abstract class WatutScreenRenderWithTooltipMixin {
    @Inject(method = "useDynamicGUISystem()Z", at = @At("HEAD"), cancellable = true, remap = false)
    private static void dcpAddon$disableDynamicGuiForDysonScreen(
            CallbackInfoReturnable<Boolean> cir) {
        if (isDysonScreen(Minecraft.getInstance().screen)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "renderWithTooltipEnd", at = @At("HEAD"), cancellable = true, remap = false)
    private static void dcpAddon$skipWattutCaptureForDysonScreen(
            GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        if (isDysonScreen(minecraft.screen)) {
            ci.cancel();
        }
    }

    private static boolean isDysonScreen(Screen screen) {
        return screen != null
                && screen.getClass().getName().startsWith(
                        "com.gugugaga233.dysoncubeprojectaddon.");
    }
}
