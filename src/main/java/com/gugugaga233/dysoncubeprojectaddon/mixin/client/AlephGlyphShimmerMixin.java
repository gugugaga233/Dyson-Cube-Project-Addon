package com.gugugaga233.dysoncubeprojectaddon.mixin.client;

import com.gugugaga233.dysoncubeprojectaddon.client.render.AlephTextRenderer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringDecomposer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Font.class, priority = 500)
public abstract class AlephGlyphShimmerMixin {
    @Inject(method = "drawInBatch(Ljava/lang/String;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;IIZ)I",
            at = @At("HEAD"), cancellable = true)
    private void dcpAddon$drawStringSymbol(String text, float horizontal, float vertical, int color,
                                          boolean shadow, Matrix4f pose, MultiBufferSource buffers,
                                          Font.DisplayMode mode, int background, int light,
                                          boolean bidirectional, CallbackInfoReturnable<Integer> callback) {
        if (AlephTextRenderer.isDrawing() || !text.contains("ℵ₀")) {
            return;
        }
        Font font = (Font) (Object) this;
        String shaped = bidirectional ? font.bidirectionalShaping(text) : text;
        Integer result = AlephTextRenderer.draw(font,
                sink -> StringDecomposer.iterateFormatted(shaped, Style.EMPTY, sink),
                horizontal, vertical, color, shadow, pose, buffers, mode, background, light);
        if (result != null) {
            callback.setReturnValue(result);
        }
    }

    @Inject(method = "drawInBatch(Lnet/minecraft/network/chat/Component;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)I",
            at = @At("HEAD"), cancellable = true)
    private void dcpAddon$drawComponentSymbol(Component text, float horizontal, float vertical, int color,
                                             boolean shadow, Matrix4f pose, MultiBufferSource buffers,
                                             Font.DisplayMode mode, int background, int light,
                                             CallbackInfoReturnable<Integer> callback) {
        if (AlephTextRenderer.isDrawing() || !text.getString().contains("ℵ₀")) {
            return;
        }
        Integer result = AlephTextRenderer.draw((Font) (Object) this, text.getVisualOrderText(),
                horizontal, vertical, color, shadow, pose, buffers, mode, background, light);
        if (result != null) {
            callback.setReturnValue(result);
        }
    }

    @Inject(method = "drawInBatch(Lnet/minecraft/util/FormattedCharSequence;FFIZLorg/joml/Matrix4f;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/client/gui/Font$DisplayMode;II)I",
            at = @At("HEAD"), cancellable = true)
    private void dcpAddon$drawOrderedSymbol(FormattedCharSequence text, float horizontal, float vertical, int color,
                                           boolean shadow, Matrix4f pose, MultiBufferSource buffers,
                                           Font.DisplayMode mode, int background, int light,
                                           CallbackInfoReturnable<Integer> callback) {
        Integer result = AlephTextRenderer.draw((Font) (Object) this, text,
                horizontal, vertical, color, shadow, pose, buffers, mode, background, light);
        if (result != null) {
            callback.setReturnValue(result);
        }
    }
}
