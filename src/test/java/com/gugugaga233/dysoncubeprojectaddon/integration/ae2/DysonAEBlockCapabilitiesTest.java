package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.AECapabilities;
import appeng.blockentity.crafting.CraftingBlockEntity;
import java.lang.reflect.Constructor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.GameData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@Isolated("Creates addon block-entity types for capability registration")
class DysonAEBlockCapabilitiesTest {
    @Test
    void customTypesRegisterTheirOwnNodesAndPortInventory() throws Exception {
        var crafting = Blocks.WHITE_WOOL;
        var parallel = Blocks.ORANGE_WOOL;
        var port = Blocks.MAGENTA_WOOL;
        BlockEntityType<CraftingBlockEntity> craftingType;
        BlockEntityType<DysonIOPortBlockEntity> portType;
        GameData.unfreezeData();
        try {
            craftingType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                    ResourceLocation.parse("dyson_capability_test:crafting"),
                    BlockEntityType.Builder.<CraftingBlockEntity>of(
                            (pos, state) -> null, crafting, parallel).build(null));
            portType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                    ResourceLocation.parse("dyson_capability_test:port"),
                    BlockEntityType.Builder.<DysonIOPortBlockEntity>of(
                            (pos, state) -> null, port).build(null));
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }

        Constructor<RegisterCapabilitiesEvent> constructor = RegisterCapabilitiesEvent.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        RegisterCapabilitiesEvent event = constructor.newInstance();
        assertFalse(event.isBlockRegistered(AECapabilities.IN_WORLD_GRID_NODE_HOST, crafting));
        assertFalse(event.isBlockRegistered(AECapabilities.IN_WORLD_GRID_NODE_HOST, parallel));
        assertFalse(event.isBlockRegistered(AECapabilities.IN_WORLD_GRID_NODE_HOST, port));

        DysonAEBlockCapabilities.register(event, craftingType, portType);

        assertTrue(event.isBlockRegistered(AECapabilities.IN_WORLD_GRID_NODE_HOST, crafting));
        assertTrue(event.isBlockRegistered(AECapabilities.IN_WORLD_GRID_NODE_HOST, parallel));
        assertTrue(event.isBlockRegistered(AECapabilities.IN_WORLD_GRID_NODE_HOST, port));
        assertTrue(event.isBlockRegistered(Capabilities.ItemHandler.BLOCK, port));
        assertFalse(event.isBlockRegistered(Capabilities.ItemHandler.BLOCK, crafting));
        assertFalse(event.isBlockRegistered(Capabilities.ItemHandler.BLOCK, parallel));

        var unit = new CraftingBlockEntity(craftingType, BlockPos.ZERO, crafting.defaultBlockState()) {
            @Override
            public boolean isFormed() {
                return false;
            }
        };
        assertSame(unit, AECapabilities.IN_WORLD_GRID_NODE_HOST.getCapability(null, BlockPos.ZERO,
                crafting.defaultBlockState(), unit, null));
        var replacement = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
        assertNull(AECapabilities.IN_WORLD_GRID_NODE_HOST.getCapability(null, BlockPos.ZERO,
                crafting.defaultBlockState(), replacement, null));
        assertNull(AECapabilities.IN_WORLD_GRID_NODE_HOST.getCapability(null, BlockPos.ZERO,
                port.defaultBlockState(), replacement, null));
        for (Direction side : Direction.values()) {
            assertNull(Capabilities.ItemHandler.BLOCK.getCapability(null, BlockPos.ZERO,
                    port.defaultBlockState(), replacement, side));
        }
    }
}

