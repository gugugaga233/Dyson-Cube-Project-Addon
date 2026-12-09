package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.DCPConfig;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams.FTBTeamsHubAccess;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenOreProcessingHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.FluxMath8;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.AbsoluteMiningInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingBatchTerms;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingParallelQuota;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingMath;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingExportSettings;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingUpgradeAllocator;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingSmeltSettings;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import com.gugugaga233.dysoncubeprojectaddon.world.HubOwnershipSavedData;
import com.mojang.logging.LogUtils;
import java.math.BigInteger;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import sonar.fluxnetworks.api.energy.AbsoluteInteger;
import sonar.fluxnetworks.api.energy.BigNumber;
import org.slf4j.Logger;

public final class OreProcessingHubBlockEntity extends BlockEntity {
    private static final Logger LOAD_LOGGER = LogUtils.getLogger();
    private static final int OUTPUT_INTERVAL = 5;
    private static final String HUB_TYPE = "ore_processing_hub";
    private static final AtomicLong RECIPE_RELOAD_REVISION = new AtomicLong();
    private static final java.util.Set<Item> VANILLA_PROCESSING_INPUTS = java.util.Set.of(
            Items.RAW_IRON, Items.RAW_GOLD, Items.RAW_COPPER,
            Items.RAW_IRON_BLOCK, Items.RAW_GOLD_BLOCK, Items.RAW_COPPER_BLOCK,
            Items.IRON_ORE, Items.DEEPSLATE_IRON_ORE, Items.COPPER_ORE, Items.DEEPSLATE_COPPER_ORE,
            Items.GOLD_ORE, Items.DEEPSLATE_GOLD_ORE, Items.NETHER_GOLD_ORE,
            Items.COAL_ORE, Items.DEEPSLATE_COAL_ORE, Items.REDSTONE_ORE, Items.DEEPSLATE_REDSTONE_ORE,
            Items.LAPIS_ORE, Items.DEEPSLATE_LAPIS_ORE, Items.DIAMOND_ORE, Items.DEEPSLATE_DIAMOND_ORE,
            Items.EMERALD_ORE, Items.DEEPSLATE_EMERALD_ORE, Items.NETHER_QUARTZ_ORE, Items.ANCIENT_DEBRIS);
    private static final java.util.List<net.minecraft.tags.TagKey<Item>> PROCESSING_INPUT_TAGS =
            java.util.stream.Stream.of("c", "forge", "neoforge")
                    .flatMap(namespace -> java.util.stream.Stream.of("ores", "raw_materials",
                                    "raw_ores", "crushed_ores", "crushed_raw_materials")
                            .map(path -> net.minecraft.tags.TagKey.<Item>create(
                                    net.minecraft.core.registries.Registries.ITEM,
                                    ResourceLocation.fromNamespaceAndPath(namespace, path))))
                    .toList();
    private static java.util.function.Predicate<OreProcessingHubBlockEntity> ae2Connected = ignored -> false;
    private static Predicate<ItemStack> processingCellValidator = ignored -> false;
    private static BiFunction<ItemStack, Runnable, OreProcessingInputInventory> processingCellFactory;

    private UUID ownerUuid;
    private final AbsoluteMiningInventory products = new AbsoluteMiningInventory();
    private final OreProcessingCellSlot processingCell = new OreProcessingCellSlot();
    private transient OreProcessingInputInventory processingCellInput;
    private final IItemHandler outputHandler = new ProductItemHandler();
    private final Map<Item, Optional<CookingRecipeSelection>> recipeCache = new IdentityHashMap<>();
    private RecipeManager cachedRecipeManager;
    private long cachedRecipeReloadRevision = Long.MIN_VALUE;
    private long cycle;
    private String status = "no_input";
    private BigNumber lastProcessed = new BigNumber(0);
    private BigNumber totalProcessed = new BigNumber(0);
    private BigNumber pendingOre = new BigNumber(0);
    private BigNumber lastEnergyCost = new BigNumber(0);
    private BigNumber cachedEnergyInput = new BigNumber(0);
    private long cachedCostPerOre = Long.MIN_VALUE;
    private BigNumber cachedEnergyCost = new BigNumber(0);
    private BigInteger cachedEnergyUpgradeLevel;
    private BigInteger parallelUpgradeLevel = BigInteger.ZERO;
    private BigInteger outputUpgradeLevel = BigInteger.ZERO;
    private BigInteger energyUpgradeLevel = BigInteger.ZERO;
    private BigInteger purchasedReplacementQiPoints = BigInteger.ZERO;
    private boolean ae2OutputEnabled;
    private final OreProcessingExportSettings ae2ExportSettings = new OreProcessingExportSettings();
    private final OreProcessingSmeltSettings smeltSettings = new OreProcessingSmeltSettings();
    private OreProcessingParallelQuota parallelQuota = new OreProcessingParallelQuota();
    private CompoundTag ae2NodeData = new CompoundTag();
    private AE2GridNodeBridge ae2GridBridge;

    public OreProcessingHubBlockEntity(BlockPos pos, BlockState state) {
        this(OverhaulContent.getOreProcessingHubBEType(), pos, state);
    }

    OreProcessingHubBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type,
                                BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public AE2GridNodeBridge getAE2GridBridge() { return ae2GridBridge; }

    public void setAE2GridBridge(AE2GridNodeBridge bridge) {
        if (bridge == null || ae2GridBridge != null) return;
        ae2GridBridge = bridge;
        bridge.load(ae2NodeData.copy());
        if (level != null && !level.isClientSide) bridge.onLoad();
    }

    @Override public void onLoad() {
        super.onLoad();
        if (ae2GridBridge != null) ae2GridBridge.onLoad();
        else AE2GridBridgeLifecycle.initialize(this);
    }

