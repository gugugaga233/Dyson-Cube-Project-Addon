package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.menu.AEBaseMenu;
import appeng.menu.slot.AppEngSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = AppEngSlot.class, remap = false)
public interface AppEngSlotAccessor {
    @Invoker("getMenu")
    AEBaseMenu dcpAddon$getMenu();

    @Accessor("invSlot")
    int dcpAddon$getInventorySlot();
}
