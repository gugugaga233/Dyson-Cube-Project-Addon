package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.client.gui.me.items.PatternEncodingTermScreen;
import appeng.client.gui.widgets.TabButton;
import appeng.parts.encoding.EncodingMode;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = PatternEncodingTermScreen.class, remap = false)
public interface DysonPatternScreenAccessor {
    @Accessor("modeTabButtons")
    Map<EncodingMode, TabButton> dcpAddon$getModeTabs();
}
