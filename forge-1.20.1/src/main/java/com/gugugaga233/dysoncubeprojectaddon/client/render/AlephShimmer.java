package com.gugugaga233.dysoncubeprojectaddon.client.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

@Mod.EventBusSubscriber(modid = "dysoncubeproject_addon", value = Dist.CLIENT)
public final class AlephShimmer implements VertexConsumer {
    private static final long CYCLE_NANOS = 6_000_000_000L;
    private static final long PULSE_NANOS = 2_000_000_000L;
    private static long frameTime = System.nanoTime();
    private final VertexConsumer delegate;
    private final Matrix4f inverse;
    private final Vector3f position = new Vector3f();
    private final float originX;
    private final float originY;

    private AlephShimmer(VertexConsumer delegate, Matrix4f inverse, float originX, float originY) {
        this.delegate = delegate;
        this.inverse = inverse;
        this.originX = originX;
        this.originY = originY;
    }

    @SubscribeEvent
    public static void onRenderTick(net.minecraftforge.event.TickEvent.RenderTickEvent event) {
        if (event.phase == net.minecraftforge.event.TickEvent.Phase.START) frameTime = System.nanoTime();
    }

    static long frameTimeNanos() {
        return frameTime;
    }

    static float pulse(long time) {
        double phase = Math.floorMod(time, PULSE_NANOS) / (double) PULSE_NANOS;
        double wave = 0.5 - 0.5 * Math.cos(phase * Math.PI * 2.0);
        return (float) (wave * wave * wave);
    }

    static MultiBufferSource source(MultiBufferSource source, Matrix4f pose, float horizontal, float vertical) {
        var inverse = new Matrix4f(pose).invert();
        return type -> new AlephShimmer(source.getBuffer(type), inverse, horizontal, vertical);
    }

    @Override
    public VertexConsumer vertex(double horizontal, double vertical, double depth) {
        inverse.transformPosition((float) horizontal, (float) vertical, (float) depth, position);
        delegate.vertex(horizontal, vertical, depth);
        return this;
    }

    @Override
    public VertexConsumer color(int red, int green, int blue, int alpha) {
        double phase = Math.floorMod(frameTime, CYCLE_NANOS) / (double) CYCLE_NANOS;
        double horizontal = position.x - originX;
        double vertical = position.y - originY;
        double hue = phase + horizontal * 0.035 - vertical * 0.027;
        double highlightPhase = (horizontal * 0.055 + vertical * 0.035 - phase * 2.0) * Math.PI * 2.0;
        float highlight = (float) (0.5 + 0.5 * Math.cos(highlightPhase));
        int tint = Mth.hsvToRgb((float) (hue - Math.floor(hue)),
                0.32f + pulse(frameTime) * 0.18f - highlight * 0.08f, 0.94f + highlight * 0.06f);
        delegate.color((tint >> 16 & 255) * red / 255, (tint >> 8 & 255) * green / 255,
                (tint & 255) * blue / 255, alpha);
        return this;
    }

    @Override public VertexConsumer uv(float u, float v) { delegate.uv(u, v); return this; }
    @Override public VertexConsumer overlayCoords(int u, int v) { delegate.overlayCoords(u, v); return this; }
    @Override public VertexConsumer uv2(int u, int v) { delegate.uv2(u, v); return this; }
    @Override public VertexConsumer normal(float horizontal, float vertical, float depth) {
        delegate.normal(horizontal, vertical, depth);
        return this;
    }
    @Override public void endVertex() { delegate.endVertex(); }
    @Override public void defaultColor(int red, int green, int blue, int alpha) {
        delegate.defaultColor(red, green, blue, alpha);
    }
    @Override public void unsetDefaultColor() { delegate.unsetDefaultColor(); }
}
