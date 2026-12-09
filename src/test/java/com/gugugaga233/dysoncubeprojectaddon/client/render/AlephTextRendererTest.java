package com.gugugaga233.dysoncubeprojectaddon.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

class AlephTextRendererTest {
    @Test
    void replacementFontStillReceivesOriginalTextStyleAndOnlySymbolVerticesAreColored() {
        long previousFrame = AlephShimmer.frameTimeNanos();
        try {
            AlephShimmer.beginFrame(1_250_000_000);
            var font = new RecordingFont();
            var vertices = new RecordingVertices();
            MultiBufferSource buffers = type -> vertices;
            Style ordinary = Style.EMPTY.withColor(0x7A9020)
                    .withFont(ResourceLocation.fromNamespaceAndPath("test", "replacement"));
            Style special = ordinary.withBold(true);
            FormattedCharSequence text = FormattedCharSequence.composite(
                    FormattedCharSequence.forward("CPU ", ordinary),
                    FormattedCharSequence.forward("ℵ₀", special),
                    FormattedCharSequence.forward(" ready", ordinary));

            int expectedEnd = (int) (12.5f + font.getSplitter().stringWidth(text)) + 1;
            assertEquals(expectedEnd, AlephTextRenderer.draw(font, text, 12.5f, 16,
                    0xFFFFFF, true, new Matrix4f().translation(20, 30, 0).scale(1.5f),
                    buffers, Font.DisplayMode.NORMAL, 0, 15728880));

            assertEquals(List.of("CPU ", " ready"), font.calls.stream()
                    .filter(call -> !call.text().equals("ℵ₀")).map(DrawCall::text).toList());
            DrawCall symbol = font.calls.get(font.calls.size() - 2);
            DrawCall suffix = font.calls.getLast();
            assertSame(buffers, font.calls.get(0).buffers());
            assertSame(buffers, suffix.buffers());
            assertNotEquals(buffers, symbol.buffers());
            assertEquals(ordinary, font.calls.get(0).styles().get(0));
            assertEquals(special.withColor(0xFFFFFF), symbol.styles().get(0));
            assertEquals(ordinary, suffix.styles().get(0));
            assertEquals(0x7A9020, vertices.colors.get(0));
            assertNotEquals(0xFFFFFF, vertices.colors.get(symbol.firstVertex()));
            assertNotEquals(vertices.colors.get(symbol.firstVertex()), vertices.colors.get(symbol.firstVertex() + 1));
            assertEquals(symbol.horizontal() + 6.5f, suffix.horizontal());
            assertFalse(AlephTextRenderer.isDrawing());
        } finally {
            AlephShimmer.beginFrame(previousFrame);
        }
    }

    @Test
    void ordinaryCountersAndUnpairedSymbolsRemainEntirelyWithTheInstalledFont() {
        var font = new RecordingFont();
        var vertices = new RecordingVertices();
        for (String value : List.of("9.2E18", "16", "ℵ", "₀", "ℵ ₀", "CPU ready")) {
            assertNull(AlephTextRenderer.draw(font, FormattedCharSequence.forward(value, Style.EMPTY),
                    0, 0, 0xFFFFFF, false, new Matrix4f(), type -> vertices,
                    Font.DisplayMode.NORMAL, 0, 0));
        }
        assertTrue(font.calls.isEmpty());
        assertTrue(vertices.colors.isEmpty());
    }

    @Test
    void allSymbolOccurrencesShareFrameTimeAndDoNotRestartAtDifferentScreenPositions() {
        var font = new RecordingFont();
        var vertices = new RecordingVertices();
        MultiBufferSource buffers = type -> vertices;
        AlephTextRenderer.draw(font, FormattedCharSequence.forward("ℵ₀ / ℵ₀", Style.EMPTY),
                10.5f, 20, 0xFFFFFF, false, new Matrix4f(), buffers,
                Font.DisplayMode.NORMAL, 0, 0);

        assertEquals(1, font.calls.stream().filter(call -> call.text().equals(" / ")).count());
        List<DrawCall> colored = font.calls.stream().filter(call -> call.buffers() != buffers).toList();
        int first = colored.getFirst().firstVertex();
        int next = colored.get(colored.size() / 2).firstVertex();
        assertEquals(vertices.colors.get(first), vertices.colors.get(next));
        assertEquals(vertices.colors.get(first + 1), vertices.colors.get(next + 1));
    }

