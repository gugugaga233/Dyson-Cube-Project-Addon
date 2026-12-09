package com.gugugaga233.dysoncubeprojectaddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

/** Render types shared by the addon hologram and multiblock renderers. */
public final class DCPRenderTypes {
    private static RenderType DYSON_SUN;
    private static RenderType HOLOGRAM;
    private static RenderType HOLO_HEX;
    private static RenderType RAIL_ELECTRIC_LINES;
    private static RenderType RAIL_BEAM;

    private DCPRenderTypes() {
    }

    private static RenderType create(String name, RenderStateShard.ShaderStateShard shader) {
        RenderStateShard.TransparencyStateShard transparency =
                new RenderStateShard.TransparencyStateShard(
                        "dcp_translucent",
                        () -> {
                            RenderSystem.enableBlend();
                            RenderSystem.defaultBlendFunc();
                        },
                        RenderSystem::disableBlend);
        RenderType.CompositeState state = RenderType.CompositeState.builder()
                .setShaderState(shader)
                .setTransparencyState(transparency)
                .setDepthTestState(new RenderStateShard.DepthTestStateShard("lequal", 515))
                .setCullState(new RenderStateShard.CullStateShard(false))
                .setWriteMaskState(new RenderStateShard.WriteMaskStateShard(true, false))
                .createCompositeState(true);
        return RenderType.create(name, DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS,
                256, false, true, state);
    }

    public static RenderType dysonSun() {
        if (DYSON_SUN == null) DYSON_SUN = create("dysoncubeproject_sun",
                new RenderStateShard.ShaderStateShard(() -> DCPShaders.DYSON_SUN));
        return DYSON_SUN;
    }

    public static RenderType hologram() {
        if (HOLOGRAM == null) HOLOGRAM = create("dysoncubeproject_hologram",
                new RenderStateShard.ShaderStateShard(() -> DCPShaders.HOLOGRAM));
        return HOLOGRAM;
    }

    public static RenderType railElectricLines() {
        if (RAIL_ELECTRIC_LINES == null) RAIL_ELECTRIC_LINES = create("dysoncubeproject_rail_electric_lines",
                new RenderStateShard.ShaderStateShard(() -> DCPShaders.RAIL_ELECTRIC));
        return RAIL_ELECTRIC_LINES;
    }

    public static RenderType holoHex() {
        if (HOLO_HEX == null) HOLO_HEX = create("dysoncubeproject_holo_hex",
                new RenderStateShard.ShaderStateShard(() -> DCPShaders.HOLO_HEX));
        return HOLO_HEX;
    }

    public static RenderType railBeam() {
        if (RAIL_BEAM == null) RAIL_BEAM = create("dysoncubeproject_rail_beam",
                new RenderStateShard.ShaderStateShard(() -> DCPShaders.RAIL_BEAM));
        return RAIL_BEAM;
    }
}
