package com.gugugaga233.dysoncubeprojectaddon.client.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

class AlephShimmerTest {
    @Test
    void animatedGradientChangesContinuouslyOverTimeAndAcrossTheGlyph() {
        int initial = AlephShimmer.color(4, 5, 0);
        assertNotEquals(initial, AlephShimmer.color(4, 5, 40_000_000));
        assertNotEquals(initial, AlephShimmer.color(4, 5, 1_600_000_000));
        assertNotEquals(initial, AlephShimmer.color(20, 5, 0));
        assertTrue((initial & 0xFF000000) == 0);
    }

    @Test
    void allGlyphPositionsShareOneContinuousTimePhase() {
        double firstPhase = 1_000_000_000L / (double) AlephShimmer.CYCLE_NANOS;
        double nextPhase = 1_080_000_000L / (double) AlephShimmer.CYCLE_NANOS;
        float firstGlyphShift = AlephShimmer.hue(4, 5, nextPhase) - AlephShimmer.hue(4, 5, firstPhase);
        float nextGlyphShift = AlephShimmer.hue(20, 5, nextPhase) - AlephShimmer.hue(20, 5, firstPhase);

        assertEquals(firstGlyphShift, nextGlyphShift, 0.000001f);
    }

    @Test
    void gradientIsContinuousAcrossItsCycleBoundary() {
        int beforeWrap = AlephShimmer.color(4, 5, AlephShimmer.CYCLE_NANOS - 1);
        int afterWrap = AlephShimmer.color(4, 5, AlephShimmer.CYCLE_NANOS + 1);

        assertTrue(channelDistance(beforeWrap, afterWrap) <= 1);
    }

    @Test
    void everyFrameStepIsSmoothIncludingFormerDiscreteColorBoundaries() {
        for (int sampleX = 0; sampleX <= 12; sampleX += 4) {
            for (int sampleY = 0; sampleY <= 8; sampleY += 4) {
                int previous = AlephShimmer.color(sampleX, sampleY, 0);
                for (long time = 8_000_000; time <= AlephShimmer.CYCLE_NANOS; time += 8_000_000) {
                    int current = AlephShimmer.color(sampleX, sampleY, time);
                    assertTrue(channelDistance(previous, current) <= 3,
                            "Unexpected rainbow jump at " + time + " ns");
                    previous = current;
                }
            }
        }
    }

    @Test
    void rainbowRemainsSmoothAndRepeatsAcrossUnlimitedAnimationCycles() {
        int initial = AlephShimmer.color(4, 5, 125_000_000L);
        assertEquals(initial, AlephShimmer.color(4, 5,
                125_000_000L + AlephShimmer.CYCLE_NANOS));
        assertEquals(initial, AlephShimmer.color(4, 5,
                125_000_000L + AlephShimmer.CYCLE_NANOS * 100_000));

        for (long cycle = 0; cycle < 100; cycle++) {
            long start = cycle * AlephShimmer.CYCLE_NANOS;
            int beforeWrap = AlephShimmer.color(4, 5, start + AlephShimmer.CYCLE_NANOS - 1);
            int afterWrap = AlephShimmer.color(4, 5, start + AlephShimmer.CYCLE_NANOS + 1);
            assertTrue(channelDistance(beforeWrap, afterWrap) <= 1,
                    "Rainbow jumps at animation cycle " + cycle);
        }
    }

    @Test
    void pulseExpandsAndReturnsSmoothlyWithoutAJumpAtTheLoopBoundary() {
        assertEquals(0.0f, AlephShimmer.pulse(0));
        assertEquals(1.0f, AlephShimmer.pulse(AlephShimmer.PULSE_NANOS / 2));
        assertEquals(0.0f, AlephShimmer.pulse(AlephShimmer.PULSE_NANOS));
        assertEquals(AlephShimmer.pulse(375_000_000L),
                AlephShimmer.pulse(375_000_000L + AlephShimmer.PULSE_NANOS * 100_000));
        float previous = AlephShimmer.pulse(0);
        for (long time = 8_000_000; time <= AlephShimmer.PULSE_NANOS; time += 8_000_000) {
            float current = AlephShimmer.pulse(time);
            assertTrue(current >= 0.0f && current <= 1.0f);
            assertTrue(Math.abs(current - previous) < 0.03f);
            previous = current;
        }
        assertEquals(AlephShimmer.pulse(AlephShimmer.PULSE_NANOS - 1),
                AlephShimmer.pulse(AlephShimmer.PULSE_NANOS + 1));
    }

    @Test
    void symbolGradientUsesLocalVerticesBeforeTranslationAndScaling() {
        long time = 1_250_000_000;
        var name = new RecordingVertexConsumer();
        var tooltip = new RecordingVertexConsumer();
        var nameShimmer = new AlephShimmer(name, time, 1, 0, 0);
        var tooltipShimmer = new AlephShimmer(tooltip, time, 1, 160, 48);

        nameShimmer.addVertex(new Matrix4f().translation(12, 18, 0).scale(0.666f), 4, 5, 0)
                .setColor(255, 255, 255, 192);
        tooltipShimmer.addVertex(new Matrix4f().translation(38, 52, 0), 164, 53, 0)
                .setColor(255, 255, 255, 192);

        assertEquals(name.color, tooltip.color);
        assertEquals(AlephShimmer.color(4, 5, time), name.color);
        assertEquals(192, name.alpha);
        assertEquals(192, tooltip.alpha);
        assertEquals(12 + 4 * 0.666f, name.vertexX, 0.0001f);
        assertEquals(18 + 5 * 0.666f, name.vertexY, 0.0001f);
        assertEquals(202.0f, tooltip.vertexX, 0.0001f);
        assertEquals(105.0f, tooltip.vertexY, 0.0001f);
    }

