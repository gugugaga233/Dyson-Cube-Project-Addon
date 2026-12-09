package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.util.DimensionalBlockPos;
import appeng.menu.AEBaseMenu;
import appeng.menu.guisync.GuiSync;
import appeng.menu.locator.MenuLocators;
import appeng.util.Platform;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import com.gugugaga233.dysoncubeprojectaddon.item.CompressedItem;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.network.NetworkHooks;

public final class DysonPatternProviderMenu extends AEBaseMenu {
    public static final int PAGE_SIZE = 27;
    public static final int CAPACITY = DysonPatternProviderBlockEntity.PATTERN_SLOTS;
    private static final int PAGE_COUNT = (CAPACITY + PAGE_SIZE - 1) / PAGE_SIZE;
    private final DysonPatternProviderBlockEntity provider;
    private final Container patterns;
    private List<Integer> searchResults;
    private int acknowledged;
    private int lastSearchTick = -20;
    @GuiSync(20)
    public int page;
    @GuiSync(21)
    public int pages = PAGE_COUNT;
    @GuiSync(22)
    public int revision;
    @GuiSync(23)
    public boolean filtered;
    @GuiSync(24)
    public int visibleSlots = PAGE_SIZE;

    private DysonPatternProviderMenu(int id, Inventory inventory, DysonPatternProviderBlockEntity provider) {
        super(AE2Integration.DYSON_PATTERN_PROVIDER_MENU.get(), id, inventory, provider);
        this.provider = provider;
        patterns = isClientSide() ? new SimpleContainer(PAGE_SIZE) : provider.menuInventory();
        for (int index = 0; index < PAGE_SIZE; index++) {
            addSlot(new PatternSlot(patterns, index, 8 + index % 9 * 18, 38 + index / 9 * 18));
        }
        for (int index = 0; index < 36; index++) {
            int slot = (index + 9) % 36;
            int top = index < 27 ? 105 + index / 9 * 18 : 163;
            addSlot(new Slot(inventory, slot, 8 + index % 9 * 18, top));
        }
        registerClientAction("search", String.class, this::search);
        registerClientAction("page", Integer.class, this::changePage);
        registerClientAction("pageSeen", Integer.class, this::acknowledge);
    }

    static MenuType<DysonPatternProviderMenu> createMenuType() {
        return IForgeMenuType.create((id, inventory, buffer) -> {
            var locator = MenuLocators.readFromPacket(buffer);
            var provider = locator.locate(inventory.player, DysonPatternProviderBlockEntity.class);
            if (provider == null) throw new IllegalStateException("Dyson pattern provider was not found");
            var menu = new DysonPatternProviderMenu(id, inventory, provider);
            menu.setLocator(locator);
            return menu;
        });
    }

    static void open(ServerPlayer player, DysonPatternProviderBlockEntity provider, Component title) {
        var locator = MenuLocators.forBlockEntity(provider);
        NetworkHooks.openScreen(player, new SimpleMenuProvider((id, inventory, ignored) -> {
            var menu = new DysonPatternProviderMenu(id, inventory, provider);
            menu.setLocator(locator);
            return menu;
        }, title), buffer -> MenuLocators.writeToPacket(buffer, locator));
    }

    public void sendSearch(String query) {
        sendClientAction("search", query);
    }

    public void sendPage(int next) {
        sendClientAction("page", next);
    }

    @Override
    public void onServerDataSync() {
        super.onServerDataSync();
        if (isClientSide() && acknowledged != revision) {
            acknowledged = revision;
            sendClientAction("pageSeen", revision);
        }
    }

    private boolean active() {
        Player player = getPlayer();
        return player instanceof ServerPlayer && player.containerMenu == this && stillValid(player);
    }

    private void acknowledge(int seen) {
        if (active() && seen == revision) acknowledged = seen;
    }

    private int slotCount() {
        return searchResults == null ? CAPACITY : searchResults.size();
    }

