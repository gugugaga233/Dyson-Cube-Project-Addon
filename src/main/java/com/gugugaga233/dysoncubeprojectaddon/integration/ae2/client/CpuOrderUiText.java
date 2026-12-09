package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CpuOrderPage;
import java.util.List;
import net.minecraft.network.chat.Component;

final class CpuOrderUiText {
    private CpuOrderUiText() {
    }

    static boolean cooledDown(int tick, int requestTick, int actionTick) {
        return (long) tick - Math.max(requestTick, actionTick) >= 10;
    }

    static List<Component> rowDetails(CpuOrderPage.Row row) {
        Component state = text(row.suspended() ? "suspended" : "running",
                row.suspended() ? "已暂停" : "未暂停")
                .copy().withStyle(row.suspended() ? net.minecraft.ChatFormatting.GOLD : net.minecraft.ChatFormatting.DARK_GREEN);
        return List.of(
                text("product", "产品：%s", Component.literal(row.itemName())),
                text("cpu", "CPU：%s", Component.literal(row.cpuName())),
                text("amount", "数量：%s", Component.literal(row.amount())),
                text("state", "状态：%s", state),
                row.cancellable() ? text("cancellable", "此订单允许取消。")
                        : text("not_cancellable", "此订单当前不允许取消。"),
                text("request_id", "订单编号：%s", row.id()),
                text("cpu_id", "CPU 编号：%s", row.cpu()),
                text("scroll_hint", "滚轮浏览订单或完整详情；悬浮查看完整文本。"));
    }

    private static Component text(String key, String fallback, Object... arguments) {
        return Component.translatableWithFallback("gui.dysoncubeproject.ae2.cpu_orders." + key, fallback, arguments);
    }
}
