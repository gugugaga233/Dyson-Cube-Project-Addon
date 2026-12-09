package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.block.crafting.AbstractCraftingUnitBlock;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.crafting.CraftingPlan;
import appeng.crafting.pattern.AEPatternDecoder;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.me.service.CraftingService;
import com.google.common.collect.ImmutableSet;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.ForgeVanillaBootstrapExtension;
import com.gugugaga233.dysoncubeprojectaddon.TestItems;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.BlockPos;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ForgeVanillaBootstrapExtension.class)
class DysonWorkbenchCpuEligibilityTest {
    @Test
    void seesNonCoreMembersAndRejectsOfflineOrForeignClusters() throws ReflectiveOperationException {
        var storage = registerUnit("crafting", DysonCraftingUnitType.Capability.CRAFTING);
        var parallel = registerUnit("parallel", DysonCraftingUnitType.Capability.PARALLEL);
        var type = BlockEntityType.Builder.<CraftingBlockEntity>of((pos, state) -> null, storage, parallel).build(null);
        var cluster = new CraftingCPUCluster(BlockPos.ZERO, BlockPos.ZERO.east());
        var active = new AtomicBoolean(true);
        var core = new Unit(type, BlockPos.ZERO, storage.defaultBlockState());
        var grid = grid(cluster, core, List.of());
        core.node = (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                new Class<?>[]{IGridNode.class}, (ignored, method, arguments) -> switch (method.getName()) {
                    case "isActive" -> active.get();
                    case "getGrid" -> grid;
                    case "getOwner" -> core;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        var member = new Unit(type, BlockPos.ZERO.east(), parallel.defaultBlockState());
        var add = CraftingCPUCluster.class.getDeclaredMethod("addBlockEntity", CraftingBlockEntity.class);
        add.setAccessible(true);
        add.invoke(cluster, core);
        core.updateStatus(cluster);
        assertFalse(DysonWorkbenchBatchExecutor.hasBatchUnits(grid));
        assertEquals(DysonCpuListFlags.CRAFTING, DysonCpuListFlags.forCpu(cluster));

        add.invoke(cluster, member);
        member.updateStatus(cluster);
        assertTrue(DysonWorkbenchBatchExecutor.hasBatchUnits(grid));
        int flags = DysonCpuListFlags.forCpu(cluster);
        assertEquals(DysonCpuListFlags.CRAFTING | DysonCpuListFlags.PARALLEL, flags);
        var packet = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            new DysonCpuListFlags(Map.of(1, flags, 2, DysonCpuListFlags.PARALLEL)).writeToPacket(packet);
            var decoded = new DysonCpuListFlags(packet);
            assertEquals(flags, decoded.get(1));
            assertEquals(DysonCpuListFlags.PARALLEL, decoded.get(2));
            assertEquals(0, decoded.get(3));
        } finally {
            packet.release();
        }
        assertFalse(DysonWorkbenchBatchExecutor.hasBatchUnits(grid(cluster, core, List.of())));
        active.set(false);
        assertFalse(DysonWorkbenchBatchExecutor.hasBatchUnits(grid));
    }

    @Test
    void twoWorkbenchOrdersKeepTheirOwnInputsAndLinksOnOneCpu() throws ReflectiveOperationException {
        ForgeVanillaBootstrapExtension.ensureAeKeyTypes();
        PatternDetailsHelper.registerDecoder(new AEPatternDecoder());

        var storage = registerUnit("multi_crafting", DysonCraftingUnitType.Capability.CRAFTING);
        var parallel = registerUnit("multi_parallel", DysonCraftingUnitType.Capability.PARALLEL);
        var type = BlockEntityType.Builder.<CraftingBlockEntity>of((pos, state) -> null, storage, parallel).build(null);
        var cluster = new CraftingCPUCluster(BlockPos.ZERO, BlockPos.ZERO.east());
        var core = new Unit(type, BlockPos.ZERO, storage.defaultBlockState());
        var patternItem = TestItems.register("cpu_test_pattern", () -> new CompressionPatternItem(new Item.Properties()));
        var base = new ItemStack(TestItems.compressed("cpu_test_compressed"));
        DCPAttachments.COMPRESSION_LEVEL.set(base, BigInteger.ONE);
        var stack = new ItemStack(patternItem);
        DCPAttachments.AE2_COMPRESSION_TARGET.set(stack, base);
        var pattern = CompressionPatternDetails.decode(AEItemKey.of(stack), null);
        var grid = grid(cluster, core, List.of(pattern));
        core.node = (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(), new Class<?>[]{IGridNode.class},
                (ignored, method, arguments) -> switch (method.getName()) {
                    case "isActive" -> true;
                    case "getGrid" -> grid;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        var add = CraftingCPUCluster.class.getDeclaredMethod("addBlockEntity", CraftingBlockEntity.class);
        add.setAccessible(true);
        add.invoke(cluster, core);
        core.updateStatus(cluster);
        var member = new Unit(type, BlockPos.ZERO.east(), parallel.defaultBlockState());
        add.invoke(cluster, member);
        member.updateStatus(cluster);

        var source = IActionSource.empty();
        var input = AEItemKey.of(base);
        var used = new KeyCounter();
        used.add(input, 9);
        var plan = new CraftingPlan(pattern.getPrimaryOutput(), 256, false, false, used,
                new KeyCounter(), new KeyCounter(), Map.of(pattern, 1L));
        var nativeLogic = cluster.craftingLogic;
        assertTrue(nativeLogic.trySubmitJob(grid, plan, source, null).successful());
        assertFalse(nativeLogic.trySubmitJob(grid, plan, source, null).successful());

        var logic = new DysonMultiCraftingCpuLogic(cluster);
        assertTrue(logic.trySubmitJob(grid, plan, source, null).successful());
        var first = logic.getLastLink().getCraftingID();
        assertTrue(logic.trySubmitJob(grid, plan, source, null).successful());
        assertEquals(18, logic.getStored(input));
        var saving = new CompoundTag();
        logic.writeToNBT(saving);
        var restored = new DysonMultiCraftingCpuLogic(cluster);
        restored.readFromNBT(saving);
        assertEquals(18, restored.getStored(input));
        assertEquals(first, restored.getLastLink().getCraftingID());
        restored.cancel();
        assertTrue(restored.hasJob());
        assertNotEquals(first, restored.getLastLink().getCraftingID());
        assertEquals(9, restored.getStored(input));
        restored.cancel();
        assertFalse(restored.hasJob());
    }

    private static DysonCraftingUnitBlock registerUnit(String name, DysonCraftingUnitType.Capability capability) {
        var registry = (ForgeRegistry<Block>) ForgeRegistries.BLOCKS;
        registry.unfreeze();
        ((MappedRegistry<Block>) BuiltInRegistries.BLOCK).unfreeze();
        try {
            var block = new DysonCraftingUnitBlock(new DysonCraftingUnitType(() -> Items.STONE, capability));
            registry.register(new ResourceLocation("dcp_test", "dyson_cpu_" + name), block);
            return block;
        } finally {
            BuiltInRegistries.BLOCK.freeze();
            registry.freeze();
        }
    }

    private static IGrid grid(CraftingCPUCluster cluster, Unit core, List<CompressionPatternDetails> patterns) {
        MEStorage inventory = new MEStorage() {
            @Override
            public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
                return amount;
            }

            @Override
            public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                return amount;
            }

            @Override
            public Component getDescription() {
                return Component.empty();
            }
        };
        IStorageService storage = (IStorageService) Proxy.newProxyInstance(IStorageService.class.getClassLoader(),
                new Class<?>[]{IStorageService.class}, (ignored, method, arguments) -> switch (method.getName()) {
                    case "getInventory" -> inventory;
                    case "addGlobalStorageProvider" -> null;
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        var crafting = new AtomicReference<CraftingService>();
        var grid = (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(), new Class<?>[]{IGrid.class},
                (ignored, method, arguments) -> switch (method.getName()) {
                    case "getCraftingService" -> crafting.get();
                    case "getStorageService" -> storage;
                    case "getActiveMachines" -> Set.of(core);
                    case "getMachineClasses" -> List.of(Unit.class);
                    case "getMachineNodes" -> core.node == null ? List.of() : List.of(core.node);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        crafting.set(new CraftingService(grid, storage, null) {
            @Override
            public ImmutableSet<ICraftingCPU> getCpus() {
                return ImmutableSet.of(cluster);
            }

            @Override
            public Collection<IPatternDetails> getCraftingFor(AEKey key) {
                return patterns.stream().filter(pattern -> pattern.getPrimaryOutput().what().equals(key))
                        .<IPatternDetails>map(pattern -> pattern).toList();
            }
        });
        return grid;
    }

    private static final class Unit extends CraftingBlockEntity {
        private IGridNode node;

        private Unit(BlockEntityType<?> type, BlockPos pos, BlockState state) {
            super(type, pos, state);
        }

        @Override
        public IGridNode getActionableNode() {
            return node;
        }

        @Override
        public AbstractCraftingUnitBlock<?> getUnitBlock() {
            return (AbstractCraftingUnitBlock<?>) getBlockState().getBlock();
        }
    }
}
