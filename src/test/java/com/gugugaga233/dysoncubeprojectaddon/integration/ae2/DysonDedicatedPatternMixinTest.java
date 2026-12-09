package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class DysonDedicatedPatternMixinTest {
    private static final String MIXINS = "com/gugugaga233/dysoncubeprojectaddon/mixin/ae2/";

    @Test
    void inventoryAndSlotGuardsTargetRealBooleanReturnMethods() throws IOException {
        assertInjection("DysonPatternInventoryMixin", "appeng/util/inv/AppEngInternalInventory",
                "isItemValid", "(ILnet/minecraft/world/item/ItemStack;)Z");
        assertInjection("DysonPatternSlotMixin", "appeng/menu/slot/RestrictedInputSlot",
                "mayPlace", "(Lnet/minecraft/world/item/ItemStack;)Z");
        var slot = type(MIXINS + "DysonPatternSlotMixin");
        for (String field : List.of("allowEdit", "which")) {
            assertTrue(type("appeng/menu/slot/RestrictedInputSlot").fields.stream()
                    .anyMatch(candidate -> candidate.name.equals(field)));
            assertTrue(slot.fields.stream().anyMatch(candidate -> candidate.name.equals(field)));
        }
    }

    @Test
    void accessorsMatchTheCurrentAe2FieldsAndProtectedMenuMethod() throws IOException {
        var inventorySlot = type("appeng/menu/slot/AppEngSlot");
        assertTrue(inventorySlot.fields.stream().anyMatch(field -> field.name.equals("invSlot")
                && field.desc.equals("I")));
        assertTrue(inventorySlot.methods.stream().anyMatch(method -> method.name.equals("getMenu")
                && method.desc.equals("()Lappeng/menu/AEBaseMenu;")
                && (method.access & Opcodes.ACC_PROTECTED) != 0));
        var provider = type("appeng/helpers/patternprovider/PatternProviderLogic");
        assertTrue(provider.fields.stream().anyMatch(field -> field.name.equals("patterns")
                && field.desc.equals("Ljava/util/List;")));
        assertTrue(provider.fields.stream().anyMatch(field -> field.name.equals("patternInputs")
                && field.desc.equals("Ljava/util/Set;")));
        assertTrue(type("appeng/client/gui/me/items/PatternEncodingTermScreen").fields.stream()
                .anyMatch(field -> field.name.equals("modeTabButtons") && field.desc.equals("Ljava/util/Map;")));
    }

    @Test
    void dedicatedPatternsNeverRegisterAGlobalDecoderAndMenuUsesTheServerService() throws IOException {
        for (String name : List.of("DysonPatternCodec", "DysonPatternItem",
                "DysonPatternProviderLogic", "AE2Integration")) {
            var compiled = type("com/gugugaga233/dysoncubeprojectaddon/integration/ae2/" + name);
            for (var method : compiled.methods) {
                for (var instruction : method.instructions) {
                    if (instruction instanceof MethodInsnNode call) {
                        assertFalse(call.owner.equals("appeng/api/crafting/PatternDetailsHelper")
                                && call.name.equals("registerDecoder"), name);
                    }
                }
            }
        }
        var menu = type("com/gugugaga233/dysoncubeprojectaddon/integration/ae2/DysonPatternEncodingMenu");
        var encode = menu.methods.stream().filter(method -> method.name.equals("encode"))
                .findFirst().orElseThrow();
        assertTrue(calls(encode, "DysonPatternEncoder", "encodeCurrent"));
        assertTrue(calls(encode, "DysonPatternEncoder", "commitEncoding"));
        var selected = menu.methods.stream().filter(method -> method.name.equals("acceptRecipeSelection"))
                .findFirst().orElseThrow();
        assertTrue(calls(selected, "DysonPatternEncoder", "selectRecipe"));
        assertTrue(selected.instructions.iterator().hasNext());
    }

    private static boolean calls(MethodNode method, String owner, String target) {
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call && call.owner.endsWith("/" + owner)
                    && call.name.equals(target)) return true;
        }
        return false;
    }

    private static void assertInjection(String mixinName, String targetClass,
                                        String targetMethod, String descriptor) throws IOException {
        assertTrue(type(targetClass).methods.stream().anyMatch(method -> method.name.equals(targetMethod)
                && method.desc.equals(descriptor)));
        var mixin = type(MIXINS + mixinName);
        AnnotationNode injection = mixin.methods.stream().flatMap(method -> annotations(method).stream())
                .filter(annotation -> annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;"))
                .findFirst().orElseThrow();
        assertEquals(List.of(targetMethod), value(injection, "method"));
        assertEquals(1, value(injection, "require"));
        assertEquals(true, value(injection, "cancellable"));
        var target = (AnnotationNode) ((List<?>) value(injection, "at")).getFirst();
        assertEquals("RETURN", value(target, "value"));
    }

    private static List<AnnotationNode> annotations(MethodNode method) {
        List<AnnotationNode> result = new ArrayList<>();
        if (method.visibleAnnotations != null) result.addAll(method.visibleAnnotations);
        if (method.invisibleAnnotations != null) result.addAll(method.invisibleAnnotations);
        return result;
    }

    private static Object value(AnnotationNode annotation, String key) {
        for (int index = 0; index < annotation.values.size(); index += 2) {
            if (annotation.values.get(index).equals(key)) return annotation.values.get(index + 1);
        }
        return null;
    }

    private static ClassNode type(String name) throws IOException {
        try (var input = DysonDedicatedPatternMixinTest.class.getResourceAsStream("/" + name + ".class")) {
            assertNotNull(input, name);
            ClassNode result = new ClassNode();
            new ClassReader(input).accept(result, 0);
            return result;
        }
    }
}