    @Override public void onChunkUnloaded() {
        if (ae2GridBridge != null) ae2GridBridge.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override public void setRemoved() {
        if (ae2GridBridge != null) ae2GridBridge.setRemoved();
        super.setRemoved();
    }

    @Override public void clearRemoved() {
        super.clearRemoved();
        if (ae2GridBridge != null) ae2GridBridge.clearRemoved();
    }

    public static void setAE2ConnectedPredicate(
            java.util.function.Predicate<OreProcessingHubBlockEntity> connected) {
        ae2Connected = connected == null ? ignored -> false : connected;
    }

    public static void setProcessingCellAdapter(Predicate<ItemStack> validator,
            BiFunction<ItemStack, Runnable, OreProcessingInputInventory> factory) {
        processingCellValidator = validator == null ? ignored -> false : validator;
        processingCellFactory = factory;
    }

    public boolean isAE2Connected() { return ae2Connected.test(this); }

    public void tick() {
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (!isActiveHub()) return;
        cycle++;
        if (cycle % OUTPUT_INTERVAL == 0) {
            pushProducts();
        }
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

        OreProcessingInputInventory cellInventory = processingCellInput();
        if (!processingCell.stack().isEmpty() && cellInventory == null) {
            status = "cell_unavailable";
            pendingOre = new BigNumber(0);
            return;
        }
        OreProcessingInputInventory input = cellInventory == null
                ? source.getAbsoluteMiningInventory() : cellInventory;
        BatchPlan plan = createPlan(serverLevel, input);
        pendingOre = plan.inputAmount().deepCopy();
        if (plan.entries().isEmpty()) {
            status = "no_ore";
            return;
        }

        OreProcessingBatchTerms terms = batchTerms();
        BigNumber batchLimit = minimum(plan.inputAmount(),
                terms.maximumInput(terms.costPerInputFe() == 0 ? new BigNumber(0)
                        : source.getAvailableOreProcessingEnergy()));
        BigNumber parallelAvailable = parallelQuota.remaining(serverLevel.getGameTime(), terms.parallelCapacity());
        batchLimit = minimum(batchLimit, parallelAvailable);
        BatchPlan actualPlan = limitPlan(plan, batchLimit);
        if (actualPlan.inputAmount().signum() <= 0) {
            status = parallelAvailable.signum() <= 0 ? "parallel_busy" : "no_energy";
            return;
        }

        OreProcessingBatchExecutor.Result transaction = OreProcessingBatchExecutor.execute(input,
                actualPlan.entries(),
                amount -> energyCost(amount, terms), source::consumeOreProcessingEnergy);
        if (!transaction.committed()) {
            if (transaction.rolledBack()) source.markExternalOutputChanged();
            status = transaction.inputUnavailable() ? "no_ore" : "no_energy";
            if (!transaction.inputUnavailable()) lastEnergyCost = transaction.energyCost();
            return;
        }

        BigNumber processed = new BigNumber(0);
        for (PlanEntry entry : transaction.entries()) {
            BigNumber extracted = entry.inputAmount();
            products.addItem(entry.output(), terms.outputAmount(
                    extracted, entry.output().getCount()));
            smeltSettings.recordProcessed(entry.inputId(), extracted);
            processed.add(extracted);
        }
        if (!parallelQuota.consumeAutomatic(serverLevel.getGameTime(), processed,
                terms.parallelCapacity(), this::setChanged)) {
            throw new IllegalStateException("The ore processing parallel quota changed during a server batch");
        }

        source.markExternalOutputChanged();
        lastProcessed = processed;
        totalProcessed.add(processed.deepCopy());
        lastEnergyCost = transaction.energyCost();
        status = "processed";
        markProductInventoryChanged();
    }

    private OreProcessingBatchTerms batchTerms() {
        return new OreProcessingBatchTerms(DCPConfig.ORE_PROCESSING_COST.get(),
                parallelUpgradeLevel, outputUpgradeLevel, energyUpgradeLevel);
    }

    private BigNumber energyCost(BigNumber inputAmount, OreProcessingBatchTerms terms) {
        long costPerOre = terms.costPerInputFe();
        if (costPerOre != cachedCostPerOre || inputAmount.compareTo(cachedEnergyInput) != 0
                || !terms.energyLevel().equals(cachedEnergyUpgradeLevel)) {
            cachedEnergyInput = inputAmount.deepCopy();
            cachedCostPerOre = costPerOre;
            cachedEnergyUpgradeLevel = terms.energyLevel();
            cachedEnergyCost = terms.energyCost(inputAmount);
        }
        return cachedEnergyCost.deepCopy();
    }

    private static BigNumber minimum(BigNumber first, BigNumber second) {
        return first.compareTo(second) <= 0 ? first.deepCopy() : second.deepCopy();
    }

    private static BatchPlan limitPlan(BatchPlan plan, BigNumber maximum) {
        java.util.List<PlanEntry> entries = new java.util.ArrayList<>();
        BigNumber remaining = maximum.deepCopy();
        BigNumber total = new BigNumber(0);
        for (PlanEntry entry : plan.entries()) {
            if (remaining.signum() <= 0) break;
            BigNumber amount = minimum(entry.inputAmount(), remaining);
            if (amount.signum() <= 0) continue;
            entries.add(new PlanEntry(entry.inputId(), amount, entry.output()));
            total.add(amount.deepCopy());
            remaining.subtract(amount);
        }
        return new BatchPlan(entries, total);
    }

    private BatchPlan createPlan(ServerLevel serverLevel, OreProcessingInputInventory inventory) {
        refreshRecipeCache(serverLevel);
        java.util.List<PlanEntry> planned = new java.util.ArrayList<>();
        BigNumber total = new BigNumber(0);
        for (AbsoluteMiningInventory.ExactEntry entry : inventory.itemEntries()) {
            Item input = BuiltInRegistries.ITEM.get(entry.id());
            if (input == null || (!processingCell.stack().isEmpty() && !isEligibleOreInput(input))) continue;
            ItemStack output = cachedOutput(serverLevel, input);
            if (output.isEmpty()) continue;
            BigNumber permitted = smeltSettings.quote(entry.id(), entry.amount());
            if (permitted.signum() <= 0) continue;
            planned.add(new PlanEntry(entry.id(), permitted, output.copy()));
            total.add(permitted.deepCopy());
        }
        return new BatchPlan(planned, total);
    }

    private OreProcessingInputInventory processingCellInput() {
        if (processingCell.stack().isEmpty() || processingCellFactory == null) return null;
        if (processingCellInput == null) {
            processingCellInput = processingCellFactory.apply(processingCell.stack(), this::setChanged);
        }
        return processingCellInput;
    }

    public static boolean isSupportedProcessingCell(ItemStack stack) {
        return stack != null && !stack.isEmpty() && processingCellValidator.test(stack);
    }

    static boolean isEligibleOreInput(Item item) {
        return VANILLA_PROCESSING_INPUTS.contains(item)
                || PROCESSING_INPUT_TAGS.stream().anyMatch(item.builtInRegistryHolder()::is);
    }

    public String processingCellItemId() {
        if (processingCell.stack().isEmpty()) return "";
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(processingCell.stack().getItem());
        return id == null ? "" : id.toString();
    }

    public boolean insertProcessingCell(Player player, int inventorySlot) {
        if (!canUse(player) || !processingCell.insertFrom(player.getInventory(), inventorySlot,
                OreProcessingHubBlockEntity::isSupportedProcessingCell)) return false;
        processingCellInput = null;
        setChanged();
        player.containerMenu.broadcastChanges();
        return true;
    }

    public boolean takeProcessingCell(Player player) {
        if (!canUse(player) || processingCell.stack().isEmpty()) return false;
        ItemStack removed = processingCell.remove();
        processingCellInput = null;
        setChanged();
        if (!player.getInventory().add(removed)) player.drop(removed, false);
        player.containerMenu.broadcastChanges();
        return true;
    }

    public void dropProcessingCell() {
        if (level == null || level.isClientSide || processingCell.stack().isEmpty()) return;
        ItemStack removed = processingCell.remove();
        processingCellInput = null;
        net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX(),
                worldPosition.getY(), worldPosition.getZ(), removed);
    }

