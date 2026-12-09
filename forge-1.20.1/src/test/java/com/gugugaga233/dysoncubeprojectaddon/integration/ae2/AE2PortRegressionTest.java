package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.api.storage.cells.CellState;
import appeng.api.storage.cells.StorageCell;
import appeng.blockentity.storage.DriveBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.DCPAttachments;
import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.TestItems;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonExactFluidStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonExactStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.AbsoluteInteger;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.RegistryObject;
import org.junit.jupiter.api.Test;

class AE2PortRegressionTest {
    private static final Item COMPRESSED = TestItems.compressed("ae_compressed");
    private static final CompressionPatternItem PATTERN = TestItems.register("compression_pattern",
            () -> new CompressionPatternItem(new Item.Properties().stacksTo(1)));
    private static final ResourceLocation IRON = BuiltInRegistries.ITEM.getKey(Items.IRON_INGOT);

    private static DysonStorageAmount legacy(String amount) {
        return DysonStorageAmount.legacy(AbsoluteInteger.parse(amount));
    }

    @Test
    void patternNbtRoundTripKeepsHugeLevelAndRequiresAllNineMatchingInputs() {
        BigInteger level = BigInteger.TEN.pow(100);
        ItemStack target = CompressedItem.withLevel(COMPRESSED, level);
        ItemStack pattern = new ItemStack(PATTERN);
        DCPAttachments.AE2_COMPRESSION_TARGET.set(pattern, target);
        ItemStack restored = ItemStack.of(pattern.save(new CompoundTag()));
        CompressionPatternDetails details = CompressionPatternDetails.decode(AEItemKey.of(restored), null);
        assertNotNull(details);
        assertEquals(9, details.getInputs()[0].getMultiplier());
        assertEquals(1, details.getOutputs().length);

        SimpleContainer grid = new SimpleContainer(9);
        for (int slot = 0; slot < 9; slot++) grid.setItem(slot, target.copy());
        assertEquals(level.add(BigInteger.ONE), CompressedItem.getLevel(details.assemble(grid, null)));
        grid.setItem(8, ItemStack.EMPTY);
        assertTrue(details.assemble(grid, null).isEmpty());
        grid.setItem(8, CompressedItem.withLevel(COMPRESSED, level.add(BigInteger.ONE)));
        assertTrue(details.assemble(grid, null).isEmpty());
        assertTrue(details.isItemValid(0, AEItemKey.of(target), null));
        assertFalse(details.isSlotEnabled(9));
    }

    @Test
    void exactCellSurvivesNbtReloadAndKeepsAmountsBeyondLongMax() {
        ItemStack stack = new ItemStack(Items.PAPER);
        DysonStorageCellInventory cell = new DysonStorageCellInventory(stack, null);
        DysonStorageAmount amount = legacy("1000000000000000000000000000000");
        assertEquals(0, amount.compareTo(cell.insertExact(IRON, amount, false)));
        ItemStack restored = ItemStack.of(stack.save(new CompoundTag()));
        DysonStorageCellInventory reloaded = new DysonStorageCellInventory(restored, null);
        assertEquals(0, amount.compareTo(reloaded.getTotalAmount()));
        assertEquals(Long.MAX_VALUE, reloaded.extract(AEItemKey.of(Items.IRON_INGOT), Long.MAX_VALUE,
                Actionable.MODULATE, IActionSource.empty()));
        assertTrue(reloaded.getTotalAmount().compareTo(legacy(Long.toString(Long.MAX_VALUE))) > 0);
        assertEquals(1, reloaded.getStoredTypeCount());
    }

    @Test
    void independentCellViewsMergeBatchedChangesAndSimulationNeverWrites() {
        ItemStack stack = new ItemStack(Items.PAPER);
        AtomicInteger saves = new AtomicInteger();
        DysonStorageCellInventory first = new DysonStorageCellInventory(stack, saves::incrementAndGet);
        DysonStorageCellInventory second = new DysonStorageCellInventory(stack, saves::incrementAndGet);
        first.beginBatch();
        first.insertExact(IRON, legacy("50"), false);
        assertEquals(0, saves.get());
        second.insertExact(IRON, legacy("70"), false);
        first.endBatch();
        assertEquals(2, saves.get());
        assertEquals(0, legacy("120").compareTo(second.getTotalAmount()));
        CompoundTag before = stack.getTag().copy();
        second.extractExact(IRON, legacy("20"), true);
        second.insertExact(IRON, legacy("20"), true);
        assertEquals(before, stack.getTag());
        assertEquals(2, saves.get());
    }

