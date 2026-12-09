package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.core.localization.ButtonToolTips;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonCPUInfoBarMetricMixin;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonCPUSelectionListMixin;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.SourceInterpreter;

class DysonCraftingCPUDisplayTest {
    @Test
    void ordinaryCpuWithAlephInItsNameKeepsTextAndAnimatesEverySymbol() {
        List<Component> source = tooltip(Component.literal("Third-party ℵ₀ CPU"));
        var result = DysonCraftingCPUDisplay.symbolizeTooltip(
                DysonCraftingCPUStatus.NONE, 1L << 40, 16, source);

        assertEquals(source.stream().map(Component::getString).toList(),
                result.stream().map(Component::getString).toList());
        assertSame(source.getFirst(), DysonCraftingCPUDisplay.animateCpuName(source.getFirst()));
        assertEquals(Component.literal("CPU").getStyle().getFont(), result.getFirst().getStyle().getFont());
    }

    @Test
    void craftingUnitChangesStorageButLeavesProcessorsAndThirdPartyLines() {
        List<Component> source = tooltip(Component.literal("CPU"));
        var result = DysonCraftingCPUDisplay.symbolizeTooltip(
                new DysonCraftingCPUStatus(true, false, true, false), 1L << 40, 16, source);
        assertEquals(source.size() + 1, result.size());
        assertSame(source.get(0), result.get(0));
        assertSame(source.get(1), result.get(1));
        assertEquals("ℵ₀", argument(result.get(2), 0).getString());
        assertSame(source.get(3), result.get(3));
        assertEquals("16", argument(source.get(1), 0).getString());
        assertEquals("1099511627776", argument(source.get(2), 0).getString());
    }

    @Test
    void parallelUnitChangesProcessorsButLeavesStorage() {
        List<Component> source = tooltip(Component.literal("CPU"));
        var result = DysonCraftingCPUDisplay.symbolizeTooltip(
                new DysonCraftingCPUStatus(false, true, true, false), 8192, 16, source);
        assertEquals("ℵ₀", argument(result.get(1), 0).getString());
        assertSame(source.get(2), result.get(2));
        assertSame(source.get(3), result.get(3));
    }

    @Test
    void dualUnitsKeepSymbolsAndPlayerCapabilitiesWithoutNativeBoundaryLine() {
        List<Component> source = tooltip(Component.literal("CPU"));
        var result = DysonCraftingCPUDisplay.symbolizeTooltip(
                new DysonCraftingCPUStatus(true, true, true, true), 1L << 40, 16, source);
        assertEquals("ℵ₀", argument(result.get(1), 0).getString());
        assertEquals("ℵ₀", argument(result.get(2), 0).getString());
        assertEquals(source.size() + 1, result.size());
        assertTrue(result.get(4).getString().contains("BigNumber"));
        assertTrue(key(result.get(4)).endsWith("batch_available"));
        assertTrue(result.stream().noneMatch(line ->
                line.getContents() instanceof TranslatableContents translated
                        && translated.getKey().endsWith("native_boundary")));
    }

    @Test
    void disabledAndIncompleteBatchPathsAreExplicit() {
        List<Component> source = tooltip(Component.literal("CPU"));
        var disabled = DysonCraftingCPUDisplay.symbolizeTooltip(
                new DysonCraftingCPUStatus(true, true, false, false), 1L << 40, 16, source);
        var inactive = DysonCraftingCPUDisplay.symbolizeTooltip(
                new DysonCraftingCPUStatus(true, true, true, false), 1L << 40, 16, source);
        assertTrue(key(disabled.getLast()).endsWith("batch_disabled"));
        assertTrue(key(inactive.getLast()).endsWith("batch_requires_active_cpu"));
    }

    @Test
    void replacesMetricArgumentWhileKeepingThirdPartyStylesAndSiblings() {
        Component metric = Component.translatableWithFallback(
                        ButtonToolTips.CpuStatusCoProcessor.getTranslationKey(), "%s co-processor",
                        Component.literal("1"))
                .withStyle(ChatFormatting.ITALIC, ChatFormatting.RED)
                .append(Component.literal(" [extension]"));
        List<Component> source = List.of(Component.literal("CPU"), metric);
        var result = DysonCraftingCPUDisplay.symbolizeTooltip(
                new DysonCraftingCPUStatus(false, true, true, false), 8192, 1, source);
        assertEquals(metric.getStyle(), result.get(1).getStyle());
        assertEquals(metric.getSiblings(), result.get(1).getSiblings());
        assertEquals("ℵ₀ co-processor [extension]", result.get(1).getString());
    }

