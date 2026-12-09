package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import java.lang.reflect.Field;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import sun.misc.Unsafe;

class DCPUiThemeClipTest {
    @ParameterizedTest
    @ValueSource(floats = {0.3F, 0.5F, 0.8F, 1.0F})
    void translatedAndScaledChineseRowsClipWhereTheirTextIsActuallyDrawn(float scale) {
        RecordingUiGraphics graphics = RecordingUiGraphics.create();
        graphics.pose().translate(101, 43, 0);
        graphics.pose().scale(scale, scale, 1);
        Matrix4f originalPose = new Matrix4f(graphics.pose().last().pose());
        Component name = Component.literal("深层矿产统一存储资源名称");

        DCPUiTheme.drawClippedString(graphics, null, name, 51, 186, 155, 12, DCPUiTheme.TEXT);

        assertEquals((int) Math.floor(101 + 51 * scale), graphics.scissor.left());
        assertEquals((int) Math.floor(43 + 186 * scale), graphics.scissor.top());
        assertEquals((int) Math.ceil(101 + 206 * scale), graphics.scissor.right());
        assertEquals((int) Math.ceil(43 + 198 * scale), graphics.scissor.bottom());
        assertEquals(name, graphics.text);
        assertEquals(scale, graphics.textPose.m00(), 0.00001F);
        assertTrue(graphics.textPose.m31() + (graphics.textY + 9) * scale
                <= graphics.scissor.bottom());
        assertEquals(originalPose, graphics.pose().last().pose());
        assertEquals(1, graphics.disabledScissors);
    }

    @Test
    void clippedTextRestoresTheScissorWhenDrawingFails() {
        RecordingUiGraphics graphics = RecordingUiGraphics.create();
        graphics.failOnDraw = true;

        assertThrows(IllegalStateException.class, () -> DCPUiTheme.drawClippedString(
                graphics, null, Component.literal("矿石"), 20, 30, 100, 12, DCPUiTheme.TEXT));

        assertEquals(1, graphics.disabledScissors);
    }
}

final class RecordingUiGraphics extends GuiGraphics {
    private PoseStack recordingPose;
    ScreenRectangle scissor;
    Component text;
    int textX;
    int textY;
    Matrix4f textPose;
    int disabledScissors;
    boolean failOnDraw;

    private RecordingUiGraphics() {
        super(null, null);
    }

    static RecordingUiGraphics create() {
        try {
            Field field = Unsafe.class.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Unsafe unsafe = (Unsafe) field.get(null);
            RecordingUiGraphics graphics = (RecordingUiGraphics) unsafe.allocateInstance(RecordingUiGraphics.class);
            graphics.recordingPose = new PoseStack();
            return graphics;
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    @Override
    public PoseStack pose() {
        return recordingPose;
    }

    @Override
    public void enableScissor(int minX, int minY, int maxX, int maxY) {
        scissor = new ScreenRectangle(minX, minY, maxX - minX, maxY - minY);
    }

    @Override
    public void disableScissor() {
        disabledScissors++;
    }

    @Override
    public void fill(int minX, int minY, int maxX, int maxY, int color) {
    }

    @Override
    public void renderOutline(int x, int y, int width, int height, int color) {
    }

    @Override
    public int drawString(Font font, Component component, int x, int y, int color, boolean shadow) {
        text = component;
        textX = x;
        textY = y;
        textPose = new Matrix4f(pose().last().pose());
        if (failOnDraw) throw new IllegalStateException("drawing failed");
        return 0;
    }
}
