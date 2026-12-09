package com.gugugaga233.dysoncubeprojectaddon.client.render;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonAlephSymbol;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.joml.Matrix4f;

public final class AlephTextRenderer {
    private static final ThreadLocal<Boolean> DRAWING = ThreadLocal.withInitial(() -> false);
    private static final float OUTLINE_WIDTH = 0.55f;

    private AlephTextRenderer() {
    }

    public static boolean isDrawing() {
        return DRAWING.get();
    }

    public static Integer draw(Font font, FormattedCharSequence text, float horizontal, float vertical,
                               int color, boolean shadow, Matrix4f pose, MultiBufferSource buffers,
                               Font.DisplayMode mode, int background, int light) {
        if (isDrawing() || !containsSymbol(text)) {
            return null;
        }
        var glyphs = new ArrayList<Glyph>();
        text.accept((index, style, codePoint) -> {
            glyphs.add(new Glyph(style, codePoint));
            return true;
        });
        DRAWING.set(true);
        try {
            float cursor = horizontal;
            int start = 0;
            for (int index = 0; index < glyphs.size() - 1; index++) {
                if (glyphs.get(index).codePoint() != 'ℵ' || glyphs.get(index + 1).codePoint() != '₀'
                        || !DysonAlephSymbol.MARKER.equals(glyphs.get(index).style().getInsertion())
                        || !DysonAlephSymbol.MARKER.equals(glyphs.get(index + 1).style().getInsertion())) {
                    continue;
                }
                if (start < index) {
                    FormattedCharSequence prefix = sequence(glyphs.subList(start, index), null);
                    font.drawInBatch(prefix, cursor, vertical, color, shadow, pose, buffers, mode, background, light);
                    cursor += font.getSplitter().stringWidth(prefix);
                }
                List<Glyph> symbolGlyphs = glyphs.subList(index, index + 2);
                FormattedCharSequence symbol = sequence(symbolGlyphs, 0xFFFFFF);
                float symbolWidth = font.getSplitter().stringWidth(symbol);
                drawSymbol(font, symbol, sequence(symbolGlyphs, 0x000000), cursor, vertical,
                        symbolWidth, color, shadow, pose, buffers, mode, background, light);
                cursor += symbolWidth;
                start = index + 2;
                index++;
            }
            if (start < glyphs.size()) {
                font.drawInBatch(sequence(glyphs.subList(start, glyphs.size()), null), cursor, vertical,
                        color, shadow, pose, buffers, mode, background, light);
            }
            return (int) (horizontal + font.getSplitter().stringWidth(text)) + (shadow ? 1 : 0);
        } finally {
            DRAWING.remove();
        }
    }

    private static void drawSymbol(Font font, FormattedCharSequence symbol, FormattedCharSequence outline,
                                   float horizontal, float vertical, float width, int color, boolean shadow,
                                   Matrix4f pose, MultiBufferSource buffers, Font.DisplayMode mode,
                                   int background, int light) {
        float pulse = AlephShimmer.pulse(AlephShimmer.frameTimeNanos());
        int alpha = (color & 0xFC000000) == 0 ? 255 : color >>> 24;
        int echoAlpha = Math.round(alpha * 0.32f * pulse * pulse * pulse);
        if (echoAlpha > 3) {
            Matrix4f echoPose = symbolPose(pose, horizontal, vertical, width, font.lineHeight,
                    1.0f + 0.28f * pulse, 1.0f + 0.32f * pulse);
            drawOutline(font, outline, horizontal, vertical, echoAlpha << 24, echoPose,
                    buffers, mode, light);
            font.drawInBatch(symbol, horizontal, vertical, echoAlpha << 24 | 0xFFFFFF,
                    false, echoPose, AlephShimmer.source(buffers, echoPose, horizontal, vertical),
                    mode, 0, light);
        }
        Matrix4f symbolPose = symbolPose(pose, horizontal, vertical, width, font.lineHeight,
                1.0f + 0.08f * pulse, 1.0f + 0.10f * pulse);
        drawOutline(font, outline, horizontal, vertical, alpha << 24, symbolPose, buffers, mode, light);
        font.drawInBatch(symbol, horizontal, vertical, color, shadow, symbolPose,
                AlephShimmer.source(buffers, symbolPose, horizontal, vertical), mode, background, light);
    }

    private static Matrix4f symbolPose(Matrix4f pose, float horizontal, float vertical,
                                       float width, float height, float scaleX, float scaleY) {
        float centerX = horizontal + width * 0.5f;
        float centerY = vertical + height * 0.5f;
        return new Matrix4f(pose).translate(centerX, centerY, 0).scale(scaleX, scaleY, 1)
                .translate(-centerX, -centerY, 0);
    }

    private static void drawOutline(Font font, FormattedCharSequence outline, float horizontal, float vertical,
                                    int color, Matrix4f pose, MultiBufferSource buffers,
                                    Font.DisplayMode mode, int light) {
        font.drawInBatch(outline, horizontal - OUTLINE_WIDTH, vertical, color, false,
                pose, buffers, mode, 0, light);
        font.drawInBatch(outline, horizontal + OUTLINE_WIDTH, vertical, color, false,
                pose, buffers, mode, 0, light);
        font.drawInBatch(outline, horizontal, vertical - OUTLINE_WIDTH, color, false,
                pose, buffers, mode, 0, light);
        font.drawInBatch(outline, horizontal, vertical + OUTLINE_WIDTH, color, false,
                pose, buffers, mode, 0, light);
    }

    private static boolean containsSymbol(FormattedCharSequence text) {
        SymbolProbe probe = new SymbolProbe();
        text.accept(probe);
        return probe.found;
    }

    private static FormattedCharSequence sequence(List<Glyph> glyphs, Integer color) {
        return sink -> {
            int offset = 0;
            for (Glyph glyph : glyphs) {
                Style style = color == null ? glyph.style() : glyph.style().withColor(color);
                if (!sink.accept(offset, style, glyph.codePoint())) {
                    return false;
                }
                offset += Character.charCount(glyph.codePoint());
            }
            return true;
        };
    }

    private record Glyph(Style style, int codePoint) {
    }

    private static final class SymbolProbe implements FormattedCharSink {
        private boolean previousAleph;
        private boolean found;

        @Override
        public boolean accept(int index, Style style, int codePoint) {
            if (previousAleph && codePoint == '₀' && DysonAlephSymbol.MARKER.equals(style.getInsertion())) {
                found = true;
                return false;
            }
            previousAleph = codePoint == 'ℵ' && DysonAlephSymbol.MARKER.equals(style.getInsertion());
            return true;
        }
    }
}
