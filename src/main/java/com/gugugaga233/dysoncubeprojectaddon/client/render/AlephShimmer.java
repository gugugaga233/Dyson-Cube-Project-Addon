package com.gugugaga233.dysoncubeprojectaddon.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.joml.Matrix4f;

@EventBusSubscriber(modid = "dysoncubeproject_addon", value = Dist.CLIENT)
public final class AlephShimmer implements VertexConsumer {
    static final long CYCLE_NANOS = 6_000_000_000L;
    static final long PULSE_NANOS = 2_000_000_000L;
    private static long frameTimeNanos = System.nanoTime();
    private final VertexConsumer delegate;
    private final long nanoTime;
    private final float brightness;
    private final float originX;
    private final float originY;
    private final Matrix4f inversePose;
    private final boolean preserveOriginalBrightness;
    private float vertexX;
    private float vertexY;

    public AlephShimmer(VertexConsumer delegate, long nanoTime, float brightness, float originX, float originY) {
        this(delegate, nanoTime, brightness, originX, originY, null);
    }

    private AlephShimmer(VertexConsumer delegate, long nanoTime, float brightness,
                         float originX, float originY, Matrix4f inversePose) {
        this.delegate = delegate;
        this.nanoTime = nanoTime;
        this.brightness = brightness;
        this.originX = originX;
        this.originY = originY;
        this.inversePose = inversePose;
        this.preserveOriginalBrightness = inversePose != null;
    }

    public static MultiBufferSource source(MultiBufferSource source, Matrix4f pose,
                                           float originX, float originY) {
        Matrix4f inversePose = new Matrix4f(pose).invert();
        long frameTime = frameTimeNanos();
        return renderType -> new AlephShimmer(source.getBuffer(renderType), frameTime,
                1.0f, originX, originY, inversePose);
    }

    @SubscribeEvent
    public static void onRenderFrame(RenderFrameEvent.Pre event) {
        beginFrame(System.nanoTime());
    }

    static void beginFrame(long nanoTime) {
        frameTimeNanos = nanoTime;
    }

    public static long frameTimeNanos() {
        return frameTimeNanos;
    }

    public static int color(float x, float y, long nanoTime) {
        double phase = Math.floorMod(nanoTime, CYCLE_NANOS) / (double) CYCLE_NANOS;
        float hue = hue(x, y, phase);
        double highlightPhase = (x * 0.055 + y * 0.035 - phase * 2.0) * Math.PI * 2.0;
        float highlight = (float) (0.5 + 0.5 * Math.cos(highlightPhase));
        int base = Mth.hsvToRgb(hue, 0.32f + pulse(nanoTime) * 0.18f - highlight * 0.08f,
                0.94f + highlight * 0.06f);
        return base & 0xFFFFFF;
    }

    static float pulse(long nanoTime) {
        double phase = Math.floorMod(nanoTime, PULSE_NANOS) / (double) PULSE_NANOS;
        double wave = 0.5 - 0.5 * Math.cos(phase * Math.PI * 2.0);
        return (float) (wave * wave * wave);
    }

    static float hue(float horizontal, float vertical, double phase) {
        double hue = phase + horizontal * 0.035 - vertical * 0.027;
        return (float) (hue - Math.floor(hue));
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        position(x, y, z);
        delegate.addVertex(x, y, z);
        return this;
    }

    @Override
    public VertexConsumer addVertex(Matrix4f matrix, float x, float y, float z) {
        if (inversePose == null) {
            vertexX = x - originX;
            vertexY = y - originY;
        } else {
            position(matrix.m00() * x + matrix.m10() * y + matrix.m20() * z + matrix.m30(),
                    matrix.m01() * x + matrix.m11() * y + matrix.m21() * z + matrix.m31(),
                    matrix.m02() * x + matrix.m12() * y + matrix.m22() * z + matrix.m32());
        }
        delegate.addVertex(matrix, x, y, z);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        float intensity = brightness;
        if (preserveOriginalBrightness) {
            if (red != green || green != blue) {
                delegate.setColor(red, green, blue, alpha);
                return this;
            }
            intensity = red / 255.0f;
        }
        int color = color(vertexX, vertexY, nanoTime);
        delegate.setColor((int) ((color >> 16 & 255) * intensity),
                (int) ((color >> 8 & 255) * intensity),
                (int) ((color & 255) * intensity), alpha);
        return this;
    }

    private void position(float horizontal, float vertical, float depth) {
        if (inversePose == null) {
            vertexX = horizontal - originX;
            vertexY = vertical - originY;
        } else {
            vertexX = inversePose.m00() * horizontal + inversePose.m10() * vertical
                    + inversePose.m20() * depth + inversePose.m30() - originX;
            vertexY = inversePose.m01() * horizontal + inversePose.m11() * vertical
                    + inversePose.m21() * depth + inversePose.m31() - originY;
        }
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        delegate.setUv(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        delegate.setUv1(u, v);
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        delegate.setUv2(u, v);
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        delegate.setNormal(x, y, z);
        return this;
    }
}
