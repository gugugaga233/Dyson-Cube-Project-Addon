package com.gugugaga233.dysoncubeprojectaddon.mixin;

import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerCreativeCellSafetyMixin {
    @Unique
    private long dcpAddon$lastCellSafetyWarning = -40L;

    @Inject(method = "handleSetCreativeModeSlot", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/network/protocol/game/ServerboundSetCreativeModeSlotPacket;getItem()Lnet/minecraft/world/item/ItemStack;"),
            cancellable = true)
    private void dcpAddon$protectCellContents(ServerboundSetCreativeModeSlotPacket packet, CallbackInfo callback) {
        ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).getPlayer();
        int slot = packet.getSlotNum();
        ItemStack current = slot >= 1 && slot < player.inventoryMenu.slots.size()
                ? player.inventoryMenu.getSlot(slot).getItem() : ItemStack.EMPTY;
        if (!DCPAttachments.blocksCreativeCellUpdate(current, packet.getItem())) return;
        player.inventoryMenu.sendAllDataToRemote();
        if (player.containerMenu != player.inventoryMenu) player.containerMenu.sendAllDataToRemote();
        long now = player.serverLevel().getGameTime();
        if (now < dcpAddon$lastCellSafetyWarning || now - dcpAddon$lastCellSafetyWarning >= 40L) {
            player.displayClientMessage(Component.translatable("message.dysoncubeproject.cell_creative_safety"), true);
            dcpAddon$lastCellSafetyWarning = now;
        }
        callback.cancel();
    }
}