    private void refreshRecipeCache(ServerLevel serverLevel) {
        long revision = RECIPE_RELOAD_REVISION.get();
        RecipeManager manager = serverLevel.getRecipeManager();
        if (cachedRecipeManager != manager || cachedRecipeReloadRevision != revision) {
            cachedRecipeManager = manager;
            cachedRecipeReloadRevision = revision;
            recipeCache.clear();
        }
    }

    private ItemStack cachedOutput(ServerLevel serverLevel, Item input) {
        CookingRecipeSelection selected = cachedSelection(serverLevel, input);
        return selected == null ? ItemStack.EMPTY : selected.output().copy();
    }

    private CookingRecipeSelection cachedSelection(ServerLevel serverLevel, Item input) {
        refreshRecipeCache(serverLevel);
        return recipeCache.computeIfAbsent(input,
                ignored -> Optional.ofNullable(resolveCookingRecipe(serverLevel, new ItemStack(input))))
                .orElse(null);
    }

    public static void invalidateRecipeCaches() {
        RECIPE_RELOAD_REVISION.incrementAndGet();
        com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.WorkbenchRecipeCatalog
                .invalidateCache();
    }

    private static ItemStack resolveOutput(ServerLevel level, ItemStack input) {
        CookingRecipeSelection selected = resolveCookingRecipe(level, input);
        return selected == null ? ItemStack.EMPTY : selected.output().copy();
    }

    private static CookingRecipeSelection resolveCookingRecipe(ServerLevel level, ItemStack input) {
        SingleRecipeInput recipeInput = new SingleRecipeInput(input);
        CookingRecipeSelection smelted = getCookingRecipe(level, RecipeType.SMELTING, recipeInput);
        return smelted == null
                ? getCookingRecipe(level, RecipeType.BLASTING, recipeInput)
                : smelted;
    }

    private static CookingRecipeSelection getCookingRecipe(ServerLevel level,
                                               RecipeType<? extends AbstractCookingRecipe> type,
                                               SingleRecipeInput input) {
        return level.getRecipeManager().getRecipeFor(type, input, level)
                .map(holder -> new CookingRecipeSelection(holder,
                        holder.value().assemble(input, level.registryAccess())))
                .filter(selected -> !selected.output().isEmpty())
                .orElse(null);
    }

    public CookingBatchState previewCookingBatch(Player player, Item input) {
        return previewCookingBatch(player, input, null);
    }

    public CookingBatchState previewCookingBatch(Player player, Item input, ResourceLocation recipeId) {
        if (!(level instanceof ServerLevel serverLevel) || input == null || isRemoved()
                || player == null || player.level() != level
                || !serverLevel.hasChunkAt(worldPosition)
                || serverLevel.getBlockEntity(worldPosition) != this
                || !DCPConfig.ORE_PROCESSING_ENABLED.get() || !canPreviewProcessing(player)) return null;
        CosmicMiningHubBlockEntity source = MiningConnectionResolver.findRegisteredHub(this, ownerUuid);
        if (source == null || source.isRemoved() || source.getLevel() != level
                || !serverLevel.hasChunkAt(source.getBlockPos())
                || serverLevel.getBlockEntity(source.getBlockPos()) != source
                || !source.canPreviewProcessing(player)) return null;
        OreProcessingInputInventory cellInventory = processingCellInput();
        if (!processingCell.stack().isEmpty()
                && (cellInventory == null || !isEligibleOreInput(input))) return null;
        OreProcessingInputInventory inventory = cellInventory == null
                ? source.getAbsoluteMiningInventory() : cellInventory;
        CookingRecipeSelection selected = recipeId == null ? cachedSelection(serverLevel, input)
                : resolveCookingRecipe(serverLevel, new ItemStack(input), recipeId);
        if (selected == null) return null;
        ResourceLocation inputId = BuiltInRegistries.ITEM.getKey(input);
        BigNumber available = inventory.getItemAmount(inputId);
        CosmicMiningHubBlockEntity.ProcessingEnergyQuote energy = source.previewOreProcessingEnergy();
        return new CookingBatchState(source, inventory, selected.recipe(), selected.output(),
                batchTerms(), available, smeltSettings.quote(inputId, available),
                energy.sourceId(), energy.availableFe(), parallelQuota.identity(),
                parallelQuota.remaining(serverLevel.getGameTime(), batchTerms().parallelCapacity()));
    }

    private static CookingRecipeSelection resolveCookingRecipe(ServerLevel level, ItemStack input,
                                                               ResourceLocation recipeId) {
        RecipeHolder<?> holder = level.getRecipeManager().byKey(recipeId).orElse(null);
        if (holder == null || !(holder.value() instanceof AbstractCookingRecipe recipe)
                || !(recipe.getClass() == SmeltingRecipe.class && recipe.getType() == RecipeType.SMELTING
                || recipe.getClass() == BlastingRecipe.class && recipe.getType() == RecipeType.BLASTING)
                || !recipe.matches(new SingleRecipeInput(input), level)) return null;
        ItemStack output = recipe.assemble(new SingleRecipeInput(input), level.registryAccess());
        return output.isEmpty() ? null
                : new CookingRecipeSelection(new RecipeHolder<>(holder.id(), recipe), output);
    }

