package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams.FTBTeamsHubAccess;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenOreProcessingHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingBatch;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingCellInput;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingMath;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingSmeltSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingUpgrades;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.world.HubOwnershipSavedData;
import java.math.BigInteger;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;
import dev.gugugaga233.fluxnetworksultimateaddon.impl.api.energy.BigNumber;

public final class OreProcessingHubBlockEntity extends MiningGridBlockEntity {
    private static final int OUTPUT_INTERVAL = 5;
    private static final String HUB_TYPE = "ore_processing_hub";
    private static Function<ItemStack, OreProcessingCellInput> processingCellFactory = stack -> null;
    private static long recipeRevision;

    private UUID ownerUuid;
    private final OreProcessingUpgrades upgrades = new OreProcessingUpgrades();
    private final OreProcessingSmeltSettings smeltSettings = new OreProcessingSmeltSettings();
    private ItemStack processingCell = ItemStack.EMPTY;
    private OreProcessingCellInput cellInput;
    private final AbsoluteMiningInventory products = new AbsoluteMiningInventory();
    private final IItemHandler outputHandler = new ProductItemHandler();
    private final Map<Item, ItemStack> recipeCache = new IdentityHashMap<>();
    private RecipeManager cachedRecipeManager;
    private long cachedRecipeRevision;
    private long cycle;
    private String status = "no_input";
    private BigNumber lastProcessed = new BigNumber(0);
    private BigNumber totalProcessed = new BigNumber(0);
    private BigNumber pendingOre = new BigNumber(0);
    private BigNumber lastEnergyCost = new BigNumber(0);

    public OreProcessingHubBlockEntity(BlockPos pos, BlockState state) {
        super(OverhaulContent.getOreProcessingHubBEType(), pos, state);
    }

    public static void setProcessingCellFactory(Function<ItemStack, OreProcessingCellInput> factory) {
        processingCellFactory = factory;
    }

