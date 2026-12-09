package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.storage.cells.ISaveProvider;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import sonar.fluxnetworks.api.energy.BigNumber;

class DysonIOPortPersistenceTest {
    private static final ResourceLocation IRON = ResourceLocation.parse("minecraft:iron_ingot");

    @Test
    void cellMutationInvokesItsHostSaveProvider() {
        AtomicInteger saveCalls = new AtomicInteger();
        ISaveProvider provider = saveCalls::incrementAndGet;
        ItemStack stack = new ItemStack(Items.STONE);
        DysonStorageCellInventory cell = new DysonStorageCellInventory(stack, provider,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);

        assertEquals(0, BigNumber.valueOf(12).compareTo(
                cell.insertExact(IRON, BigNumber.valueOf(12), false)));

        assertEquals(1, saveCalls.get());
        DysonStorageCellInventory reloaded = new DysonStorageCellInventory(stack, null,
                DysonStorageCellInventory.Kind.ITEM, true, DysonBatchTestSupport.CONTENTS);
        assertEquals(0, BigNumber.valueOf(12).compareTo(reloaded.getExactAmount(IRON)));
    }

    @Test
    void ioPortCellFactoryPassesThePortSaveCallbackToAe2() throws IOException {
        ClassNode port = readClass("com/gugugaga233/dysoncubeprojectaddon/integration/ae2/DysonIOPortBlockEntity");
        MethodNode factory = port.methods.stream()
                .filter(method -> method.name.equals("createDysonCellView"))
                .findFirst().orElseThrow();

        int handlerCalls = 0;
        boolean passesSaveChanges = false;
        for (AbstractInsnNode instruction : factory.instructions) {
            if (instruction instanceof MethodInsnNode call
                    && call.owner.equals("com/gugugaga233/dysoncubeprojectaddon/integration/ae2/DysonStorageCellHandler")
                    && call.name.equals("getCellInventory")) {
                handlerCalls++;
            }
            if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                for (Object argument : dynamic.bsmArgs) {
                    if (argument instanceof Handle handle
                            && handle.getTag() == Opcodes.H_INVOKEVIRTUAL
                            && handle.getName().equals("saveChanges")
                            && handle.getDesc().equals("()V")) {
                        passesSaveChanges = true;
                    }
                }
            }
        }

        assertEquals(1, handlerCalls);
        assertTrue(passesSaveChanges);
    }

    private static ClassNode readClass(String internalName) throws IOException {
        try (InputStream stream = DysonIOPortPersistenceTest.class
                .getResourceAsStream("/" + internalName + ".class")) {
            assertNotNull(stream);
            ClassNode result = new ClassNode();
            new ClassReader(stream).accept(result, ClassReader.SKIP_DEBUG);
            return result;
        }
    }
}