    public UUID cookingParallelAccountId() {
        return parallelQuota.identity();
    }

    public OreProcessingParallelQuota.Receipt cookingParallelReceipt(UUID account, UUID request) {
        return hasCurrentParallelAccount(account) ? parallelQuota.receipt(request) : null;
    }

    public OreProcessingInputInventory cookingInputInventory(UUID account, UUID identity,
                                                            CosmicMiningHubBlockEntity source) {
        if (!hasCurrentParallelAccount(account) || identity == null) return null;
        OreProcessingInputInventory cell = processingCellInput();
        if (cell != null && identity.equals(cell.processingInputIdentity())) return cell;
        if (source == null || source.isRemoved() || source.getLevel() != level
                || !level.hasChunkAt(source.getBlockPos())
                || level.getBlockEntity(source.getBlockPos()) != source) return null;
        OreProcessingInputInventory mining = source.getAbsoluteMiningInventory();
        return identity.equals(mining.processingInputIdentity()) ? mining : null;
    }

    public boolean applyCookingInput(UUID account, UUID identity, UUID transaction,
                                     CosmicMiningHubBlockEntity source, ResourceLocation input,
                                     BigNumber amount,
                                     com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action action) {
        OreProcessingInputInventory inventory = cookingInputInventory(account, identity, source);
        if (inventory == null || !inventory.applyProcessingInput(transaction, input, amount, action)) return false;
        if (source != null && inventory == source.getAbsoluteMiningInventory()) source.markExternalOutputChanged();
        else setChanged();
        return true;
    }

    public boolean retainCookingInput(UUID account, UUID identity, UUID transaction,
                                       CosmicMiningHubBlockEntity source, boolean protect) {
        OreProcessingInputInventory inventory = cookingInputInventory(account, identity, source);
        if (inventory == null || !inventory.retainProcessingInput(transaction, protect)) return false;
        if (source != null && inventory == source.getAbsoluteMiningInventory()) source.markExternalOutputChanged();
        else setChanged();
        return true;
    }

    public boolean retainCookingParallel(UUID account, UUID reservation, boolean protect) {
        if (!hasCurrentParallelAccount(account)
                || !(protect ? parallelQuota.protect(reservation) : parallelQuota.release(reservation))) return false;
        setChanged();
        return true;
    }

    public OreProcessingBatchTerms cookingBatchTerms() {
        return batchTerms();
    }

    public UUID reserveCookingParallel(Player player, Item input, BigNumber amount) {
        return reserveCookingParallel(player, input, null, amount);
    }

    public UUID reserveCookingParallel(Player player, Item input, ResourceLocation recipeId, BigNumber amount) {
        CookingBatchState current = previewCookingBatch(player, input, recipeId);
        if (current == null || amount == null || amount.signum() <= 0
                || amount.compareTo(current.available()) > 0 || amount.compareTo(current.permitted()) > 0
                || amount.compareTo(current.parallelAvailable()) > 0
                || current.terms().energyCost(amount).compareTo(current.energy()) > 0) return null;
        return parallelQuota.reserve(level.getGameTime(), amount, current.terms().parallelCapacity(), this::setChanged);
    }

    public boolean reserveCookingParallel(UUID account, UUID reservation, Player player, Item input, BigNumber amount) {
        return reserveCookingParallel(account, reservation, player, input, null, amount);
    }

    public boolean reserveCookingParallel(UUID account, UUID reservation, Player player, Item input,
                                          ResourceLocation recipeId, BigNumber amount) {
        if (!hasCurrentParallelAccount(account) || reservation == null || player == null
                || player.level() != level || !canPreviewProcessing(player)) return false;
        if (parallelQuota.receipt(reservation) != null) {
            return parallelQuota.reserve(reservation, level.getGameTime(), amount,
                    batchTerms().parallelCapacity(), this::setChanged);
        }
        CookingBatchState current = previewCookingBatch(player, input, recipeId);
        if (current == null || amount == null || amount.signum() <= 0
                || amount.compareTo(current.available()) > 0 || amount.compareTo(current.permitted()) > 0
                || amount.compareTo(current.parallelAvailable()) > 0
                || current.terms().energyCost(amount).compareTo(current.energy()) > 0) return false;
        return parallelQuota.reserve(reservation, level.getGameTime(), amount,
                current.terms().parallelCapacity(), this::setChanged);
    }

    public boolean completeCookingParallel(UUID account, UUID reservation) {
        return hasCurrentParallelAccount(account)
                && parallelQuota.complete(reservation, level.getGameTime(), this::setChanged);
    }

    public boolean completeCookingParallel(UUID account, UUID reservation,
                                            ResourceLocation input, BigNumber energyCost) {
        if (!hasCurrentParallelAccount(account) || input == null || energyCost == null
                || energyCost.signum() < 0) return false;
        OreProcessingParallelQuota.Receipt previous = parallelQuota.receipt(reservation);
        if (previous == null || previous.phase() == OreProcessingParallelQuota.Phase.REFUNDED) return false;
        boolean newlyCompleted = previous.phase() == OreProcessingParallelQuota.Phase.PENDING;
        return parallelQuota.complete(reservation, level.getGameTime(), () -> {
            if (newlyCompleted) {
                BigNumber processed = previous.amount().toFluxValue();
                smeltSettings.recordProcessed(input, processed);
                lastProcessed = processed.deepCopy();
                totalProcessed.add(processed.deepCopy());
                lastEnergyCost = energyCost.deepCopy();
                status = "processed";
            }
            setChanged();
        });
    }

    public boolean refundCookingParallel(UUID account, UUID reservation) {
        return hasCurrentParallelAccount(account) && parallelQuota.refund(reservation, this::setChanged);
    }

    private boolean hasCurrentParallelAccount(UUID account) {
        return account != null && account.equals(parallelQuota.identity())
                && level instanceof ServerLevel && !isRemoved() && level.hasChunkAt(worldPosition)
                && level.getBlockEntity(worldPosition) == this;
    }

    public static final class CookingBatchState {
        private final CosmicMiningHubBlockEntity source;
        private final OreProcessingInputInventory inventory;
        private final RecipeHolder<? extends AbstractCookingRecipe> recipe;
        private final ItemStack output;
        private final OreProcessingBatchTerms terms;
        private final BigNumber available;
        private final BigNumber permitted;
        private final String energySourceId;
        private final BigNumber energy;
        private final UUID parallelAccount;
        private final BigNumber parallelAvailable;