    public static void onDatapackSync(net.minecraftforge.event.OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) recipeRevision++;
    }

    public void tick() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (ownerUuid != null && !isActiveHub()) return;
        cycle++;
        if (cycle % OUTPUT_INTERVAL == 0) pushProducts();
        if (!DCPConfig.ORE_PROCESSING_ENABLED.get()) {
            status = "disabled";
            pendingOre = new BigNumber(0);
            return;
        }

        CosmicMiningHubBlockEntity source = findSourceHub();
        if (source == null) {
            status = "no_input";
            pendingOre = new BigNumber(0);
            return;
        }

        List<AbsoluteMiningInventory.ExactEntry> inputs = inputEntries(source);
        BatchPlan plan = createPlan(serverLevel, inputs);
        pendingOre = plan.inputAmount().deepCopy();
        if (plan.entries().isEmpty()) {
            status = "no_ore";
            return;
        }

        var terms = upgrades.terms(DCPConfig.ORE_PROCESSING_COST.get());
        OreProcessingBatch.Result result = processingCell.isEmpty()
                ? OreProcessingBatch.process(source.getAbsoluteMiningInventory(), products, plan.entries(), terms,
                        pendingOre, source::quoteOreProcessingEnergy, source::consumeOreProcessingEnergy)
                : OreProcessingBatch.processCell(cellInput, products, plan.entries(), terms, pendingOre,
                        source::quoteOreProcessingEnergy, (cost, taken) -> settleCell(source, cost, taken));
        status = result.status();
        if (result.processed().signum() <= 0) return;

        if (processingCell.isEmpty()) source.markExternalOutputChanged();
        result.taken().forEach(smeltSettings::recordProcessed);
        lastProcessed = result.processed();
        totalProcessed.add(lastProcessed.deepCopy());
        lastEnergyCost = result.energyCost();
        markProductInventoryChanged();
    }

    private boolean settleCell(CosmicMiningHubBlockEntity source, BigNumber cost, Map<ResourceLocation, BigNumber> taken) {
        ItemStack updated = cellInput.prepareDebit(taken);
        if (updated.isEmpty() || cost.signum() > 0 && !source.consumeOreProcessingEnergy(cost)) return false;
        processingCell.setTag(updated.getTag());
        setChanged();
        return true;
    }

    private List<AbsoluteMiningInventory.ExactEntry> inputEntries(CosmicMiningHubBlockEntity source) {
        if (processingCell.isEmpty()) {
            return source == null ? List.of() : source.getAbsoluteMiningInventory().itemEntries();
        }
        if (cellInput == null) cellInput = processingCellFactory.apply(processingCell);
        return cellInput == null ? List.of() : cellInput.entries();
    }

    private BatchPlan createPlan(ServerLevel serverLevel, List<AbsoluteMiningInventory.ExactEntry> inputs) {
        java.util.List<OreProcessingBatch.Entry> entries = new java.util.ArrayList<>();
        BigNumber total = new BigNumber(0);
        for (AbsoluteMiningInventory.ExactEntry entry : inputs) {
            BigNumber permitted = smeltSettings.quote(entry.id(), entry.amount());
            if (permitted.signum() <= 0) continue;
            ItemStack output = cachedOutput(serverLevel, entry.id());
            if (output.isEmpty()) continue;
            entries.add(new OreProcessingBatch.Entry(entry.id(), output, permitted));
            total.add(permitted);
        }
        return new BatchPlan(entries, total);
    }

    private ItemStack cachedOutput(ServerLevel serverLevel, ResourceLocation id) {
        if (!BuiltInRegistries.ITEM.containsKey(id)) return ItemStack.EMPTY;
        if (cachedRecipeManager != serverLevel.getRecipeManager() || cachedRecipeRevision != recipeRevision) {
            cachedRecipeManager = serverLevel.getRecipeManager();
            cachedRecipeRevision = recipeRevision;
            recipeCache.clear();
        }
        return recipeCache.computeIfAbsent(BuiltInRegistries.ITEM.get(id),
                item -> resolveOutput(serverLevel, new ItemStack(item)));
    }

    private static ItemStack resolveOutput(ServerLevel level, ItemStack input) {
        if (!isOre(input)) return ItemStack.EMPTY;
        SimpleContainer recipeInput = new SimpleContainer(input);
        return level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, recipeInput, level)
                .map(recipe -> recipe.assemble(recipeInput, level.registryAccess()))
                .filter(stack -> !stack.isEmpty() && !stack.hasTag())
                .orElse(ItemStack.EMPTY);
    }

    private static boolean isOre(ItemStack stack) {
        return stack.getTags().anyMatch(tag -> {
            String path = tag.location().getPath();
            return path.startsWith("ores/") || path.endsWith("_ores")
                    || path.equals("ores") || path.equals("raw_materials") || path.startsWith("raw_materials/");
        });
    }

    private void pushProducts() {
        if (level == null) return;
        boolean changed = false;
        for (Direction direction : Direction.values()) {
            BlockPos targetPos = worldPosition.relative(direction);
            if (!level.hasChunkAt(targetPos)) continue;
            BlockEntity targetEntity = level.getBlockEntity(targetPos);
            IItemHandler target = targetEntity == null ? null
                    : targetEntity.getCapability(ForgeCapabilities.ITEM_HANDLER,
                            direction.getOpposite()).orElse(null);
            if (target == null || target == outputHandler) continue;
            for (AbsoluteMiningInventory.ExactEntry entry : products.itemEntries()) {
                if (!BuiltInRegistries.ITEM.containsKey(entry.id())) continue;
                ItemStack offered = new ItemStack(BuiltInRegistries.ITEM.get(entry.id()));
                changed |= products.exportItem(entry.id(), offered, target);
            }
        }
        if (changed) markProductInventoryChanged();
    }

    boolean isSourcedBy(CosmicMiningHubBlockEntity hub) {
        return (ownerUuid == null || isActiveHub()) && findSourceHub() == hub;
    }

    private CosmicMiningHubBlockEntity findSourceHub() {
        if (level == null) return null;
        for (Direction direction : Direction.values()) {
            CosmicMiningHubBlockEntity hub = adjacentSource(direction);
            if (hub != null && matchingSource(hub)) return hub;
        }
        return null;
    }

    private CosmicMiningHubBlockEntity adjacentSource(Direction direction) {
        BlockPos adjacent = worldPosition.relative(direction);
        if (!level.hasChunkAt(adjacent)) return null;
        BlockEntity neighbor = level.getBlockEntity(adjacent);
        if (neighbor instanceof CosmicMiningHubBlockEntity hub) return hub;
        if (neighbor instanceof MiningItemOutputPortBlockEntity port) return port.findHub();
        return null;
    }

    private boolean matchingSource(CosmicMiningHubBlockEntity source) {
        UUID miningOwner = source.ownerUuid();
        return ownerUuid == null ? miningOwner == null
                : miningOwner != null && FTBTeamsHubAccess.canAccess(ownerUuid, miningOwner) && source.isActiveHub();
    }

    private int connectedInputCount() {
        if (level == null) return 0;
        int count = 0;
        for (Direction direction : Direction.values()) {
            CosmicMiningHubBlockEntity source = adjacentSource(direction);
            if (source != null && matchingSource(source)) count++;
        }
        return count;
    }

    public void openGui(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) return;
        if (ownerUuid == null) setOwner(player);
        if (!canUse(player)) return;
        if (ownerUuid.equals(player.getUUID())) {
            for (Direction direction : Direction.values()) {
                CosmicMiningHubBlockEntity source = adjacentSource(direction);
                if (source != null) source.setOwner(player);
            }
        }
        sendSnapshot(serverPlayer);
    }

    public void sendSnapshot(ServerPlayer player) {
        sendSnapshot(player, 0L, -1);
    }

    public void sendSnapshot(ServerPlayer player, long requestId, int bulkChanged) {
        if (!canUse(player)) return;
        StringBuilder inventory = new StringBuilder();
        for (AbsoluteMiningInventory.ExactEntry entry : products.itemEntries()) {
            String line = entry.id() + "," + NumberUtils.getCompactBigNumber(entry.amount()) + ","
                    + truncate(entry.amount().toScientificString(), 290);
            if (inventory.length() + line.length() + 1 > 16_384) break;
            if (!inventory.isEmpty()) inventory.append(';');
            inventory.append(line);
        }
        ClientboundOpenOreProcessingHubPacket packet = new ClientboundOpenOreProcessingHubPacket(
                worldPosition.asLong(), status, DCPConfig.ORE_PROCESSING_ENABLED.get(),
                DCPConfig.ORE_PROCESSING_COST.get(), connectedInputCount(),
                NumberUtils.getCompactBigNumber(pendingOre),
                NumberUtils.getCompactBigNumber(lastProcessed),
                NumberUtils.getCompactBigNumber(totalProcessed),
                NumberUtils.getCompactBigNumber(products.getTotalItemAmount()),
                NumberUtils.getCompactBigNumber(lastEnergyCost), inventory.toString());
        CosmicMiningHubBlockEntity source = findSourceHub();
        var terms = upgrades.terms(packet.costPerOre);
        BigInteger points = source == null ? BigInteger.ZERO : source.getProcessingQiPoints();
        packet.remainingQi = shortLevel(upgrades.remaining(points));
        packet.parallelUpgradeLevel = shortLevel(terms.parallelLevel());
        packet.outputUpgradeLevel = shortLevel(terms.outputLevel());
        packet.energyUpgradeLevel = shortLevel(terms.energyLevel());
        packet.parallelCapacity = NumberUtils.getCompactBigNumber(terms.parallelCapacity());
        packet.outputMultiplier = NumberUtils.getCompactBigNumber(OreProcessingMath.outputMultiplier(terms.outputLevel()));
        BigNumber costPerOre = OreProcessingMath.energyCostPerOre(packet.costPerOre, terms.energyLevel());
        packet.energyCostPerOre = NumberUtils.getCompactBigNumber(costPerOre);
        packet.energyBelowOneFe = costPerOre.signum() > 0 && costPerOre.compareTo(BigNumber.valueOf(1)) < 0;
        if (packet.energyBelowOneFe) packet.energyUnitsPerFe = NumberUtils.getCompactBigNumber(
                OreProcessingMath.energyUnitsPerFe(packet.costPerOre, terms.energyLevel()));
        BigNumber energy = source == null ? BigNumber.valueOf(0) : source.getAvailableOreProcessingEnergy();
        BigNumber purchaseCost = upgrades.purchaseCost();
        packet.availableEnergy = NumberUtils.getCompactBigNumber(energy);
        packet.nextReplacementQiPointCost = NumberUtils.getCompactBigNumber(purchaseCost);
        packet.replacementQiPointAffordable = source != null && source.canUse(player)
                && energy.compareTo(purchaseCost) >= 0;
        packet.purchasedReplacementQiPoints = shortLevel(upgrades.purchased());
        packet.remainingReplacementQiPoints = shortLevel(upgrades.remainingPurchased(points));
        packet.qiPurchaseRevision = upgrades.purchaseRevision();
        packet.processingCellItem = processingCell.isEmpty() ? ""
                : BuiltInRegistries.ITEM.getKey(processingCell.getItem()).toString();
        packet.requestId = requestId;
        packet.smeltBulkChanged = bulkChanged;
        if (level instanceof ServerLevel server) {
            StringBuilder inputs = new StringBuilder();
            for (var entry : inputEntries(source)) {
                if (cachedOutput(server, entry.id()).isEmpty()) continue;
                if (inputs.length() + entry.id().toString().length() + 1 > 30_000) break;
                if (!inputs.isEmpty()) inputs.append(';');
                inputs.append(entry.id());
            }
            packet.smeltableInputs = inputs.toString();
            StringBuilder rules = new StringBuilder();
            for (ResourceLocation id : smeltSettings.configuredItems()) {
                String row = id + "," + smeltSettings.describe(id);
                if (rules.length() + row.length() + 1 > 30_000) break;
                if (!rules.isEmpty()) rules.append(';');
                rules.append(row);
            }
            packet.smeltRules = rules.toString();
        }
        DysonCubeProject.sendTo(packet, player);
    }

    private static String truncate(String display, int maxLength) {
        return display.length() <= maxLength ? display : display.substring(0, maxLength - 3) + "...";
    }

    private static String shortLevel(BigInteger amount) {
        return amount.bitLength() <= 63 ? amount.toString()
                : NumberUtils.getCompactBigNumber(BigNumber.valueOf(amount));
    }

    public void setOwner(Player player) {
        if (ownerUuid == null && level instanceof ServerLevel) {
            ownerUuid = player.getUUID();
            setChanged();
            isActiveHub();
        }
    }

    private boolean isActiveHub() {
        if (!(level instanceof ServerLevel) || ownerUuid == null) return false;
        HubOwnershipSavedData data = HubOwnershipSavedData.get(level);
        return data != null && data.claim(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }

    public boolean canUse(Player player) {
        return FTBTeamsHubAccess.canAccess(player.getUUID(), ownerUuid) && isActiveHub();
    }

    public void releaseOwnership() {
        HubOwnershipSavedData data = HubOwnershipSavedData.get(level);
        if (data != null) data.release(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }

    public void applyUpgrade(Player player, String action, long revision) {
        if (!canUse(player)) return;
        CosmicMiningHubBlockEntity source = findSourceHub();
        if (source == null || !source.canUse(player)) return;
        if ("buy".equals(action)) {
            if (upgrades.purchase(revision, source::consumeOreProcessingEnergy)) setChanged();
        } else {
            long cost = DCPConfig.ORE_PROCESSING_COST.get();
            BigNumber available = "smart".equals(action)
                    ? source.quoteOreProcessingEnergy(pendingOre.deepCopy().multiplySmallInteger(cost))
                    : new BigNumber(0);
            if (upgrades.allocate(action, source.getProcessingQiPoints(), pendingOre, available, cost)) setChanged();
        }
    }

    public void extractProduct(Player player, String itemId) {
        ResourceLocation id = parseInputId(itemId);
        if (!canUse(player) || id == null || !BuiltInRegistries.ITEM.containsKey(id)) return;
        Item item = BuiltInRegistries.ITEM.get(id);
        long taken = products.extractItem(id, new ItemStack(item).getMaxStackSize(), false);
        if (taken <= 0) return;
        ItemStack extracted = new ItemStack(item, (int) taken);
        if (extracted.isEmpty()) return;
        markProductInventoryChanged();
        if (!player.getInventory().add(extracted)) player.drop(extracted, false);
    }

    public AbsoluteMiningInventory getProductInventory() {
        return products;
    }

    public IItemHandler getOutputHandler() {
        return outputHandler;
    }

    public void markExternalOutputChanged() {
        markProductInventoryChanged();
    }

    private void markProductInventoryChanged() {
        setChanged();
        refreshGridStorage();
        if (level != null && !level.isClientSide) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
        }
    }

    public void insertProcessingCell(Player player, int slot) {
        if (!canUse(player) || !processingCell.isEmpty() || slot < 0 || slot >= 36) return;
        ItemStack offered = player.getInventory().getItem(slot);
        if (offered.isEmpty() || processingCellFactory.apply(offered) == null) return;
        processingCell = player.getInventory().removeItem(slot, 1);
        cellInput = null;
        setChanged();
    }

    public void takeProcessingCell(Player player) {
        if (!canUse(player)) return;
        ItemStack removed = removeProcessingCell();
        if (!removed.isEmpty() && !player.getInventory().add(removed)) player.drop(removed, false);
    }

    public void dropProcessingCell() {
        if (level == null || level.isClientSide || processingCell.isEmpty()) return;
        Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY(), worldPosition.getZ(),
                removeProcessingCell());
    }

    private ItemStack removeProcessingCell() {
        ItemStack removed = processingCell;
        processingCell = ItemStack.EMPTY;
        cellInput = null;
        setChanged();
        return removed;
    }

    public int configureSmelt(Player player, String target, int mode, String limit) {
        if (!canUse(player) || !(level instanceof ServerLevel server)
                || mode < 0 || mode >= OreProcessingSmeltSettings.Mode.values().length) return 0;
        Set<ResourceLocation> selected = new LinkedHashSet<>();
        if (target.isEmpty() || target.startsWith("#")) {
            TagKey<Item> tag = null;
            if (!target.isEmpty()) {
                ResourceLocation tagId = parseInputId(target.substring(1));
                if (tagId == null) return 0;
                tag = TagKey.create(Registries.ITEM, tagId);
                if (BuiltInRegistries.ITEM.getTag(tag).isEmpty()) return 0;
            }
            for (AbsoluteMiningInventory.ExactEntry entry : inputEntries(findSourceHub())) selected.add(entry.id());
            selected.addAll(smeltSettings.configuredItems());
            TagKey<Item> filter = tag;
            selected.removeIf(id -> filter != null && !BuiltInRegistries.ITEM.get(id).builtInRegistryHolder().is(filter));
        } else {
            ResourceLocation id = parseInputId(target);
            if (id == null) return 0;
            selected.add(id);
        }
        selected.removeIf(id -> cachedOutput(server, id).isEmpty());
        if (!smeltSettings.configure(selected, OreProcessingSmeltSettings.Mode.values()[mode], limit)) return 0;
        setChanged();
        return selected.size();
    }

    public void resetSmeltCount(Player player, String target) {
        ResourceLocation id = parseInputId(target);
        if (canUse(player) && id != null && smeltSettings.reset(id)) setChanged();
    }

    private static ResourceLocation parseInputId(String text) {
        return text != null && !text.isEmpty() && text.length() <= 256 ? ResourceLocation.tryParse(text) : null;
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (ownerUuid != null) tag.putUUID("ownerUuid", ownerUuid);
        upgrades.save(tag);
        tag.put("smeltSettings", smeltSettings.save());
        if (!processingCell.isEmpty()) tag.put("processingCell", processingCell.save(new CompoundTag()));
        tag.putLong("cycle", cycle);
        tag.put("products", products.save());
        tag.put("totalProcessedBigNumber", totalProcessed.toTag());
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        ownerUuid = tag.hasUUID("ownerUuid") ? tag.getUUID("ownerUuid") : null;
        upgrades.load(tag);
        smeltSettings.load(tag.getCompound("smeltSettings"));
        processingCell = tag.contains("processingCell", Tag.TAG_COMPOUND)
                ? ItemStack.of(tag.getCompound("processingCell")) : ItemStack.EMPTY;
        cellInput = null;
        cycle = tag.getLong("cycle");
        if (tag.contains("products")) products.load(tag.getCompound("products"));
        if (tag.contains("totalProcessedBigNumber")) {
            totalProcessed = BigNumber.fromTag(tag.getCompound("totalProcessedBigNumber"));
        } else if (tag.contains("totalProcessed")) {
            totalProcessed = FluxMath8.toBigNumber(FluxMath8.fromCompactTag(tag.getCompound("totalProcessed")));
        }
    }

    private final class ProductItemHandler implements IItemHandler {
        @Override public int getSlots() { return products.getItemSlots(); }
        @Override public ItemStack getStackInSlot(int slot) { return products.getItemInSlot(slot); }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return stack; }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            ItemStack extracted = products.extractItem(slot, amount, simulate);
            if (!simulate && !extracted.isEmpty()) markProductInventoryChanged();
            return extracted;
        }
        @Override public int getSlotLimit(int slot) { return Integer.MAX_VALUE; }
        @Override public boolean isItemValid(int slot, ItemStack stack) { return false; }
    }

    private record BatchPlan(java.util.List<OreProcessingBatch.Entry> entries, BigNumber inputAmount) {
    }
}

