package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.AECapabilities;
import appeng.api.networking.IInWorldGridNodeHost;
import appeng.api.storage.StorageCells;
import appeng.block.AEBaseBlockItem;
import appeng.blockentity.AEBaseBlockEntity;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.items.parts.PartItem;
import appeng.menu.implementations.MenuTypeBuilder;
import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.AE2CompressionPatternRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonFluidStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonExactStorageCellRecipe;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.recipe.DysonExactFluidStorageCellRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import java.util.concurrent.atomic.AtomicReference;

public final class AE2Integration {
    public static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, DysonCubeProject.MODID);
    public static final DeferredRegister<MenuType<?>> MENU_TYPES =
            DeferredRegister.create(Registries.MENU, DysonCubeProject.MODID);
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(Registries.BLOCK, DysonCubeProject.MODID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(Registries.ITEM, DysonCubeProject.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, DysonCubeProject.MODID);

    public static final DeferredHolder<Item, Item> COMPRESSION_PATTERN = DCPContent.REGISTRY.registerGeneric(
            Registries.ITEM,
            "ae2_compression_pattern",
            () -> PatternDetailsHelper
                    .encodedPatternItemBuilder(CompressionPatternDetails::decode)
                    .itemProperties(new Item.Properties().stacksTo(1))
                    .build());

    public static final DeferredHolder<Item, Item> DYSON_BATCH_PATTERN = ITEMS.register(
            "dyson_batch_pattern", () -> PatternDetailsHelper
                    .encodedPatternItemBuilder(DysonBatchPatternDetails::decode)
                    .itemProperties(new Item.Properties().stacksTo(1))
                    .build());

    public static final DeferredHolder<Item, Item> DYSON_PATTERN =
            DCPContent.REGISTRY.registerGeneric(Registries.ITEM, "dyson_pattern",
                    () -> new DysonPatternItem(new Item.Properties()));

    public static final DeferredHolder<Block, DysonPatternProviderBlock> DYSON_PATTERN_PROVIDER = BLOCKS.register(
            "dyson_pattern_provider", DysonPatternProviderBlock::new);

    public static final DeferredHolder<Item, AEBaseBlockItem> DYSON_PATTERN_PROVIDER_ITEM = ITEMS.register(
            "dyson_pattern_provider", () -> new AEBaseBlockItem(
                    DYSON_PATTERN_PROVIDER.get(), new Item.Properties()));

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DysonPatternProviderBlockEntity>>
            DYSON_PATTERN_PROVIDER_BLOCK_ENTITY = BLOCK_ENTITY_TYPES.register("dyson_pattern_provider", () -> {
                BlockEntityType<DysonPatternProviderBlockEntity> type = BlockEntityType.Builder.of(
                        DysonPatternProviderBlockEntity::new, DYSON_PATTERN_PROVIDER.get()).build(null);
                DYSON_PATTERN_PROVIDER.get().setBlockEntity(
                        (Class) DysonPatternProviderBlockEntity.class, (BlockEntityType) type, null, null);
                AEBaseBlockEntity.registerBlockEntityItem(type, DYSON_PATTERN_PROVIDER_ITEM.get());
                return type;
            });

    public static final DeferredHolder<Item, Item> DYSON_PATTERN_ENCODING_TERMINAL =
            DCPContent.REGISTRY.registerGeneric(Registries.ITEM, "dyson_pattern_encoding_terminal",
                    () -> new PartItem<>(new Item.Properties().stacksTo(1),
                            DysonPatternEncodingTerminalPart.class, DysonPatternEncodingTerminalPart::new));

    public static final DeferredHolder<Item, Item> DYSON_AE_TERMINAL = DCPContent.REGISTRY.registerGeneric(
            Registries.ITEM,
            "dyson_ae_terminal",
            () -> new PartItem<>(new Item.Properties().stacksTo(1),
                    DysonAETerminalPart.class, DysonAETerminalPart::new));

    /** Legacy ID retained as the bulk item cell for save compatibility. */
    public static final DeferredHolder<Item, DysonBulkStorageCellItem> DYSON_STORAGE_CELL = ITEMS.register(
            "dyson_storage_cell", () -> new DysonBulkStorageCellItem(new Item.Properties()));

    /** Legacy ID retained as the bulk fluid cell for save compatibility. */
    public static final DeferredHolder<Item, DysonBulkFluidStorageCellItem> DYSON_FLUID_STORAGE_CELL = ITEMS.register(
            "dyson_fluid_storage_cell", () -> new DysonBulkFluidStorageCellItem(new Item.Properties()));

    public static final DeferredHolder<Item, DysonStorageCellItem> DYSON_EXACT_STORAGE_CELL = ITEMS.register(
            "dyson_exact_storage_cell", () -> new DysonStorageCellItem(new Item.Properties()));

    public static final DeferredHolder<Item, DysonFluidStorageCellItem> DYSON_EXACT_FLUID_STORAGE_CELL = ITEMS.register(
            "dyson_exact_fluid_storage_cell", () -> new DysonFluidStorageCellItem(new Item.Properties()));

    public static final DeferredHolder<Block, DysonIOPortBlock> DYSON_IO_PORT = BLOCKS.register(
            "dyson_io_port", DysonIOPortBlock::new);

    private static final DysonCraftingUnitType DYSON_CRAFTING_UNIT_TYPE = new DysonCraftingUnitType(
            AE2Integration::dysonCraftingUnitItem, DysonCraftingUnitType.Capability.CRAFTING);
    private static final DysonCraftingUnitType DYSON_PARALLEL_UNIT_TYPE = new DysonCraftingUnitType(
            AE2Integration::dysonParallelUnitItem, DysonCraftingUnitType.Capability.PARALLEL);

    public static final DeferredHolder<Block, DysonCraftingUnitBlock> DYSON_CRAFTING_UNIT = BLOCKS.register(
            "dyson_crafting_unit", () -> new DysonCraftingUnitBlock(DYSON_CRAFTING_UNIT_TYPE));
    public static final DeferredHolder<Block, DysonCraftingUnitBlock> DYSON_PARALLEL_UNIT = BLOCKS.register(
            "dyson_parallel_unit", () -> new DysonCraftingUnitBlock(DYSON_PARALLEL_UNIT_TYPE));

    public static final DeferredHolder<Item, DysonCraftingUnitItem> DYSON_CRAFTING_UNIT_ITEM = ITEMS.register(
            "dyson_crafting_unit", () -> new DysonCraftingUnitItem(DYSON_CRAFTING_UNIT.get(),
                    new Item.Properties(), DysonCraftingUnitType.Capability.CRAFTING));
    public static final DeferredHolder<Item, DysonCraftingUnitItem> DYSON_PARALLEL_UNIT_ITEM = ITEMS.register(
            "dyson_parallel_unit", () -> new DysonCraftingUnitItem(DYSON_PARALLEL_UNIT.get(),
                    new Item.Properties(), DysonCraftingUnitType.Capability.PARALLEL));

    private static Item dysonCraftingUnitItem() {
        return DYSON_CRAFTING_UNIT_ITEM.get();
    }

    private static Item dysonParallelUnitItem() {
        return DYSON_PARALLEL_UNIT_ITEM.get();
    }

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CraftingBlockEntity>>
            DYSON_CRAFTING_UNIT_BLOCK_ENTITY = BLOCK_ENTITY_TYPES.register("dyson_crafting_unit", () -> {
                AtomicReference<BlockEntityType<CraftingBlockEntity>> typeHolder = new AtomicReference<>();
                BlockEntityType<CraftingBlockEntity> type = BlockEntityType.Builder.of(
                        (pos, state) -> new CraftingBlockEntity(typeHolder.get(), pos, state),
                        DYSON_CRAFTING_UNIT.get(), DYSON_PARALLEL_UNIT.get()).build(null);
                typeHolder.set(type);
                DYSON_CRAFTING_UNIT.get().setBlockEntity(CraftingBlockEntity.class, type, null, null);
                DYSON_PARALLEL_UNIT.get().setBlockEntity(CraftingBlockEntity.class, type, null, null);
                AEBaseBlockEntity.registerBlockEntityItem(type, DYSON_CRAFTING_UNIT_ITEM.get());
                return type;
            });

    public static final DeferredHolder<Item, AEBaseBlockItem> DYSON_IO_PORT_ITEM = ITEMS.register(
            "dyson_io_port", () -> new AEBaseBlockItem(DYSON_IO_PORT.get(), new Item.Properties()));

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DysonIOPortBlockEntity>>
            DYSON_IO_PORT_BLOCK_ENTITY = BLOCK_ENTITY_TYPES.register("dyson_io_port", () -> {
                BlockEntityType<DysonIOPortBlockEntity> type = BlockEntityType.Builder.of(
                        DysonIOPortBlockEntity::new, DYSON_IO_PORT.get()).build(null);
                DYSON_IO_PORT.get().setBlockEntity((Class) DysonIOPortBlockEntity.class,
                        (BlockEntityType) type, null, null);
                AEBaseBlockEntity.registerBlockEntityItem(type, DYSON_IO_PORT_ITEM.get());
                return type;
            });

    public static final DeferredHolder<MenuType<?>, MenuType<DysonAETerminalMenu>> DYSON_AE_TERMINAL_MENU =
            MENU_TYPES.register("dyson_ae_terminal", () -> MenuTypeBuilder
                    .create(DysonAETerminalMenu::new, DysonAETerminalPart.class)
                    .buildUnregistered(ResourceLocation.fromNamespaceAndPath(
                            DysonCubeProject.MODID, "dyson_ae_terminal")));

    public static final DeferredHolder<MenuType<?>, MenuType<DysonPatternEncodingMenu>>
            DYSON_PATTERN_ENCODING_MENU = MENU_TYPES.register("dyson_pattern_encoding", () -> MenuTypeBuilder
                    .create(DysonPatternEncodingMenu::new, DysonPatternEncodingTerminalPart.class)
                    .buildUnregistered(ResourceLocation.fromNamespaceAndPath(
                            DysonCubeProject.MODID, "dyson_pattern_encoding")));

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<AE2CompressionPatternRecipe>>
            PATTERN_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "ae2_compression_pattern", AE2CompressionPatternRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<DysonStorageCellRecipe>>
            DYSON_STORAGE_CELL_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "dyson_storage_cell", DysonStorageCellRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<DysonFluidStorageCellRecipe>>
            DYSON_FLUID_STORAGE_CELL_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "dyson_fluid_storage_cell", DysonFluidStorageCellRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<DysonExactStorageCellRecipe>>
            DYSON_EXACT_STORAGE_CELL_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "dyson_exact_storage_cell", DysonExactStorageCellRecipe.Serializer::new);

    public static final DeferredHolder<RecipeSerializer<?>, RecipeSerializer<DysonExactFluidStorageCellRecipe>>
            DYSON_EXACT_FLUID_STORAGE_CELL_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "dyson_exact_fluid_storage_cell", DysonExactFluidStorageCellRecipe.Serializer::new);

    private AE2Integration() {
    }

    public static void init() {
        DysonAETerminalPart.registerModels();
        DysonPatternEncodingTerminalPart.registerModels();
    }

    public static void register(IEventBus modEventBus) {
        com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.AE2GridBridgeLifecycle
                .registerInitializer(owner -> appeng.api.networking.GridHelper.getNodeHost(
                        owner.getLevel(), owner.getBlockPos()));
        com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity
                .setAE2OutputHandler(MiningHubAE2WirelessOutput::push,
                        MiningHubAE2WirelessOutput::isConnected);
        com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity
                .setAE2CellTargetHandlers(AE2ExportStorageTargets::options,
                        AE2ExportStorageTargets::bind);
        com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalCatchHubBlockEntity
                .setAE2OutputHandler(BiologicalAE2WirelessOutput::pushCapture,
                        BiologicalAE2WirelessOutput::isConnected);
        com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalProcessingHubBlockEntity
                .setAE2OutputHandler(BiologicalAE2WirelessOutput::pushProcessed,
                        BiologicalAE2WirelessOutput::isConnected);
        com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity
                .setAE2ConnectedPredicate(AE2Integration::isOreProcessingConnected);
        com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity
                .setProcessingCellAdapter(DysonOreProcessingCellInput::supports,
                        DysonOreProcessingCellInput::create);
        RECIPE_SERIALIZERS.register(modEventBus);
        MENU_TYPES.register(modEventBus);
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
        modEventBus.addListener(AE2Integration::commonSetup);
        modEventBus.addListener(AE2Integration::registerPartCapabilities);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.OnDatapackSyncEvent event) -> {
                    if (event.getPlayer() == null) {
                        DysonPatternProviderLogic.refreshRecipes(event.getPlayerList().getServer());
                    }
                });
        DysonAETerminalPart.registerModels();
        DysonPatternEncodingTerminalPart.registerModels();
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> StorageCells.addCellHandler(DysonStorageCellHandler.INSTANCE));
    }

    private static void registerPartCapabilities(appeng.api.parts.RegisterPartCapabilitiesEvent event) {
        event.register(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                (part, side) -> part.getLogic().getBlankPatternInv().toItemHandler(),
                DysonPatternEncodingTerminalPart.class);
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                DYSON_PATTERN_PROVIDER_BLOCK_ENTITY.get(), (provider, side) -> provider);
        event.registerBlockEntity(AECapabilities.GENERIC_INTERNAL_INV,
                DYSON_PATTERN_PROVIDER_BLOCK_ENTITY.get(), (provider, side) -> provider.getLogic().getReturnInv());
        event.registerBlockEntity(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                DYSON_PATTERN_PROVIDER_BLOCK_ENTITY.get(),
                (provider, side) -> new DysonPatternProviderItemHandler(provider.getLogic()));
        DysonAEBlockCapabilities.register(event, DYSON_CRAFTING_UNIT_BLOCK_ENTITY.get(),
                DYSON_IO_PORT_BLOCK_ENTITY.get());
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent
                        .getCosmicMiningHubBEType(),
                (hub, context) -> (IInWorldGridNodeHost) ensureGridBridge(hub).capability());
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent
                        .getBiologicalCatchHubBEType(),
                (hub, context) -> (IInWorldGridNodeHost) ensureGridBridge(hub).capability());
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent
                        .getBiologicalProcessingHubBEType(),
                (hub, context) -> (IInWorldGridNodeHost) ensureGridBridge(hub).capability());
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent
                        .getBiologicalJointControllerBEType(),
                (hub, context) -> (IInWorldGridNodeHost) ensureGridBridge(hub).capability());
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent
                        .getOreProcessingHubBEType(),
                (hub, context) -> (IInWorldGridNodeHost) ensureGridBridge(hub).capability());
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent
                        .getMiningItemOutputPortBEType(),
                (port, context) -> (IInWorldGridNodeHost) ensureGridBridge(port).capability());
        event.registerBlockEntity(AECapabilities.IN_WORLD_GRID_NODE_HOST,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent
                        .getMiningFluidOutputPortBEType(),
                (port, context) -> (IInWorldGridNodeHost) ensureGridBridge(port).capability());
        event.registerBlock(AECapabilities.ME_STORAGE,
                (level, pos, state, blockEntity, side) ->
                        blockEntity instanceof com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity port
                                ? ensureGridBridge(port).storage() : null,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent.getMiningItemOutputPortBlock());
        event.registerBlock(AECapabilities.ME_STORAGE,
                (level, pos, state, blockEntity, side) ->
                        blockEntity instanceof com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity port
                                ? ensureGridBridge(port).storage() : null,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent.getMiningFluidOutputPortBlock());
        event.registerBlock(AECapabilities.ME_STORAGE,
                (level, pos, state, blockEntity, side) ->
                        blockEntity instanceof com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity hub
                                ? ensureGridBridge(hub).storage() : null,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent.getOreProcessingHubBlock());
    }

    private static MiningOutputPortGridBridge ensureGridBridge(
            com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity port) {
        if (port.getAE2GridBridge() instanceof MiningOutputPortGridBridge bridge) return bridge;
        MiningOutputPortGridBridge bridge = new MiningOutputPortGridBridge(port,
                new MiningPortMEStorage(port::findHub, MiningPortMEStorage.Kind.ITEM),
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent
                        .getMiningItemOutputPortBlock());
        port.setAE2GridBridge(bridge);
        return bridge;
    }

    private static MiningOutputPortGridBridge ensureGridBridge(
            com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity port) {
        if (port.getAE2GridBridge() instanceof MiningOutputPortGridBridge bridge) return bridge;
        MiningOutputPortGridBridge bridge = new MiningOutputPortGridBridge(port,
                new MiningPortMEStorage(port::findHub, MiningPortMEStorage.Kind.FLUID),
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent
                        .getMiningFluidOutputPortBlock());
        port.setAE2GridBridge(bridge);
        return bridge;
    }

    private static AE2MachineGridBridge ensureGridBridge(
            com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity hub) {
        if (hub.getAE2GridBridge() instanceof AE2MachineGridBridge bridge) return bridge;
        AE2MachineGridBridge bridge = new AE2MachineGridBridge(hub,
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent.getCosmicMiningHubBlock());
        hub.setAE2GridBridge(bridge);
        return bridge;
    }

    private static AE2MachineGridBridge ensureGridBridge(
            com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalHubBlockEntity hub) {
        if (hub.getAE2GridBridge() instanceof AE2MachineGridBridge bridge) return bridge;
        net.minecraft.world.level.block.Block visualRepresentation = hub.getBlockState().getBlock();
        AE2MachineGridBridge bridge = new AE2MachineGridBridge(hub, visualRepresentation);
        hub.setAE2GridBridge(bridge);
        return bridge;
    }

    private static OreProcessingGridBridge ensureGridBridge(
            com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity hub) {
        if (hub.getAE2GridBridge() instanceof OreProcessingGridBridge bridge) return bridge;
        OreProcessingGridBridge bridge = new OreProcessingGridBridge(hub,
                new OreProcessingMEStorage(hub),
                com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent.getOreProcessingHubBlock());
        hub.setAE2GridBridge(bridge);
        return bridge;
    }

    private static boolean isOreProcessingConnected(
            com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity hub) {
        if (!(hub.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return false;
        return AE2WirelessTargetResolver.resolveNetwork(level, hub.getBlockPos()) != null;
    }
}

