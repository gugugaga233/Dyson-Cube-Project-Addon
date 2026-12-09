package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenCosmicMiningHubPacket;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CosmicMiningAE2ScreenInteractionTest {
    private static final String LONG_NAME = "深层矿产统一存储资源名称".repeat(5) + "终";

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @CsvSource({"640,360", "400,250", "240,160"})
    void nameWheelReachesTheFinalChineseGlyphAtEveryPanelScale(int width, int height)
            throws ReflectiveOperationException {
        Fixture fixture = fixture(width, height);
        drawName(fixture);
        int maximum = stateInt(fixture.screen(), "maximum");
        assertTrue(maximum > 0);
        var bounds = CosmicMiningAE2Layout.NAME;
        double mouseX = screenX(fixture, bounds.x() + bounds.width() / 2.0D);
        double mouseY = screenY(fixture, bounds.y() + bounds.height() / 2.0D);

        for (int step = 0; step <= maximum / 24 + 1; step++) {
            assertTrue(fixture.screen().mouseScrolled(mouseX, mouseY, 0, -1));
        }
        assertEquals(maximum, stateInt(fixture.screen(), "offset"));
        drawName(fixture);

        assertEquals(LONG_NAME, fixture.graphics().text.getString());
        assertEquals(bounds.x() + bounds.width() - 5,
                fixture.graphics().textX + LONG_NAME.codePointCount(0, LONG_NAME.length()) * 9);
        float drawnRight = fixture.graphics().textPose.m30()
                + (fixture.graphics().textX + LONG_NAME.length() * 9) * fixture.viewport().scale();
        assertTrue(Math.abs(drawnRight - fixture.graphics().scissor.right()) <= 1.0F);
        assertFalse(fixture.screen().mouseScrolled(screenX(fixture, bounds.x() - 1), mouseY, 0, -1));
    }

    @Test
    void nameScrollbarCanBeGrabbedWithoutJumpingAndDraggedToBothEnds()
            throws ReflectiveOperationException {
        Fixture fixture = fixture(400, 250);
        drawName(fixture);
        var bounds = CosmicMiningAE2Layout.NAME;
        double trackY = screenY(fixture, bounds.y() + bounds.height() - 1);

        assertTrue(fixture.screen().mouseClicked(screenX(fixture, bounds.x() + 20), trackY, 0));
        assertEquals(0, stateInt(fixture.screen(), "offset"));
        assertTrue(fixture.screen().mouseDragged(
                screenX(fixture, bounds.x() + bounds.width() + 100), trackY, 0, 0, 0));
        assertEquals(stateInt(fixture.screen(), "maximum"), stateInt(fixture.screen(), "offset"));
        assertTrue(fixture.screen().mouseDragged(screenX(fixture, bounds.x() - 100), trackY, 0, 0, 0));
        assertEquals(0, stateInt(fixture.screen(), "offset"));
        assertTrue(fixture.screen().mouseReleased(screenX(fixture, bounds.x()), trackY, 0));
        assertFalse(fixture.screen().mouseDragged(
                screenX(fixture, bounds.x() + bounds.width() + 100), trackY, 0, 0, 0));
        assertEquals(0, stateInt(fixture.screen(), "offset"));
    }

    @Test
    void selectingAnotherResourceResetsTheNameScrollBeforeItsFirstDraw()
            throws ReflectiveOperationException {
        Fixture fixture = fixture(640, 360);
        drawName(fixture);
        var name = CosmicMiningAE2Layout.NAME;
        assertTrue(fixture.screen().mouseScrolled(screenX(fixture, name.x() + 10),
                screenY(fixture, name.y() + 10), 0, -1));
        assertTrue(stateInt(fixture.screen(), "offset") > 0);

        assertTrue(fixture.screen().mouseClicked(screenX(fixture, CosmicMiningAE2Layout.LIST.x() + 10),
                screenY(fixture, CosmicMiningAE2Layout.rowY(1) + 10), 0));

        assertEquals(ResourceLocation.parse("minecraft:gold_ingot"), fixture.resources().selected());
        assertEquals(0, stateInt(fixture.screen(), "offset"));
    }

    @SuppressWarnings("unchecked")
    private static Fixture fixture(int width, int height) throws ReflectiveOperationException {
        var parent = new CosmicMiningHubScreen(0,
                new CosmicMiningHubSnapshotClientState("minecraft:overworld", 0));
        var screen = new CosmicMiningAE2Screen(parent, new ClientboundOpenCosmicMiningHubPacket());
        screen.width = width;
        screen.height = height;
        Field font = Screen.class.getDeclaredField("font");
        font.setAccessible(true);
        font.set(screen, new FixedWidthFont());
        var resources = (CosmicMiningAE2ResourceList<ResourceLocation>) field(screen, "minedList");
        var first = ResourceLocation.parse("minecraft:iron_ingot");
        var second = ResourceLocation.parse("minecraft:gold_ingot");
        resources.replace(List.of(new CosmicMiningAE2ResourceList.Entry<>(first, LONG_NAME, "Iron", LONG_NAME),
                new CosmicMiningAE2ResourceList.Entry<>(second, "金锭", "Gold", "金锭")));
        resources.select(first);
        var viewport = CosmicMiningAE2Layout.fit(width, height);
        var graphics = RecordingUiGraphics.create();
        graphics.pose().translate(viewport.left(), viewport.top(), 0);
        graphics.pose().scale(viewport.scale(), viewport.scale(), 1);
        return new Fixture(screen, resources, graphics, viewport);
    }

    private static void drawName(Fixture fixture) throws ReflectiveOperationException {
        Object state = field(fixture.screen(), "resourceNameScroll");
        Method draw = CosmicMiningAE2Screen.class.getDeclaredMethod("drawScrollableLine", GuiGraphics.class,
                Component.class, int.class, int.class, int.class, int.class, state.getClass(),
                int.class, boolean.class);
        draw.setAccessible(true);
        var bounds = CosmicMiningAE2Layout.NAME;
        draw.invoke(fixture.screen(), fixture.graphics(), Component.literal(LONG_NAME), bounds.x(), bounds.y(),
                bounds.width(), bounds.height(), state, DCPUiTheme.TEXT, true);
    }

    private static int stateInt(CosmicMiningAE2Screen screen, String name) throws ReflectiveOperationException {
        return (int) field(field(screen, "resourceNameScroll"), name);
    }

    private static Object field(Object target, String name) throws ReflectiveOperationException {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static double screenX(Fixture fixture, double localX) {
        return fixture.viewport().left() + localX * fixture.viewport().scale();
    }

    private static double screenY(Fixture fixture, double localY) {
        return fixture.viewport().top() + localY * fixture.viewport().scale();
    }

    private static final class FixedWidthFont extends Font {
        private FixedWidthFont() {
            super(id -> null, false);
        }

        @Override
        public int width(String text) {
            return text.codePointCount(0, text.length()) * 9;
        }
    }

    private record Fixture(CosmicMiningAE2Screen screen, CosmicMiningAE2ResourceList<ResourceLocation> resources,
                           RecordingUiGraphics graphics, CosmicMiningAE2Layout.Viewport viewport) {
    }
}
