package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.BiologicalHubPersistence;
import java.math.BigInteger;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;

class BiologicalJointPersistenceTest {
    private static final UUID OWNER = UUID.fromString("cd366942-727b-4a93-b763-c3cf9ac7076f");
    private static final UUID OTHER = UUID.fromString("4b5fdd4c-566e-4fd5-aab7-b6ec88ed3803");
    private static final BlockPos CONTROLLER = new BlockPos(4, 70, 12);

    @Test
    void hugeCaptureCacheOwnerIdentityAndEnergyTravelInOneMachineItem() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var original = capture();
        original.setOwner(OWNER);
        original.selectTarget(ResourceLocation.parse("minecraft:pig"));
        original.bindJointController(CONTROLLER);
        original.setUpgradeLevels(BigInteger.valueOf(4), BigInteger.valueOf(5), BigInteger.valueOf(6));
        original.getBigEnergyStorage().receiveEnergy(new BigNumber("1e150"), false);
        ItemStack egg = new ItemStack(Items.PIG_SPAWN_EGG);
        egg.set(DataComponents.CUSTOM_NAME, Component.literal("Preserved specimen"));
        original.getOutputInventory().add(egg, new BigNumber("1e100"));
        ItemStack portable = BiologicalHubPersistence.portableStack(Blocks.CHEST, original, provider);
        var saved = portable.get(DataComponents.BLOCK_ENTITY_DATA);
        assertEquals(1, portable.getCount());
        assertFalse(saved.copyTag().contains("biologicalJointController"));
        assertFalse(saved.copyTag().contains("ae2GridNode"));
        original.releaseOwnership();
        assertFalse(original.canUse(OWNER, () -> false));

