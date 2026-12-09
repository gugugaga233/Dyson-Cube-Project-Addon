package com.gugugaga233.dysoncubeprojectaddon.mixin.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LoadingOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets = "com.breakinblocks.auroral.client.footprint.SnowFootprintManager", remap = false)
public abstract class AuroralSnowFootprintManagerMixin {
    @Inject(method = "onClientTick", at = @At("HEAD"), cancellable = true, remap = false)
    private static void dcpAddon$deferUntilClientConfigIsReady(CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getOverlay() instanceof LoadingOverlay) {
            ci.cancel();
        }
    }
}
