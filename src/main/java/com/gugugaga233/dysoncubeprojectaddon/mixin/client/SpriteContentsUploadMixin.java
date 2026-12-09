package com.gugugaga233.dysoncubeprojectaddon.mixin.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SpriteContents.class)
public abstract class SpriteContentsUploadMixin {
    @Shadow
    private NativeImage[] byMipLevel;

    @Shadow
    public abstract ResourceLocation name();

    @Inject(method = "upload", at = @At("HEAD"), cancellable = true)
    private void dcpAddon$skipMismatchedPhantomUpload(
            int x, int y, int sourceX, int sourceY, NativeImage[] destinations, CallbackInfo ci) {
        ResourceLocation spriteName = this.name();
        if (spriteName.getNamespace().equals("railways")
                && spriteName.getPath().startsWith("block/track/phantom/")
                && destinations != null
                && this.byMipLevel != null
                && destinations.length < this.byMipLevel.length) {
            ci.cancel();
        }
    }
}
