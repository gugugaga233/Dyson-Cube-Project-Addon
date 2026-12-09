package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.StringSplitter;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class AE2ExactAmountTooltipTest {
    @Test
    void productionTooltipEntryReadsShiftAndCallsTheTestedExpandedBranch() throws IOException {
        ClassNode tooltip = bytecode(AE2ExactAmountTooltip.class.getName().replace('.', '/'));
        MethodNode entry = tooltip.methods.stream().filter(method -> method.name.equals("appendExactAmount")
                && !method.desc.contains(";Z)")).findFirst().orElseThrow();

        assertTrue(calls(entry, "net/minecraft/client/gui/screens/Screen", "hasShiftDown"));
        assertTrue(calls(entry, tooltip.name, "appendExactAmount"));

        ClassNode mixin = bytecode(
                "com/gugugaga233/dysoncubeprojectaddon/mixin/ae2/MEStorageScreenExactAmountMixin");
        for (String name : List.of("dcpAddon$exactTooltip", "dcpAddon$wrapItemTooltip", "dcpAddon$wrapFluidTooltip")) {
            MethodNode method = mixin.methods.stream().filter(candidate -> candidate.name.equals(name))
                    .findFirst().orElseThrow();
            assertTrue(calls(method, "net/minecraft/client/gui/screens/Screen", "hasShiftDown"), name);
            assertTrue(calls(method, tooltip.name,
                    name.equals("dcpAddon$exactTooltip") ? "amountLine" : "prepareTooltip"), name);
        }
    }

    @Test
    void bothWrappingHooksMatchTheActualAe2TooltipRenderingCalls() throws IOException {
        ClassNode screen = bytecode("appeng/client/gui/me/common/MEStorageScreen");
        MethodNode render = screen.methods.stream()
                .filter(method -> method.name.equals("renderGridInventoryEntryTooltip"))
                .findFirst().orElseThrow();

        assertTrue(calls(render, "net/minecraft/client/gui/GuiGraphics", "renderTooltip"));
        assertTrue(calls(render, "net/minecraft/client/gui/GuiGraphics", "renderComponentTooltip"));
    }

    @Test
    void dysonTerminalOverrideUsesTheSharedShiftEntryAndWrapsItsWholeTooltip() throws IOException {
        String helper = AE2ExactAmountTooltip.class.getName().replace('.', '/');
        ClassNode screen = bytecode(
                "com/gugugaga233/dysoncubeprojectaddon/integration/ae2/client/DysonAETerminalScreen");
        MethodNode append = screen.methods.stream().filter(method -> method.name.equals("appendExactAmount"))
                .findFirst().orElseThrow();
        MethodNode render = screen.methods.stream()
                .filter(method -> method.name.equals("renderGridInventoryEntryTooltip"))
                .findFirst().orElseThrow();

        assertTrue(calls(append, helper, "appendExactAmount"));
        assertTrue(calls(render, helper, "wrapLines"));
        assertTrue(calls(render, screen.name, "appendExactAmount"));
    }

    @Test
    void absentExactInventoryLeavesTheNativeTooltipUntouched() {
        List<Component> original = List.of(Component.literal("Native AE amount"));

        assertSame(original, AE2ExactAmountTooltip.prepareTooltip(original, null, false, null, 320));
        assertSame(original, AE2ExactAmountTooltip.prepareTooltip(original, null, true, null, 320));
    }

    @Test
    void approximateUnitConversionsKeepTheirMarkerWhenShiftIsPressed() {
        var amount = new AE2ExactAmountClientCache.ExactAmount(
                "≈0.3333333333333333333333333333333333", "≈0.333", "1");
        List<Component> tooltip = new ArrayList<>();
        AE2ExactAmountTooltip.appendExactAmount(tooltip, amount, true);

        var contents = (TranslatableContents) tooltip.getFirst().getContents();
        assertEquals("gui.dysoncubeproject.ae2.approximate_amount", contents.getKey());
        assertEquals("0.3333333333333333333333333333333333", contents.getArgs()[0]);
        assertFalse(tooltip.stream().anyMatch(component -> component.getString().contains("Infinity")));
    }

    @Test
    void translatedAmountMeaningAndRawStorageAllWrapAfterTheirPrefixes() {
        Language previous = Language.getInstance();
        Language.inject(new Language() {
            @Override
            public String getOrDefault(String key, String fallback) {
                return switch (key) {
                    case "gui.dysoncubeproject.ae2.exact_amount" -> "精确数值：%s";
                    case "gui.dysoncubeproject.ae2.scientific_explanation" -> "含义：%s";
                    case "gui.dysoncubeproject.tooltip.flux_storage_value" -> "Flux 存储式：%s";
                    default -> previous.getOrDefault(key, fallback);
                };
            }

            @Override
            public boolean has(String key) {
                return previous.has(key) || key.startsWith("gui.dysoncubeproject.");
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return previous.getVisualOrder(text);
            }
        });
        try {
            String exponent = "12345678901234567890".repeat(6);
            String full = "-1.23456789123456789E" + exponent;
            var amount = new AE2ExactAmountClientCache.ExactAmount(full, "unused", "987654321 x 2^" + exponent);
            List<Component> expanded = new ArrayList<>();
            AE2ExactAmountTooltip.appendExactAmount(expanded, amount, true);
            var splitter = new StringSplitter((codePoint, style) -> codePoint > 127 ? 2.0F : 1.0F);

            for (int screenWidth : List.of(48, 81, 160, 320)) {
                List<Component> wrapped = AE2ExactAmountTooltip.wrapLines(expanded, splitter, screenWidth);
                assertTrue(wrapped.stream().allMatch(line -> splitter.stringWidth(line) <= screenWidth - 24));
                assertEquals(joinWithoutWhitespace(expanded), joinWithoutWhitespace(wrapped));
                assertTrue(joinWithoutWhitespace(wrapped).contains(full));
                assertTrue(joinWithoutWhitespace(wrapped).contains("含义："));
                assertTrue(joinWithoutWhitespace(wrapped).contains("Flux存储式："));
            }
        } finally {
            Language.inject(previous);
        }
    }

    private static String joinWithoutWhitespace(List<Component> lines) {
        return lines.stream().map(Component::getString).reduce("", String::concat).replaceAll("\\s+", "");
    }

    private static boolean calls(MethodNode method, String owner, String name) {
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode invocation
                    && invocation.owner.equals(owner) && invocation.name.equals(name)) return true;
        }
        return false;
    }

    private static ClassNode bytecode(String name) throws IOException {
        try (var stream = AE2ExactAmountTooltipTest.class.getResourceAsStream("/" + name + ".class")) {
            assertNotNull(stream, name);
            ClassNode result = new ClassNode();
            new ClassReader(stream).accept(result, 0);
            return result;
        }
    }
}
