package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.IPatternDetailsDecoder;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.AEKeyTypes;
import appeng.api.stacks.AEKeyTypesInternal;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.IStorageProvider;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.crafting.CraftingLink;
import appeng.crafting.CraftingPlan;
import appeng.core.definitions.AEItems;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.helpers.MachineSource;
import appeng.me.service.CraftingService;
import com.google.common.collect.ImmutableSet;
import com.mojang.serialization.Lifecycle;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.GameData;

final class DysonCpuSessionTestSupport {
    private static BlockEntityType<Core> coreType;

    private DysonCpuSessionTestSupport() {
    }

    static Fixture fixture() throws ReflectiveOperationException {
        return fixture(plan -> true);
    }

    static Fixture fixture(Predicate<ICraftingPlan> classification) throws ReflectiveOperationException {
        initializeKeyTypes();
        bindMissingContentItem();
        return new Fixture(classification);
    }

    static synchronized void bindMissingContentItem() {
        var definition = AEItems.MISSING_CONTENT;
        if (BuiltInRegistries.ITEM.getOptional(definition.id()).isEmpty()) {
            GameData.unfreezeData();
            try {
                Registry.register(BuiltInRegistries.ITEM, definition.id(), new Item(new Item.Properties()));
            } finally {
                BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                        .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
            }
        }
        definition.asItem();
    }

    private static synchronized void initializeKeyTypes() {
        try {
            AEKeyTypes.getAll();
            return;
        } catch (IllegalStateException notInitialized) {
            var registry = new MappedRegistry<AEKeyType>(AEKeyType.REGISTRY_KEY, Lifecycle.stable());
            AEKeyTypesInternal.setRegistry(registry);
            Registry.register(registry, AEKeyType.items().getId(), AEKeyType.items());
            Registry.register(registry, AEKeyType.fluids().getId(), AEKeyType.fluids());
            registry.freeze();
        }
    }

