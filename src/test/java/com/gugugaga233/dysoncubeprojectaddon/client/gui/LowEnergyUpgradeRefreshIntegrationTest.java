package com.gugugaga233.dysoncubeprojectaddon.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.client.ClientPacketHandlers;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenOreProcessingHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.network.ServerboundOreProcessingHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.OreProcessingHubLDLib2Screen;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui.OreProcessingHubScreen;
import com.gugugaga233.dysoncubeprojectaddon.testsupport.TestRuntimeRegistrationContext;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereProgressSavedData;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonSphereStructure;
import com.hrznstudio.titanium.network.Message;
import com.hrznstudio.titanium.network.NetworkHandler;
import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Temporarily replaces config, language, client singleton and network transport")
class LowEnergyUpgradeRefreshIntegrationTest {
    private static final UUID OWNER = UUID.fromString("eb1d802c-557b-4c31-96d6-4ce22c891432");
    private static final BlockPos PROCESSOR_POS = new BlockPos(0, 64, 0);
    private static final BlockPos SOURCE_POS = PROCESSOR_POS.east();
    private static final String ENERGY_KEY = "gui.dysoncubeproject.ore_processing.upgrade.energy.actual";

    private ILoadedConfig originalConfig;
    private Language originalLanguage;
    private Minecraft originalClient;
    private NetworkHandler originalNetwork;
    private boolean originalScientificDisplay;
    private boolean globalsCaptured;
    private Minecraft client;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        TestRuntimeRegistrationContext.ensureInitializedFor(LowEnergyUpgradeRefreshIntegrationTest.class);
    }

    @BeforeEach
    void installMemoryConfigAndClient() throws ReflectiveOperationException {
        originalConfig = (ILoadedConfig) field(ModConfigSpec.class, "loadedConfig").get(DCPConfig.SPEC);
        originalLanguage = Language.getInstance();
        originalClient = Minecraft.getInstance();
        originalNetwork = DysonCubeProject.NETWORK;
        originalScientificDisplay = NumberUtils.isScientificDisplay();
        globalsCaptured = true;

        CommentedConfig config = CommentedConfig.inMemory();
        DCPConfig.SPEC.correct(config);
        Constructor<?> constructor = Class.forName("net.neoforged.fml.config.LoadedConfig")
                .getDeclaredConstructor(CommentedConfig.class, Path.class,
                        Class.forName("net.neoforged.fml.config.ModConfig"));
        constructor.setAccessible(true);
        DCPConfig.SPEC.acceptConfig((ILoadedConfig) constructor.newInstance(config, null, null));
        if (!NumberUtils.isScientificDisplay()) NumberUtils.toggleDisplayMode();
        client = allocate(Minecraft.class);
        field(Minecraft.class, "instance").set(null, client);
    }

    @AfterEach
    void restoreGlobalStateEvenAfterAFailedRegression() throws IllegalAccessException {
        if (!globalsCaptured) return;
        try {
            DysonCubeProject.NETWORK = originalNetwork;
        } finally {
            try {
                field(Minecraft.class, "instance").set(null, originalClient);
            } finally {
                try {
                    Language.inject(originalLanguage);
                    if (NumberUtils.isScientificDisplay() != originalScientificDisplay) {
                        NumberUtils.toggleDisplayMode();
                    }
                } finally {
                    DCPConfig.SPEC.acceptConfig(originalConfig);
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"zh_cn, false", "zh_cn, true", "en_us, false", "en_us, true"})
    void realEnergyUpgradeSpendsQiAndImmediatelyChangesTheAlreadyOpenScreen(
            String language, boolean wrapped) throws Exception {
        installLanguage(language);
        Fixture fixture = new Fixture(12_000L, 3, wrapped);
        ClientboundOpenOreProcessingHubPacket before = fixture.snapshot();
        assertEquals("0", before.energyUpgradeLevel);
        assertEquals("3", before.remainingQi);
        assertFalse(before.energyBelowOneFe);
        assertEnergyText(fixture, language, false, BigNumber.valueOf(12_000L));
        String originalText = fixture.energyText().getString();

        fixture.action("upgrade_energy", "");

        ClientboundOpenOreProcessingHubPacket after = fixture.snapshot();
        assertEquals("1", after.energyUpgradeLevel);
        assertEquals("2", after.remainingQi);
        assertEquals("0", after.purchasedReplacementQiPoints);
        assertEquals("0", after.remainingReplacementQiPoints);
        assertEquals("0", after.parallelUpgradeLevel);
        assertEquals("0", after.outputUpgradeLevel);
        assertEquals(display("0.00012"), after.energyCostPerOre);
        assertEquals(display("8333"), after.energyUnitsPerFe);
        assertTrue(after.energyBelowOneFe);
        assertEnergyText(fixture, language, true, BigNumber.valueOf(8333));
        assertNotEquals(originalText, fixture.energyText().getString());
        assertEquals("1", fixture.savedProcessor().getString("energyUpgradeLevelBig"));
        assertEquals(3, fixture.sphere.getPrimordialQiCount());
        assertAmount("0", fixture.source.getAvailableOreProcessingEnergy());
    }

    @ParameterizedTest
    @CsvSource({
            "zh_cn, 99999999, true, 0.99999999",
            "zh_cn, 100000000, false, 1",
            "zh_cn, 100000001, false, 1.00000001",
            "en_us, 99999999, true, 0.99999999",
            "en_us, 100000000, false, 1",
            "en_us, 100000001, false, 1.00000001"
    })
    void purchasedLevelUsesTheStrictOneFeBoundaryInTheServerSnapshotAndVisibleText(
            String language, long baseCost, boolean belowOneFe, String unitCost) throws Exception {
        installLanguage(language);
        Fixture fixture = new Fixture(baseCost, 1, false);
        assertFalse(fixture.snapshot().energyBelowOneFe);

        fixture.action("upgrade_energy", "");

        assertEquals("1", fixture.snapshot().energyUpgradeLevel);
        assertEquals("0", fixture.snapshot().remainingQi);
        assertEquals(belowOneFe, fixture.snapshot().energyBelowOneFe);
        assertEquals(display(unitCost), fixture.snapshot().energyCostPerOre);
        assertEquals(belowOneFe ? display("1") : "0", fixture.snapshot().energyUnitsPerFe);
        assertEnergyText(fixture, language, belowOneFe,
                belowOneFe ? BigNumber.valueOf(1) : new BigNumber(unitCost));

        fixture.assertRejectedWithoutChanges("upgrade_energy", "");
    }

    @ParameterizedTest
    @CsvSource({"zh_cn, false", "zh_cn, true", "en_us, false", "en_us, true"})
    void repeatedRealPurchasesKeepTheReciprocalReadableBelowDoubleRange(
            String language, boolean wrapped) throws Exception {
        installLanguage(language);
        Fixture fixture = new Fixture(1L, 48, wrapped);
        assertEnergyText(fixture, language, false, BigNumber.valueOf(1));

        for (int purchasedLevel = 1; purchasedLevel <= 48; purchasedLevel++) {
            fixture.action("upgrade_energy", "");
            assertEquals(Integer.toString(purchasedLevel), fixture.snapshot().energyUpgradeLevel);
            assertEquals(Integer.toString(48 - purchasedLevel), fixture.snapshot().remainingQi);
            assertEnergyText(fixture, language, true,
                    BigNumber.scientific("1", Integer.toString(8 * purchasedLevel)));
        }

        assertEquals(display("1e-384"), fixture.snapshot().energyCostPerOre);
        assertEquals(display("1e384"), fixture.snapshot().energyUnitsPerFe);
        assertNotEquals("0", fixture.snapshot().energyUnitsPerFe);
        assertEquals("48", fixture.savedProcessor().getString("energyUpgradeLevelBig"));
        fixture.assertRejectedWithoutChanges("upgrade_energy", "");
        assertEnergyText(fixture, language, true, BigNumber.scientific("1", "384"));
    }

    @ParameterizedTest
    @CsvSource({"zh_cn, false", "zh_cn, true", "en_us, false", "en_us, true"})
    void freeThenPaidReplacementPointsChargeTheRealSourceAndRefreshWithoutReopening(
            String language, boolean wrapped) throws Exception {
        installLanguage(language);
        Fixture fixture = new Fixture(1L, 0, wrapped);
        assertEquals("0", fixture.snapshot().nextReplacementQiPointCost);
        assertTrue(fixture.snapshot().replacementQiPointAffordable);
        fixture.assertRejectedWithoutChanges("upgrade_energy", "");

        fixture.action("buy_replacement_qi", "0");
        assertEquals("1", fixture.snapshot().purchasedReplacementQiPoints);
        assertEquals("1", fixture.snapshot().remainingReplacementQiPoints);
        assertEquals("0", fixture.snapshot().remainingQi);
        assertAmount("0", fixture.source.getAvailableOreProcessingEnergy());
        assertNextPointPrice(fixture, "100000000");
        assertFalse(fixture.snapshot().replacementQiPointAffordable);
        assertAmount("99999999", fixture.source.getBigEnergyStorage()
                .receiveEnergy(BigNumber.valueOf(99_999_999L), false));
        fixture.action("refresh", "");
        assertFalse(fixture.snapshot().replacementQiPointAffordable);
        fixture.assertRejectedWithoutChanges("buy_replacement_qi", "1");

        assertAmount("10000000000000001", fixture.source.getBigEnergyStorage()
                .receiveEnergy(new BigNumber("10000000000000001"), false));
        fixture.action("refresh", "");
        assertAmount("10000000100000000", fixture.source.getAvailableOreProcessingEnergy());
        assertTrue(fixture.snapshot().replacementQiPointAffordable);
        fixture.assertRejectedWithoutChanges("buy_replacement_qi", "0");
        fixture.action("upgrade_energy", "");
        assertEquals("1", fixture.snapshot().energyUpgradeLevel);
        assertEquals("0", fixture.snapshot().remainingReplacementQiPoints);
        assertEnergyText(fixture, language, true, BigNumber.scientific("1", "8"));

        fixture.action("buy_replacement_qi", "1");
        assertEquals("2", fixture.snapshot().purchasedReplacementQiPoints);
        assertEquals("1", fixture.snapshot().remainingReplacementQiPoints);
        assertAmount("10000000000000000", fixture.source.getAvailableOreProcessingEnergy());
        assertNextPointPrice(fixture, "10000000000000000");
        assertTrue(fixture.snapshot().replacementQiPointAffordable);
        fixture.action("upgrade_energy", "");
        assertEquals("2", fixture.snapshot().energyUpgradeLevel);
        assertEquals("0", fixture.snapshot().remainingReplacementQiPoints);
        assertEnergyText(fixture, language, true, BigNumber.scientific("1", "16"));

        fixture.action("buy_replacement_qi", "2");
        assertEquals("3", fixture.snapshot().purchasedReplacementQiPoints);
        assertEquals("1", fixture.snapshot().remainingReplacementQiPoints);
        assertAmount("0", fixture.source.getAvailableOreProcessingEnergy());
        assertNextPointPrice(fixture, "1e24");
        assertFalse(fixture.snapshot().replacementQiPointAffordable);
        fixture.action("upgrade_energy", "");
        assertEquals("3", fixture.snapshot().energyUpgradeLevel);
        assertEquals("0", fixture.snapshot().remainingReplacementQiPoints);
        assertEnergyText(fixture, language, true, BigNumber.scientific("1", "24"));

        fixture.assertRejectedWithoutChanges("buy_replacement_qi", "3");
        fixture.assertRejectedWithoutChanges("upgrade_energy", "");
        assertEquals("3", fixture.savedProcessor().getString("purchasedReplacementQiPointsBig"));
        assertEquals("3", fixture.savedProcessor().getString("energyUpgradeLevelBig"));
    }

    private static void assertNextPointPrice(Fixture fixture, String expected) throws Exception {
        assertAmount(expected, new BigNumber(fixture.snapshot().nextReplacementQiPointCost));
        assertEquals(fixture.snapshot().nextReplacementQiPointCost,
                field(OreProcessingHubScreen.class, "nextReplacementQiPointCost").get(fixture.screen));
        assertEquals(display(fixture.source.getAvailableOreProcessingEnergy()),
                fixture.snapshot().availableEnergy);
    }

    private static void assertEnergyText(Fixture fixture, String language, boolean reciprocal,
                                        BigNumber expectedAmount) throws Exception {
        Component text = fixture.energyText();
        TranslatableContents contents = assertInstanceOf(TranslatableContents.class, text.getContents());
        assertEquals(ENERGY_KEY + (reciprocal ? ".per_fe" : ""), contents.getKey());
        assertEquals(1, contents.getArgs().length);
        assertEquals(display(expectedAmount), contents.getArgs()[0]);
        String expectedText = "zh_cn".equals(language)
                ? reciprocal ? "每 FE 处理量：" + display(expectedAmount) + " 单位"
                : "单单位耗能：" + display(expectedAmount) + " FE"
                : reciprocal ? "Units per FE: " + display(expectedAmount)
                : "Energy per unit: " + display(expectedAmount) + " FE";
        assertEquals(expectedText, text.getString());
        assertFalse(text.getString().contains("NaN"));
        assertFalse(text.getString().contains("Infinity"));
        assertFalse(text.getString().contains("∞"));
        assertSame(fixture.screen, Minecraft.getInstance().screen);
        assertSame(fixture.snapshot(), field(OreProcessingHubScreen.class, "latestPacket").get(fixture.screen));
        assertEquals(0, field(OreProcessingHubScreen.class, "refreshTicks").get(fixture.screen));
    }

    private void installLanguage(String language) throws Exception {
        String resource = "/assets/dysoncubeproject/lang/" + language + ".json";
        var stream = LowEnergyUpgradeRefreshIntegrationTest.class.getResourceAsStream(resource);
        assertNotNull(stream, resource);
        JsonObject translations;
        try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            translations = JsonParser.parseReader(reader).getAsJsonObject();
        }
        Language.inject(new Language() {
            @Override public String getOrDefault(String key, String fallback) {
                return translations.has(key) ? translations.get(key).getAsString()
                        : originalLanguage.getOrDefault(key, fallback);
            }
            @Override public boolean has(String key) {
                return translations.has(key) || originalLanguage.has(key);
            }
            @Override public boolean isDefaultRightToLeft() { return false; }
            @Override public FormattedCharSequence getVisualOrder(FormattedText text) {
                return originalLanguage.getVisualOrder(text);
            }
        });
    }

    private final class Fixture {
        private final MemoryLevel level;
        private final CosmicMiningHubBlockEntity source;
        private final OreProcessingHubBlockEntity processor;
        private final DysonSphereStructure sphere;
        private final ServerPlayer player;
        private final OreProcessingHubScreen screen;
        private final SnapshotNetwork network;
        private final List<Runnable> serverWork = new ArrayList<>();
        private final IPayloadContext context;
        private long requestId;

        private Fixture(long cost, int qiPoints, boolean wrapped) throws Exception {
            DCPConfig.ORE_PROCESSING_COST.set(cost);
            level = allocate(MemoryLevel.class);
            level.entities = new HashMap<>();
            level.storage = new MemoryDataStorage();
            MemoryServer server = allocate(MemoryServer.class);
            server.level = level;
            level.server = server;
            source = createEntity(CosmicMiningHubBlockEntity.class, SOURCE_POS);
            processor = createEntity(OreProcessingHubBlockEntity.class, PROCESSOR_POS);
            level.place(source);
            level.place(processor);
            source.setOwner(OWNER);
            processor.setOwner(OWNER);
            sphere = new DysonSphereStructure();
            sphere.setPrimordialQiCount(qiPoints);
            DysonSphereProgressSavedData.get(level).getSpheres().put(OWNER.toString(), sphere);
            source.setEnergySource(OWNER.toString());
            player = allocate(ServerPlayer.class);
            player.setUUID(OWNER);
            invoke(method(net.minecraft.world.entity.Entity.class, "setLevel", Level.class), player, level);
            field(net.minecraft.world.entity.Entity.class, "blockPosition").set(player, PROCESSOR_POS);
            assertTrue(source.canUse(player));
            assertTrue(processor.canUse(player));

            ClientboundOpenOreProcessingHubPacket opening = new ClientboundOpenOreProcessingHubPacket();
            opening.blockPos = PROCESSOR_POS.asLong();
            screen = wrapped ? new OreProcessingHubLDLib2Screen(opening)
                    : new OreProcessingHubScreen(PROCESSOR_POS.asLong());
            client.screen = screen;
            network = allocate(SnapshotNetwork.class);
            network.snapshots = new ArrayList<>();
            network.player = player;
            DysonCubeProject.NETWORK = network;
            context = (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                    new Class<?>[]{IPayloadContext.class}, (proxy, called, arguments) -> {
                        return switch (called.getName()) {
                            case "player" -> player;
                            case "enqueueWork" -> {
                                serverWork.add(assertInstanceOf(Runnable.class, arguments[0]));
                                yield CompletableFuture.completedFuture(null);
                            }
                            default -> throw new AssertionError("Unexpected payload context call: " + called.getName());
                        };
                    });
            action("refresh", "");
        }

        private void action(String action, String expectedPurchasedPoints) throws Exception {
            int previousSnapshots = network.snapshots.size();
            ClientboundOpenOreProcessingHubPacket previous = previousSnapshots == 0 ? null : snapshot();
            ServerboundOreProcessingHubPacket packet = new ServerboundOreProcessingHubPacket(
                    PROCESSOR_POS.asLong(), action, -1, "", expectedPurchasedPoints, ++requestId);
            invoke(method(ServerboundOreProcessingHubPacket.class, "handleMessage", IPayloadContext.class),
                    packet, context);
            assertEquals(1, serverWork.size());
            assertEquals(previousSnapshots, network.snapshots.size());
            if (previous != null) {
                assertSame(previous, field(OreProcessingHubScreen.class, "latestPacket").get(screen));
            }
            serverWork.removeFirst().run();
            assertTrue(serverWork.isEmpty());
            assertEquals(previousSnapshots + 1, network.snapshots.size());
            assertEquals(requestId, snapshot().requestId);
            assertSame(screen, client.screen);
            assertSame(snapshot(), field(OreProcessingHubScreen.class, "latestPacket").get(screen));
            for (String displayedField : List.of("parallelUpgradeLevel", "outputUpgradeLevel",
                    "energyUpgradeLevel", "remainingQi", "purchasedReplacementQiPoints",
                    "remainingReplacementQiPoints", "nextReplacementQiPointCost", "availableEnergy",
                    "energyCostPerOre", "energyUnitsPerFe", "energyBelowOneFe",
                    "replacementQiPointAffordable")) {
                assertEquals(ClientboundOpenOreProcessingHubPacket.class.getField(displayedField).get(snapshot()),
                        field(OreProcessingHubScreen.class, displayedField).get(screen), displayedField);
            }
        }

        private void assertRejectedWithoutChanges(String action, String expectedPurchasedPoints) throws Exception {
            CompoundTag processorBefore = savedProcessor();
            CompoundTag sourceBefore = source.saveWithoutMetadata(registries());
            Component textBefore = energyText();
            action(action, expectedPurchasedPoints);
            assertEquals(processorBefore, savedProcessor());
            assertEquals(sourceBefore, source.saveWithoutMetadata(registries()));
            assertEquals(textBefore, energyText());
        }

        private ClientboundOpenOreProcessingHubPacket snapshot() { return network.snapshots.getLast(); }
        private CompoundTag savedProcessor() { return processor.saveWithoutMetadata(registries()); }
        private Component energyText() {
            return (Component) invoke(method(OreProcessingHubScreen.class, "energyActualText"), screen);
        }
    }

    private static final class SnapshotNetwork extends NetworkHandler {
        private List<ClientboundOpenOreProcessingHubPacket> snapshots;
        private ServerPlayer player;

        private SnapshotNetwork() {
            super("low_energy_upgrade_test");
            throw new AssertionError("fixture must not register a network channel");
        }

        @Override public void sendTo(Message message, ServerPlayer recipient) {
            assertSame(player, recipient);
            ClientboundOpenOreProcessingHubPacket snapshot =
                    assertInstanceOf(ClientboundOpenOreProcessingHubPacket.class, message);
            snapshots.add(snapshot);
            invoke(method(ClientPacketHandlers.class, "openProcessingHub",
                    ClientboundOpenOreProcessingHubPacket.class), null, snapshot);
        }

        @Override public void sendToServer(Message message) {
            throw new AssertionError("fixture must not send packets to a running game");
        }
    }

    private static final class MemoryServer extends DedicatedServer {
        private MemoryLevel level;

        private MemoryServer() {
            super(null, null, null, null, null, null, null, null);
            throw new AssertionError("fixture must not start a server");
        }

        @Override public ServerLevel getLevel(ResourceKey<Level> dimension) {
            return Level.OVERWORLD.equals(dimension) ? level : null;
        }
    }

    private static final class MemoryDataStorage extends DimensionDataStorage {
        private final Map<String, SavedData> values = new HashMap<>();

        private MemoryDataStorage() { super(null, null, registries()); }

        @Override @SuppressWarnings("unchecked")
        public <T extends SavedData> T get(SavedData.Factory<T> factory, String name) {
            return (T) values.get(name);
        }

        @Override public void set(String name, SavedData data) { values.put(name, data); }
        @Override public void save() { throw new AssertionError("fixture must not write world data"); }
    }

    private static final class MemoryLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private MinecraftServer server;
        private MemoryDataStorage storage;

        private MemoryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("fixture must not start a game world");
        }

        private void place(BlockEntity entity) {
            entities.put(entity.getBlockPos(), entity);
            entity.setLevel(this);
        }

        @Override public BlockEntity getBlockEntity(BlockPos position) { return entities.get(position); }
        @Override public boolean hasChunkAt(BlockPos position) { return true; }
        @Override public MinecraftServer getServer() { return server; }
        @Override public DimensionDataStorage getDataStorage() { return storage; }
        @Override public RegistryAccess registryAccess() { return registries(); }
        @Override public ResourceKey<Level> dimension() { return Level.OVERWORLD; }
        @Override public void blockEntityChanged(BlockPos position) { }
        @Override public void updateNeighbourForOutputSignal(BlockPos position, Block block) { }
    }

    private static <EntityType extends BlockEntity> EntityType createEntity(
            Class<EntityType> type, BlockPos position) throws ReflectiveOperationException {
        Constructor<EntityType> constructor = type.getDeclaredConstructor(
                BlockEntityType.class, BlockPos.class, BlockState.class);
        constructor.setAccessible(true);
        return constructor.newInstance(BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
    }

    private static RegistryAccess registries() {
        return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private static Field field(Class<?> type, String name) {
        try {
            Field result = type.getDeclaredField(name);
            result.setAccessible(true);
            return result;
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static Method method(Class<?> type, String name, Class<?>... parameters) {
        try {
            Method result = type.getDeclaredMethod(name, parameters);
            result.setAccessible(true);
            return result;
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static Object invoke(Method method, Object target, Object... arguments) {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException exception) {
            if (exception.getCause() instanceof RuntimeException runtime) throw runtime;
            if (exception.getCause() instanceof Error error) throw error;
            throw new AssertionError(exception.getCause());
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
    }

    private static <Value> Value allocate(Class<Value> type) throws ReflectiveOperationException {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Object singleton = field(unsafe, "theUnsafe").get(null);
        return type.cast(unsafe.getMethod("allocateInstance", Class.class).invoke(singleton, type));
    }

    private static String display(String amount) { return display(new BigNumber(amount)); }
    private static String display(BigNumber amount) { return NumberUtils.getCompactBigNumber(amount); }
    private static void assertAmount(String expected, BigNumber actual) {
        assertEquals(0, new BigNumber(expected).compareTo(actual));
    }
}
