package com.gugugaga233.dysoncubeprojectaddon.integration.botania;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModInfo;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import sonar.fluxnetworks.api.energy.BigNumber;

@Isolated("Uses isolated synthetic API names and a temporary Botania ModList entry")
@Timeout(10)
class BotaniaManaBridgeDiscoveryTest {
    private static final String PRIMARY_API = "vazkii.botania.api.mana.ManaPool";
    private static final String FORK_API = "velrondevs.botania.api.mana.ManaPool";
    private static final String GENERATED_POOL = "dyson.mana.fixture.GeneratedPool";
    private static final BlockPos HUB_POS = new BlockPos(0, 64, 0);

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @CsvSource({
            "primary,true,false,true",
            "fork,true,false,true",
            "both,true,false,true",
            "none,true,false,false",
            "wrong,true,false,false",
            "primary,false,false,false",
            "primary,true,true,true"
    })
    void publicDiscoveryResolvesOnlyLoadedContractsAndServerSideAdjacentPools(
            String contract, boolean loaded, boolean clientSide, boolean expectedAvailable) throws Exception {
        Object originalModList = field(ModList.class, "INSTANCE").get(null);
        try {
            ModList mods = ModList.of(List.of(), List.of());
            var setLoaded = ModList.class.getDeclaredMethod("setLoadedMods", List.class);
            setLoaded.setAccessible(true);
            setLoaded.invoke(mods, loaded ? List.of(new ManaContainer()) : List.of());
            ContractLoader loader = new ContractLoader(contract);
            Class<?> bridge = Class.forName(BotaniaManaBridge.class.getName(), true, loader);
            assertEquals(expectedAvailable, bridge.getMethod("available").invoke(null));
            MemoryLevel level = allocate(MemoryLevel.class);
            level.entities = new HashMap<>();
            level.lookups = new HashSet<>();
            level.unloaded = HUB_POS.above();
            field(Level.class, "isClientSide").setBoolean(level, clientSide);
            MemoryPool accepted = pool(loader, contract, HUB_POS.north());
            MemoryPool unloaded = pool(loader, contract, level.unloaded);
            MemoryPool lookalike = new MemoryPool(HUB_POS.below());
            level.entities.put(accepted.getBlockPos(), accepted);
            level.entities.put(unloaded.getBlockPos(), unloaded);
            level.entities.put(lookalike.getBlockPos(), lookalike);
            BigNumber request = BigNumber.valueOf(20);

            BigNumber received = (BigNumber) bridge.getMethod("pushToAdjacentPools",
                    Level.class, BlockPos.class, BigNumber.class).invoke(null, level, HUB_POS, request);

            int expected = expectedAvailable && !clientSide ? 20 : 0;
            assertEquals(0, BigNumber.valueOf(expected).compareTo(received));
            assertEquals(expected, accepted.stored);
            assertEquals(0, unloaded.stored);
            assertEquals(0, lookalike.stored);
            assertEquals(0, BigNumber.valueOf(20).compareTo(request));
            assertFalse(level.lookups.contains(level.unloaded));
            assertTrue(level.lookups.size() <= Direction.values().length);
            if (expected == 0) assertTrue(level.lookups.isEmpty());
        } finally {
            field(ModList.class, "INSTANCE").set(null, originalModList);
        }
    }

    private static MemoryPool pool(ContractLoader loader, String contract, BlockPos position) throws Exception {
        if (contract.equals("none") || contract.equals("wrong")) return new MemoryPool(position);
        return (MemoryPool) loader.loadClass(GENERATED_POOL).getConstructor(BlockPos.class).newInstance(position);
    }

    private static final class ContractLoader extends ClassLoader {
        private final Map<String, byte[]> generated = new HashMap<>();

