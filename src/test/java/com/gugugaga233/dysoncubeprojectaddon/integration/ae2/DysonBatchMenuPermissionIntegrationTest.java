package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static com.gugugaga233.dysoncubeprojectaddon.integration.ae2.DysonBatchTestSupport.amount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.config.Settings;
import appeng.api.config.SortDir;
import appeng.api.config.SortOrder;
import appeng.api.config.ViewItems;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IManagedGridNode;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.ILinkStatus;
import appeng.api.util.IConfigManager;
import appeng.me.storage.DriveWatcher;
import appeng.parts.AEBasePart;
import appeng.parts.reporting.AbstractTerminalPart;
import appeng.util.inv.AppEngInternalInventory;
import com.google.gson.Gson;
import com.mojang.authlib.GameProfile;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DysonBatchMenuPermissionIntegrationTest {
    private static final Gson JSON = new Gson();

    @ParameterizedTest
    @ValueSource(strings = {"DcpCookingPreview", "DcpCookingSubmit"})
    void deferredProcessingActionsDoNotTouchStorageOrCreateOrders(String action) throws Exception {
        var fixture = new Fixture();
        CompoundTag contents = fixture.cellStack.get(DysonBatchTestSupport.CONTENTS).copy();
        CompoundTag journal = fixture.journalTag();
        Map<String, SavedData> saved = Map.copyOf(fixture.level.storage.values);
        int reads = fixture.level.storage.reads;
        String payload = UUID.randomUUID() + "|" + fixture.outputToken + "|2|0";

        fixture.menu.receiveClientAction(action, JSON.toJson(payload));

        assertFalse(DysonAETerminalMenu.INSTANT_PROCESSING_ENABLED);
        if (action.equals("DcpCookingPreview")) {
            var response = CookingProcessingPlanPage.decode(fixture.menu.cookingPlanJson);
            assertNotNull(response);
            assertEquals("deferred", response.status());
            assertTrue(response.rows().isEmpty());
        } else {
            assertEquals("deferred", fixture.menu.getCookingActionStatus());
        }
        assertEquals(contents, fixture.cellStack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(journal, fixture.journalTag());
        assertEquals(saved, fixture.level.storage.values);
        assertEquals(reads, fixture.level.storage.reads);
        assertEquals(0, fixture.network.network.simulatedPowerCalls);
        assertEquals(0, fixture.network.network.modulatedPowerCalls);
        fixture.assertNoCpuWork();
    }

    @Test
    void registeredActionsCommitLeafInputsAndMakeFinalProductsExtractable() throws Exception {
        var fixture = new Fixture();
        String preview = fixture.preview();
        UUID request = UUID.randomUUID();

        fixture.submit(request, preview);

        assertEquals("committed", fixture.menu.getBatchActionStatus());
        fixture.assertCommitted(request);
        assertEquals(2, fixture.inventory.extract(fixture.blocks, 2, Actionable.MODULATE,
                fixture.menu.getActionSource()));
        assertEquals(CraftingQuantity.zero(), amount(fixture.inventory, fixture.blocks.getId()));
        assertFalse(fixture.player.messages.isEmpty());
    }

    @Test
    void registeredPreviewAndSubmitDoNotRequireExtraPlanningPower() throws Exception {
        var fixture = new Fixture();
        fixture.network.network.powerLimit = 0;
        assertTrue(fixture.network.network.grid.getEnergyService().isNetworkPowered());

        String preview = fixture.preview();
        UUID request = UUID.randomUUID();
        fixture.submit(request, preview);

        assertEquals("committed", fixture.menu.getBatchActionStatus());
        fixture.assertCommitted(request);
        assertEquals(0, fixture.network.network.simulatedPowerCalls);
        assertEquals(0, fixture.network.network.modulatedPowerCalls);
        assertEquals(2, fixture.inventory.extract(fixture.blocks, 2, Actionable.MODULATE,
                fixture.menu.getActionSource()));
        assertEquals(CraftingQuantity.zero(), amount(fixture.inventory, fixture.blocks.getId()));
    }

    @Test
    void registeredActionsUseConnectedUnitsWithoutSelectingANativeCpu() throws Exception {
        var fixture = new Fixture();
        fixture.network.network.cpus().clear();
        fixture.network.network.powerLimit = 0;
        assertTrue(fixture.network.network.cpus().isEmpty());
        assertTrue(fixture.network.batchNodes().stream().allMatch(IGridNode::isActive));

        String preview = fixture.preview();
        UUID request = UUID.randomUUID();
        fixture.submit(request, preview);

        assertEquals("committed", fixture.menu.getBatchActionStatus());
        fixture.assertCommitted(request);
        assertEquals(0, fixture.network.network.simulatedPowerCalls);
        assertEquals(0, fixture.network.network.modulatedPowerCalls);
        assertEquals(2, fixture.inventory.extract(fixture.blocks, 2, Actionable.MODULATE,
                fixture.menu.getActionSource()));
        assertEquals(CraftingQuantity.zero(), amount(fixture.inventory, fixture.blocks.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing_crafting", "missing_parallel", "inactive_crafting", "inactive_parallel",
            "removed_crafting", "removed_parallel", "wrong_grid_crafting", "wrong_grid_parallel",
            "alias_crafting", "alias_parallel"})
    void registeredSubmitRechecksTheCurrentUnitsAfterAReadyPreview(String gate) throws Exception {
        var fixture = new Fixture();
        String preview = fixture.preview();
        CompoundTag contents = fixture.cellStack.get(DysonBatchTestSupport.CONTENTS).copy();
        CompoundTag journal = fixture.journalTag();
        UUID request = UUID.randomUUID();
        fixture.revokeBatchUnit(gate);

        fixture.submit(request, preview);

        assertEquals("units", fixture.menu.getBatchActionStatus());
        assertFalse(fixture.session().ready(preview, fixture.outputToken, "2",
                fixture.network.network.grid, fixture.player.tickCount));
        assertEquals(contents, fixture.cellStack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(journal, fixture.journalTag());
        assertNull(fixture.journal.get(request));
        assertEquals(0, fixture.network.network.modulatedPowerCalls);
        fixture.assertNoCpuWork();

        fixture.player.tickCount += 10;
        fixture.submit(request, preview);
        assertEquals("stale", fixture.menu.getBatchActionStatus());
        assertEquals(contents, fixture.cellStack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(journal, fixture.journalTag());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing_crafting", "missing_parallel", "inactive_crafting", "inactive_parallel",
            "removed_crafting", "removed_parallel", "wrong_grid_crafting", "wrong_grid_parallel",
            "alias_crafting", "alias_parallel"})
    void registeredPreviewRejectsInvalidUnitsEvenWhenANativeCpuIsListed(String gate) throws Exception {
        var fixture = new Fixture();
        assertFalse(fixture.network.network.cpus().isEmpty());
        CompoundTag contents = fixture.cellStack.get(DysonBatchTestSupport.CONTENTS).copy();
        CompoundTag journal = fixture.journalTag();
        fixture.revokeBatchUnit(gate);

        fixture.preview(UUID.randomUUID().toString());

        var response = BatchPlanPreview.decode(fixture.menu.batchPlanJson);
        assertNotNull(response);
        assertEquals("units", response.status());
        assertTrue(response.rows().isEmpty());
        assertFalse(fixture.session().ready(response.id(), fixture.outputToken, "2",
                fixture.network.network.grid, fixture.player.tickCount));
        assertEquals("units", BatchPlanPreview.decode(fixture.session().page(0)).status());
        assertEquals(contents, fixture.cellStack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(journal, fixture.journalTag());
        assertEquals(0, fixture.network.network.modulatedPowerCalls);
        fixture.assertNoCpuWork();
    }

    @Test
    void readyPreviewStillCommitsWhenNoExtraPlanningPowerCanBeTaken() throws Exception {
        var fixture = new Fixture();
        String preview = fixture.preview();
        fixture.network.network.powerLimit = 0;
        UUID request = UUID.randomUUID();

        fixture.submit(request, preview);

        assertEquals("committed", fixture.menu.getBatchActionStatus());
        fixture.assertCommitted(request);
        assertEquals(0, fixture.network.network.simulatedPowerCalls);
        assertEquals(0, fixture.network.network.modulatedPowerCalls);
        assertEquals(2, fixture.inventory.extract(fixture.blocks, 2, Actionable.MODULATE,
                fixture.menu.getActionSource()));
    }

    @Test
    void normalPlanBridgeCalculatesWithoutAnExtraPlanningPowerBudget() throws Exception {
        var fixture = new Fixture();
        DysonCpuSessionTestSupport.field(fixture.level.server, MinecraftServer.class,
                "serverThread", Thread.currentThread());
        assertTrue(fixture.level.server.isSameThread());
        fixture.network.network.powerLimit = 0;

        var plan = DysonWorkbenchBatchExecutor.calculateNormalPlan(fixture.level,
                fixture.network.network.grid, fixture.menu.getActionSource(), fixture.blocks, 2);

        assertNotNull(plan);
        assertEquals(Map.of(fixture.nuggets, CraftingQuantity.of(162)), plan.execution().inputDebits());
        assertEquals(Map.of(fixture.blocks, CraftingQuantity.of(2)), plan.execution().finalOutputs());
        assertEquals(CraftingQuantity.of(324), amount(fixture.inventory, fixture.nuggets.getId()));
        assertEquals(CraftingQuantity.zero(), amount(fixture.inventory, fixture.blocks.getId()));
        assertEquals(0, fixture.network.network.simulatedPowerCalls);
        assertEquals(0, fixture.network.network.modulatedPowerCalls);
        fixture.assertNoCpuWork();
    }

    @ParameterizedTest
    @ValueSource(strings = {"permission", "other_menu", "invalid_menu", "disconnected", "inactive", "offline", "no_node"})
    void registeredSubmitRejectsOldReadyPreviewWhenCurrentMenuGateFails(String gate) throws Exception {
        var fixture = new Fixture();
        String preview = fixture.preview();
        CompoundTag contents = fixture.cellStack.get(DysonBatchTestSupport.CONTENTS).copy();
        CompoundTag journal = fixture.journalTag();
        int powerCalls = fixture.network.network.modulatedPowerCalls;
        int storageReads = fixture.level.storage.reads;
        UUID request = UUID.randomUUID();
        fixture.revoke(gate);

        fixture.submit(request, preview);

        assertEquals("network", fixture.menu.getBatchActionStatus());
        assertFalse(fixture.session().ready(preview, fixture.outputToken, "2",
                fixture.network.network.grid, fixture.player.tickCount));
        assertThrows(IllegalStateException.class, () -> fixture.session().page(0));
        assertEquals(contents, fixture.cellStack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(journal, fixture.journalTag());
        assertEquals(powerCalls, fixture.network.network.modulatedPowerCalls);
        assertEquals(storageReads, fixture.level.storage.reads);
        assertNull(fixture.journal.get(request));
        fixture.assertNoCpuWork();

        fixture.restore();
        fixture.player.tickCount += 10;
        fixture.submit(request, preview);
        assertEquals("stale", fixture.menu.getBatchActionStatus());
        assertEquals(contents, fixture.cellStack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(journal, fixture.journalTag());
        assertEquals(powerCalls, fixture.network.network.modulatedPowerCalls);

        fixture.player.tickCount += 10;
        String freshPreview = fixture.preview();
        fixture.submit(request, freshPreview);
        assertEquals("committed", fixture.menu.getBatchActionStatus());
        fixture.assertCommitted(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"permission", "other_menu", "invalid_menu", "disconnected", "inactive", "offline", "no_node"})
    void registeredPreviewClearsTheReadySessionAndReportsCurrentGateFailure(String gate) throws Exception {
        var fixture = new Fixture();
        String preview = fixture.preview();
        CompoundTag contents = fixture.cellStack.get(DysonBatchTestSupport.CONTENTS).copy();
        CompoundTag journal = fixture.journalTag();
        int powerCalls = fixture.network.network.modulatedPowerCalls;
        int storageReads = fixture.level.storage.reads;
        fixture.revoke(gate);
        fixture.player.tickCount += 10;

        fixture.preview(preview);

        var response = BatchPlanPreview.decode(fixture.menu.batchPlanJson);
        assertNotNull(response);
        assertEquals("network", response.status());
        assertTrue(response.rows().isEmpty());
        assertThrows(IllegalStateException.class, () -> fixture.session().page(0));
        assertEquals(contents, fixture.cellStack.get(DysonBatchTestSupport.CONTENTS));
        assertEquals(journal, fixture.journalTag());
        assertEquals(powerCalls, fixture.network.network.modulatedPowerCalls);
        assertEquals(storageReads, fixture.level.storage.reads);
        fixture.assertNoCpuWork();
    }

    private static final class Fixture {
        private final DysonCpuSessionTestSupport.Fixture network = DysonCpuSessionTestSupport.fixture();
        private final ItemStack cellStack = new ItemStack(Items.STONE);
        private final DysonStorageCellInventory inventory = DysonBatchTestSupport.cell(cellStack);
        private final AEItemKey nuggets = AEItemKey.of(Items.IRON_NUGGET);
        private final AEItemKey ingots = AEItemKey.of(Items.IRON_INGOT);
        private final AEItemKey blocks = AEItemKey.of(Items.IRON_BLOCK);
        private final String outputToken = BatchItemIdentity.token(blocks).toString();
        private final DysonBatchRequestSavedData journal = new DysonBatchRequestSavedData();
        private final MemoryLevel level = allocate(MemoryLevel.class);
        private final MemoryPlayer player = allocate(MemoryPlayer.class);
        private final DysonAETerminalMenu menu;
        private final DysonCpuSessionTestSupport.Provider provider;
        private boolean nodeActive = true;
        private boolean nodeOnline = true;
        private boolean nodePresent = true;

        private Fixture() throws ReflectiveOperationException {
            var recipes = DysonWorkbenchPatternTestSupport.level();
            var nuggetRecipe = DysonWorkbenchPatternTestSupport.shaped("menu_nugget_to_ingot",
                    new ItemStack(Items.IRON_INGOT), Map.of('N', Ingredient.of(Items.IRON_NUGGET)),
                    "NNN", "NNN", "NNN");
            var blockRecipe = DysonWorkbenchPatternTestSupport.shaped("menu_ingot_to_block",
                    new ItemStack(Items.IRON_BLOCK), Map.of('I', Ingredient.of(Items.IRON_INGOT)),
                    "III", "III", "III");
            IPatternDetails nuggetPattern = DysonWorkbenchPatternTestSupport.encode(recipes, nuggetRecipe,
                    false, repeated(Items.IRON_NUGGET));
            IPatternDetails blockPattern = DysonWorkbenchPatternTestSupport.encode(recipes, blockRecipe,
                    false, repeated(Items.IRON_INGOT));
            provider = new DysonCpuSessionTestSupport.Provider(nuggetPattern, blockPattern);
            network.network.service.addGlobalCraftingProvider(provider);
            assertTrue(inventory.tryApplyExactTransaction(Map.of(),
                    Map.of(nuggets.getId(), CraftingQuantity.of(324).toFluxValue())));
            network.network.mounts.add(new DysonExactNetworkTransfer.MountedStorage(
                    new DriveWatcher(inventory, () -> {}), 0));

            level.recipes = recipes.getRecipeManager();
            level.allowed = true;
            level.storage = new MemoryDataStorage();
            level.storage.set("dyson_network_workbench_requests", journal);
            level.server = allocate(MemoryServer.class);
            level.server.world = level;
            DysonCpuSessionTestSupport.field(level.server, MinecraftServer.class, "levels",
                    Map.of(Level.OVERWORLD, level));
            player.world = level;
            player.identity = UUID.randomUUID();
            player.inventory = new Inventory(player);
            player.messages = new ArrayList<>();
            player.tickCount = 100;

            IGridNode node = DysonBatchTestSupport.proxy(IGridNode.class, (proxy, method, arguments) ->
                    switch (method.getName()) {
                        case "getGrid" -> network.network.grid;
                        case "isActive" -> nodeActive;
                        case "isOnline" -> nodeOnline;
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        default -> null;
                    });
            IManagedGridNode managedNode = DysonBatchTestSupport.proxy(IManagedGridNode.class,
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getNode" -> nodePresent ? node : null;
                        case "getGrid" -> network.network.grid;
                        case "isOnline", "isPowered" -> nodeOnline;
                        default -> null;
                    });
            var part = allocate(DysonAETerminalPart.class);
            var host = new ChestBlockEntity(BlockPos.ZERO, Blocks.CHEST.defaultBlockState());
            host.setLevel(level);
            DysonCpuSessionTestSupport.field(part, AEBasePart.class, "mainNode", managedNode);
            DysonCpuSessionTestSupport.field(part, AEBasePart.class, "blockEntity", host);
            DysonCpuSessionTestSupport.field(part, AEBasePart.class, "side", Direction.NORTH);
            DysonCpuSessionTestSupport.field(part, AbstractTerminalPart.class, "viewCell",
                    new AppEngInternalInventory(part, 5));
            DysonCpuSessionTestSupport.field(part, AbstractTerminalPart.class, "cm",
                    IConfigManager.builder(() -> {}).registerSetting(Settings.SORT_BY, SortOrder.NAME)
                            .registerSetting(Settings.VIEW_MODE, ViewItems.ALL)
                            .registerSetting(Settings.SORT_DIRECTION, SortDir.ASCENDING).build());
            menu = new DysonAETerminalMenu(null, 1, player.inventory, part);
            restore();
        }

        private String preview() {
            String preview = UUID.randomUUID().toString();
            preview(preview);
            var response = BatchPlanPreview.decode(menu.batchPlanJson);
            assertNotNull(response);
            assertEquals("ready", response.status());
            assertFalse(response.rows().isEmpty());
            return preview;
        }

        private void preview(String preview) {
            menu.receiveClientAction("DcpBatchPreview", JSON.toJson(preview + "|" + outputToken + "|2|0"));
        }

        private void submit(UUID request, String preview) {
            menu.receiveClientAction("DcpBatchSubmit", JSON.toJson(request + "|" + outputToken + "|2|" + preview));
        }

        private BatchPreviewSession session() throws ReflectiveOperationException {
            return (BatchPreviewSession) DysonCpuSessionTestSupport.field(menu,
                    DysonAETerminalMenu.class, "previewSession");
        }

        private CompoundTag journalTag() {
            return journal.save(new CompoundTag(), level.registryAccess());
        }

        private void revoke(String gate) {
            switch (gate) {
                case "permission" -> level.allowed = false;
                case "other_menu" -> player.containerMenu = null;
                case "invalid_menu" -> menu.setValidMenu(false);
                case "disconnected" -> menu.setLinkStatus(ILinkStatus.ofDisconnected());
                case "inactive" -> nodeActive = false;
                case "offline" -> nodeOnline = false;
                case "no_node" -> nodePresent = false;
                default -> throw new AssertionError("unknown menu gate");
            }
        }

        private void restore() {
            level.allowed = true;
            player.containerMenu = menu;
            menu.setValidMenu(true);
            menu.setLinkStatus(ILinkStatus.ofConnected());
            nodeActive = true;
            nodeOnline = true;
            nodePresent = true;
        }

        private void revokeBatchUnit(String gate) throws ReflectiveOperationException {
            var capability = gate.endsWith("crafting") ? DysonCraftingUnitType.Capability.CRAFTING
                    : DysonCraftingUnitType.Capability.PARALLEL;
            IGridNode node = network.batchNode(capability);
            var unit = (appeng.blockentity.crafting.CraftingBlockEntity) node.getOwner();
            assertEquals(node, unit.getActionableNode());
            assertTrue(network.network.nodes.contains(node));
            if (gate.startsWith("missing_")) {
                network.network.nodes.remove(node);
            } else if (gate.startsWith("inactive_")) {
                network.setBatchUnitActive(capability, false);
            } else if (gate.startsWith("removed_")) {
                unit.setRemoved();
                assertTrue(unit.isRemoved());
            } else if (gate.startsWith("wrong_grid_") || gate.startsWith("alias_")) {
                var foreign = new DysonCpuSessionTestSupport.Network();
                IGridNode replacement = DysonBatchTestSupport.proxy(IGridNode.class,
                        (proxy, method, arguments) -> switch (method.getName()) {
                            case "getGrid" -> gate.startsWith("wrong_grid_") ? foreign.grid : node.getGrid();
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == arguments[0];
                            default -> method.invoke(node, arguments);
                        });
                network.network.nodes.remove(node);
                network.network.nodes.add(replacement);
                if (gate.startsWith("wrong_grid_")) {
                    DysonCpuSessionTestSupport.field(unit, unit.getClass(), "node", replacement);
                    assertEquals(replacement, unit.getActionableNode());
                    assertFalse(replacement.getGrid() == network.network.grid);
                } else {
                    assertFalse(replacement == unit.getActionableNode());
                }
            } else {
                throw new AssertionError("unknown unit gate");
            }
        }

        private void assertCommitted(UUID request) {
            assertEquals(CraftingQuantity.of(162), amount(inventory, nuggets.getId()));
            assertEquals(CraftingQuantity.zero(), amount(inventory, ingots.getId()));
            assertEquals(CraftingQuantity.of(2), amount(inventory, blocks.getId()));
            assertNotNull(journal.get(request));
            assertEquals(DysonBatchRequestSavedData.State.COMMITTED, journal.get(request).state());
            assertEquals(Map.of(nuggets.getId(), CraftingQuantity.of(162)), journal.get(request).inputs());
            assertNoCpuWork();
        }

        private void assertNoCpuWork() {
            assertTrue(provider.dispatched.isEmpty());
            assertFalse(network.logic.hasJob());
            assertEquals(0, network.network.linkAttachments);
        }
    }

    private static ItemStack[] repeated(net.minecraft.world.item.Item item) {
        ItemStack[] result = new ItemStack[9];
        for (int index = 0; index < result.length; index++) result[index] = new ItemStack(item);
        return result;
    }

    private static final class MemoryPlayer extends ServerPlayer {
        private MemoryLevel world;
        private UUID identity;
        private Inventory inventory;
        private List<Component> messages;

        private MemoryPlayer() {
            super(null, null, new GameProfile(UUID.randomUUID(), "menu-test"), ClientInformation.createDefault());
            throw new AssertionError("must not start a player connection");
        }

        @Override public Level level() { return world; }
        @Override public Level getCommandSenderWorld() { return world; }
        @Override public UUID getUUID() { return identity; }
        @Override public Inventory getInventory() { return inventory; }
        @Override public void sendSystemMessage(Component message) { messages.add(message); }
    }

    private static final class MemoryServer extends DedicatedServer {
        private MemoryLevel world;

        private MemoryServer() {
            super(null, null, null, null, null, null, null, null);
            throw new AssertionError("must not start a server");
        }

        @Override public ServerLevel getLevel(ResourceKey<Level> dimension) {
            return Level.OVERWORLD.equals(dimension) ? world : null;
        }
    }

    private static final class MemoryDataStorage extends DimensionDataStorage {
        private final Map<String, SavedData> values = new HashMap<>();
        private int reads;

        private MemoryDataStorage() { super(null, null, RegistryAccess.EMPTY); }

        @Override @SuppressWarnings("unchecked")
        public <Value extends SavedData> Value get(SavedData.Factory<Value> factory, String name) {
            reads++;
            return (Value) values.get(name);
        }

        @Override public void set(String name, SavedData value) { values.put(name, value); }
        @Override public void save() { throw new AssertionError("must not save a world"); }
    }

    private static final class MemoryLevel extends ServerLevel {
        private RecipeManager recipes;
        private MemoryServer server;
        private MemoryDataStorage storage;
        private boolean allowed;

        private MemoryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("must not start a world");
        }

        @Override public RecipeManager getRecipeManager() { return recipes; }
        @Override public RegistryAccess registryAccess() { return RegistryAccess.EMPTY; }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public MinecraftServer getServer() { return server; }
        @Override public DimensionDataStorage getDataStorage() { return storage; }
        @Override public boolean mayInteract(Player player, BlockPos position) { return allowed; }
        @Override public long getGameTime() { return 100; }
    }

    private static <Value> Value allocate(Class<Value> type) throws ReflectiveOperationException {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        Field singleton = unsafeType.getDeclaredField("theUnsafe");
        singleton.setAccessible(true);
        return type.cast(unsafeType.getMethod("allocateInstance", Class.class).invoke(singleton.get(null), type));
    }
}