    @Test
    void glyphsShareOneFrameTimeEvenWhenDrawnAtDifferentMoments() {
        long previousFrame = AlephShimmer.frameTimeNanos();
        try {
            AlephShimmer.beginFrame(1_250_000_000);
            var firstGlyph = new RecordingVertexConsumer();
            var firstShimmer = new AlephShimmer(firstGlyph, AlephShimmer.frameTimeNanos(), 1, 0, 0);
            var nextGlyph = new RecordingVertexConsumer();
            var nextShimmer = new AlephShimmer(nextGlyph, AlephShimmer.frameTimeNanos(), 1, 0, 0);

            firstShimmer.addVertex(4, 5, 0).setColor(255, 255, 255, 255);
            AlephShimmer.beginFrame(1_500_000_000);
            nextShimmer.addVertex(4, 5, 0).setColor(255, 255, 255, 255);

            assertEquals(firstGlyph.color, nextGlyph.color);
            assertNotEquals(firstGlyph.color, AlephShimmer.color(4, 5, AlephShimmer.frameTimeNanos()));
        } finally {
            AlephShimmer.beginFrame(previousFrame);
        }
    }

    @Test
    void shadowDimsTheSameGradientAndPreservesAlpha() {
        var normal = new RecordingVertexConsumer();
        var shadow = new RecordingVertexConsumer();
        long time = 1_250_000_000;

        new AlephShimmer(normal, time, 1, 0, 0)
                .addVertex(4, 5, 0).setColor(255, 255, 255, 128);
        new AlephShimmer(shadow, time, 0.25f, 0, 0)
                .addVertex(4, 5, 0).setColor(255, 255, 255, 128);

        assertEquals((normal.color >> 16 & 255) / 4, shadow.color >> 16 & 255);
        assertEquals((normal.color >> 8 & 255) / 4, shadow.color >> 8 & 255);
        assertEquals((normal.color & 255) / 4, shadow.color & 255);
        assertEquals(normal.alpha, shadow.alpha);
    }

    @Test
    void rendererCanBakePoseTranslationAndScalingWithoutMovingTheRainbow() {
        long previousFrame = AlephShimmer.frameTimeNanos();
        try {
            AlephShimmer.beginFrame(1_250_000_000);
            var unscaled = new RecordingVertexConsumer();
            var baked = new RecordingVertexConsumer();
            var firstPose = new Matrix4f().translation(12, 18, 0).scale(0.666f);
            var secondPose = new Matrix4f().translation(80, 100, 0).scale(2.0f);
            var original = AlephShimmer.source(type -> unscaled, firstPose, 0, 0).getBuffer(null);
            var transformed = AlephShimmer.source(type -> baked, secondPose, 160, 48).getBuffer(null);

            original.addVertex(firstPose, 4, 5, 0).setColor(255, 255, 255, 192);
            transformed.addVertex(80 + 164 * 2.0f, 100 + 53 * 2.0f, 0)
                    .setColor(255, 255, 255, 192);

            assertEquals(unscaled.color, baked.color);
            assertEquals(192, baked.alpha);

            transformed.addVertex(new Matrix4f().scale(2.0f), 204, 103, 0)
                    .setColor(255, 255, 255, 192);
            assertEquals(unscaled.color, baked.color);
        } finally {
            AlephShimmer.beginFrame(previousFrame);
        }
    }

    @Test
    void rendererKeepsShadowIntensityAndLeavesColoredBackgroundsAlone() {
        var vertices = new RecordingVertexConsumer();
        var shimmer = AlephShimmer.source(type -> vertices, new Matrix4f(), 0, 0).getBuffer(null);
        long frame = AlephShimmer.frameTimeNanos();
        shimmer.addVertex(4, 5, 0).setColor(63, 63, 63, 128);
        int expected = AlephShimmer.color(4, 5, frame);

        assertEquals((int) ((expected >> 16 & 255) * (63 / 255.0f)), vertices.color >> 16 & 255);
        assertEquals(128, vertices.alpha);

        shimmer.addVertex(4, 5, 0).setColor(20, 30, 40, 96);
        assertEquals(0x141E28, vertices.color);
        assertEquals(96, vertices.alpha);
    }

    private static int channelDistance(int left, int right) {
        int red = Math.abs((left >> 16 & 255) - (right >> 16 & 255));
        int green = Math.abs((left >> 8 & 255) - (right >> 8 & 255));
        int blue = Math.abs((left & 255) - (right & 255));
        return Math.max(red, Math.max(green, blue));
    }

    private static final class RecordingVertexConsumer implements VertexConsumer {
        private float vertexX;
        private float vertexY;
        private int color;
        private int alpha;

        @Override
        public VertexConsumer addVertex(float horizontal, float vertical, float depth) {
            vertexX = horizontal;
            vertexY = vertical;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            color = red << 16 | green << 8 | blue;
            this.alpha = alpha;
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