        private CookingBatchState(CosmicMiningHubBlockEntity source, OreProcessingInputInventory inventory,
                                  RecipeHolder<? extends AbstractCookingRecipe> recipe, ItemStack output,
                                  OreProcessingBatchTerms terms, BigNumber available,
                                  BigNumber permitted, String energySourceId, BigNumber energy,
                                  UUID parallelAccount, BigNumber parallelAvailable) {
            this.source = source;
            this.inventory = inventory;
            this.recipe = recipe;
            this.output = output.copy();
            this.terms = terms;
            this.available = available.deepCopy();
            this.permitted = permitted.deepCopy();
            this.energySourceId = energySourceId;
            this.energy = energy.deepCopy();
            this.parallelAccount = parallelAccount;
            this.parallelAvailable = parallelAvailable.deepCopy();
        }

        public RecipeHolder<? extends AbstractCookingRecipe> recipe() { return recipe; }
        public ItemStack output() { return output.copy(); }
        public OreProcessingBatchTerms terms() { return terms; }
        public BigNumber available() { return available.deepCopy(); }
        public BigNumber permitted() { return permitted.deepCopy(); }
        public BigNumber energy() { return energy.deepCopy(); }
        public BigNumber parallelAvailable() { return parallelAvailable.deepCopy(); }
        public CosmicMiningHubBlockEntity source() { return source; }
        public OreProcessingInputInventory inventory() { return inventory; }
        public UUID parallelAccount() { return parallelAccount; }

        public boolean matches(CookingBatchState current) {
            return current != null && source == current.source && inventory == current.inventory
                    && recipe.id().equals(current.recipe.id()) && recipe.value() == current.recipe.value()
                    && ItemStack.matches(output, current.output) && terms.equals(current.terms)
                    && available.compareTo(current.available) == 0
                    && permitted.compareTo(current.permitted) == 0
                    && energySourceId.equals(current.energySourceId) && energy.compareTo(current.energy) == 0
                    && java.util.Objects.equals(parallelAccount, current.parallelAccount)
                    && parallelAvailable.compareTo(current.parallelAvailable) == 0;
        }
    }

    private void pushProducts() {
        if (level == null) return;
        java.util.List<AbsoluteMiningInventory.ExactEntry> entries = products.itemEntries();
        if (entries.isEmpty()) return;
        boolean changed = false;
        for (Direction direction : Direction.values()) {
            BlockPos targetPos = worldPosition.relative(direction);
            BlockEntity targetEntity = level.getBlockEntity(targetPos);
            IItemHandler target = level.getCapability(Capabilities.ItemHandler.BLOCK, targetPos,
                    level.getBlockState(targetPos), targetEntity, direction.getOpposite());
            if (target == null || target == outputHandler) continue;
            for (AbsoluteMiningInventory.ExactEntry entry : entries) {
                int available = (int) products.quoteItem(entry.id(), Integer.MAX_VALUE);
                if (available <= 0) continue;
                Item item = BuiltInRegistries.ITEM.get(entry.id());
                if (item == null) continue;
                ItemStack offered = new ItemStack(item, available);
                ItemStack simulatedRemainder = ItemHandlerHelper.insertItemStacked(target, offered, true);
                int simulatedMoved = offered.getCount() - simulatedRemainder.getCount();
                if (simulatedMoved <= 0) continue;
                ItemStack remainder = ItemHandlerHelper.insertItemStacked(
                        target, new ItemStack(item, simulatedMoved), false);
                int moved = Math.max(0, simulatedMoved - remainder.getCount());
                if (moved > 0) {
                    products.extractItemExact(entry.id(), BigNumber.valueOf(moved), false);
                    changed = true;
                }
            }
        }
        if (changed) markProductInventoryChanged();
    }

    private CosmicMiningHubBlockEntity findSourceHub() {
        CosmicMiningHubBlockEntity hub = MiningConnectionResolver.findHub(this, ownerUuid);
        if (hub == null) return null;
        if (ownerUuid == null && hub.ownerUuid() != null) setOwner(hub.ownerUuid());
        if (hub.ownerUuid() == null && ownerUuid != null) hub.claimOrMatchOwner(ownerUuid);
        return ownerUuid != null && hub.hasOwner(ownerUuid) && hub.isActiveHub() ? hub : null;
    }

    public boolean isConnectedTo(CosmicMiningHubBlockEntity hub) {
        return hub != null && findSourceHub() == hub;
    }

    OreProcessingExportSettings legacyAE2ExportSettings() {
        return ae2ExportSettings;
    }

    boolean legacyAE2OutputEnabled() {
        return ae2OutputEnabled;
    }

    void disableLegacyAE2Output() {
        if (ae2OutputEnabled) {
            ae2OutputEnabled = false;
            setChanged();
        }
    }

    void completeLegacyAE2Migration() {
        ae2OutputEnabled = false;
        ae2ExportSettings.clear();
        setChanged();
    }

    private int connectedInputCount() {
        if (level == null) return 0;
        CosmicMiningHubBlockEntity source = findSourceHub();
        if (source == null) return 0;
        int count = 0;
        for (Direction direction : Direction.values()) {
            if (level.getBlockEntity(worldPosition.relative(direction)) == source) {
                count++;
                break;
            }
        }
        for (BlockEntity connected : MiningConnectionResolver.findOutputPorts(this)) {
            if (connected instanceof MiningItemOutputPortBlockEntity port
                    && port.findHubForOwner(ownerUuid) == source) {
                count++;
            }
        }
        return count;
    }

    public void openGui(Player player) {
        if (player instanceof ServerPlayer serverPlayer
                && (claimLegacyOwner(player) || canUse(player))) {
            sendSnapshot(serverPlayer);
        }
    }

    public void sendSnapshot(ServerPlayer player) {
        sendSnapshot(player, 0L);
    }

    public void sendSnapshot(ServerPlayer player, long requestId) {
        sendSnapshot(player, requestId, -1);
    }

