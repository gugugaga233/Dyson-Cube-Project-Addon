package com.gugugaga233.dysoncubeprojectaddon.mixin.client;

import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "de.keksuccino.fancymenu.customization.ScreenCustomization", remap = false)
@Pseudo
public abstract class FancyMenuScreenCustomizationMixin {
    @Inject(
            method = "isScreenBlacklisted(Lnet/minecraft/client/gui/screens/Screen;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false)
    private static void dcpAddon$blacklistDysonScreenFromFancyMenu(
            Screen screen, CallbackInfoReturnable<Boolean> cir) {
        if (isDysonScreen(screen)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(
            method = "isCustomizationEnabledForScreen(Lnet/minecraft/client/gui/screens/Screen;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false)
    private static void dcpAddon$disableFancyMenuForDysonScreen(
            Screen screen, CallbackInfoReturnable<Boolean> cir) {
        if (isDysonScreen(screen)) {
            cir.setReturnValue(false);
        }
    }

    private static boolean isDysonScreen(Screen screen) {
        return screen != null
                && screen.getClass().getName().startsWith(
                        "com.gugugaga233.dysoncubeprojectaddon.");
    }
}