    @Test
    void compactRowSymbolKeepsDecoratedNameContract() {
        assertEquals("ℵ₀", DysonCraftingCPUDisplay.symbolText());
        assertEquals("ℵ₀", DysonAlephSymbol.symbol().getString());
        assertEquals("ℵ₀", DysonAlephSymbol.create().getString());
        assertEquals(" [ℵ₀]", DysonAlephSymbol.bracketed().getString());
    }

    @Test
    void compactSpecialMetricsUseVanillaFontAndOrdinaryValuesRemainUntouched() {
        Component aleph = Component.literal("ℵ₀");
        Component storage = Component.literal("9.2E18");

        Component animated = DysonCraftingCPUDisplay.metricComponent(aleph);

        assertEquals("ℵ₀", animated.getString());
        assertEquals(Component.literal("CPU").getStyle().getFont(), animated.getStyle().getFont());
        assertTrue(animated.getStyle().isBold());
        assertSame(storage, DysonCraftingCPUDisplay.metricComponent(storage));
    }

    @Test
    void rowMetricsFollowTheirOwnUnitFlagsWithoutChangingCpuValues() {
        var crafting = new DysonCraftingCPUStatus(true, false, true, false);
        var parallel = new DysonCraftingCPUStatus(false, true, true, false);
        var both = new DysonCraftingCPUStatus(true, true, true, true);

        assertEquals("ℵ₀", DysonCraftingCPUDisplay.storageText(crafting, "9.2E18"));
        assertEquals("16", DysonCraftingCPUDisplay.parallelismText(crafting, "16"));
        assertEquals("8192", DysonCraftingCPUDisplay.storageText(parallel, "8192"));
        assertEquals("ℵ₀", DysonCraftingCPUDisplay.parallelismText(parallel, "9.2E18"));
        assertEquals("ℵ₀", DysonCraftingCPUDisplay.storageText(both, "9.2E18"));
        assertEquals("ℵ₀", DysonCraftingCPUDisplay.parallelismText(both, "9.2E18"));
        assertEquals("9.2E18", DysonCraftingCPUDisplay.storageText(DysonCraftingCPUStatus.NONE, "9.2E18"));
        assertEquals("16", DysonCraftingCPUDisplay.parallelismText(DysonCraftingCPUStatus.NONE, "16"));
    }

    @Test
    void finalInfoBarTextComponentUsesDysonCapabilityAfterFormatting() throws Exception {
        var bytecode = new ClassNode();
        try (var stream = DysonCPUSelectionListMixin.class.getResourceAsStream("DysonCPUSelectionListMixin.class")) {
            assertTrue(stream != null);
            new ClassReader(stream).accept(bytecode, ClassReader.SKIP_CODE);
        }
        AnnotationNode mixin = annotation(bytecode.visibleAnnotations, bytecode.invisibleAnnotations,
                "Lorg/spongepowered/asm/mixin/Mixin;");
        assertEquals("appeng.client.gui.widgets.CPUSelectionList",
                ((List<?>) annotationValue(mixin, "targets")).getFirst());

        assertMetricWrapper(bytecode, "dcpAddon$preserveSymbolicStorageMetric", 1);
        assertMetricWrapper(bytecode, "dcpAddon$preserveSymbolicParallelismMetric", 2);
        assertInfoBarMetricTarget();
        assertEquals("ℵ₀", DysonCraftingCPUDisplay.storageText(
                new DysonCraftingCPUStatus(true, false, true, false), "9.2E"));
        assertEquals("ℵ₀", DysonCraftingCPUDisplay.parallelismText(
                new DysonCraftingCPUStatus(false, true, true, false), "9.2E"));
        assertEquals("9.2E", DysonCraftingCPUDisplay.storageText(DysonCraftingCPUStatus.NONE, "9.2E"));
        assertEquals("9.2E", DysonCraftingCPUDisplay.parallelismText(DysonCraftingCPUStatus.NONE, "9.2E"));
    }

