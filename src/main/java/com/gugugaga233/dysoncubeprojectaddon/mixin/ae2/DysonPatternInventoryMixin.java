package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.util.inv.AppEngInternalInventory;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonPatternCodec;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonPatternProviderLogic;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = AppEngInternalInventory.class, remap = false)
public abstract class DysonPatternInventoryMixin {
    @Inject(method = "isItemValid", at = @At("RETURN"), cancellable = true, require = 1)
    private void dcpAddon$restrictDedicatedPatterns(int slot, ItemStack stack,
                                                   CallbackInfoReturnable<Boolean> callback) {
        if (!DysonPatternCodec.isDedicated(stack)) return;
        var inventory = (AppEngInternalInventory) (Object) this;
        if (inventory.getHost() instanceof PatternProviderLogic provider
                && provider.getPatternInv() == inventory
                && !(provider instanceof DysonPatternProviderLogic)) callback.setReturnValue(false);
    }
}