    @Test
    void pulseExpandsOnlyTheSymbolAroundItsCenterWithoutMovingSurroundingText() {
        long previousFrame = AlephShimmer.frameTimeNanos();
        try {
            var vertices = new RecordingVertices();
            MultiBufferSource buffers = type -> vertices;
            var pose = new Matrix4f().translation(20, 30, 0).scale(1.5f);
            var originalPose = new Matrix4f(pose);
            var text = FormattedCharSequence.forward("CPU ℵ₀ ready", Style.EMPTY);
            var resting = new RecordingFont();
            var expanded = new RecordingFont();

            AlephShimmer.beginFrame(0);
            Integer restEnd = AlephTextRenderer.draw(resting, text, 12.5f, 16,
                    0xFFFFFF, false, pose, buffers, Font.DisplayMode.NORMAL, 0, 0);
            AlephShimmer.beginFrame(AlephShimmer.PULSE_NANOS / 2);
            Integer peakEnd = AlephTextRenderer.draw(expanded, text, 12.5f, 16,
                    0xFFFFFF, false, pose, buffers, Font.DisplayMode.NORMAL, 0, 0);

            assertEquals(restEnd, peakEnd);
            assertEquals(originalPose, pose);
            assertEquals(resting.calls.getLast().horizontal(), expanded.calls.getLast().horizontal());
            assertEquals(originalPose, expanded.calls.getFirst().pose());
            assertEquals(originalPose, expanded.calls.getLast().pose());
            DrawCall restSymbol = resting.calls.get(resting.calls.size() - 2);
            DrawCall peakSymbol = expanded.calls.get(expanded.calls.size() - 2);
            assertTrue(peakSymbol.pose().m00() > restSymbol.pose().m00());
            assertTrue(peakSymbol.pose().m11() > restSymbol.pose().m11());
            var center = new Vector3f(restSymbol.horizontal() + 2.75f, 16 + resting.lineHeight * 0.5f, 0);
            var restCenter = restSymbol.pose().transformPosition(new Vector3f(center));
            var peakCenter = peakSymbol.pose().transformPosition(new Vector3f(center));
            assertTrue(restCenter.distance(peakCenter) < 0.0001f);
        } finally {
            AlephShimmer.beginFrame(previousFrame);
        }
    }

    @Test
    void blackOutlineAndFadingExpandedEchoAreNotRecoloredByTheRainbow() {
        long previousFrame = AlephShimmer.frameTimeNanos();
        try {
            AlephShimmer.beginFrame(AlephShimmer.PULSE_NANOS / 2);
            var font = new RecordingFont();
            var vertices = new RecordingVertices();
            MultiBufferSource buffers = type -> vertices;
            AlephTextRenderer.draw(font, FormattedCharSequence.forward("ℵ₀", Style.EMPTY),
                    10, 20, 0xA0FFFFFF, true, new Matrix4f(), buffers, Font.DisplayMode.NORMAL, 0, 0);

            List<DrawCall> outlines = font.calls.stream().filter(call -> call.buffers() == buffers).toList();
            List<DrawCall> colored = font.calls.stream().filter(call -> call.buffers() != buffers).toList();
            assertEquals(8, outlines.size());
            assertEquals(2, colored.size());
            for (DrawCall outline : outlines) {
                assertFalse(outline.shadow());
                assertEquals(0, outline.color() & 0xFFFFFF);
                assertTrue(outline.styles().stream().allMatch(style -> style.getColor().getValue() == 0));
                assertEquals(0, vertices.colors.get(outline.firstVertex()));
                assertEquals(0, vertices.colors.get(outline.firstVertex() + 1));
            }
            DrawCall echo = colored.getFirst();
            DrawCall symbol = colored.getLast();
            assertTrue(echo.pose().m00() > symbol.pose().m00());
            assertTrue(echo.pose().m11() > symbol.pose().m11());
            assertTrue(echo.color() >>> 24 > 3 && echo.color() >>> 24 < symbol.color() >>> 24);
            assertEquals(160, vertices.alphas.get(symbol.firstVertex()));
            assertEquals(echo.color() >>> 24, vertices.alphas.get(echo.firstVertex()));
            assertNotEquals(0, vertices.colors.get(symbol.firstVertex()));
        } finally {
            AlephShimmer.beginFrame(previousFrame);
        }
    }

    @Test
    void drawingFailureDoesNotDisableTheNextSymbolOrRecurseIntoItself() {
        var failing = new RecordingFont();
        failing.fail = true;
        var vertices = new RecordingVertices();
        var text = FormattedCharSequence.forward("ℵ₀", Style.EMPTY);

        assertThrows(IllegalStateException.class, () -> AlephTextRenderer.draw(failing, text,
                0, 0, 0xFFFFFF, false, new Matrix4f(), type -> vertices,
                Font.DisplayMode.NORMAL, 0, 0));
        assertFalse(AlephTextRenderer.isDrawing());

        var succeeding = new RecordingFont();
        assertNotEquals(null, AlephTextRenderer.draw(succeeding, text, 0, 0,
                0xFFFFFF, false, new Matrix4f(), type -> vertices, Font.DisplayMode.NORMAL, 0, 0));
        assertTrue(succeeding.calls.stream().anyMatch(call -> call.styles().getFirst()
                .getColor().getValue() == 0xFFFFFF));
        assertFalse(AlephTextRenderer.isDrawing());
    }