    public void sendSnapshot(ServerPlayer player, long requestId, int smeltBulkChanged) {
        if (!canUse(player)) return;
        StringBuilder inventory = new StringBuilder();
        for (AbsoluteMiningInventory.ExactEntry entry : products.itemEntries()) {
            if (!inventory.isEmpty()) inventory.append(';');
            inventory.append(entry.id()).append(',')
                    .append(NumberUtils.getCompactBigNumber(entry.amount())).append(',')
                    .append(entry.amount().toScientificString());
        }
        CosmicMiningHubBlockEntity source = findSourceHub();
        BigInteger primordialQi = source == null ? BigInteger.ZERO
                : FluxMath8.toBigInteger(source.getPrimordialQiCountExact());
        BigInteger totalAllocated = allocatedQiPoints();
        BigInteger remainingPurchasedQi = OreProcessingMath.remainingPurchasedQiPoints(
                primordialQi, purchasedReplacementQiPoints, totalAllocated);
        BigNumber nextReplacementCost = null;
        try {
            nextReplacementCost = replacementQiPointCost();
        } catch (ArithmeticException | IllegalArgumentException ignored) {
        }
        boolean canAffordReplacementPoint = source != null && nextReplacementCost != null
                && OreProcessingMath.canAffordReplacementQiPoint(
                source.getAvailableOreProcessingEnergy(), purchasedReplacementQiPoints);
        ClientboundOpenOreProcessingHubPacket packet = new ClientboundOpenOreProcessingHubPacket(
                worldPosition.asLong(), status, DCPConfig.ORE_PROCESSING_ENABLED.get(),
                DCPConfig.ORE_PROCESSING_COST.get(), connectedInputCount(),
                NumberUtils.getCompactBigNumber(pendingOre),
                NumberUtils.getCompactBigNumber(lastProcessed),
                NumberUtils.getCompactBigNumber(totalProcessed),
                NumberUtils.getCompactBigNumber(products.getTotalItemAmount()),
                NumberUtils.getCompactBigNumber(sourceEnergy()),
                NumberUtils.getCompactBigNumber(lastEnergyCost), inventory.toString(),
                parallelUpgradeLevel.toString(), outputUpgradeLevel.toString(), energyUpgradeLevel.toString(),
                getRemainingQiDisplay(),
                NumberUtils.getCompactBigNumber(OreProcessingMath.parallelCapacity(parallelUpgradeLevel)),
                NumberUtils.getCompactBigNumber(OreProcessingMath.outputMultiplier(outputUpgradeLevel)),
                NumberUtils.getCompactBigNumber(OreProcessingMath.energyCostPerOre(
                        DCPConfig.ORE_PROCESSING_COST.get(), energyUpgradeLevel)),
                OreProcessingMath.energyUnitsPerFe(DCPConfig.ORE_PROCESSING_COST.get(), energyUpgradeLevel)
                        .signum() > 0,
                NumberUtils.getCompactBigNumber(OreProcessingMath.energyUnitsPerFe(
                        DCPConfig.ORE_PROCESSING_COST.get(), energyUpgradeLevel)),
                false, "", 0L, isAE2Connected(), "", smeltableInputs(),
                smeltSettings.encodeRules(), requestId, purchasedReplacementQiPoints.toString(),
                remainingPurchasedQi.toString(), nextReplacementCost == null ? "—"
                        : OreProcessingMath.replacementQiPointCostDisplay(purchasedReplacementQiPoints),
                canAffordReplacementPoint);
        packet.processingCellItem = processingCellItemId();
        packet.smeltBulkChanged = smeltBulkChanged;
        DysonCubeProject.NETWORK.sendTo(packet, player);
    }

    private String smeltableInputs() {
        StringBuilder ids = new StringBuilder();
        for (ResourceLocation id : smeltableInputIds()) {
            if (ids.length() + id.toString().length() + 1 > 29_000) break;
            if (!ids.isEmpty()) ids.append(';');
            ids.append(id);
        }
        return ids.toString();
    }