    @Test
    void ae219217CpuListKeepsWrappedStorageAndParallelMetricsAtTheirFinalCallSites()
            throws IOException, AnalyzerException {
        var target = new ClassNode();
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(
                "appeng/client/gui/widgets/CPUSelectionList.class")) {
            assertTrue(stream != null);
            new ClassReader(stream).accept(target, ClassReader.SKIP_FRAMES);
        }

        MethodNode draw = target.methods.stream()
                .filter(method -> method.name.equals("drawBackgroundLayer"))
                .filter(method -> method.desc.equals(
                        "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/renderer/Rect2i;"
                                + "Lappeng/client/Point;)V"))
                .findFirst().orElseThrow();
        List<MethodInsnNode> textMetrics = java.util.Arrays.stream(draw.instructions.toArray())
                .filter(MethodInsnNode.class::isInstance)
                .map(MethodInsnNode.class::cast)
                .filter(call -> call.owner.equals("appeng/client/gui/widgets/InfoBar"))
                .filter(call -> call.name.equals("add"))
                .filter(call -> call.desc.equals("(Ljava/lang/String;IFII)V"))
                .toList();

        assertEquals(3, textMetrics.size());
        MethodInsnNode storage = metricProducer(target.name, draw, textMetrics.get(1));
        assertEquals("appeng/client/gui/widgets/CPUSelectionList", storage.owner);
        assertEquals("formatStorage", storage.name);
        assertEquals("(Lappeng/menu/me/crafting/CraftingStatusMenu$CraftingCpuListEntry;)Ljava/lang/String;",
                storage.desc);
        MethodInsnNode parallel = metricProducer(target.name, draw, textMetrics.get(2));
        assertEquals("java/lang/String", parallel.owner);
        assertEquals("valueOf", parallel.name);
        assertEquals("(I)Ljava/lang/String;", parallel.desc);

