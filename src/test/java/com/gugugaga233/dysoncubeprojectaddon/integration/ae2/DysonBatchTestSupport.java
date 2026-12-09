package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.IStorageProvider;
import appeng.api.storage.MEStorage;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.world.DysonBatchRequestSavedData;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class DysonBatchTestSupport {
    static final DataComponentType<CompoundTag> CONTENTS = DataComponentType.<CompoundTag>builder()
            .persistent(CompoundTag.CODEC).build();
    static final IActionSource SOURCE = IActionSource.empty();

    private DysonBatchTestSupport() {
    }

    static DysonStorageCellInventory cell() {
        return cell(new ItemStack(Items.STONE));
    }

    static DysonStorageCellInventory cell(ItemStack stack) {
        return new DysonStorageCellInventory(stack, null, DysonStorageCellInventory.Kind.ITEM, true, CONTENTS);
    }

    static CraftingQuantity amount(DysonStorageCellInventory cell, ResourceLocation item) {
        return cell.exactEntries().stream().filter(entry -> entry.id().equals(item))
                .map(entry -> CraftingQuantity.from(entry.amount())).findFirst().orElse(CraftingQuantity.zero());
    }

    static UUID outputRequest(DysonBatchRequestSavedData journal, ResourceLocation item,
                               CraftingQuantity amount) {
        UUID id = UUID.randomUUID();
        var request = journal.prepare(id, UUID.randomUUID(), UUID.randomUUID(), item, amount,
                Map.of(ResourceLocation.parse("minecraft:iron_ingot"), CraftingQuantity.one()),
                Map.of(item, amount));
        journal.put(request.withState(DysonBatchRequestSavedData.State.OUTPUT_PENDING));
        return id;
    }

    static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }

    static final class Grid {
        final List<DysonExactNetworkTransfer.MountedStorage> mounts = new ArrayList<>();
        final List<IGridNode> nodes = new ArrayList<>();
        final List<appeng.api.crafting.IPatternDetails> patterns = new ArrayList<>();
        final IGrid grid;
        final Ordinary ordinary = new Ordinary(AEItemKey.of(Items.STONE), 0L, 0L);
        boolean active = true;
        int mountCalls;
        int cacheInvalidations;
        int nodeScanCalls;

        Grid() {
            IEnergyService energy = proxy(IEnergyService.class, (ignored, method, arguments) -> {
                if (method.getName().equals("extractAEPower")) return arguments[0];
                if (method.getName().equals("isNetworkPowered")) return active;
                throw new UnsupportedOperationException(method.getName());
            });
            IStorageService storage = proxy(IStorageService.class, (ignored, method, arguments) -> {
                if (method.getName().equals("invalidateCache")) {
                    cacheInvalidations++;
                    return null;
                }
                if (method.getName().equals("getInventory")) return ordinary;
                if (method.getName().equals("getCachedInventory")) return new KeyCounter();
                throw new UnsupportedOperationException(method.getName());
            });
            IStorageProvider provider = target -> {
                mountCalls++;
                mounts.forEach(mount -> target.mount(mount.storage(), mount.priority()));
            };
            var crafting = proxy(appeng.api.networking.crafting.ICraftingService.class,
                    (ignored, method, arguments) -> switch (method.getName()) {
                        case "getCraftingFor" -> patterns.stream().filter(pattern ->
                                pattern.getPrimaryOutput().what().equals(arguments[0])).toList();
                        default -> throw new UnsupportedOperationException(method.getName());
                    });
            grid = proxy(IGrid.class, (ignored, method, arguments) -> switch (method.getName()) {
                case "getNodes" -> {
                    nodeScanCalls++;
                    yield nodes;
                }
                case "getEnergyService" -> energy;
                case "getStorageService" -> storage;
                case "getCraftingService" -> crafting;
                case "getActiveMachines" -> Set.of();
                default -> throw new UnsupportedOperationException(method.getName());
            });
            nodes.add(proxy(IGridNode.class, (ignored, method, arguments) -> switch (method.getName()) {
                case "getGrid" -> grid;
                case "isActive", "isOnline" -> active;
                case "getOwner" -> null;
                case "getService" -> arguments[0] == IStorageProvider.class ? provider : null;
                default -> throw new UnsupportedOperationException(method.getName());
            }));
        }

        void mount(MEStorage storage, int priority) {
            mounts.add(new DysonExactNetworkTransfer.MountedStorage(storage, priority));
        }
    }

    static final class Ordinary implements MEStorage {
        private final AEKey item;
        private final long capacity;
        private final long stock;
        long inserted;
        int insertCalls;

        Ordinary(AEKey item, long capacity, long stock) {
            this.item = item;
            this.capacity = capacity;
            this.stock = stock;
        }

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            insertCalls++;
            if (!item.equals(key)) return 0L;
            long accepted = Math.min(amount, capacity - inserted);
            if (mode == Actionable.MODULATE) inserted += accepted;
            return accepted;
        }

        @Override
        public void getAvailableStacks(KeyCounter counter) {
            if (stock > 0L) counter.add(item, stock);
        }

        @Override
        public Component getDescription() {
            return Component.literal("ordinary test storage");
        }
    }
}
