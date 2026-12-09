package com.gugugaga233.dysoncubeprojectaddon.mixin.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SpriteContentsUploadMixinTest {
    @Test
    void resolvesMipLevelFieldInForgeSrg() throws Exception {
        var accessor = SpriteContentsUploadMixin.class.getDeclaredMethod("dcpAddon$getMipImages");
        assertEquals(NativeImage[].class, accessor.getReturnType());
        assertEquals("byMipLevel", accessor.getAnnotation(Accessor.class).value());
        assertThrows(NoSuchFieldException.class,
                () -> SpriteContentsUploadMixin.class.getDeclaredField("byMipLevel"));

        try (var stream = SpriteContentsUploadMixin.class.getResourceAsStream("/dysoncubeproject_addon.refmap.json")) {
            assertNotNull(stream);
            JsonObject refmap = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            String mixin = SpriteContentsUploadMixin.class.getName().replace('.', '/');
            for (JsonObject mappings : new JsonObject[]{refmap.getAsJsonObject("mappings"),
                    refmap.getAsJsonObject("data").getAsJsonObject("searge")}) {
                JsonObject entries = mappings.getAsJsonObject(mixin);
                assertEquals("f_243731_:[Lcom/mojang/blaze3d/platform/NativeImage;",
                        entries.get("byMipLevel").getAsString());
                assertEquals("Lnet/minecraft/client/renderer/texture/SpriteContents;"
                                + "m_247381_(IIII[Lcom/mojang/blaze3d/platform/NativeImage;)V",
                        entries.get("upload").getAsString());
            }
        }
    }

    @Test
    void usesForgeSrgFieldAliasInsteadOfUnmappedNameShadowMethod() throws Exception {
        Field name = SpriteContentsUploadMixin.class.getDeclaredField("name");
        Shadow shadow = name.getAnnotation(Shadow.class);

        assertNotNull(shadow);
        assertArrayEquals(new String[]{"f_243877_"}, shadow.aliases());
        assertNotNull(name.getAnnotation(Final.class));
        assertThrows(NoSuchMethodException.class,
                () -> SpriteContentsUploadMixin.class.getDeclaredMethod("name"));
    }
}
