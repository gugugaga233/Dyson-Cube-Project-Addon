package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.menu.guisync.DataSynchronization;
import appeng.menu.guisync.GuiSync;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class CpuOrderMenuWiringTest {
    private static final String MENU = "com/gugugaga233/dysoncubeprojectaddon/integration/ae2/DysonAETerminalMenu";

    @Test
    void ownTerminalRegistersCpuOrderActionsWithoutReplacingIndependentOrders() throws IOException {
        var menu = menuClass();
        Map<String, String> registrations = new LinkedHashMap<>();
        String action = "";
        for (AbstractInsnNode instruction : method(menu, "<init>").instructions) {
            if (instruction instanceof LdcInsnNode constant && constant.cst instanceof String text
                    && text.startsWith("Dcp")) action = text;
            if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                for (Object argument : dynamic.bsmArgs) {
                    if (argument instanceof Handle handle && handle.getOwner().equals(MENU)) {
                        registrations.put(action, handle.getName());
                    }
                }
            }
        }
        assertEquals("openCpuOrders", registrations.get("DcpCpuOrders"));
        assertEquals("actOnCpuOrder", registrations.get("DcpCpuOrderAction"));
        assertEquals("closeCpuOrders", registrations.get("DcpCpuOrdersClose"));
        assertEquals("actOnBatchOrder", registrations.get("DcpBatchOrderAction"));
    }

    @Test
    void actionsAndAutomaticRefreshRecheckActualMenuGateBeforeAccessingOrders() throws IOException {
        var menu = menuClass();
        for (String name : List.of("actOnCpuOrder", "openCpuOrders", "refreshCpuOrders")) {
            var calls = calls(method(menu, name));
            assertTrue(calls.contains("canUseBatch"));
            String operation = name.equals("actOnCpuOrder") ? "performCpuOrderAction" : "page";
            assertTrue(calls.indexOf("canUseBatch") < calls.indexOf(operation));
            assertTrue(calls.containsAll(List.of("getGridNode", "getGrid", "getUUID", "terminalId")));
        }
        assertTrue(calls(method(menu, "closeCpuOrders")).contains("clear"));
        assertTrue(calls(method(menu, "removed")).contains("clear"));
        assertTrue(calls(method(menu, "broadcastChanges")).contains("refreshCpuOrders"));
        assertTrue(calls(method(menu, "canUseBatch")).containsAll(List.of("stillValid", "isValidMenu",
                "canInteractWithGrid", "isActive", "isOnline", "hasPermissions")));
    }

    @Test
    void realAeGuiSyncTransmitsLayeredAmountsAndIndependentStateThenClears() throws Exception {
        assertEquals(32013, DysonAETerminalMenu.class.getField("cpuOrdersJson").getAnnotation(GuiSync.class).value());
        assertEquals(32014, DysonAETerminalMenu.class.getField("cpuOrderActionStatus").getAnnotation(GuiSync.class).value());
        List<CpuOrderPage.Row> rows = new ArrayList<>();
        for (int index = 0; index < CpuOrderPage.PAGE_SIZE; index++) {
            rows.add(new CpuOrderPage.Row(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                    "CPU " + index, "铁块 " + index, "1E100000000000", index % 2 == 0, true));
        }
        var server = new SyncFixture();
        var client = new SyncFixture();
        server.cpuOrdersJson = CpuOrderPage.encode(UUID.randomUUID().toString(), 0, 1, rows.size(), rows);
        server.cpuOrderActionStatus = "1|updated";
        var serverSync = new DataSynchronization(server);
        var clientSync = new DataSynchronization(client);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            serverSync.writeFull(buffer);
            assertTrue(buffer.readableBytes() < 32767);
            clientSync.readUpdate(buffer, new ShortOpenHashSet());
            assertEquals(server.cpuOrdersJson, client.cpuOrdersJson);
            assertEquals(server.cpuOrderActionStatus, client.cpuOrderActionStatus);
            assertEquals(rows, CpuOrderPage.decode(client.cpuOrdersJson).rows());
            buffer.clear();
            server.cpuOrdersJson = CpuOrderPage.error("network");
            serverSync.writeUpdate(buffer);
            clientSync.readUpdate(buffer, new ShortOpenHashSet());
            assertEquals("network", CpuOrderPage.decode(client.cpuOrdersJson).status());
            buffer.clear();
            server.cpuOrdersJson = "";
            serverSync.writeUpdate(buffer);
            clientSync.readUpdate(buffer, new ShortOpenHashSet());
            assertEquals("", client.cpuOrdersJson);
        } finally {
            buffer.release();
        }
    }

    private static ClassNode menuClass() throws IOException {
        try (var stream = CpuOrderMenuWiringTest.class.getResourceAsStream("/" + MENU + ".class")) {
            assertNotNull(stream);
            var node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG);
            return node;
        }
    }

    private static MethodNode method(ClassNode node, String name) {
        return node.methods.stream().filter(method -> method.name.equals(name)).findFirst().orElseThrow();
    }

    private static List<String> calls(MethodNode method) {
        List<String> result = new ArrayList<>();
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call) result.add(call.name);
        }
        return result;
    }

    public static final class SyncFixture {
        @GuiSync(32013)
        public String cpuOrdersJson = "";
        @GuiSync(32014)
        public String cpuOrderActionStatus = "";
    }
}
