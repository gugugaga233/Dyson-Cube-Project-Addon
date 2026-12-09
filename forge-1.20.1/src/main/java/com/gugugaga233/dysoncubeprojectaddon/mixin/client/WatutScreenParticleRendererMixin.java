package com.gugugaga233.dysoncubeprojectaddon.mixin.client;

import com.mojang.blaze3d.shaders.Uniform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets = "com.corosus.watut.client.screen.ScreenParticleRenderer", remap = false)
public abstract class WatutScreenParticleRendererMixin {
    @Redirect(
            method = "innerBlitCustomShaderHorizontal",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/shaders/Uniform;set(F)V",
                    remap = false),
            remap = false)
    private void dcpAddon$disableDysonGuiBlurHorizontal(Uniform uniform, float blurLevel) {
        uniform.set(isDysonCubeProjectScreen() ? 0.0f : blurLevel);
    }

    @Redirect(
            method = "innerBlitCustomShaderVertical",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/shaders/Uniform;set(F)V",
                    remap = false),
            remap = false)
    private void dcpAddon$disableDysonGuiBlurVertical(Uniform uniform, float blurLevel) {
        uniform.set(isDysonCubeProjectScreen() ? 0.0f : blurLevel);
    }

    private static boolean isDysonCubeProjectScreen() {
        Screen screen = Minecraft.getInstance().screen;
        return screen != null
                && screen.getClass().getName().startsWith("com.gugugaga233.dysoncubeprojectaddon.");
    }
}
