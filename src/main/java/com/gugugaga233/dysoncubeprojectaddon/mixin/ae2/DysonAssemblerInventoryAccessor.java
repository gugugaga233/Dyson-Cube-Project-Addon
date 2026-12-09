package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.blockentity.crafting.MolecularAssemblerBlockEntity;
import net.minecraft.world.inventory.CraftingContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = MolecularAssemblerBlockEntity.class, remap = false)
public interface DysonAssemblerInventoryAccessor {
    @Accessor("craftingInv")
    CraftingContainer dcpAddon$getCraftingInventory();
}