    @Test
    void networkSummaryRemainsDisplayOnlyForNewAndExistingStorageViews() {
        ItemStack stack = new ItemStack(Items.PAPER);
        AtomicInteger saves = new AtomicInteger();
        DysonStorageCellInventory mounted = new DysonStorageCellInventory(stack, saves::incrementAndGet);
        DysonStorageAmount amount = legacy("1000000000000000000000000000000");
        mounted.insertExact(IRON, amount, false);
        CompoundTag full = DCPAttachments.DYSON_AE_CELL_CONTENTS.get(stack);
        full.putLong("revision", 0);
        full.putByteArray("largePayload", new byte[32768]);
        DCPAttachments.DYSON_AE_CELL_CONTENTS.set(stack, full);
        assertEquals(0, amount.compareTo(mounted.getTotalAmount()));
        CompoundTag summary = DCPAttachments.networkCellContents(full);
        assertTrue(summary.getBoolean("networkSummary"));
        DCPAttachments.DYSON_AE_CELL_CONTENTS.set(stack, summary);
        DysonStorageCellInventory reopened = new DysonStorageCellInventory(stack, saves::incrementAndGet);

        for (DysonStorageCellInventory view : new DysonStorageCellInventory[]{mounted, reopened}) {
            assertEquals(summary.getString("totalDisplay"), view.getTotalDisplay());
            assertEquals(1, view.getStoredTypeCount());
            assertTrue(view.getTotalAmount().isZero());
            assertTrue(view.exactEntries().isEmpty());
            KeyCounter available = new KeyCounter();
            view.getAvailableStacks(available);
            assertEquals(0, available.get(AEItemKey.of(Items.IRON_INGOT)));
            for (Actionable mode : Actionable.values()) {
                assertEquals(0, view.insert(AEItemKey.of(Items.IRON_INGOT), 1, mode, IActionSource.empty()));
                assertEquals(0, view.extract(AEItemKey.of(Items.IRON_INGOT), 1, mode, IActionSource.empty()));
            }
            view.persist();
            assertEquals(summary, DCPAttachments.DYSON_AE_CELL_CONTENTS.get(stack));
        }
        assertEquals(1, saves.get());
        DCPAttachments.DYSON_AE_CELL_CONTENTS.set(stack, full);
        assertEquals(0, amount.compareTo(mounted.getTotalAmount()));
        assertEquals(0, amount.compareTo(reopened.getTotalAmount()));
        assertEquals(1, reopened.extract(AEItemKey.of(Items.IRON_INGOT), 1,
                Actionable.MODULATE, IActionSource.empty()));
        assertEquals(2, saves.get());
    }