        String entryDescriptor = "Lappeng/menu/me/crafting/CraftingStatusMenu$CraftingCpuListEntry;";
        assertEquals(1, draw.localVariables.stream()
                .filter(local -> local.desc.equals(entryDescriptor)).count());
        assertTrue(draw.localVariables.stream()
                .anyMatch(local -> local.desc.equals(entryDescriptor) && local.name.equals("cpu")));
    }

    @Test
    void finalInfoBarMetricComponentTracksOnlyTheCurrentCapability() {
        var target = new MetricTargetFixture();
        Component[] stored = new Component[1];
        DysonCraftingCPUDisplay.withSymbolicMetric(target, true, () ->
                stored[0] = DysonCraftingCPUDisplay.metricComponent(Component.literal("9.2E"), target));

        assertEquals("ℵ₀", stored[0].getString());
        assertFalse(target.dcpAddon$isSymbolicMetric());
        Component finite = Component.literal("9.2E");
        assertSame(finite, DysonCraftingCPUDisplay.metricComponent(finite, target));
    }

    private static void assertInfoBarMetricTarget() throws Exception {
        var bytecode = new ClassNode();
        try (var stream = DysonCPUInfoBarMetricMixin.class.getResourceAsStream("DysonCPUInfoBarMetricMixin.class")) {
            assertTrue(stream != null);
            new ClassReader(stream).accept(bytecode, ClassReader.SKIP_CODE);
        }
        var handler = bytecode.methods.stream()
                .filter(method -> method.name.equals("dcpAddon$addAlephFontToMetric"))
                .findFirst().orElseThrow();
        AnnotationNode modifyArg = annotation(handler.visibleAnnotations, handler.invisibleAnnotations,
                "Lorg/spongepowered/asm/mixin/injection/ModifyArg;");
        assertEquals(List.of("add(Ljava/lang/String;IFII)V"), annotationValue(modifyArg, "method"));
        assertEquals(0, annotationValue(modifyArg, "index"));
        AnnotationNode target = (AnnotationNode) annotationValue(modifyArg, "at");
        assertEquals("Lappeng/client/gui/widgets/InfoBar$TextWidget;<init>(Lnet/minecraft/network/chat/Component;IFII)V",
                annotationValue(target, "target"));
    }

    private static final class MetricTargetFixture implements DysonCraftingCPUDisplay.MetricTarget {
        private boolean symbolic;

        @Override
        public boolean dcpAddon$setSymbolicMetric(boolean value) {
            boolean previous = symbolic;
            symbolic = value;
            return previous;
        }

        @Override
        public boolean dcpAddon$isSymbolicMetric() {
            return symbolic;
        }
    }

    private static void assertMetricWrapper(ClassNode bytecode, String handlerName, int ordinal) {
        var handler = bytecode.methods.stream()
                .filter(method -> method.name.equals(handlerName))
                .findFirst().orElseThrow();
        AnnotationNode wrapper = annotation(handler.visibleAnnotations, handler.invisibleAnnotations,
                "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;");
        assertEquals(List.of("drawBackgroundLayer"), annotationValue(wrapper, "method"));
        AnnotationNode target = (AnnotationNode) ((List<?>) annotationValue(wrapper, "at")).getFirst();
        assertEquals("INVOKE", annotationValue(target, "value"));
        assertEquals("Lappeng/client/gui/widgets/InfoBar;add(Ljava/lang/String;IFII)V",
                annotationValue(target, "target"));
        assertEquals(ordinal, annotationValue(target, "ordinal"));
    }

    private static MethodInsnNode metricProducer(String owner, MethodNode method, MethodInsnNode target)
            throws AnalyzerException {
        var frames = new Analyzer<>(new SourceInterpreter()).analyze(owner, method);
        var metricFrame = frames[method.instructions.indexOf(target)];
        var metric = metricFrame.getStack(metricFrame.getStackSize() - 5);
        assertEquals(1, metric.insns.size());
        var load = assertInstanceOf(VarInsnNode.class, metric.insns.iterator().next());
        assertEquals(Opcodes.ALOAD, load.getOpcode());
        var local = frames[method.instructions.indexOf(load)].getLocal(load.var);
        assertEquals(1, local.insns.size());
        var store = assertInstanceOf(VarInsnNode.class, local.insns.iterator().next());
        assertEquals(Opcodes.ASTORE, store.getOpcode());
        var storedFrame = frames[method.instructions.indexOf(store)];
        var value = storedFrame.getStack(storedFrame.getStackSize() - 1);
        assertEquals(1, value.insns.size());
        return assertInstanceOf(MethodInsnNode.class, value.insns.iterator().next());
    }

    private static AnnotationNode annotation(List<AnnotationNode> visible, List<AnnotationNode> invisible,
                                             String descriptor) {
        return Stream.concat(visible == null ? Stream.empty() : visible.stream(),
                        invisible == null ? Stream.empty() : invisible.stream())
                .filter(candidate -> descriptor.equals(candidate.desc)).findFirst().orElseThrow();
    }

    private static Object annotationValue(AnnotationNode annotation, String name) {
        for (int index = 0; index < annotation.values.size(); index += 2) {
            if (name.equals(annotation.values.get(index))) return annotation.values.get(index + 1);
        }
        throw new AssertionError("Missing annotation value: " + name);
    }

    @Test
    void everyTooltipSymbolAndCompactMetricUsesTheVanillaFont() {
        var status = new DysonCraftingCPUStatus(true, true, true, true);
        var result = DysonCraftingCPUDisplay.symbolizeTooltip(status, Long.MAX_VALUE, 16,
                tooltip(DysonAlephSymbol.bracketed()));

        assertEquals(Component.literal("CPU").getStyle().getFont(), argument(result.get(1), 0).getStyle().getFont());
        assertEquals(Component.literal("CPU").getStyle().getFont(), argument(result.get(2), 0).getStyle().getFont());
        assertEquals(Component.literal("CPU").getStyle().getFont(), argument(result.getLast(), 0).getStyle().getFont());
        assertEquals(DysonAlephSymbol.symbol(), DysonCraftingCPUDisplay.metricComponent(Component.literal("ℵ₀")));
    }

    private static List<Component> tooltip(Component name) {
        return List.of(name,
                Component.translatableWithFallback(ButtonToolTips.CpuStatusCoProcessors.getTranslationKey(),
                        "%s co-processors", Component.literal("16")),
                Component.translatableWithFallback(ButtonToolTips.CpuStatusStorage.getTranslationKey(),
                        "%s bytes", Component.literal("1099511627776")),
                Component.literal("Third-party tooltip extension"));
    }

    private static Component argument(Component line, int index) {
        return (Component) ((TranslatableContents) line.getContents()).getArgs()[index];
    }

    private static String key(Component line) {
        return ((TranslatableContents) line.getContents()).getKey();
    }
}
