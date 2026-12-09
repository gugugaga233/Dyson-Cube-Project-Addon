package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import net.minecraft.world.item.crafting.CraftingRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "appeng.crafting.pattern.AECraftingPattern", remap = false)
public interface AECraftingPatternAccessor {
    @Accessor("recipe")
    CraftingRecipe dcpAddon$getRecipe();
}
