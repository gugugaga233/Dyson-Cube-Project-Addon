package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.menu.guisync.DataSynchronization;
import appeng.menu.guisync.GuiSync;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.BatchQuantityInput;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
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
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

class DysonBatchOrderMenuWiringTest {
    private static final String MENU = "com/gugugaga233/dysoncubeprojectaddon/integration/ae2/DysonAETerminalMenu";

    @Test
    void productionMenuRegistersSelectedActionsInsteadOfLegacyAllOrderActions() throws IOException {
        ClassNode menu = menuClass();
        MethodNode constructor = method(menu, "<init>");
        Map<String, String> registrations = new LinkedHashMap<>();
        String action = "";
        for (AbstractInsnNode instruction : constructor.instructions) {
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
        assertEquals("openBatchOrders", registrations.get("DcpBatchOrders"));
        assertEquals("actOnBatchOrder", registrations.get("DcpBatchOrderAction"));
        assertEquals("closeOrders", registrations.get("DcpBatchOrdersClose"));
        assertFalse(registrations.containsKey("DcpBatchResume"));
        assertFalse(registrations.containsKey("DcpBatchCancel"));
        assertFalse(registrations.containsKey("DcpBatchAcknowledgeReview"));
        assertTrue(menu.methods.stream().noneMatch(entry -> List.of("resumeBatch", "cancelBatch",
                "acknowledgeReviewedBatch").contains(entry.name)));
    }

    @Test
    void selectedActionStillUsesTheActualMenuPermissionAndCurrentNetworkGate() throws IOException {
        ClassNode menu = menuClass();
        List<String> actionCalls = calls(method(menu, "actOnBatchOrder"));
        assertTrue(actionCalls.indexOf("requestTerminal") >= 0);
        assertTrue(actionCalls.indexOf("requestTerminal") < actionCalls.indexOf("performBatchOrderAction"));
        assertTrue(actionCalls.contains("getGridNode"));
        assertTrue(actionCalls.contains("getGrid"));
        assertTrue(actionCalls.contains("getActionSource"));
        List<String> requestCalls = calls(method(menu, "requestTerminal"));
        assertTrue(requestCalls.indexOf("canUseBatch") >= 0);
        assertTrue(requestCalls.indexOf("canUseBatch") < requestCalls.indexOf("allowRequest"));
        List<String> permissionCalls = calls(method(menu, "canUseBatch"));
        assertTrue(permissionCalls.containsAll(List.of("stillValid", "isValidMenu", "canInteractWithGrid",
                "isActive", "isOnline", "hasPermissions")));
    }

    @Test
    void viewingAndClosingOrdersAreBoundToTheProductionSession() throws IOException {
        ClassNode menu = menuClass();
        List<String> openCalls = calls(method(menu, "openBatchOrders"));
        assertTrue(openCalls.indexOf("canUseBatch") >= 0);
        assertTrue(openCalls.indexOf("canUseBatch") < openCalls.indexOf("page"));
        assertTrue(openCalls.indexOf("allow") < openCalls.indexOf("page"));
        assertTrue(calls(method(menu, "closeOrders")).contains("clear"));
        assertTrue(calls(method(menu, "updateBatchRequestStatus")).contains("refreshBatchOrders"));
    }

    @Test
    void realAeGuiSyncCarriesLayeredAmountsAndClearsTheOrderPage() throws Exception {
        assertEquals(32012, DysonAETerminalMenu.class.getField("batchOrdersJson").getAnnotation(GuiSync.class).value());
        assertEquals(32010, DysonAETerminalMenu.class.getField("batchPlanJson").getAnnotation(GuiSync.class).value());
        assertEquals(32011, DysonAETerminalMenu.class.getField("batchActionStatus").getAnnotation(GuiSync.class).value());
        var journal = new DysonBatchRequestSavedData();
        UUID owner = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        var grid = new DysonBatchTestSupport.Grid();
        var output = ResourceLocation.parse("minecraft:iron_block");
        var amount = BatchQuantityInput.parse("1e(1e11)");
        for (int index = 0; index < BatchOrderPage.PAGE_SIZE; index++) {
            journal.prepare(UUID.randomUUID(), owner, terminal, output, amount, Map.of(), Map.of(output, amount));
        }
        var server = new SyncFixture();
        var client = new SyncFixture();
        server.batchOrdersJson = new BatchOrderSession().page(journal, owner, terminal, grid.grid, 0, 100);
        var serverSync = new DataSynchronization(server);
        var clientSync = new DataSynchronization(client);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            serverSync.writeFull(buffer);
            assertTrue(buffer.readableBytes() < 32_767);
            clientSync.readUpdate(buffer, new ShortOpenHashSet());
            assertEquals(server.batchOrdersJson, client.batchOrdersJson);
            var page = BatchOrderPage.decode(client.batchOrdersJson);
            assertNotNull(page);
            assertEquals(BatchOrderPage.PAGE_SIZE, page.rows().size());
            assertEquals(BatchPlanPreview.count(amount), page.rows().getFirst().amount());
            buffer.clear();
            server.batchOrdersJson = BatchOrderPage.error("network");
            serverSync.writeUpdate(buffer);
            clientSync.readUpdate(buffer, new ShortOpenHashSet());
            assertEquals("network", BatchOrderPage.decode(client.batchOrdersJson).status());
            buffer.clear();
            server.batchOrdersJson = "";
            serverSync.writeUpdate(buffer);
            clientSync.readUpdate(buffer, new ShortOpenHashSet());
            assertEquals("", client.batchOrdersJson);
        } finally {
            buffer.release();
        }
    }

    private static List<String> calls(MethodNode method) {
        List<String> result = new ArrayList<>();
        for (AbstractInsnNode instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode call) result.add(call.name);
        }
        return result;
    }

    private static MethodNode method(ClassNode menu, String name) {
        return menu.methods.stream().filter(method -> method.name.equals(name)).findFirst().orElseThrow();
    }

    private static ClassNode menuClass() throws IOException {
        try (var stream = DysonBatchOrderMenuWiringTest.class.getResourceAsStream("/" + MENU + ".class")) {
            assertNotNull(stream);
            ClassNode result = new ClassNode();
            new ClassReader(stream).accept(result, ClassReader.SKIP_DEBUG);
            return result;
        }
    }

    public static final class SyncFixture {
        @GuiSync(32012)
        public String batchOrdersJson = "";
    }
}