    private void search(String value) {
        if (!active() || !getCarried().isEmpty() || value == null || value.length() > 64) return;
        int tick = getPlayer().tickCount;
        if (tick - lastSearchTick < 5) return;
        lastSearchTick = tick;
        String query = value.strip().toLowerCase(Locale.ROOT);
        if (query.isEmpty()) {
            searchResults = null;
        } else {
            searchResults = List.copyOf(provider.patternIndex().search(query));
        }
        filtered = searchResults != null;
        pages = Math.max(1, (slotCount() + PAGE_SIZE - 1) / PAGE_SIZE);
        show(0);
    }

    static boolean matches(ItemStack output, String query) {
        return patternSearch(query).test(output);
    }

    static Predicate<ItemStack> patternSearch(String query) {
        String level = query.replaceFirst("^(lv\\.?\\s*|等级\\s*)", "");
        if (level.matches("[0-9]+")) {
            return output -> output.getItem() instanceof CompressedItem
                    && CompressedItem.getLevel(output).toString().equals(level);
        }
        if (query.isBlank()) return output -> true;
        return output -> !output.isEmpty() && (BuiltInRegistries.ITEM.getKey(output.getItem()).toString().contains(query)
                || output.getHoverName().getString().toLowerCase(Locale.ROOT).contains(query));
    }

    private void changePage(int next) {
        if (active() && getCarried().isEmpty() && next >= 0 && next < pages && next != page) show(next);
    }

    private void show(int next) {
        page = next;
        visibleSlots = Math.max(0, Math.min(PAGE_SIZE, slotCount() - page * PAGE_SIZE));
        revision++;
        broadcastFullState();
        broadcastChanges();
    }

    @Override
    public boolean stillValid(Player player) {
        return isValidMenu() && (isClientSide() || !provider.isRemoved() && provider.getLevel() == player.level()
                && provider.getLevel().getBlockEntity(provider.getBlockPos()) == provider
                && patterns.stillValid(player)
                && Platform.hasPermissions(new DimensionalBlockPos(provider), player));
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        if (!isClientSide() && (!active() || acknowledged != revision)) return;
        super.clicked(slot, button, type, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !isClientSide() && (!active() || acknowledged != revision)) {
            return ItemStack.EMPTY;
        }
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack original = slot.getItem();
        ItemStack remaining = original.copy();
        boolean moved = index < PAGE_SIZE
                ? moveItemStackTo(remaining, PAGE_SIZE, slots.size(), true)
                : moveItemStackTo(remaining, 0, PAGE_SIZE, false);
        if (!moved) return ItemStack.EMPTY;
        slot.set(remaining);
        return original;
    }

    private final class PatternSlot extends Slot {
        private final int index;

        private PatternSlot(Container inventory, int index, int horizontal, int vertical) {
            super(inventory, index, horizontal, vertical);
            this.index = index;
        }

        private int physical() {
            if (isClientSide()) return index;
            int address = page * PAGE_SIZE + index;
            if (address >= slotCount()) return -1;
            return searchResults == null ? address : searchResults.get(address);
        }

        @Override public boolean isActive() { return index < visibleSlots; }
        @Override public int getMaxStackSize() { return 1; }
        @Override public boolean mayPickup(Player player) { return isActive(); }
        @Override public boolean mayPlace(ItemStack stack) {
            return isActive() && !filtered && stack.getItem() instanceof DysonPatternItem;
        }
        @Override public ItemStack getItem() {
            int slot = physical();
            return slot < 0 ? ItemStack.EMPTY : patterns.getItem(slot);
        }
        @Override public void set(ItemStack stack) {
            int slot = physical();
            if (slot >= 0) patterns.setItem(slot, stack);
        }
        @Override public ItemStack remove(int count) {
            int slot = physical();
            return slot < 0 ? ItemStack.EMPTY : patterns.removeItem(slot, count);
        }
    }
}