    @Test
    void allPublicTextEntryPointsAreInterceptedAfterReplacementFontOverwrites() throws IOException {
        var mixin = new ClassNode();
        try (var input = getClass().getResourceAsStream(
                "/com/gugugaga233/dysoncubeprojectaddon/mixin/client/AlephGlyphShimmerMixin.class")) {
            new ClassReader(input).accept(mixin, ClassReader.SKIP_CODE);
        }
        AnnotationNode target = mixin.invisibleAnnotations.stream()
                .filter(annotation -> annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;"))
                .findFirst().orElseThrow();
        assertEquals(500, value(target, "priority"));
        assertEquals(List.of(Type.getType(Font.class)), value(target, "value"));

        var descriptors = new ArrayList<String>();
        mixin.methods.forEach(method -> {
            if (method.visibleAnnotations != null) {
                method.visibleAnnotations.stream()
                        .filter(annotation -> annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;"))
                        .forEach(annotation -> {
                            assertEquals(Boolean.TRUE, value(annotation, "cancellable"));
                            ((List<?>) value(annotation, "method"))
                                    .forEach(descriptor -> descriptors.add((String) descriptor));
                        });
            }
        });
        assertEquals(3, descriptors.size());
        for (String descriptor : descriptors) {
            assertTrue(List.of(Font.class.getDeclaredMethods()).stream()
                    .anyMatch(method -> descriptor.equals(method.getName() + Type.getMethodDescriptor(method))),
                    descriptor);
        }
    }

    private static Object value(AnnotationNode annotation, String name) {
        for (int index = 0; index < annotation.values.size(); index += 2) {
            if (name.equals(annotation.values.get(index))) {
                return annotation.values.get(index + 1);
            }
        }
        return null;
    }

    private record DrawCall(String text, List<Style> styles, float horizontal, MultiBufferSource buffers,
                            Matrix4f pose, int color, boolean shadow, int firstVertex) {
    }

    private static final class RecordingFont extends Font {
        private final List<DrawCall> calls = new ArrayList<>();
        private final StringSplitter splitter = new StringSplitter((codePoint, style) ->
                (codePoint == 'ℵ' ? 3.0f : 2.5f) + (style.isBold() ? 0.5f : 0.0f));
        private boolean fail;
        private int vertexCount;

        private RecordingFont() {
            super(location -> null, false);
        }

        @Override
        public StringSplitter getSplitter() {
            return splitter;
        }

        @Override
        public int drawInBatch(FormattedCharSequence text, float horizontal, float vertical, int color,
                               boolean shadow, Matrix4f pose, MultiBufferSource buffers,
                               DisplayMode mode, int background, int light) {
            assertTrue(AlephTextRenderer.isDrawing());
            assertNull(AlephTextRenderer.draw(this, text, horizontal, vertical, color, shadow,
                    pose, buffers, mode, background, light));
            if (fail) {
                throw new IllegalStateException("Replacement font failed");
            }
            var content = new StringBuilder();
            var styles = new ArrayList<Style>();
            float[] cursor = {horizontal};
            text.accept((index, style, codePoint) -> {
                content.appendCodePoint(codePoint);
                styles.add(style);
                int textColor = style.getColor() == null ? color : style.getColor().getValue();
                buffers.getBuffer(null).addVertex(pose, cursor[0], vertical, 0)
                        .setColor(textColor >> 16 & 255, textColor >> 8 & 255, textColor & 255,
                                (color & 0xFC000000) == 0 ? 255 : color >>> 24);
                cursor[0] += (codePoint == 'ℵ' ? 3.0f : 2.5f) + (style.isBold() ? 0.5f : 0.0f);
                return true;
            });
            calls.add(new DrawCall(content.toString(), styles, horizontal, buffers,
                    new Matrix4f(pose), color, shadow, vertexCount));
            vertexCount += styles.size();
            return (int) cursor[0] + (shadow ? 1 : 0);
        }
    }

    private static final class RecordingVertices implements VertexConsumer {
        private final List<Integer> colors = new ArrayList<>();
        private final List<Integer> alphas = new ArrayList<>();

        @Override
        public VertexConsumer addVertex(float horizontal, float vertical, float depth) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            colors.add(red << 16 | green << 8 | blue);
            alphas.add(alpha);
            return this;
        }

        @Override
        public VertexConsumer setUv(float horizontal, float vertical) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int horizontal, int vertical) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int horizontal, int vertical) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float horizontal, float vertical, float depth) {
            return this;
        }
    }
}