    private java.util.Set<ResourceLocation> smeltableInputIds() {
        java.util.Set<ResourceLocation> ids = new java.util.LinkedHashSet<>();
        if (!(level instanceof ServerLevel serverLevel)) return ids;
        OreProcessingInputInventory inventory = processingCellInput();
        if (!processingCell.stack().isEmpty() && inventory == null) return ids;
        if (inventory == null) {
            CosmicMiningHubBlockEntity source = findSourceHub();
            if (source == null) return ids;
            inventory = source.getAbsoluteMiningInventory();
        }
        for (AbsoluteMiningInventory.ExactEntry entry : inventory.itemEntries()) {
            Item item = BuiltInRegistries.ITEM.get(entry.id());
            if (item == null || (!processingCell.stack().isEmpty() && !isEligibleOreInput(item))
                    || cachedOutput(serverLevel, item).isEmpty()) continue;
            ids.add(entry.id());
        }
        for (ResourceLocation id : smeltSettings.configuredItems()) {
            Item configuredItem = BuiltInRegistries.ITEM.get(id);
            if (configuredItem != null && (processingCell.stack().isEmpty() || isEligibleOreInput(configuredItem))
                    && BuiltInRegistries.ITEM.containsKey(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    private BigNumber sourceEnergy() {
        CosmicMiningHubBlockEntity source = findSourceHub();
        return source == null ? new BigNumber(0) : source.getAvailableOreProcessingEnergy();
    }

    private String getRemainingQiDisplay() {
        CosmicMiningHubBlockEntity source = findSourceHub();
        if (source == null) return "0";
        return NumberUtils.getScientificInteger(AbsoluteInteger.parse(
                OreProcessingMath.remainingPrimordialQiPoints(
                        FluxMath8.toBigInteger(source.getPrimordialQiCountExact()),
                        allocatedQiPoints()).toString()));
    }

    public boolean applyQiUpgrade(String upgrade) {
        CosmicMiningHubBlockEntity source = findSourceHub();
        if (source == null) return false;
        BigInteger remaining = getRemainingUpgradePoints(source);
        if (remaining.signum() <= 0) return false;
        if (upgrade.endsWith("_max")) {
            String target = upgrade.substring(0, upgrade.length() - 4);
            BigInteger[] levels = OreProcessingUpgradeAllocator.maximizeOne(parallelUpgradeLevel,
                    outputUpgradeLevel, energyUpgradeLevel, remaining, target);
            return setUpgradeLevels(levels, getTotalUpgradePoints(source));
        }
        BigInteger nextParallel = parallelUpgradeLevel;
        BigInteger nextOutput = outputUpgradeLevel;
        BigInteger nextEnergy = energyUpgradeLevel;
        switch (upgrade) {
            case "parallel" -> nextParallel = nextParallel.add(BigInteger.ONE);
            case "output" -> nextOutput = nextOutput.add(BigInteger.ONE);
            case "energy" -> nextEnergy = nextEnergy.add(BigInteger.ONE);
            default -> { return false; }
        }
        return setUpgradeLevels(new BigInteger[]{nextParallel, nextOutput, nextEnergy},
                getTotalUpgradePoints(source));
    }

    public boolean buyReplacementQiPoint(Player player, String expectedPurchasedPoints) {
        if (level == null || level.isClientSide || !canUse(player)
                || player.level() != level || player.blockPosition().distSqr(worldPosition) > 64.0
                || !purchasedReplacementQiPoints.toString().equals(expectedPurchasedPoints)) return false;
        CosmicMiningHubBlockEntity source = findSourceHub();
        if (source == null || !source.canUse(player)) return false;
        BigNumber cost;
        try {
            cost = replacementQiPointCost();
        } catch (ArithmeticException | IllegalArgumentException exception) {
            return false;
        }
        BigInteger nextPurchasedPoints = purchasedReplacementQiPoints.add(BigInteger.ONE);
        if (!source.consumeOreProcessingEnergy(cost)) return false;
        purchasedReplacementQiPoints = nextPurchasedPoints;
        setChanged();
        return true;
    }

    private BigNumber replacementQiPointCost() {
        return OreProcessingMath.replacementQiPointCost(purchasedReplacementQiPoints);
    }

    public boolean allocateQiEvenly() {
        CosmicMiningHubBlockEntity source = findSourceHub();
        if (source == null) return false;
        BigInteger[] levels = OreProcessingUpgradeAllocator.evenly(parallelUpgradeLevel,
                outputUpgradeLevel, energyUpgradeLevel, getRemainingUpgradePoints(source));
        return setUpgradeLevels(levels, getTotalUpgradePoints(source));
    }

    public boolean allocateQiSmartly() {
        CosmicMiningHubBlockEntity source = findSourceHub();
        if (source == null) return false;
        BigInteger[] levels = OreProcessingUpgradeAllocator.smart(parallelUpgradeLevel,
                outputUpgradeLevel, energyUpgradeLevel, getRemainingUpgradePoints(source), pendingOre,
                source.getAvailableOreProcessingEnergy(), DCPConfig.ORE_PROCESSING_COST.get());
        return setUpgradeLevels(levels, getTotalUpgradePoints(source));
    }

    private BigInteger allocatedQiPoints() {
        return parallelUpgradeLevel.add(outputUpgradeLevel).add(energyUpgradeLevel);
    }

    private BigInteger getTotalUpgradePoints(CosmicMiningHubBlockEntity source) {
        return FluxMath8.toBigInteger(source.getPrimordialQiCountExact())
                .add(purchasedReplacementQiPoints);
    }

    private BigInteger getRemainingUpgradePoints(CosmicMiningHubBlockEntity source) {
        return OreProcessingMath.remainingUpgradePoints(
                FluxMath8.toBigInteger(source.getPrimordialQiCountExact()),
                purchasedReplacementQiPoints, allocatedQiPoints());
    }

    private boolean setUpgradeLevels(BigInteger[] levels, BigInteger totalBudget) {
        if (levels[0].equals(parallelUpgradeLevel) && levels[1].equals(outputUpgradeLevel)
                && levels[2].equals(energyUpgradeLevel)) return false;
        if (levels[0].signum() < 0 || levels[1].signum() < 0 || levels[2].signum() < 0) return false;
        if (levels[0].add(levels[1]).add(levels[2]).compareTo(totalBudget) > 0) return false;
        boolean energyChanged = !levels[2].equals(energyUpgradeLevel);
        parallelUpgradeLevel = levels[0];
        outputUpgradeLevel = levels[1];
        energyUpgradeLevel = levels[2];
        if (energyChanged) cachedEnergyUpgradeLevel = null;
        setChanged();
        return true;
    }

    public void configureSmelting(String itemId, int mode, String amount) {
        ResourceLocation id = itemId == null ? null : ResourceLocation.tryParse(itemId);
        if (id == null || !(level instanceof ServerLevel serverLevel)) return;
        Item item = BuiltInRegistries.ITEM.get(id);
        if (item == null || (!processingCell.stack().isEmpty() && !isEligibleOreInput(item))
                || resolveOutput(serverLevel, new ItemStack(item)).isEmpty()
                || mode < 0 || mode >= OreProcessingSmeltSettings.Mode.values().length) return;
        if (smeltSettings.configure(id, OreProcessingSmeltSettings.Mode.values()[mode], amount)) setChanged();
    }

    public void resetSmeltingCount(String itemId) {
        ResourceLocation id = itemId == null ? null : ResourceLocation.tryParse(itemId);
        if (smeltSettings.reset(id)) setChanged();
    }

    public int configureSmeltingGroup(String itemTag, int mode, String amount) {
        if (!(level instanceof ServerLevel serverLevel)
                || mode < 0 || mode >= OreProcessingSmeltSettings.Mode.values().length) return 0;
        java.util.Set<ResourceLocation> inputs = smeltableInputIds();
        inputs.removeIf(id -> cachedOutput(serverLevel, BuiltInRegistries.ITEM.get(id)).isEmpty());
        int changed = smeltSettings.configureMatching(inputs, itemTag,
                OreProcessingSmeltSettings.Mode.values()[mode], amount);
        if (changed > 0) setChanged();
        return changed;
    }

    public void extractSlot(Player player, int slot) {
        if (!canUse(player)) return;
        ItemStack extracted = products.extractItem(slot, 64, false);
        if (extracted.isEmpty()) return;
        markProductInventoryChanged();
        if (!player.getInventory().add(extracted)) player.drop(extracted, false);
    }

    public AbsoluteMiningInventory getProductInventory() {
        return products;
    }

    public IItemHandler getOutputHandler() {
        return isActiveHub() ? outputHandler : null;
    }

    public void markExternalOutputChanged() {
        markProductInventoryChanged();
    }

    private void markProductInventoryChanged() {
        setChanged();
        invalidateCapabilities();
        if (ae2GridBridge != null) ae2GridBridge.refreshStorage();
        if (level != null && !level.isClientSide) {
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
            for (BlockEntity connected : MiningConnectionResolver.findOutputPorts(this)) {
                if (connected instanceof MiningItemOutputPortBlockEntity itemPort) {
                    itemPort.refreshExternalStorage();
                }
            }
        }
    }

    private static String stripFe(String display) {
        return display.endsWith(" FE") ? display.substring(0, display.length() - 3) : display;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        if (ownerUuid != null) tag.putUUID("ownerUuid", ownerUuid);
        tag.putLong("cycle", cycle);
        tag.put("products", products.save());
        processingCell.save(tag, provider);
        CompoundTag savedNode = ae2GridBridge == null ? ae2NodeData.copy() : ae2GridBridge.save();
        if (!savedNode.isEmpty()) tag.put("ae2GridNode", savedNode);
        tag.put("totalProcessedBigNumber", totalProcessed.toTag());
        tag.putString("parallelUpgradeLevelBig", parallelUpgradeLevel.toString());
        tag.putString("outputUpgradeLevelBig", outputUpgradeLevel.toString());
        tag.putString("energyUpgradeLevelBig", energyUpgradeLevel.toString());
        tag.putString("purchasedReplacementQiPointsBig", purchasedReplacementQiPoints.toString());
        tag.putBoolean("ae2OutputEnabled", ae2OutputEnabled);
        tag.put("ae2ExportSettings", ae2ExportSettings.save());
        tag.put("smeltSettings", smeltSettings.save());
        parallelQuota.write(tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        parallelQuota = OreProcessingParallelQuota.read(tag);
        ownerUuid = tag.hasUUID("ownerUuid") ? tag.getUUID("ownerUuid") : null;
        cycle = tag.contains("cycle", Tag.TAG_LONG) ? tag.getLong("cycle") : 0L;
        processingCell.load(tag, provider);
        processingCellInput = null;
        parallelUpgradeLevel = readUpgradeLevel(tag, "parallelUpgradeLevelBig", "parallelUpgradeLevel");
        outputUpgradeLevel = readUpgradeLevel(tag, "outputUpgradeLevelBig", "outputUpgradeLevel");
        energyUpgradeLevel = readUpgradeLevel(tag, "energyUpgradeLevelBig", "energyUpgradeLevel");
        purchasedReplacementQiPoints = readUpgradeLevel(tag,
                "purchasedReplacementQiPointsBig", "purchasedReplacementQiPoints");
        cachedEnergyUpgradeLevel = null;
        ae2OutputEnabled = tag.contains("ae2OutputEnabled", Tag.TAG_BYTE)
                && tag.getBoolean("ae2OutputEnabled");
        try {
            ae2ExportSettings.load(tag.contains("ae2ExportSettings", Tag.TAG_COMPOUND)
                    ? tag.getCompound("ae2ExportSettings") : new CompoundTag());
        } catch (RuntimeException exception) {
            LOAD_LOGGER.warn("Ignoring malformed AE export settings for ore processing hub at {}",
                    worldPosition, exception);
            ae2ExportSettings.clear();
        }
        try {
            smeltSettings.load(tag.getCompound("smeltSettings"));
        } catch (RuntimeException exception) {
            LOAD_LOGGER.warn("Ignoring malformed smelting settings for ore processing hub at {}",
                    worldPosition, exception);
        }
        try {
            if (tag.contains("products")) products.load(tag.getCompound("products"));
        } catch (RuntimeException exception) {
            LOAD_LOGGER.warn("Ignoring malformed product inventory for ore processing hub at {}",
                    worldPosition, exception);
        }
        ae2NodeData = tag.contains("ae2GridNode", Tag.TAG_COMPOUND)
                ? tag.getCompound("ae2GridNode").copy() : new CompoundTag();
        if (ae2GridBridge != null) ae2GridBridge.load(ae2NodeData.copy());
        if (tag.contains("totalProcessedBigNumber")) {
            totalProcessed = BigNumberNbt.read(tag, "totalProcessedBigNumber", new BigNumber(0));
        } else if (tag.contains("totalProcessed")) {
            try {
                totalProcessed = FluxMath8.toBigNumber(FluxMath8.fromCompactTag(
                        tag.getCompound("totalProcessed")));
            } catch (RuntimeException exception) {
                totalProcessed = new BigNumber(0);
            }
        }
    }

    private static BigInteger readUpgradeLevel(CompoundTag tag, String exactKey, String legacyKey) {
        try {
            if (tag.contains(exactKey, net.minecraft.nbt.Tag.TAG_STRING)) {
                return new BigInteger(tag.getString(exactKey)).max(BigInteger.ZERO);
            }
        } catch (NumberFormatException ignored) {
        }
        return BigInteger.valueOf(Math.max(0, tag.getInt(legacyKey)));
    }

    public void setOwner(UUID ownerUuid) {
        if (ownerUuid == null || ownerUuid.equals(this.ownerUuid)) return;
        this.ownerUuid = ownerUuid;
        setChanged();
        isActiveHub();
    }

    public UUID ownerUuid() {
        return ownerUuid;
    }

    public boolean canUse(Player player) {
        return player != null && ownerUuid != null
                && FTBTeamsHubAccess.canAccess(player, ownerUuid) && isActiveHub();
    }

    private boolean canPreviewProcessing(Player player) {
        if (player == null || ownerUuid == null || level == null || level.isClientSide
                || !FTBTeamsHubAccess.canAccess(player, ownerUuid)) return false;
        HubOwnershipSavedData ownership = HubOwnershipSavedData.getExisting(level);
        return ownership != null && ownership.isActive(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }

    public boolean isActiveHub() {
        if (level == null || level.isClientSide || ownerUuid == null) return false;
        HubOwnershipSavedData ownership = HubOwnershipSavedData.get(level);
        return ownership != null && ownership.claim(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }

    public void releaseOwnership() {
        if (level == null || level.isClientSide || ownerUuid == null) return;
        HubOwnershipSavedData ownership = HubOwnershipSavedData.get(level);
        if (ownership != null) ownership.release(HUB_TYPE, ownerUuid, level.dimension(), worldPosition);
    }

    private boolean claimLegacyOwner(Player player) {
        if (ownerUuid != null || player == null || level == null || level.isClientSide) {
            return false;
        }
        setOwner(player.getUUID());
        return isActiveHub();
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

    static record PlanEntry(ResourceLocation inputId, BigNumber inputAmount, ItemStack output) {
    }

    private record CookingRecipeSelection(RecipeHolder<? extends AbstractCookingRecipe> recipe,
                                          ItemStack output) {
    }

    private record BatchPlan(java.util.List<PlanEntry> entries, BigNumber inputAmount) {
    }

}