    private static synchronized BlockEntityType<Core> coreType() {
        if (coreType == null) {
            var parallel = unit(DysonCraftingUnitType.Capability.PARALLEL);
            var crafting = unit(DysonCraftingUnitType.Capability.CRAFTING);
            GameData.unfreezeData();
            try {
                coreType = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
                        ResourceLocation.fromNamespaceAndPath("dyson_cpu_session_test", "core"),
                        BlockEntityType.Builder.of((position, state) -> new Core(state),
                                parallel, crafting).build(null));
            } finally {
                BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                        .map(registry -> (MappedRegistry<?>) registry)
                        .forEach(MappedRegistry::freeze);
            }
        }
        return coreType;
    }

    private static synchronized DysonCraftingUnitBlock unit(DysonCraftingUnitType.Capability capability) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("dyson_cpu_session_test",
                capability.name().toLowerCase(java.util.Locale.ROOT));
        var existing = BuiltInRegistries.BLOCK.getOptional(id);
        if (existing.isPresent()) return (DysonCraftingUnitBlock) existing.orElseThrow();
        GameData.unfreezeData();
        try {
            return Registry.register(BuiltInRegistries.BLOCK, id,
                    new DysonCraftingUnitBlock(new DysonCraftingUnitType(() -> Items.STONE, capability)));
        } finally {
            BuiltInRegistries.REGISTRY.stream().filter(MappedRegistry.class::isInstance)
                    .map(registry -> (MappedRegistry<?>) registry).forEach(MappedRegistry::freeze);
        }
    }

    static CraftingPlan plan(AEItemKey input, long inputs, AEItemKey output, long outputs,
                             long bytes, boolean emitted) {
        KeyCounter used = new KeyCounter();
        used.add(input, inputs);
        KeyCounter waiting = new KeyCounter();
        if (emitted) waiting.add(output, outputs);
        return new CraftingPlan(new GenericStack(output, outputs), bytes, false, false,
                used, waiting, new KeyCounter(), Map.of());
    }

    static Object field(Object target, Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    static void field(Object target, Class<?> owner, String name, Object value)
            throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    static final class Fixture {
        final CraftingCPUCluster cpu = new CraftingCPUCluster(BlockPos.ZERO, BlockPos.ZERO);
        final Core core;
        final Core craftingCore;
        final DysonMultiCraftingCpuLogic logic;
        Network network = new Network();
        boolean active = true;
        boolean connected = true;
        int dirtyCalls;

        Fixture(Predicate<ICraftingPlan> classification) throws ReflectiveOperationException {
            var parallel = unit(DysonCraftingUnitType.Capability.PARALLEL);
            core = new Core(parallel.defaultBlockState());
            core.owner = this;
            core.node = unitNode(core);
            field(cpu, CraftingCPUCluster.class, "machineSrc", new MachineSource(core));
            @SuppressWarnings("unchecked")
            var blocks = (List<CraftingBlockEntity>) field(cpu, CraftingCPUCluster.class, "blockEntities");
            blocks.add(core);
            var crafting = unit(DysonCraftingUnitType.Capability.CRAFTING);
            craftingCore = new Core(crafting.defaultBlockState());
            craftingCore.owner = this;
            craftingCore.node = unitNode(craftingCore);
            blocks.add(craftingCore);
            field(cpu, CraftingCPUCluster.class, "storage", 8192L);
            field(cpu, CraftingCPUCluster.class, "accelerator", 3);
            logic = new DysonMultiCraftingCpuLogic(cpu, classification);
            field(cpu, CraftingCPUCluster.class, "craftingLogic", logic);
            network.cpus().add(cpu);
            network.nodes.addAll(batchNodes());
        }

        private IGridNode unitNode(Core unitCore) {
            return DysonBatchTestSupport.proxy(IGridNode.class, (proxy, method, arguments) ->
                    switch (method.getName()) {
                        case "getGrid" -> connected ? network.grid : null;
                        case "isActive" -> connected && active && network.powered && unitCore.active;
                        case "isPowered", "isOnline" -> connected && network.powered;
                        case "getOwner" -> unitCore;
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        default -> null;
                    });
        }

        List<IGridNode> batchNodes() {
            return List.of(core.node, craftingCore.node);
        }

        IGridNode batchNode(DysonCraftingUnitType.Capability capability) {
            return capability == DysonCraftingUnitType.Capability.CRAFTING ? craftingCore.node : core.node;
        }

        void setBatchUnitActive(DysonCraftingUnitType.Capability capability, boolean value) {
            if (capability == DysonCraftingUnitType.Capability.CRAFTING) craftingCore.active = value;
            else core.active = value;
        }

        void removeBatchUnits() {
            network.nodes.removeAll(batchNodes());
        }

        void tick() {
            logic.tickCraftingLogic(network.energy, network.service);
        }

        void moveTo(Network destination) throws ReflectiveOperationException {
            network.cpus().remove(cpu);
            removeBatchUnits();
            network = destination;
            network.cpus().add(cpu);
            network.nodes.addAll(batchNodes());
            connected = true;
        }
    }

    static final class Network {
        final Inventory inventory = new Inventory();
        final IGrid grid;
        final IEnergyService energy;
        CraftingService service;
        final List<DysonExactNetworkTransfer.MountedStorage> mounts = new ArrayList<>();
        final List<IGridNode> nodes = new ArrayList<>();
        boolean powered = true;
        double powerLimit = Double.POSITIVE_INFINITY;
        int linkAttachments;
        int cacheInvalidations;
        int modulatedPowerCalls;
        int simulatedPowerCalls;

        Network() {
            energy = DysonBatchTestSupport.proxy(IEnergyService.class, (proxy, method, arguments) ->
                    switch (method.getName()) {
                        case "isNetworkPowered" -> powered;
                        case "extractAEPower" -> {
                            if (arguments[1] == Actionable.MODULATE) modulatedPowerCalls++;
                            if (arguments[1] == Actionable.SIMULATE) simulatedPowerCalls++;
                            yield powered ? Math.min((double) arguments[0], powerLimit) : 0.0;
                        }
                        default -> null;
                    });
            IStorageService storage = DysonBatchTestSupport.proxy(IStorageService.class,
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "getInventory" -> inventory;
                        case "getCachedInventory" -> inventory.contents;
                        case "addGlobalStorageProvider" -> null;
                        case "invalidateCache" -> {
                            cacheInvalidations++;
                            yield null;
                        }
                        default -> null;
                    });
            IStorageProvider provider = target -> mounts.forEach(
                    mount -> target.mount(mount.storage(), mount.priority()));
            grid = DysonBatchTestSupport.proxy(IGrid.class, (proxy, method, arguments) ->
                    switch (method.getName()) {
                        case "getCraftingService" -> service;
                        case "getStorageService" -> storage;
                        case "getEnergyService" -> energy;
                        case "getNodes" -> nodes;
                        case "getMachineClasses" -> nodes.stream().map(IGridNode::getOwner)
                                .filter(java.util.Objects::nonNull).map(Object::getClass).distinct().toList();
                        case "getMachineNodes" -> nodes.stream().filter(node -> node.getOwner() != null
                                && node.getOwner().getClass() == arguments[0]).toList();
                        case "getActiveMachines" -> Set.of();
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        default -> null;
                    });
            nodes.add(DysonBatchTestSupport.proxy(IGridNode.class, (proxy, method, arguments) ->
                    switch (method.getName()) {
                        case "getGrid" -> grid;
                        case "isActive", "isOnline" -> powered;
                        case "getService" -> arguments[0] == IStorageProvider.class ? provider : null;
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == arguments[0];
                        default -> null;
                    }));
            service = new CraftingService(grid, storage, energy) {
                @Override
                public void addLink(CraftingLink link) {
                    linkAttachments++;
                    super.addLink(link);
                }
            };
        }

        @SuppressWarnings("unchecked")
        Set<CraftingCPUCluster> cpus() throws ReflectiveOperationException {
            return (Set<CraftingCPUCluster>) field(service, CraftingService.class, "craftingCPUClusters");
        }
    }

    static final class Inventory implements MEStorage {
        final KeyCounter contents = new KeyCounter();
        boolean accepting = true;

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (!accepting) return 0;
            if (mode == Actionable.MODULATE) contents.add(key, amount);
            return amount;
        }

        @Override
        public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            long available = Math.min(amount, contents.get(key));
            if (mode == Actionable.MODULATE) contents.remove(key, available);
            return available;
        }

        @Override
        public void getAvailableStacks(KeyCounter counter) {
            counter.addAll(contents);
        }

        @Override
        public Component getDescription() {
            return Component.literal("session network");
        }
    }

    static final class Requester implements ICraftingRequester {
        final Fixture fixture;
        final KeyCounter received = new KeyCounter();
        final Set<ICraftingLink> jobs = new HashSet<>();
        final List<ICraftingLink> changes = new ArrayList<>();
        long capacity = Long.MAX_VALUE;

        Requester(Fixture fixture) {
            this.fixture = fixture;
        }

        @Override
        public ImmutableSet<ICraftingLink> getRequestedJobs() {
            return ImmutableSet.copyOf(jobs);
        }

        @Override
        public long insertCraftedItems(ICraftingLink link, AEKey key, long amount, Actionable mode) {
            long accepted = Math.min(amount, Math.max(0L, capacity - received.get(key)));
            if (mode == Actionable.MODULATE) received.add(key, accepted);
            return accepted;
        }

        @Override
        public void jobStateChange(ICraftingLink link) {
            changes.add(link);
        }

        @Override
        public IGridNode getActionableNode() {
            return fixture.core.node;
        }
    }

    static final class Pattern implements IPatternDetails {
        final AEItemKey definition;
        final GenericStack input;
        final GenericStack output;

        Pattern(AEItemKey definition, GenericStack input, GenericStack output) {
            this.definition = definition;
            this.input = input;
            this.output = output;
        }

        @Override
        public AEItemKey getDefinition() {
            return definition;
        }

        @Override
        public IInput[] getInputs() {
            return new IInput[]{new IInput() {
                @Override
                public GenericStack[] getPossibleInputs() {
                    return new GenericStack[]{input};
                }

                @Override
                public long getMultiplier() {
                    return 1;
                }

                @Override
                public boolean isValid(AEKey key, Level level) {
                    return input.what().equals(key);
                }

                @Override
                public AEKey getRemainingKey(AEKey key) {
                    return null;
                }
            }};
        }

        @Override
        public List<GenericStack> getOutputs() {
            return List.of(output);
        }
    }

    static final class Provider implements ICraftingProvider {
        final List<IPatternDetails> patterns;
        final Map<AEKey, Long> dispatched = new LinkedHashMap<>();

        Provider(IPatternDetails... patterns) {
            this.patterns = List.of(patterns);
        }

        @Override
        public List<IPatternDetails> getAvailablePatterns() {
            return patterns;
        }

        @Override
        public boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs) {
            dispatched.merge(pattern.getPrimaryOutput().what(), 1L, Long::sum);
            return true;
        }

        @Override
        public boolean isBusy() {
            return false;
        }
    }

    static void registerPatterns(List<Pattern> patterns) {
        PatternDetailsHelper.registerDecoder(new IPatternDetailsDecoder() {
            @Override
            public boolean isEncodedPattern(ItemStack stack) {
                return patterns.stream().anyMatch(pattern -> pattern.definition.matches(stack));
            }

            @Override
            public IPatternDetails decodePattern(AEItemKey key, Level level) {
                return patterns.stream().filter(pattern -> pattern.definition.equals(key))
                        .findFirst().orElse(null);
            }
        });
    }

    private static final class Core extends CraftingBlockEntity {
        Fixture owner;
        IGridNode node;
        boolean active = true;

        Core(BlockState state) {
            super(coreType(), BlockPos.ZERO, state);
        }

        @Override
        protected IManagedGridNode createMainNode() {
            return DysonBatchTestSupport.proxy(IManagedGridNode.class, (proxy, method, arguments) -> {
                if (method.getReturnType() == IManagedGridNode.class) return proxy;
                if (method.getReturnType() == boolean.class) return false;
                return null;
            });
        }

        @Override
        public IGridNode getActionableNode() {
            return node;
        }

        @Override
        public void saveChanges() {
            if (owner != null) owner.dirtyCalls++;
        }
    }
}
