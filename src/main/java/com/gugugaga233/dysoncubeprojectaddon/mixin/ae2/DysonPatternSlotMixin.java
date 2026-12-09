package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.menu.slot.RestrictedInputSlot;
import appeng.api.stacks.GenericStack;
import appeng.util.inv.AppEngInternalInventory;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonPatternCodec;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonPatternEncodingLogic;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonPatternProviderLogic;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = RestrictedInputSlot.class, remap = false)
public abstract class DysonPatternSlotMixin {
    @Shadow
    private boolean allowEdit;
    @Shadow
    @Final
    private RestrictedInputSlot.PlacableItemType which;

    @Inject(method = "mayPlace", at = @At("RETURN"), cancellable = true, require = 1)
    private void dcpAddon$acceptDedicatedPattern(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        if (!DysonPatternCodec.isDedicated(stack)) return;
        var slot = (RestrictedInputSlot) (Object) this;
        var inventory = slot.getInventory();
        var menu = ((AppEngSlotAccessor) (Object) slot).dcpAddon$getMenu();
        boolean owner = inventory instanceof AppEngInternalInventory internal
                && (which == RestrictedInputSlot.PlacableItemType.PROVIDER_PATTERN
                && internal.getHost() instanceof DysonPatternProviderLogic provider
                && provider.getPatternInv() == inventory
                || which == RestrictedInputSlot.PlacableItemType.ENCODED_PATTERN
                && internal.getHost() instanceof DysonPatternEncodingLogic logic
                && logic.getEncodedPatternInv() == inventory);
        callback.setReturnValue(owner && !stack.isEmpty() && stack.getItem() != Items.AIR
                && !GenericStack.isWrapped(slot.getItem()) && allowEdit && slot.isActive() && slot.isSlotEnabled()
                && menu != null && menu.isValidForSlot(slot, stack)
                && inventory.isItemValid(((AppEngSlotAccessor) (Object) slot).dcpAddon$getInventorySlot(), stack));
    }
}
