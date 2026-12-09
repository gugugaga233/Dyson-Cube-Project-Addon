package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.AECapabilities;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.blockentity.storage.IOPortBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

final class DysonAEBlockCapabilities {
    private DysonAEBlockCapabilities() {
    }

    static void register(RegisterCapabilitiesEvent event,
                         BlockEntityType<CraftingBlockEntity> craftingType,
                         BlockEntityType<? extends IOPortBlockEntity> portType) {
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                craftingType, (unit, side) -> unit);
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                portType, (port, side) -> port);
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK,
                portType, IOPortBlockEntity::getExposedItemHandler);
    }
}
