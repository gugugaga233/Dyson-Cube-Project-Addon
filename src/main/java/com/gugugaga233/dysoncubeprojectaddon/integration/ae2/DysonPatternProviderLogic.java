package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.ids.AEComponents;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.KeyCounter;
import appeng.core.definitions.AEItems;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.filter.IAEItemFilter;
import com.gugugaga233.dysoncubeprojectaddon.mixin.ae2.DysonPatternProviderAccessor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

public class DysonPatternProviderLogic extends PatternProviderLogic {
    private static final Set<DysonPatternProviderLogic> PROVIDERS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private final PatternProviderLogicHost owner;
    private final IManagedGridNode node;

    public DysonPatternProviderLogic(IManagedGridNode node, PatternProviderLogicHost host) {
        super(node, host);
        this.node = node;
        owner = host;
        ((AppEngInternalInventory) getPatternInv()).setFilter(new IAEItemFilter() {
            @Override
            public boolean allowInsert(appeng.api.inventories.InternalInventory inventory,
                                       int slot, ItemStack stack) {
                return DysonPatternCodec.isDedicated(stack);
            }
        });
        synchronized (PROVIDERS) {
            PROVIDERS.add(this);
        }
    }

    @Override
    public void updatePatterns() {
        var access = (DysonPatternProviderAccessor) (Object) this;
        var patterns = access.dcpAddon$getPatterns();
        var inputs = access.dcpAddon$getPatternInputs();
        patterns.clear();
        inputs.clear();
        for (ItemStack stack : getPatternInv()) {
            var details = DysonPatternCodec.decode(stack, owner.getBlockEntity().getLevel());
            if (details == null) continue;
            patterns.add(details);
            for (var input : details.getInputs()) {
                for (var possible : input.getPossibleInputs()) inputs.add(possible.what().dropSecondary());
            }
        }
        ICraftingProvider.requestUpdate(node);
    }

    @Override
    public List<IPatternDetails> getAvailablePatterns() {
        var published = super.getAvailablePatterns();
        if (published.isEmpty()) return List.of();
        List<IPatternDetails> currentPatterns = new ArrayList<>();
        for (ItemStack stack : getPatternInv()) {
            var current = DysonPatternCodec.decode(stack, owner.getBlockEntity().getLevel());
            if (current != null) currentPatterns.add(current);
        }
        return published.stream().filter(pattern -> currentPatterns.stream().anyMatch(current ->
                current.equals(pattern) && current.getOutputs().equals(pattern.getOutputs()))).toList();
    }

    boolean isCurrent(IPatternDetails pattern) {
        if (pattern == null) return false;
        for (ItemStack stack : getPatternInv()) {
            var current = DysonPatternCodec.decode(stack, owner.getBlockEntity().getLevel());
            if (current != null && current.equals(pattern)
                    && current.getOutputs().equals(pattern.getOutputs())) return true;
        }
        return false;
    }

    @Override
    public boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs) {
        return isCurrent(pattern) && super.pushPattern(pattern, inputs);
    }

    @Override
    public void importSettings(DataComponentMap settings, Player player) {
        if (player == null || player.level().isClientSide() || !settings.has(AEComponents.EXPORTED_PATTERNS)) return;
        var contents = settings.getOrDefault(AEComponents.EXPORTED_PATTERNS, ItemContainerContents.EMPTY);
        var desired = new AppEngInternalInventory(getPatternInv().size());
        desired.fromItemContainerContents(contents);
        List<ItemStack> validated = new ArrayList<>();
        for (int slot = 0; slot < desired.size(); slot++) {
            ItemStack stack = desired.getStackInSlot(slot);
            validated.add(stack.isEmpty() ? ItemStack.EMPTY
                    : DysonPatternCodec.decode(stack, owner.getBlockEntity().getLevel()) == null
                    ? null : stack.copyWithCount(1));
        }
        boolean missing = false;
        for (int slot = 0; slot < validated.size(); slot++) {
            ItemStack pattern = validated.get(slot);
            if (pattern == null || ItemStack.matches(pattern, getPatternInv().getStackInSlot(slot))) continue;
            if (!pattern.isEmpty() && !player.getAbilities().instabuild) {
                int blankSlot = player.getInventory().findSlotMatchingItem(AEItems.BLANK_PATTERN.stack());
                if (blankSlot < 0) {
                    missing = true;
                    continue;
                }
                player.getInventory().removeItem(blankSlot, 1);
            }
            ItemStack previous = getPatternInv().getStackInSlot(slot).copy();
            getPatternInv().setItemDirect(slot, pattern);
            if (!previous.isEmpty()) player.getInventory().placeItemBackInInventory(previous);
        }
        updatePatterns();
        saveChanges();
        if (missing) player.sendSystemMessage(Component.translatable(
                "gui.dysoncubeproject_addon.dyson_pattern.missing_blank"));
    }

    public static void refreshRecipes(MinecraftServer server) {
        DysonPatternCodec.invalidateCaches();
        List<DysonPatternProviderLogic> providers;
        synchronized (PROVIDERS) {
            providers = List.copyOf(PROVIDERS);
        }
        for (var provider : providers) {
            var block = provider.owner.getBlockEntity();
            if (!block.isRemoved() && block.getLevel() != null && !block.getLevel().isClientSide()
                    && block.getLevel().getServer() == server) provider.updatePatterns();
        }
    }

    public static void onRecipeReload() {
        DysonPatternCodec.invalidateCaches();
    }
}
