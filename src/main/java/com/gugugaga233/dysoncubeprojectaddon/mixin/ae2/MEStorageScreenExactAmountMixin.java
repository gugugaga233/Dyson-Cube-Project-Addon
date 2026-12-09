package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.me.common.RepoSlot;
import appeng.menu.me.common.GridInventoryEntry;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountClientCache;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountOverlay;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ExactAmountTooltip;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "appeng.client.gui.me.common.MEStorageScreen", remap = false)
public abstract class MEStorageScreenExactAmountMixin {
    @WrapOperation(method = "renderSlot", at = @At(value = "INVOKE", target =
            "Lappeng/client/gui/me/common/StackSizeRenderer;renderSizeLabel(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Font;FFLjava/lang/String;Z)V"),
            remap = false, require = 1)
    private void dcpAddon$renderExactAmount(GuiGraphics graphics, Font font, float slotX, float slotY,
                                           String originalText, boolean largeFont, Operation<Void> original,
                                           @Local(argsOnly = true) Slot slot) {
        var exact = slot instanceof RepoSlot repoSlot && repoSlot.getEntry() != null
                ? dcpAddon$amount(repoSlot.getEntry()) : null;
        if (exact == null || originalText.equals("+")) {
            original.call(graphics, font, slotX, slotY, originalText, largeFont);
        } else {
            AE2ExactAmountOverlay.render(graphics, font, slotX, slotY, exact.compact(), largeFont);
        }
    }

    @ModifyExpressionValue(method = "renderGridInventoryEntryTooltip",
            at = @At(value = "INVOKE", target =
                    "Lappeng/core/localization/Tooltips;shouldShowAmountTooltip(Lappeng/api/stacks/AEKey;J)Z"),
            remap = false, require = 1)
    private boolean dcpAddon$showExactTooltip(boolean original,
                                             @Local(argsOnly = true) GridInventoryEntry entry) {
        return original || dcpAddon$amount(entry) != null;
    }

    @ModifyExpressionValue(method = "renderGridInventoryEntryTooltip",
            at = @At(value = "INVOKE", target =
                    "Lappeng/core/localization/Tooltips;getAmountTooltip(Lappeng/core/localization/ButtonToolTips;Lappeng/api/stacks/AEKey;J)Lnet/minecraft/network/chat/Component;"),
            remap = false, require = 1)
    private Component dcpAddon$exactTooltip(Component original,
                                            @Local(argsOnly = true) GridInventoryEntry entry) {
        var exact = dcpAddon$amount(entry);
        return exact == null ? original
                : AE2ExactAmountTooltip.amountLine(exact, Screen.hasShiftDown());
    }

    @WrapOperation(method = "renderGridInventoryEntryTooltip", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/GuiGraphics;renderTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;Lnet/minecraft/world/item/ItemStack;II)V"),
            remap = false, require = 1)
    private void dcpAddon$wrapItemTooltip(GuiGraphics graphics, Font font, List<Component> tooltip,
                                         Optional<TooltipComponent> image, ItemStack stack, int mouseX, int mouseY,
                                         Operation<Void> original,
                                         @Local(argsOnly = true) GridInventoryEntry entry) {
        original.call(graphics, font, AE2ExactAmountTooltip.prepareTooltip(tooltip, dcpAddon$amount(entry),
                Screen.hasShiftDown(), font, graphics.guiWidth()), image, stack, mouseX, mouseY);
    }

    @WrapOperation(method = "renderGridInventoryEntryTooltip", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/gui/GuiGraphics;renderComponentTooltip(Lnet/minecraft/client/gui/Font;Ljava/util/List;II)V"),
            remap = false, require = 1)
    private void dcpAddon$wrapFluidTooltip(GuiGraphics graphics, Font font, List<Component> tooltip,
                                          int mouseX, int mouseY, Operation<Void> original,
                                          @Local(argsOnly = true) GridInventoryEntry entry) {
        original.call(graphics, font, AE2ExactAmountTooltip.prepareTooltip(tooltip, dcpAddon$amount(entry),
                Screen.hasShiftDown(), font, graphics.guiWidth()), mouseX, mouseY);
    }

    @Inject(method = "removed", at = @At("HEAD"), remap = false, require = 1)
    private void dcpAddon$clearAmounts(CallbackInfo callback) {
        MEStorageScreen<?> screen = (MEStorageScreen<?>) (Object) this;
        AE2ExactAmountClientCache.clear(screen.getMenu().containerId);
    }

    @Unique
    private AE2ExactAmountClientCache.ExactAmount dcpAddon$amount(GridInventoryEntry entry) {
        MEStorageScreen<?> screen = (MEStorageScreen<?>) (Object) this;
        return screen.getMenu().getLinkStatus().connected()
                ? AE2ExactAmountClientCache.get(screen.getMenu().containerId, entry.getWhat()) : null;
    }
}