    @Test
    void itemAndFluidCellsKeepThe257thTypeAcrossBulkInsertionAndNbtReload() {
        DysonStorageAmount amount = legacy("1000000000000000000000000000000");
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            ItemStack stack = new ItemStack(Items.PAPER);
            DysonBulkStorageCellInventory bulk = new DysonBulkStorageCellInventory(stack, kind);
            bulk.beginBatch();
            for (int index = 0; index < 256; index++) {
                ResourceLocation id = new ResourceLocation("test", "type_" + index);
                assertEquals(0, amount.compareTo(bulk.insertExact(id, amount, false)));
            }
            ResourceLocation nextType = new ResourceLocation("test", "type_256");
            assertEquals(0, amount.compareTo(bulk.insertExact(nextType, amount, true)), kind.name());
            assertEquals(256, bulk.getStoredTypeCount());
            assertEquals(0, amount.compareTo(bulk.insertExact(nextType, amount, false)), kind.name());
            bulk.endBatch();

            ItemStack restored = ItemStack.of(stack.save(new CompoundTag()));
            DysonStorageCellInventory reloaded = new DysonStorageCellInventory(restored, null, kind);
            assertEquals(257, reloaded.getStoredTypeCount());
            assertEquals(CellState.NOT_EMPTY, reloaded.getStatus());
            assertEquals(0, amount.compareTo(reloaded.extractExact(nextType, amount, false)));
            assertEquals(256, reloaded.getStoredTypeCount());
        }
    }

    @Test
    void ordinaryNetworkExportKeepsItsPerTickBudgetWithMoreThan256StoredTypes() {
        ItemStack stack = new ItemStack(Items.PAPER);
        DysonStorageCellInventory source = new DysonStorageCellInventory(stack, null);
        DysonStorageAmount unit = legacy("1");
        source.beginBatch();
        BuiltInRegistries.ITEM.stream().filter(item -> item != Items.AIR).limit(257)
                .forEach(item -> source.insertExact(BuiltInRegistries.ITEM.getKey(item), unit, false));
        source.endBatch();
        assertEquals(257, source.getStoredTypeCount());

        AtomicInteger inspected = new AtomicInteger();
        MEStorage rejectedDestination = new MEStorage() {
            @Override
            public long insert(AEKey key, long amount, Actionable mode, IActionSource actionSource) {
                assertEquals(Actionable.SIMULATE, mode);
                inspected.incrementAndGet();
                return 0;
            }

            @Override
            public Component getDescription() {
                return Component.empty();
            }
        };
        IStorageService storage = (IStorageService) Proxy.newProxyInstance(
                IStorageService.class.getClassLoader(), new Class<?>[]{IStorageService.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("getInventory")) return rejectedDestination;
                    throw new AssertionError(method.getName());
                });
        IGrid grid = (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(), new Class<?>[]{IGrid.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getActiveMachines" -> Set.of();
                    case "getStorageService" -> storage;
                    default -> throw new AssertionError(method.getName());
                });

        assertFalse(DysonExactNetworkTransfer.emptyCellToNetwork(grid, source, null, IActionSource.empty()));
        assertEquals(256, inspected.get());
        assertEquals(257, source.getStoredTypeCount());
    }

    @Test
    void finiteNetworkFillRestoresUnacceptedItemsAndFluid() {
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey key = kind == DysonStorageCellInventory.Kind.ITEM
                    ? AEItemKey.of(Items.IRON_INGOT) : AEFluidKey.of(Fluids.WATER);
            for (int accepted : new int[]{17, 0, -1, -2}) {
                verifyFiniteNetworkFill(kind, key, accepted);
            }
        }
    }

    private static void verifyFiniteNetworkFill(DysonStorageCellInventory.Kind kind, AEKey key,
                                                int accepted) {
        AtomicInteger balance = new AtomicInteger(100);
        AtomicInteger deposited = new AtomicInteger();
        AtomicInteger invalidations = new AtomicInteger();
        MEStorage network = new MEStorage() {
            @Override
            public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
                assertEquals(key, what);
                assertTrue(amount <= 42);
                int taken = (int) Math.min(amount, balance.get());
                if (mode == Actionable.MODULATE) balance.addAndGet(-taken);
                return taken;
            }

            @Override
            public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
                assertEquals(key, what);
                assertEquals(Actionable.MODULATE, mode);
                balance.addAndGet(Math.toIntExact(amount));
                return amount;
            }

            @Override
            public Component getDescription() {
                return Component.empty();
            }
        };
        KeyCounter cached = new KeyCounter();
        cached.add(key, 100);
        IGrid grid = gridWithStorage(network, cached, invalidations);
        DysonCellStorage destination = (DysonCellStorage) Proxy.newProxyInstance(
                DysonCellStorage.class.getClassLoader(), new Class<?>[]{DysonCellStorage.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "kind" -> kind;
                    case "beginBatch", "endBatch" -> null;
                    case "insertExact" -> {
                        if ((boolean) arguments[2]) yield legacy("42");
                        assertEquals(0, legacy("42").compareTo((DysonStorageAmount) arguments[1]));
                        if (accepted == -1) throw new DysonCellStorage.InsertBeforeWriteException(
                                new IllegalStateException("commit rejected before writing"));
                        if (accepted == -2) {
                            deposited.set(42);
                            throw new IllegalStateException("commit failed after writing");
                        }
                        deposited.set(accepted);
                        yield legacy(Integer.toString(accepted));
                    }
                    default -> throw new AssertionError(method.getName());
                });
        if (accepted < 0) {
            assertThrows(IllegalStateException.class, () -> DysonExactNetworkTransfer.fillCellFromNetwork(
                    grid, destination, alwaysPowered(), IActionSource.empty()));
        } else {
            assertEquals(accepted > 0, DysonExactNetworkTransfer.fillCellFromNetwork(
                    grid, destination, alwaysPowered(), IActionSource.empty()));
            assertEquals(accepted > 0 ? 1 : 0, invalidations.get());
        }
        assertEquals(100, balance.get() + deposited.get(), kind + " actual accepted " + accepted);
    }

    @Test
    void finiteNetworkOutputRestoresTheRejectedRemainderAndPersistsOnce() {
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey key = kind == DysonStorageCellInventory.Kind.ITEM
                    ? AEItemKey.of(Items.IRON_INGOT) : AEFluidKey.of(Fluids.WATER);
            for (int accepted : new int[]{17, 0, -1}) {
                ItemStack stack = new ItemStack(Items.PAPER);
                AtomicInteger saves = new AtomicInteger();
                AtomicInteger deposited = new AtomicInteger();
                AtomicInteger invalidations = new AtomicInteger();
                DysonStorageCellInventory source = new DysonStorageCellInventory(stack, saves::incrementAndGet, kind);
                source.insertExact(key.getId(), legacy("100"), false);
                MEStorage network = new MEStorage() {
                    @Override
                    public long insert(AEKey what, long amount, Actionable mode, IActionSource actionSource) {
                        assertEquals(key, what);
                        if (mode == Actionable.SIMULATE) return amount;
                        if (accepted == -1) {
                            deposited.addAndGet(Math.toIntExact(amount));
                            throw new IllegalStateException("network failed after writing");
                        }
                        deposited.addAndGet(accepted);
                        return accepted;
                    }

                    @Override
                    public Component getDescription() {
                        return Component.empty();
                    }
                };
                IGrid grid = gridWithStorage(network, new KeyCounter(), invalidations);
                if (accepted == -1) {
                    assertThrows(IllegalStateException.class, () -> DysonExactNetworkTransfer.emptyCellToNetwork(
                            grid, source, alwaysPowered(), IActionSource.empty()));
                } else {
                    assertEquals(accepted > 0, DysonExactNetworkTransfer.emptyCellToNetwork(
                            grid, source, alwaysPowered(), IActionSource.empty()));
                    assertEquals(accepted > 0 ? 1 : 0, invalidations.get());
                }
                assertEquals(2, saves.get());
                DysonStorageCellInventory reloaded = new DysonStorageCellInventory(
                        ItemStack.of(stack.save(new CompoundTag())), null, kind);
                assertEquals(0, legacy(Integer.toString(100 - deposited.get()))
                        .compareTo(reloaded.getTotalAmount()));
            }
        }
    }

    private static IEnergyService alwaysPowered() {
        return (IEnergyService) Proxy.newProxyInstance(
                IEnergyService.class.getClassLoader(), new Class<?>[]{IEnergyService.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("extractAEPower")) return arguments[0];
                    throw new AssertionError(method.getName());
                });
    }

    private static IGrid gridWithStorage(MEStorage network, KeyCounter cached, AtomicInteger invalidations) {
        return gridWithStorage(network, cached, invalidations, Set.of());
    }

    private static IGrid gridWithStorage(MEStorage network, KeyCounter cached, AtomicInteger invalidations,
                                         Set<DriveBlockEntity> drives) {
        IStorageService storage = (IStorageService) Proxy.newProxyInstance(
                IStorageService.class.getClassLoader(), new Class<?>[]{IStorageService.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getInventory" -> network;
                    case "getCachedInventory" -> cached;
                    case "invalidateCache" -> { invalidations.incrementAndGet(); yield null; }
                    default -> throw new AssertionError(method.getName());
                });
        return (IGrid) Proxy.newProxyInstance(IGrid.class.getClassLoader(), new Class<?>[]{IGrid.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getActiveMachines" -> arguments[0] == DriveBlockEntity.class ? drives : Set.of();
                    case "getStorageService" -> storage;
                    default -> throw new AssertionError(method.getName());
                });
    }

    @Test
    void exactDriveFillRestoresUnacceptedAmountAndPersistsOnce() {
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            ResourceLocation id = kind == DysonStorageCellInventory.Kind.ITEM
                    ? AEItemKey.of(Items.IRON_INGOT).getId() : AEFluidKey.of(Fluids.WATER).getId();
            ItemStack stack = new ItemStack(Items.PAPER);
            AtomicInteger saves = new AtomicInteger();
            AtomicInteger invalidations = new AtomicInteger();
            DysonStorageCellInventory mounted = new DysonStorageCellInventory(stack, saves::incrementAndGet, kind);
            DysonStorageAmount original = legacy("1e100");
            DysonStorageAmount received = legacy("1e99");
            mounted.insertExact(id, original, false);
            DriveBlockEntity drive = new DriveBlockEntity(BlockEntityType.CHEST,
                    BlockPos.ZERO, Blocks.CHEST.defaultBlockState()) {
                @Override
                public int getCellCount() {
                    return 1;
                }

                @Override
                public StorageCell getOriginalCellInventory(int slot) {
                    assertEquals(0, slot);
                    return mounted;
                }
            };
            MEStorage network = () -> Component.empty();
            IGrid grid = gridWithStorage(network, new KeyCounter(), invalidations, Set.of(drive));
            DysonCellStorage destination = (DysonCellStorage) Proxy.newProxyInstance(
                    DysonCellStorage.class.getClassLoader(), new Class<?>[]{DysonCellStorage.class},
                    (proxy, method, arguments) -> switch (method.getName()) {
                        case "kind" -> kind;
                        case "beginBatch", "endBatch" -> null;
                        case "isBulk" -> true;
                        case "insertExact" -> {
                            assertEquals(id, arguments[0]);
                            assertEquals(0, original.compareTo((DysonStorageAmount) arguments[1]));
                            yield (boolean) arguments[2] ? original : received;
                        }
                        default -> throw new AssertionError(method.getName());
                    });
            assertTrue(DysonExactNetworkTransfer.fillCellFromNetwork(grid, destination, null, IActionSource.empty()));
            assertEquals(2, saves.get());
            assertEquals(1, invalidations.get());
            DysonStorageCellInventory restored = new DysonStorageCellInventory(
                    ItemStack.of(stack.save(new CompoundTag())), null, kind);
            DysonStorageAmount remaining = legacy("9e99");
            assertEquals(0, remaining.compareTo(restored.getTotalAmount()));
        }
    }

    @Test
    void bulkLedgerMovesBothLegacySizedAndLayeredBalancesThroughTheDriveOnce() {
        BigNumber transferable = BigNumber.scientific("1", "1000");
        BigNumber layered = BigNumber.scientific("1", "1" + "0".repeat(1000));
        AbsoluteMiningInventory ledger = new AbsoluteMiningInventory();
        ledger.addItem(new ItemStack(Items.IRON_INGOT), transferable);
        ledger.addItem(new ItemStack(Items.GOLD_INGOT), layered);
        ledger.addFluid(new FluidStack(Fluids.WATER, 1), transferable);
        ledger.addFluid(new FluidStack(Fluids.LAVA, 1), layered);
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            boolean item = kind == DysonStorageCellInventory.Kind.ITEM;
            ItemStack stack = new ItemStack(Items.PAPER);
            DysonBulkStorageCellInventory destination = new DysonBulkStorageCellInventory(stack, kind);
            AtomicInteger notifications = new AtomicInteger();
            DysonExactNetworkTransfer.ExactSource source = DysonExactNetworkTransfer.ledgerSource(
                    ledger, kind, notifications::incrementAndGet);
            destination.beginBatch();
            try {
                assertTrue(DysonExactNetworkTransfer.fillFromExactSource(source, destination));
                assertFalse(DysonExactNetworkTransfer.fillFromExactSource(source, destination));
            } finally {
                destination.endBatch();
            }
            assertEquals(1, notifications.get());
            assertEquals(0, (item ? ledger.getItemAmount(IRON)
                    : ledger.getFluidAmount(AEFluidKey.of(Fluids.WATER).getId())).signum());
            AEKey smallKey = item ? AEItemKey.of(Items.IRON_INGOT) : AEFluidKey.of(Fluids.WATER);
            AEKey layeredKey = item ? AEItemKey.of(Items.GOLD_INGOT) : AEFluidKey.of(Fluids.LAVA);
            assertTrue((item ? ledger.getItemAmount(layeredKey.getId())
                    : ledger.getFluidAmount(layeredKey.getId())).isZero());
            ItemStack restoredPortStack = ItemStack.of(stack.save(new CompoundTag()));
            ItemStack driveStack = new ItemStack(Items.PAPER);
            AtomicInteger driveSaves = new AtomicInteger();
            AtomicInteger invalidations = new AtomicInteger();
            DysonStorageCellInventory driveCell = new DysonStorageCellInventory(
                    driveStack, driveSaves::incrementAndGet, kind);
            DriveBlockEntity drive = new DriveBlockEntity(BlockEntityType.CHEST,
                    BlockPos.ZERO, Blocks.CHEST.defaultBlockState()) {
                @Override
                public int getCellCount() {
                    return 1;
                }

                @Override
                public StorageCell getOriginalCellInventory(int slot) {
                    assertEquals(0, slot);
                    return driveCell;
                }
            };
            IGrid grid = gridWithStorage(() -> Component.empty(), new KeyCounter(), invalidations, Set.of(drive));
            DysonBulkStorageCellInventory restoredPort = new DysonBulkStorageCellInventory(restoredPortStack, kind);
            assertTrue(DysonExactNetworkTransfer.emptyCellToNetwork(grid, restoredPort, null, IActionSource.empty()));
            assertFalse(DysonExactNetworkTransfer.emptyCellToNetwork(grid, restoredPort, null, IActionSource.empty()));
            assertEquals(1, driveSaves.get());
            assertEquals(1, invalidations.get());
            assertEquals(0, restoredPort.getStoredTypeCount());
            DysonStorageCellInventory restored = new DysonStorageCellInventory(
                    ItemStack.of(driveStack.save(new CompoundTag())), null, kind);
            assertEquals(2, restored.getStoredTypeCount());
            ListTag rows = DCPAttachments.DYSON_AE_CELL_CONTENTS.get(driveStack).getList("entries", Tag.TAG_COMPOUND);
            assertEquals(0, AbsoluteInteger.parse("1e1000")
                    .compareTo(FluxMath8.fromCompactTag(findCellAmount(rows, smallKey))));
            assertEquals(0, layered.compareTo(BigNumber.fromTag(findCellAmount(rows, layeredKey))));
        }
    }

    @Test
    void layeredBalanceCannotSwallowAnExactIoReceiptOrOverwriteExistingStock() {
        BigNumber layered = BigNumber.scientific("1", "1" + "0".repeat(1000));
        DysonStorageAmount huge = DysonStorageAmount.layered(layered);
        DysonStorageAmount unit = DysonStorageAmount.finite(1);
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            AEKey key = kind == DysonStorageCellInventory.Kind.ITEM
                    ? AEItemKey.of(Items.IRON_INGOT) : AEFluidKey.of(Fluids.WATER);
            ResourceLocation id = key.getId();
            ItemStack hugeStack = new ItemStack(Items.PAPER);
            ItemStack smallStack = new ItemStack(Items.PAPER);
            DysonStorageCellInventory hugeCell = new DysonStorageCellInventory(hugeStack, null, kind);
            DysonStorageCellInventory smallCell = new DysonStorageCellInventory(smallStack, null, kind);
            assertEquals(0, huge.compareTo(hugeCell.insertExact(id, huge, false)));
            assertEquals(0, unit.compareTo(smallCell.insertExact(id, unit, false)));
            CompoundTag savedHuge = hugeStack.getTag().copy();
            CompoundTag savedSmall = smallStack.getTag().copy();

            assertTrue(DysonExactNetworkTransfer.transferExact(hugeCell, smallCell, id, huge).isZero());
            assertTrue(DysonExactNetworkTransfer.transferExact(smallCell, hugeCell, id, unit).isZero());
            assertTrue(hugeCell.extractExact(id, unit, false).isZero());

            MEStorage network = new MEStorage() {
                @Override
                public Component getDescription() {
                    return Component.empty();
                }

                @Override
                public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
                    return hugeCell.insert(what, amount, mode, source);
                }

                @Override
                public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
                    return hugeCell.extract(what, amount, mode, source);
                }
            };
            AtomicInteger invalidations = new AtomicInteger();
            KeyCounter cached = new KeyCounter();
            cached.add(key, 1);
            IGrid grid = gridWithStorage(network, cached, invalidations);
            assertFalse(DysonExactNetworkTransfer.fillCellFromNetwork(
                    grid, smallCell, alwaysPowered(), IActionSource.empty()));
            assertFalse(DysonExactNetworkTransfer.emptyCellToNetwork(
                    grid, smallCell, alwaysPowered(), IActionSource.empty()));
            assertEquals(0, invalidations.get());
            assertEquals(savedHuge, hugeStack.getTag());
            assertEquals(savedSmall, smallStack.getTag());
            assertEquals(1, hugeCell.insert(key, 1, Actionable.MODULATE, IActionSource.empty()));
            assertEquals(1, hugeCell.extract(key, 1, Actionable.MODULATE, IActionSource.empty()));
            assertEquals(savedHuge, hugeStack.getTag());
        }
    }

    @Test
    void allFourCellsKeepSmallNetworkPayloadsAndSummarizeLargeOnesWithoutChangingSaves() {
        List<Item> cells = List.of(
                TestItems.register("shared_exact_item", () -> new DysonStorageCellItem(new Item.Properties())),
                TestItems.register("shared_exact_fluid", () -> new DysonFluidStorageCellItem(new Item.Properties())),
                TestItems.register("shared_bulk_item", () -> new DysonBulkStorageCellItem(new Item.Properties())),
                TestItems.register("shared_bulk_fluid", () -> new DysonBulkFluidStorageCellItem(new Item.Properties())));
        for (Item cell : cells) {
            ItemStack server = new ItemStack(cell);
            server.setHoverName(Component.literal("Keep this name"));
            CompoundTag contents = new CompoundTag();
            contents.putInt("typeCount", 17);
            contents.putByteArray("largePayload", new byte[300]);
            DCPAttachments.DYSON_AE_CELL_CONTENTS.set(server, contents);
            assertEquals(contents, DCPAttachments.DYSON_AE_CELL_CONTENTS.get(sendItemToClient(server)));

            contents.putByteArray("largePayload", new byte[32768]);
            contents.putString("totalDisplay", "9".repeat(40000));
            DCPAttachments.DYSON_AE_CELL_CONTENTS.set(server, contents);
            ItemStack client = sendItemToClient(server);
            CompoundTag summary = DCPAttachments.DYSON_AE_CELL_CONTENTS.get(client);
            assertTrue(summary.getBoolean("networkSummary"), cell::toString);
            assertEquals(17, summary.getInt("typeCount"));
            assertEquals("?", summary.getString("totalDisplay"));
            assertFalse(summary.contains("largePayload"));
            assertEquals(server.getHoverName(), client.getHoverName());
            FriendlyByteBuf creativePacket = new FriendlyByteBuf(Unpooled.buffer());
            try {
                new ServerboundSetCreativeModeSlotPacket(36, client).write(creativePacket);
                ItemStack received = new ServerboundSetCreativeModeSlotPacket(creativePacket).getItem();
                assertTrue(DCPAttachments.blocksCreativeCellUpdate(ItemStack.EMPTY, received));
            } finally {
                creativePacket.release();
            }
            assertTrue(DCPAttachments.blocksCreativeCellUpdate(server, ItemStack.EMPTY));
            assertFalse(DCPAttachments.blocksCreativeCellUpdate(ItemStack.EMPTY, new ItemStack(cell)));
            ItemStack reloaded = ItemStack.of(server.save(new CompoundTag()));
            assertEquals(contents, DCPAttachments.DYSON_AE_CELL_CONTENTS.get(reloaded));
        }
    }

    @Test
    void mixedCellFormatsKeepLegacyTailAndLayeredBalancesAfterReload() {
        BigNumber layered = BigNumber.scientific("1", "1" + "0".repeat(1000));
        BigInteger legacy = BigInteger.TEN.pow(1500).add(BigInteger.valueOf(297));
        AbsoluteInteger old = FluxMath8.fromBigInteger(legacy);
        for (DysonStorageCellInventory.Kind kind : DysonStorageCellInventory.Kind.values()) {
            boolean item = kind == DysonStorageCellInventory.Kind.ITEM;
            AEKey nativeKey = item ? AEItemKey.of(Items.IRON_INGOT) : AEFluidKey.of(Fluids.WATER);
            AEKey compactKey = item ? AEItemKey.of(Items.GOLD_INGOT) : AEFluidKey.of(Fluids.LAVA);
            AEKey layeredKey = item ? AEItemKey.of(Items.COPPER_INGOT) : AEFluidKey.of(Fluids.FLOWING_WATER);
            AEKey brokenKey = item ? AEItemKey.of(Items.DIAMOND) : AEFluidKey.of(Fluids.FLOWING_LAVA);
            ItemStack stack = new ItemStack(Items.PAPER);
            ListTag entries = new ListTag();
            entries.add(cellRow(nativeKey, old.toTag()));
            entries.add(cellRow(compactKey, FluxMath8.toCompactTag(old)));
            entries.add(cellRow(layeredKey, layered.toTag()));
            CompoundTag brokenAmount = BigNumber.valueOf(25).toTag();
            brokenAmount.putString("m", "broken");
            CompoundTag broken = cellRow(brokenKey, brokenAmount);
            entries.add(broken);
            CompoundTag root = new CompoundTag();
            root.put("entries", entries);
            root.putString("kind", kind.id());
            root.putInt("typeCount", 4);
            DCPAttachments.DYSON_AE_CELL_CONTENTS.set(stack, root);

            DysonStorageCellInventory cell = new DysonStorageCellInventory(stack, null, kind);
            KeyCounter visible = new KeyCounter();
            cell.getAvailableStacks(visible);
            assertTrue(visible.get(layeredKey) > 0);
            assertEquals(0, visible.get(brokenKey));
            for (AEKey key : List.of(nativeKey, compactKey)) {
                assertEquals(1, cell.extract(key, 1, Actionable.MODULATE, IActionSource.empty()));
            }
            assertEquals(1, cell.insert(layeredKey, 1, Actionable.MODULATE, IActionSource.empty()));
            assertEquals(1, cell.extract(layeredKey, 1, Actionable.MODULATE, IActionSource.empty()));
            assertEquals(0, cell.extract(brokenKey, 1, Actionable.MODULATE, IActionSource.empty()));
            assertEquals(0, cell.insert(brokenKey, 1, Actionable.MODULATE, IActionSource.empty()));

            ItemStack restored = ItemStack.of(stack.save(new CompoundTag()));
            CompoundTag saved = DCPAttachments.DYSON_AE_CELL_CONTENTS.get(restored);
            ListTag rows = saved.getList("entries", Tag.TAG_COMPOUND);
            assertEquals(4, rows.size());
            assertTrue(rows.contains(broken));
            for (AEKey key : List.of(nativeKey, compactKey)) {
                assertEquals(legacy.subtract(BigInteger.ONE),
                        FluxMath8.toBigInteger(FluxMath8.fromCompactTag(findCellAmount(rows, key))));
            }
            assertEquals(0, layered.compareTo(BigNumber.fromTag(findCellAmount(rows, layeredKey))));
            KeyCounter reloaded = new KeyCounter();
            new DysonStorageCellInventory(restored, null, kind).getAvailableStacks(reloaded);
            assertTrue(reloaded.get(layeredKey) > 0);
            assertEquals(0, reloaded.get(brokenKey));
        }
    }

    private static CompoundTag cellRow(AEKey key, CompoundTag amount) {
        CompoundTag row = new CompoundTag();
        row.putString("id", key.getId().toString());
        row.put("amount", amount);
        return row;
    }

    private static CompoundTag findCellAmount(ListTag rows, AEKey key) {
        for (int index = 0; index < rows.size(); index++) {
            CompoundTag row = rows.getCompound(index);
            if (key.getId().toString().equals(row.getString("id"))) return row.getCompound("amount");
        }
        throw new AssertionError("Missing saved cell amount for " + key.getId());
    }

    @Test
    void miningCellStagingPreservesLegacyTailAndLeavesLiveCellUntouchedUntilCommit() {
        Item item = TestItems.register("mining_input_cell", () -> new DysonStorageCellItem(new Item.Properties()));
        ItemStack stack = new ItemStack(item);
        ResourceLocation ore = BuiltInRegistries.ITEM.getKey(Items.RAW_IRON);
        java.math.BigInteger original = java.math.BigInteger.TEN.pow(1500).add(java.math.BigInteger.valueOf(297));
        DysonStorageCellInventory cell = new DysonStorageCellInventory(stack, null);
        cell.insertExact(ore, legacy(original.toString()), false);
        var input = DysonOreProcessingCellInput.open(stack);
        BigNumber request = BigNumber.valueOf(3L);
        assertEquals(0, request.compareTo(input.quoteDebit(ore, request)));
        assertTrue(input.prepareDebit(Map.of(ore, request, IRON, request)).isEmpty());
        var staged = input.prepareDebit(Map.of(ore, request));
        assertTrue(!staged.isEmpty());
        assertEquals(0, legacy(original.toString()).compareTo(cell.getTotalAmount()));
        var reloaded = new DysonStorageCellInventory(ItemStack.of(staged.save(new CompoundTag())), null);
        assertEquals(0, legacy(original.subtract(java.math.BigInteger.valueOf(3)).toString())
                .compareTo(reloaded.getTotalAmount()));
        assertEquals(0, request.compareTo(input.quoteDebit(ore, request)));
    }

    @Test
    void unreadableCellEntrySurvivesHealthyEntryMutationsAndReload() {
        ItemStack stack = new ItemStack(Items.PAPER);
        ResourceLocation gold = BuiltInRegistries.ITEM.getKey(Items.GOLD_INGOT);
        DysonStorageAmount amount = legacy("31");
        DysonStorageCellInventory mounted = new DysonStorageCellInventory(stack, null);
        mounted.insertExact(IRON, amount, false);
        mounted.insertExact(gold, amount, false);
        CompoundTag contents = DCPAttachments.DYSON_AE_CELL_CONTENTS.get(stack);
        ListTag rawEntries = contents.getList("entries", Tag.TAG_COMPOUND);
        CompoundTag damaged = rawEntries.getCompound(1);
        damaged.getCompound("amount").putByteArray("digits", new byte[1]);
        DCPAttachments.DYSON_AE_CELL_CONTENTS.set(stack, contents);

        DysonStorageCellInventory reopened = new DysonStorageCellInventory(stack, null);
        assertEquals(2, reopened.getStoredTypeCount());
        assertEquals(1, reopened.exactEntries().size());
        assertEquals(IRON, reopened.exactEntries().get(0).id());
        assertTrue(mounted.insertExact(gold, amount, false).isZero());
        assertTrue(reopened.extractExact(gold, amount, true).isZero());
        assertEquals(0, amount.compareTo(reopened.insertExact(IRON, amount, false)));
        ItemStack restored = ItemStack.of(stack.save(new CompoundTag()));
        CompoundTag saved = DCPAttachments.DYSON_AE_CELL_CONTENTS.get(restored);
        assertTrue(saved.getList("entries", Tag.TAG_COMPOUND).contains(damaged));
        DysonStorageCellInventory reloaded = new DysonStorageCellInventory(restored, null);
        assertEquals(0, legacy("62").compareTo(reloaded.getTotalAmount()));
        assertEquals(2, reloaded.getStoredTypeCount());
    }

    @Test
    void missingAuthoritativeEntriesCannotBeWrittenOverByAMountedCell() {
        ItemStack stack = new ItemStack(Items.PAPER);
        AtomicInteger saves = new AtomicInteger();
        DysonStorageAmount amount = legacy("31");
        DysonStorageCellInventory cell = new DysonStorageCellInventory(stack, saves::incrementAndGet);
        cell.insertExact(IRON, amount, false);
        CompoundTag original = DCPAttachments.DYSON_AE_CELL_CONTENTS.get(stack);
        CompoundTag damaged = original.copy();
        damaged.remove("entries");
        DCPAttachments.DYSON_AE_CELL_CONTENTS.set(stack, damaged);
        assertTrue(cell.exactEntries().isEmpty());
        assertTrue(cell.extractExact(IRON, amount, false).isZero());
        assertTrue(cell.insertExact(IRON, amount, false).isZero());
        cell.persist();
        assertEquals(damaged, DCPAttachments.DYSON_AE_CELL_CONTENTS.get(stack));
        assertEquals(1, saves.get());

        DCPAttachments.DYSON_AE_CELL_CONTENTS.set(stack, original);
        assertEquals(0, amount.compareTo(cell.extractExact(IRON, amount, false)));
        assertEquals(2, saves.get());
    }

    @Test
    void bothBulkCellUpgradeRecipesKeepContentsAndCustomNames() throws ReflectiveOperationException {
        Item gold = TestItems.compressed("recipe_compressed_gold");
        Item bulkItem = TestItems.register("recipe_bulk_item",
                () -> new DysonBulkStorageCellItem(new Item.Properties()));
        Item bulkFluid = TestItems.register("recipe_bulk_fluid",
                () -> new DysonBulkFluidStorageCellItem(new Item.Properties()));
        Item exactItem = TestItems.register("recipe_exact_item",
                () -> new DysonStorageCellItem(new Item.Properties()));
        Item exactFluid = TestItems.register("recipe_exact_fluid",
                () -> new DysonFluidStorageCellItem(new Item.Properties()));
        Map<RegistryObject<?>, Item> registrations = Map.of(
                DCPContent.Items.COMPRESSED_GOLD_BLOCK, gold,
                AE2Integration.DYSON_STORAGE_CELL, bulkItem,
                AE2Integration.DYSON_FLUID_STORAGE_CELL, bulkFluid,
                AE2Integration.DYSON_EXACT_STORAGE_CELL, exactItem,
                AE2Integration.DYSON_EXACT_FLUID_STORAGE_CELL, exactFluid);
        Field registryValue = RegistryObject.class.getDeclaredField("value");
        registryValue.setAccessible(true);
        Map<RegistryObject<?>, Object> original = new java.util.HashMap<>();
        try {
            for (var entry : registrations.entrySet()) {
                original.put(entry.getKey(), registryValue.get(entry.getKey()));
                registryValue.set(entry.getKey(), entry.getValue());
            }
            ResourceLocation id = new ResourceLocation("test", "upgrade_cell");
            verifyBulkCellUpgrade(new DysonExactStorageCellRecipe(id, CraftingBookCategory.MISC),
                    gold, bulkItem, exactItem, DysonStorageCellInventory.Kind.ITEM, IRON);
            verifyBulkCellUpgrade(new DysonExactFluidStorageCellRecipe(id, CraftingBookCategory.MISC),
                    gold, bulkFluid, exactFluid, DysonStorageCellInventory.Kind.FLUID,
                    BuiltInRegistries.FLUID.getKey(Fluids.WATER));
        } finally {
            for (var entry : original.entrySet()) registryValue.set(entry.getKey(), entry.getValue());
        }
    }

    private static void verifyBulkCellUpgrade(CustomRecipe recipe, Item gold, Item bulk, Item exact,
                                              DysonStorageCellInventory.Kind kind, ResourceLocation resource) {
        ItemStack source = new ItemStack(bulk);
        source.setHoverName(Component.literal("Upgrade this cell"));
        DysonStorageAmount amount = legacy("1000000000000000000000000000000");
        new DysonStorageCellInventory(source, null, kind).insertExact(resource, amount, false);
        NonNullList<ItemStack> grid = NonNullList.withSize(9, ItemStack.EMPTY);
        for (int slot = 0; slot < 9; slot++) {
            grid.set(slot, slot == 4 ? source : CompressedItem.withLevel(gold, BigInteger.valueOf(20)));
        }
        var input = new TransientCraftingContainer(null, 3, 3, grid);
        assertTrue(recipe.matches(input, null));
        ItemStack result = recipe.assemble(input, RegistryAccess.EMPTY);
        assertTrue(result.is(exact));
        assertEquals(source.getHoverName(), result.getHoverName());
        assertEquals(source.getTag(), result.getTag());
        assertNotSame(source.getTag(), result.getTag());
        assertEquals(0, amount.compareTo(new DysonStorageCellInventory(result, null, kind).getTotalAmount()));
    }

    private static ItemStack sendItemToClient(ItemStack server) {
        FriendlyByteBuf packet = new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.writeItem(server);
            return packet.readItem();
        } finally {
            packet.release();
        }
    }

    @Test
    void nbtVariantsCannotBeCollapsedIntoPlainItemStorage() {
        ItemStack stack = new ItemStack(Items.PAPER);
        DysonStorageCellInventory cell = new DysonStorageCellInventory(stack, null);
        ItemStack tagged = new ItemStack(Items.IRON_INGOT);
        tagged.getOrCreateTag().putString("variant", "special");
        assertEquals(0, cell.insert(AEItemKey.of(tagged), 5, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(5, cell.insert(AEItemKey.of(Items.IRON_INGOT), 5,
                Actionable.MODULATE, IActionSource.empty()));
        KeyCounter available = new KeyCounter();
        cell.getAvailableStacks(available);
        assertEquals(5, available.get(AEItemKey.of(Items.IRON_INGOT)));
        assertEquals(0, available.get(AEItemKey.of(tagged)));
    }
}