        private ContractLoader(String contract) {
            super(BotaniaManaBridgeDiscoveryTest.class.getClassLoader());
            if (!contract.equals("none")) {
                String api = contract.equals("fork") ? FORK_API : PRIMARY_API;
                generated.put(api, apiBytes(api, !contract.equals("wrong")));
                if (contract.equals("both")) generated.put(FORK_API, apiBytes(FORK_API, true));
                if (!contract.equals("wrong")) {
                    generated.put(GENERATED_POOL, poolBytes(contract.equals("both") ? FORK_API : api));
                }
            }
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            boolean bridgeType = name.equals(BotaniaManaBridge.class.getName())
                    || name.startsWith(BotaniaManaBridge.class.getName() + "$");
            boolean transferType = name.equals(ManaTransfer.class.getName())
                    || name.startsWith(ManaTransfer.class.getName() + "$");
            if (!generated.containsKey(name) && !name.equals(PRIMARY_API) && !name.equals(FORK_API)
                    && !bridgeType && !transferType) return super.loadClass(name, resolve);
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    byte[] bytes = generated.get(name);
                    if (bytes == null && (name.equals(PRIMARY_API) || name.equals(FORK_API))) {
                        throw new ClassNotFoundException(name);
                    }
                    if (bytes == null) {
                        try (InputStream stream = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                            if (stream == null) throw new ClassNotFoundException(name);
                            bytes = stream.readAllBytes();
                        } catch (java.io.IOException exception) {
                            throw new ClassNotFoundException(name, exception);
                        }
                    }
                    loaded = defineClass(name, bytes, 0, bytes.length);
                }
                if (resolve) resolveClass(loaded);
                return loaded;
            }
        }
    }

    private static byte[] apiBytes(String name, boolean compatible) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT,
                name.replace('.', '/'), null, "java/lang/Object", null);
        int access = Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT;
        writer.visitMethod(access, "getCurrentMana", "()I", null, null).visitEnd();
        writer.visitMethod(access, "getMaxMana", compatible ? "()I" : "()J", null, null).visitEnd();
        writer.visitMethod(access, "receiveMana", "(I)V", null, null).visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static byte[] poolBytes(String api) {
        ClassWriter writer = new ClassWriter(0);
        String parent = Type.getInternalName(MemoryPool.class);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_SUPER, GENERATED_POOL.replace('.', '/'),
                null, parent, new String[]{api.replace('.', '/')});
        var constructor = writer.visitMethod(Opcodes.ACC_PUBLIC, "<init>",
                "(Lnet/minecraft/core/BlockPos;)V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitVarInsn(Opcodes.ALOAD, 1);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, parent, "<init>",
                "(Lnet/minecraft/core/BlockPos;)V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(2, 2);
        constructor.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    public static class MemoryPool extends BlockEntity {
        private int stored;

        public MemoryPool(BlockPos position) {
            super(BlockEntityType.CHEST, position, Blocks.CHEST.defaultBlockState());
        }

        public int getCurrentMana() { return stored; }
        public int getMaxMana() { return 100; }
        public void receiveMana(int amount) { stored += Math.min(amount, 100 - stored); }
    }

    private static final class MemoryLevel extends ServerLevel {
        private Map<BlockPos, BlockEntity> entities;
        private Set<BlockPos> lookups;
        private BlockPos unloaded;

        private MemoryLevel() {
            super(null, null, null, null, Level.OVERWORLD, null, null, false, 0, List.of(), false, null);
            throw new AssertionError("Fixture must not start a world");
        }

        @Override
        @SuppressWarnings("deprecation")
        public boolean hasChunkAt(BlockPos position) { return !position.equals(unloaded); }

        @Override
        public BlockEntity getBlockEntity(BlockPos position) {
            assertTrue(hasChunkAt(position));
            lookups.add(position.immutable());
            return entities.get(position);
        }
    }

    private static final class ManaContainer extends ModContainer {
        private final IEventBus eventBus = BusBuilder.builder().build();

        private ManaContainer() {
            super((IModInfo) Proxy.newProxyInstance(IModInfo.class.getClassLoader(),
                    new Class<?>[]{IModInfo.class}, (proxy, method, arguments) -> switch (method.getName()) {
                        case "getModId" -> "botania";
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        case "toString" -> "IsolatedManaDiscoveryFixture";
                        default -> throw new UnsupportedOperationException(method.getName());
                    }));
        }

        @Override public IEventBus getEventBus() { return eventBus; }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static <Value> Value allocate(Class<Value> type) throws ReflectiveOperationException {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        return type.cast(unsafe.getMethod("allocateInstance", Class.class)
                .invoke(field(unsafe, "theUnsafe").get(null), type));
    }
}
