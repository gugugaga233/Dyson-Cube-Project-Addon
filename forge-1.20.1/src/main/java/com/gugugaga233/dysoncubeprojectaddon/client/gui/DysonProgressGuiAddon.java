/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.hrznstudio.titanium.client.screen.addon.BasicScreenAddon
 *  com.hrznstudio.titanium.client.screen.asset.IAssetProvider
 *  com.hrznstudio.titanium.util.AssetUtil
 *  net.minecraft.ChatFormatting
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Font
 *  net.minecraft.client.gui.GuiGraphics
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.MutableComponent
 */
package com.gugugaga233.dysoncubeprojectaddon.client.gui;

import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.CosmicHeart;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.UniverseHierarchy;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.DCPUiTheme;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.world.ClientDysonSphere;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import com.hrznstudio.titanium.client.screen.addon.BasicScreenAddon;
import com.hrznstudio.titanium.client.screen.asset.IAssetProvider;
import com.hrznstudio.titanium.util.AssetUtil;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public class DysonProgressGuiAddon
extends BasicScreenAddon {
    public static final int STATUS_POS_X = 60;
    public static final int STATUS_POS_Y = 15;
    private static final int WIDTH = 107;
    private static final int HEIGHT = 73;
    private static final int LINE_HEIGHT = 10;
    private final String dysonID;
    private List<Component> tooltipLines = List.of();

    public DysonProgressGuiAddon(String dysonID, int posX, int posY) {
        super(posX, posY);
        this.dysonID = dysonID;
        SubscribeDysonGuiAddon.subscribe(dysonID);
    }

    public int getXSize() {
        return WIDTH;
    }

    public int getYSize() {
        return HEIGHT;
    }

    public void drawForegroundLayer(GuiGraphics guiGraphics, Screen screen, IAssetProvider iAssetProvider, int guiX, int guiY, int mouseX, int mouseY, float partialTicks) {
    }

    public void drawBackgroundLayer(GuiGraphics guiGraphics, Screen screen, IAssetProvider iAssetProvider, int guiX, int guiY, int mouseX, int mouseY, float partialTicks) {
        var clientData = ClientDysonSphere.DYSON_SPHERE_PROGRESS;
        DysonSphereStructure dyson = clientData.getSpheres()
                .computeIfAbsent(this.dysonID, s -> new DysonSphereStructure());
        CosmicHeart heart = clientData.getCosmicHeart();
        boolean heartTarget = heart.isActive() && heart.isTargetFor(this.dysonID);
        Font font = Minecraft.getInstance().font;
        int x = this.getPosX() + guiX;
        int top = this.getPosY() + guiY;
        dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger wrapped = dyson.getTotalWrappedExact();
        dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger hierarchyEffectLayers = heart.getHierarchyEffectLayersExact();
        dyson.setCosmicHeartOutputLayers(
                heart.getModificationCountExact(CosmicHeart.RuleModification.ALL_STAR_OUTPUT_X2));
        UniverseHierarchy.Level hierarchy = UniverseHierarchy.getUnlockedLevel(wrapped);
        String batch = NumberUtils.getDisplayAbsoluteInteger(
                UniverseHierarchy.effectiveBatchSize(wrapped, hierarchyEffectLayers));
        String next = NumberUtils.getDisplayAbsoluteInteger(UniverseHierarchy.nextBatchThreshold(wrapped));

        String power = NumberUtils.getFormatedBigNumber(dyson.getRawEnergy());
        String beams = heartTarget ? heart.getBeamProgressDisplay()
                : NumberUtils.getFormatedBigNumber(dyson.getBeams()) + "/"
                        + NumberUtils.getFormatedBigNumber(dyson.getRequiredBeams());
        String sails = heartTarget ? heart.getSolarPanelProgressDisplay()
                : NumberUtils.getFormatedBigNumber(dyson.getSolarPanels()) + "/"
                        + NumberUtils.getFormatedBigNumber(dyson.getRequiredSolarPanels());
        String progress = new DecimalFormat().format(dyson.getProgress() * 100.0);
        String calculationCompleted = NumberUtils.getDisplayAbsoluteInteger(
                dyson.getCalculationCompletedExact());
        String calculationCapacity = NumberUtils.getDisplayAbsoluteInteger(
                dyson.getCalculationCapacityExact());
        Component calculation = heartTarget
                ? Component.translatable("gui.dysoncubeproject.cosmic_heart.structure_redirected",
                        heart.getBatchCountDisplay())
                : Component.translatable(
                        "gui.dysoncubeproject.calculation.state." + dyson.getCalculationState(),
                        calculationCompleted, calculationCapacity);

        DCPUiTheme.drawPanel(guiGraphics, x - 3, top - 3, WIDTH + 6, HEIGHT + 6,
                DCPContent.CYAN_COLOR);
        AssetUtil.drawHorizontalLine(guiGraphics, x - 4, x + WIDTH + 4, top - 4, DCPContent.CYAN_COLOR);
        AssetUtil.drawHorizontalLine(guiGraphics, x - 4, x + WIDTH + 4, top + HEIGHT + 4, DCPContent.CYAN_COLOR);
        AssetUtil.drawVerticalLine(guiGraphics, x - 4, top - 4, top + HEIGHT + 4, DCPContent.CYAN_COLOR);
        AssetUtil.drawVerticalLine(guiGraphics, x + WIDTH + 4, top - 4, top + HEIGHT + 4, DCPContent.CYAN_COLOR);

        drawFitted(guiGraphics, font, Component.translatable("gui.dysoncubeproject.dyson_information"),
                x, top, 0x55FFFF);
        drawFitted(guiGraphics, font, Component.translatable("gui.dysoncubeproject.progress", progress),
                x, top + LINE_HEIGHT, 0x7FA9FF);
        drawFitted(guiGraphics, font, Component.translatable("gui.dysoncubeproject.power_gen", power),
                x, top + LINE_HEIGHT * 2, 0x7FA9FF);
        drawFitted(guiGraphics, font, Component.translatable("gui.dysoncubeproject.beams", beams),
                x, top + LINE_HEIGHT * 3, 0xA8C7FF);
        drawFitted(guiGraphics, font, Component.translatable("gui.dysoncubeproject.sails", sails),
                x, top + LINE_HEIGHT * 4, 0xA8C7FF);
        drawFitted(guiGraphics, font, Component.translatable("gui.dysoncubeproject.progress_compact",
                        hierarchy.ordinal() + 1, batch),
                x, top + LINE_HEIGHT * 5, 0x66FF99);
        drawFitted(guiGraphics, font, calculation,
                x, top + LINE_HEIGHT * 6, 0xFFD166);

        List<Component> details = new ArrayList<>();
        details.add(Component.translatable("gui.dysoncubeproject.dyson_information").withStyle(ChatFormatting.AQUA));
        details.add(Component.translatable("gui.dysoncubeproject.progress", progress));
        details.add(Component.translatable("gui.dysoncubeproject.power_gen", power));
        details.add(Component.translatable("gui.dysoncubeproject.power_con",
                NumberUtils.getFormatedBigNumber(dyson.getLastConsumedEnergy())));
        details.add(Component.translatable("gui.dysoncubeproject.beams", beams));
        details.add(Component.translatable("gui.dysoncubeproject.sails", sails));
        details.add(Component.translatable("gui.dysoncubeproject.progress_hierarchy",
                hierarchy.ordinal() + 1, Component.translatable("gui.dysoncubeproject.hierarchy."
                        + hierarchy.name().toLowerCase(java.util.Locale.ROOT))));
        details.add(Component.translatable("gui.dysoncubeproject.progress_batch", batch)
                .withStyle(ChatFormatting.GREEN));
        details.add(Component.translatable(UniverseHierarchy.isBatchSizeCapped(
                        wrapped, hierarchyEffectLayers)
                ? "gui.dysoncubeproject.progress_batch_capped"
                : "gui.dysoncubeproject.progress_batch_next", next).withStyle(ChatFormatting.GRAY));
        details.add(Component.translatable("gui.dysoncubeproject.progress_aggregate")
                .withStyle(ChatFormatting.DARK_GRAY));
        if (heartTarget) {
            details.add(Component.translatable("gui.dysoncubeproject.cosmic_heart.structure_redirected",
                    heart.getBatchCountDisplay()).withStyle(ChatFormatting.GOLD));
            details.add(Component.translatable("gui.dysoncubeproject.cosmic_heart.precision_hint")
                    .withStyle(ChatFormatting.GRAY));
        }
        if (dyson.getSolarPanels().compareTo(dyson.getSupportedSolarPanels()) >= 0
                && dyson.getBeams().compareTo(dyson.getRequiredBeams()) < 0) {
            details.add(Component.translatable("gui.dysoncubeproject.needs_more_beams")
                    .withStyle(ChatFormatting.RED));
        }
        this.tooltipLines = List.copyOf(details);
    }

    private static void drawFitted(GuiGraphics graphics, Font font, Component text,
                                   int x, int y, int color) {
        DCPUiTheme.drawFitted(graphics, font, text, x, y, WIDTH, color);
    }

    @Override
    public List<Component> getTooltipLines() {
        return this.tooltipLines;
    }

}
