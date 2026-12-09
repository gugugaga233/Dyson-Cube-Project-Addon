package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.render;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

final class TextureResourceValidator {
    private TextureResourceValidator() {
    }

    static boolean canDecode(ResourceManager manager, ResourceLocation location) {
        if (manager == null || location == null) return false;
        var resource = manager.getResource(location);
        if (resource.isEmpty()) return false;
        try (InputStream input = resource.get().open(); NativeImage image = NativeImage.read(input)) {
            return image.getWidth() > 0 && image.getHeight() > 0;
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
    }
}
