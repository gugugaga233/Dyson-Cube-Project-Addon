package com.gugugaga233.dysoncubeprojectaddon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class ServerCreativeCellSafetyMixinTest {
    @Test
    void guardRunsAfterServerThreadValidationAndBeforeVanillaReadsTheClientStack() throws IOException {
        ClassNode vanilla = bytecode("net/minecraft/server/network/ServerGamePacketListenerImpl");
        MethodNode handler = vanilla.methods.stream()
                .filter(method -> method.name.equals("handleSetCreativeModeSlot")).findFirst().orElseThrow();
        int threadCheck = -1;
        int stackRead = -1;
        for (int index = 0; index < handler.instructions.size(); index++) {
            if (!(handler.instructions.get(index) instanceof MethodInsnNode call)) continue;
            if (call.name.equals("ensureRunningOnSameThread")) threadCheck = index;
            if (call.owner.equals("net/minecraft/network/protocol/game/ServerboundSetCreativeModeSlotPacket")
                    && call.name.equals("itemStack")) stackRead = index;
        }
        assertTrue(threadCheck >= 0);
        assertTrue(stackRead > threadCheck);

        ClassNode mixin = bytecode("com/gugugaga233/dysoncubeprojectaddon/mixin/ServerCreativeCellSafetyMixin");
        MethodNode protection = mixin.methods.stream()
                .filter(method -> method.name.equals("dcpAddon$protectCellContents")).findFirst().orElseThrow();
        List<AnnotationNode> annotations = new ArrayList<>();
        if (protection.visibleAnnotations != null) annotations.addAll(protection.visibleAnnotations);
        if (protection.invisibleAnnotations != null) annotations.addAll(protection.invisibleAnnotations);
        AnnotationNode injection = annotations.stream()
                .filter(annotation -> annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;"))
                .findFirst().orElseThrow();
        assertEquals(List.of("handleSetCreativeModeSlot"), value(injection, "method"));
        assertEquals(true, value(injection, "cancellable"));
        assertEquals(1, value(injection, "require"));
        AnnotationNode target = (AnnotationNode) ((List<?>) value(injection, "at")).getFirst();
        assertEquals("INVOKE", value(target, "value"));
        assertEquals("Lnet/minecraft/network/protocol/game/ServerboundSetCreativeModeSlotPacket;"
                + "itemStack()Lnet/minecraft/world/item/ItemStack;", value(target, "target"));
    }

    private static Object value(AnnotationNode annotation, String key) {
        for (int index = 0; index < annotation.values.size(); index += 2) {
            if (annotation.values.get(index).equals(key)) return annotation.values.get(index + 1);
        }
        return null;
    }

    private static ClassNode bytecode(String name) throws IOException {
        try (var stream = ServerCreativeCellSafetyMixinTest.class.getResourceAsStream("/" + name + ".class")) {
            assertNotNull(stream);
            ClassNode result = new ClassNode();
            new ClassReader(stream).accept(result, 0);
            return result;
        }
    }
}
