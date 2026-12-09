package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.Test;

class PrimordialQiChoiceScreenRenderTest {
    @Test
    void customContentUsesTheSingleInheritedScreenBackgroundPass() throws NoSuchMethodException {
        assertEquals(Screen.class, PrimordialQiChoiceScreen.class
                .getMethod("render", GuiGraphics.class, int.class, int.class, float.class)
                .getDeclaringClass());
        assertEquals(PrimordialQiChoiceScreen.class, PrimordialQiChoiceScreen.class
                .getMethod("renderBackground", GuiGraphics.class, int.class, int.class, float.class)
                .getDeclaringClass());
    }
}
