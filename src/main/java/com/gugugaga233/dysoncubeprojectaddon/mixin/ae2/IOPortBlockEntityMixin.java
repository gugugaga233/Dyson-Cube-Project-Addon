package com.gugugaga233.dysoncubeprojectaddon.mixin.ae2;

import appeng.api.config.Settings;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.storage.cells.StorageCell;
import appeng.api.util.IConfigManager;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonExactNetworkTransfer;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonStorageCellInventory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "appeng.blockentity.storage.IOPortBlockEntity", remap = false)
public abstract class IOPortBlockEntityMixin {
    @Shadow
    @Final
    private IActionSource mySrc;

    @Shadow
    public abstract IConfigManager getConfigManager();

    @Unique
    private DysonExactNetworkTransfer.TickContext dcpAddon$exactContext;

    @Unique
    private boolean dcpAddon$exactChanged;

    @Inject(method = "tickingRequest", at = @At("HEAD"), remap = false, require = 1)
    private void dcpAddon$beginExactTick(IGridNode node, int ticksSinceLastCall,
                                        CallbackInfoReturnable<TickRateModulation> callback) {
        dcpAddon$exactContext = null;
        dcpAddon$exactChanged = false;
    }

    @Inject(method = "tickingRequest", at = @At("RETURN"), cancellable = true, remap = false, require = 1)
    private void dcpAddon$finishExactTick(IGridNode node, int ticksSinceLastCall,
                                         CallbackInfoReturnable<TickRateModulation> callback) {
        if (dcpAddon$exactChanged) callback.setReturnValue(TickRateModulation.URGENT);
    }

    @Inject(method = "transferContents", at = @At("HEAD"), cancellable = true, remap = false, require = 1)
    private void dcpAddon$transferExactCell(IGrid grid, StorageCell cell, long operations,
                                           CallbackInfoReturnable<Long> callback) {
        if (!(cell instanceof DysonStorageCellInventory)) return;
        if (dcpAddon$exactContext == null) {
            dcpAddon$exactContext = new DysonExactNetworkTransfer.TickContext(grid);
        }
        DysonExactNetworkTransfer.PortTransfer result = DysonExactNetworkTransfer.transferNativePortCell(
                dcpAddon$exactContext, cell, getConfigManager().getSetting(Settings.OPERATION_MODE),
                grid.getEnergyService(), mySrc);
        dcpAddon$exactChanged |= result.changed();
        callback.setReturnValue(operations);
    }
}