        var restored = capture();
        assertTrue(saved.loadInto(restored, provider));
        assertEquals(OWNER, restored.ownerUuid());
        assertEquals(original.machineIdentity(), restored.machineIdentity());
        assertEquals(ResourceLocation.parse("minecraft:pig"), restored.selectedTarget().id());
        assertNull(restored.jointControllerPosition());
        assertEquals(BigInteger.valueOf(4), restored.parallelUpgradeLevel());
        assertEquals(BigInteger.valueOf(5), restored.outputUpgradeLevel());
        assertEquals(BigInteger.valueOf(6), restored.energyUpgradeLevel());
        assertAmount("1e150", restored.getBigEnergyStorage().getEnergyStored());
        assertAmount("1e100", restored.getOutputInventory().total());
        assertTrue(ItemStack.isSameItemSameComponents(egg, restored.getOutputInventory().entries().getFirst().stack()));
        assertTrue(restored.canUse(OWNER, () -> false));
        assertFalse(restored.canUse(OTHER, () -> false));
    }

    @Test
    void processingPortableItemRetainsEveryInputAndThePlayersFixedChoice() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var original = processor();
        original.setOwner(OWNER);
        original.bindJointController(CONTROLLER);
        original.selectOutput(ResourceLocation.parse("minecraft:pig"), new ItemStack(Items.PORKCHOP));
        for (int slot = 0; slot < 9; slot++) {
            original.input().setStackInSlot(slot, new ItemStack(Items.PIG_SPAWN_EGG, slot + 1));
        }
        original.getOutputInventory().add(new ItemStack(Items.PORKCHOP), new BigNumber("3e1000"));
        original.getBigEnergyStorage().receiveEnergy(BigNumber.valueOf(300_000), false);
        original.toggleRunning();
        var portable = BiologicalHubPersistence.portableStack(Blocks.FURNACE, original, provider);
        var restored = processor();
        portable.get(DataComponents.BLOCK_ENTITY_DATA).loadInto(restored, provider);

        for (int slot = 0; slot < 9; slot++) {
            assertTrue(ItemStack.isSameItemSameComponents(original.input().getStackInSlot(slot),
                    restored.input().getStackInSlot(slot)));
            assertEquals(slot + 1, restored.input().getStackInSlot(slot).getCount());
        }
        assertFalse(restored.isRunning());
        assertNull(restored.jointControllerPosition());
        assertEquals(original.machineIdentity(), restored.machineIdentity());
        assertEquals(original.saveCustomOnly(provider).getList("selectedOutputs", 10),
                restored.saveCustomOnly(provider).getList("selectedOutputs", 10));
        assertAmount("3e1000", restored.getOutputInventory().total());
        assertAmount("300000", restored.getBigEnergyStorage().getEnergyStored());
    }

    @Test
    void worldReloadKeepsLinksButPortableMembersStartStandaloneWithoutChangingIdentity() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var original = capture();
        original.setOwner(OWNER);
        original.bindJointController(CONTROLLER);
        var worldReload = capture();
        worldReload.loadCustomOnly(original.saveCustomOnly(provider), provider);
        assertEquals(CONTROLLER, worldReload.jointControllerPosition());
        assertEquals(original.machineIdentity(), worldReload.machineIdentity());
        var moved = capture();
        moved.loadCustomOnly(original.portableData(provider), provider);
        assertNull(moved.jointControllerPosition());
        assertEquals(original.machineIdentity(), moved.machineIdentity());
    }

    @Test
    void controllerPortableStatePreservesMembersAndEnergyButCannotRunWithoutTheStructure() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var controller = controller(CONTROLLER);
        controller.setOwner(OWNER);
        UUID captureId = UUID.randomUUID();
        UUID processingId = UUID.randomUUID();
        CompoundTag state = controller.saveCustomOnly(provider);
        state.putBoolean("jointAssembled", true);
        state.putUUID("jointCaptureIdentity", captureId);
        state.putUUID("jointProcessorIdentity", processingId);
        controller.loadCustomOnly(state, provider);
        controller.getBigEnergyStorage().receiveEnergy(new BigNumber("1e100"), false);
        CompoundTag portable = controller.portableData(provider);
        var restored = controller(CONTROLLER.east(4));
        restored.loadCustomOnly(portable, provider);
        CompoundTag saved = restored.saveCustomOnly(provider);

        assertTrue(saved.getBoolean("jointAssembled"));
        assertEquals(captureId, saved.getUUID("jointCaptureIdentity"));
        assertEquals(processingId, saved.getUUID("jointProcessorIdentity"));
        assertEquals(controller.machineIdentity(), restored.machineIdentity());
        assertEquals(CONTROLLER.east(4), restored.getBlockPos());
        assertAmount("1e100", restored.getBigEnergyStorage().getEnergyStored());
        assertFalse(restored.operates(capture()));
    }

    @Test
    void reloadingOnlyOneLinkedMemberDoesNotCreateTheOtherFromTheOldLayout() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        for (String linked : new String[]{"Capture", "Processor"}) {
            var original = controller(CONTROLLER);
            CompoundTag state = original.saveCustomOnly(provider);
            state.putBoolean("jointAssembled", true);
            state.putLong("joint" + linked + "Position", CONTROLLER.east(7).above(2).asLong());
            state.putUUID("joint" + linked + "Identity", UUID.randomUUID());
            original.loadCustomOnly(state, provider);
            var restored = controller(CONTROLLER);
            restored.loadCustomOnly(original.saveCustomOnly(provider), provider);
            CompoundTag saved = restored.saveCustomOnly(provider);

            assertEquals(state.getLong("joint" + linked + "Position"), saved.getLong("joint" + linked + "Position"));
            assertEquals(state.getUUID("joint" + linked + "Identity"), saved.getUUID("joint" + linked + "Identity"));
            assertFalse(saved.contains("joint" + (linked.equals("Capture") ? "Processor" : "Capture") + "Position"));
        }
    }

    @Test
    void oldSavesGetDistinctStableMachineIdentitiesAndRevokedTeamAccessIsNotCached() {
        var provider = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var first = capture();
        var second = capture();
        first.loadCustomOnly(new CompoundTag(), provider);
        second.loadCustomOnly(new CompoundTag(), provider);
        assertNotEquals(first.machineIdentity(), second.machineIdentity());
        first.setOwner(OWNER);
        assertTrue(first.canUse(OTHER, () -> true));
        assertFalse(first.canUse(OTHER, () -> false));
        assertTrue(first.canUse(OWNER, () -> false));
        var restored = capture();
        restored.loadCustomOnly(first.saveCustomOnly(provider), provider);
        assertEquals(first.machineIdentity(), restored.machineIdentity());
        assertFalse(restored.canUse(OTHER, () -> false));
    }

    private static BiologicalCatchHubBlockEntity capture() {
        return new BiologicalCatchHubBlockEntity(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
    }

    private static BiologicalProcessingHubBlockEntity processor() {
        return new BiologicalProcessingHubBlockEntity(BlockEntityType.FURNACE, BlockPos.ZERO, Blocks.FURNACE.defaultBlockState());
    }

    private static BiologicalJointControllerBlockEntity controller(BlockPos pos) {
        return new BiologicalJointControllerBlockEntity(BlockEntityType.CHEST, pos, Blocks.CHEST.defaultBlockState());
    }

    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, new BigNumber(expected).compareTo(actual));
    }
}
