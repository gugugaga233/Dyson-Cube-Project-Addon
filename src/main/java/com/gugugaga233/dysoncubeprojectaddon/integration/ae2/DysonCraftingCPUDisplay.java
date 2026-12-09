package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.core.localization.ButtonToolTips;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

public final class DysonCraftingCPUDisplay {
    public interface MetricTarget {
        boolean dcpAddon$setSymbolicMetric(boolean symbolic);

        boolean dcpAddon$isSymbolicMetric();
    }

    private DysonCraftingCPUDisplay() {
    }

    public static String symbolText() {
        return "ℵ₀";
    }

    public static String storageText(DysonCraftingCPUStatus status, String original) {
        return status.crafting() ? symbolText() : original;
    }

    public static String parallelismText(DysonCraftingCPUStatus status, String original) {
        return status.parallel() ? symbolText() : original;
    }

    public static Component metricComponent(Component metric) {
        return symbolText().contentEquals(metric.getString()) ? DysonAlephSymbol.symbol() : metric;
    }

    public static Component metricComponent(Component metric, boolean symbolic) {
        return symbolic ? DysonAlephSymbol.symbol() : metricComponent(metric);
    }

    public static Component metricComponent(Component metric, MetricTarget target) {
        return metricComponent(metric, target.dcpAddon$isSymbolicMetric());
    }

    public static void withSymbolicMetric(MetricTarget target, boolean symbolic, Runnable render) {
        boolean previous = target.dcpAddon$setSymbolicMetric(symbolic);
        try {
            render.run();
        } finally {
            target.dcpAddon$setSymbolicMetric(previous);
        }
    }

    public static Component animateCpuName(Component name) {
        return name;
    }

    public static List<Component> symbolizeTooltip(DysonCraftingCPUStatus status,
                                                   long storage, int coProcessors,
                                                   List<Component> lines) {
        boolean crafting = status.crafting();
        boolean parallel = status.parallel();
        if (lines.isEmpty()) {
            return lines;
        }

        var result = new ArrayList<>(lines);
        if (crafting || parallel) {
            for (int i = 1; i < result.size(); i++) {
                Component line = result.get(i);
                if (!(line.getContents() instanceof TranslatableContents translated)) {
                    continue;
                }

                String key = translated.getKey();
                if (crafting && key.equals(ButtonToolTips.CpuStatusStorage.getTranslationKey())) {
                    result.set(i, withSymbol(line, translated));
                } else if (parallel && key.equals(ButtonToolTips.CpuStatusCoProcessor.getTranslationKey())) {
                    result.set(i, withSymbol(line, translated));
                } else if (parallel && key.equals(ButtonToolTips.CpuStatusCoProcessors.getTranslationKey())) {
                    result.set(i, withSymbol(line, translated));
                }
            }
            String batchKey = status.batchAvailable()
                    ? "tooltip.dysoncubeproject_addon.dyson_cpu.batch_available"
                    : status.batchEnabled()
                            ? "tooltip.dysoncubeproject_addon.dyson_cpu.batch_requires_active_cpu"
                            : "tooltip.dysoncubeproject_addon.dyson_cpu.batch_disabled";
            String batchFallback = status.batchAvailable()
                    ? "%s: Dyson BigNumber workbench batching is available; native AE2 jobs keep their finite limits."
                    : status.batchEnabled()
                            ? "%s: BigNumber workbench batching requires both Dyson units in one active CPU."
                            : "%s: Dyson BigNumber workbench batching is disabled.";
            result.add(Component.translatableWithFallback(batchKey, batchFallback, DysonAlephSymbol.symbol())
                    .withStyle(ChatFormatting.GRAY));
        }
        boolean hasAleph = result.stream().anyMatch(line -> line.getString().contains("ℵ₀"));
        if (!hasAleph) {
            return lines;
        }
        return result;
    }

    private static Component withSymbol(Component line, TranslatableContents translated) {
        Object[] arguments = translated.getArgs().clone();
        if (arguments.length == 0) {
            return line;
        }
        arguments[0] = DysonAlephSymbol.symbol();
        var replacement = Component.translatableWithFallback(
                translated.getKey(), translated.getFallback(), arguments).withStyle(line.getStyle());
        line.getSiblings().forEach(replacement::append);
        return replacement;
    }
}
