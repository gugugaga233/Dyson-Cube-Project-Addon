package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.capabilities.Capabilities;
import appeng.api.storage.StorageCells;
import appeng.block.AEBaseBlockItem;
import appeng.blockentity.AEBaseBlockEntity;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.items.parts.PartItem;
import net.minecraftforge.common.extensions.IForgeMenuType;
import com.gugugaga233.dysoncubeprojectaddon.DCPContent;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningGridBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningItemOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.MiningFluidOutputPortBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalCatchHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.BiologicalProcessingHubBlockEntity;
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
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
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

    public static final RegistryObject<Item> COMPRESSION_PATTERN = DCPContent.ITEMS.register(
            "ae2_compression_pattern", () -> new CompressionPatternItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> DYSON_AE_TERMINAL = DCPContent.ITEMS.register(
            "dyson_ae_terminal",
            () -> new PartItem<>(new Item.Properties().stacksTo(1),
                    DysonAETerminalPart.class, DysonAETerminalPart::new));

    public static final RegistryObject<Item> DYSON_PATTERN = ITEMS.register(
            "dyson_pattern", () -> new DysonPatternItem(new Item.Properties().stacksTo(1)));

    public static final RegistryObject<Item> DYSON_PATTERN_ENCODING_TERMINAL = ITEMS.register(
            "dyson_pattern_encoding_terminal",
            () -> new PartItem<>(new Item.Properties().stacksTo(1),
                    DysonPatternEncodingTerminalPart.class, DysonPatternEncodingTerminalPart::new));

    public static final RegistryObject<DysonPatternProviderBlock> DYSON_PATTERN_PROVIDER = BLOCKS.register(
            "dyson_pattern_provider", DysonPatternProviderBlock::new);

    public static final RegistryObject<AEBaseBlockItem> DYSON_PATTERN_PROVIDER_ITEM = ITEMS.register(
            "dyson_pattern_provider", () -> new AEBaseBlockItem(DYSON_PATTERN_PROVIDER.get(), new Item.Properties()));

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static final RegistryObject<BlockEntityType<DysonPatternProviderBlockEntity>>
            DYSON_PATTERN_PROVIDER_BLOCK_ENTITY = BLOCK_ENTITY_TYPES.register("dyson_pattern_provider", () -> {
                var block = DYSON_PATTERN_PROVIDER.get();
                var type = BlockEntityType.Builder.of(DysonPatternProviderBlockEntity::new, block).build(null);
                block.setBlockEntity((Class) DysonPatternProviderBlockEntity.class, (BlockEntityType) type, null, null);
                AEBaseBlockEntity.registerBlockEntityItem(type, DYSON_PATTERN_PROVIDER_ITEM.get());
                return type;
            });

    public static final RegistryObject<MenuType<DysonPatternEncodingMenu>> DYSON_PATTERN_ENCODING_MENU =
            MENU_TYPES.register("dyson_pattern_encoding", DysonPatternEncodingMenus::createMenuType);

    public static final RegistryObject<MenuType<DysonPatternProviderMenu>> DYSON_PATTERN_PROVIDER_MENU =
            MENU_TYPES.register("dyson_pattern_provider", DysonPatternProviderMenu::createMenuType);

    /** Legacy ID retained as the bulk item cell for save compatibility. */
    public static final RegistryObject<DysonBulkStorageCellItem> DYSON_STORAGE_CELL = ITEMS.register(
            "dyson_storage_cell", () -> new DysonBulkStorageCellItem(new Item.Properties()));

    /** Legacy ID retained as the bulk fluid cell for save compatibility. */
    public static final RegistryObject<DysonBulkFluidStorageCellItem> DYSON_FLUID_STORAGE_CELL = ITEMS.register(
            "dyson_fluid_storage_cell", () -> new DysonBulkFluidStorageCellItem(new Item.Properties()));

    public static final RegistryObject<DysonStorageCellItem> DYSON_EXACT_STORAGE_CELL = ITEMS.register(
            "dyson_exact_storage_cell", () -> new DysonStorageCellItem(new Item.Properties()));

    public static final RegistryObject<DysonFluidStorageCellItem> DYSON_EXACT_FLUID_STORAGE_CELL = ITEMS.register(
            "dyson_exact_fluid_storage_cell", () -> new DysonFluidStorageCellItem(new Item.Properties()));

    public static final RegistryObject<DysonIOPortBlock> DYSON_IO_PORT = BLOCKS.register(
            "dyson_io_port", DysonIOPortBlock::new);

    public static final RegistryObject<DysonCraftingUnitBlock> DYSON_CRAFTING_UNIT = BLOCKS.register(
            "dyson_crafting_unit", () -> new DysonCraftingUnitBlock(new DysonCraftingUnitType(
                    AE2Integration::craftingUnitItem, DysonCraftingUnitType.Capability.CRAFTING)));

    public static final RegistryObject<DysonCraftingUnitBlock> DYSON_PARALLEL_UNIT = BLOCKS.register(
            "dyson_parallel_unit", () -> new DysonCraftingUnitBlock(new DysonCraftingUnitType(
                    AE2Integration::parallelUnitItem, DysonCraftingUnitType.Capability.PARALLEL)));

    public static final RegistryObject<DysonCraftingUnitItem> DYSON_CRAFTING_UNIT_ITEM = ITEMS.register(
            "dyson_crafting_unit", () -> new DysonCraftingUnitItem(DYSON_CRAFTING_UNIT.get(),
                    new Item.Properties(), DysonCraftingUnitType.Capability.CRAFTING));

    public static final RegistryObject<DysonCraftingUnitItem> DYSON_PARALLEL_UNIT_ITEM = ITEMS.register(
            "dyson_parallel_unit", () -> new DysonCraftingUnitItem(DYSON_PARALLEL_UNIT.get(),
                    new Item.Properties(), DysonCraftingUnitType.Capability.PARALLEL));

    public static final RegistryObject<BlockEntityType<CraftingBlockEntity>> DYSON_CRAFTING_UNIT_BLOCK_ENTITY =
            BLOCK_ENTITY_TYPES.register("dyson_crafting_unit", AE2Integration::craftingUnitBlockEntityType);

    private static Item craftingUnitItem() {
        return DYSON_CRAFTING_UNIT_ITEM.get();
    }

    private static Item parallelUnitItem() {
        return DYSON_PARALLEL_UNIT_ITEM.get();
    }

    private static BlockEntityType<CraftingBlockEntity> craftingUnitBlockEntityType() {
        var self = new AtomicReference<BlockEntityType<CraftingBlockEntity>>();
        var crafting = DYSON_CRAFTING_UNIT.get();
        var parallel = DYSON_PARALLEL_UNIT.get();
        BlockEntityType<CraftingBlockEntity> type = BlockEntityType.Builder.of(
                (position, state) -> new CraftingBlockEntity(self.get(), position, state), crafting, parallel).build(null);
        self.set(type);
        crafting.setBlockEntity(CraftingBlockEntity.class, type, null, null);
        parallel.setBlockEntity(CraftingBlockEntity.class, type, null, null);
        AEBaseBlockEntity.registerBlockEntityItem(type, craftingUnitItem());
        return type;
    }

    public static final RegistryObject<AEBaseBlockItem> DYSON_IO_PORT_ITEM = ITEMS.register(
            "dyson_io_port", () -> new AEBaseBlockItem(DYSON_IO_PORT.get(), new Item.Properties()));

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static final RegistryObject<BlockEntityType<DysonIOPortBlockEntity>>
            DYSON_IO_PORT_BLOCK_ENTITY = BLOCK_ENTITY_TYPES.register("dyson_io_port", () -> {
                BlockEntityType<DysonIOPortBlockEntity> type = BlockEntityType.Builder.of(
                        DysonIOPortBlockEntity::new, DYSON_IO_PORT.get()).build(null);
                DYSON_IO_PORT.get().setBlockEntity((Class) DysonIOPortBlockEntity.class,
                        (BlockEntityType) type, null, null);
                AEBaseBlockEntity.registerBlockEntityItem(type, DYSON_IO_PORT_ITEM.get());
                return type;
            });

    public static final RegistryObject<MenuType<DysonAETerminalMenu>> DYSON_AE_TERMINAL_MENU =
            MENU_TYPES.register("dyson_ae_terminal", () -> DysonAETerminalMenus.createMenuType());

    public static final RegistryObject<RecipeSerializer<AE2CompressionPatternRecipe>>
            PATTERN_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "ae2_compression_pattern", AE2CompressionPatternRecipe.Serializer::new);

    public static final RegistryObject<RecipeSerializer<DysonStorageCellRecipe>>
            DYSON_STORAGE_CELL_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "dyson_storage_cell", DysonStorageCellRecipe.Serializer::new);

    public static final RegistryObject<RecipeSerializer<DysonFluidStorageCellRecipe>>
            DYSON_FLUID_STORAGE_CELL_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "dyson_fluid_storage_cell", DysonFluidStorageCellRecipe.Serializer::new);

    public static final RegistryObject<RecipeSerializer<DysonExactStorageCellRecipe>>
            DYSON_EXACT_STORAGE_CELL_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "dyson_exact_storage_cell", DysonExactStorageCellRecipe.Serializer::new);

    public static final RegistryObject<RecipeSerializer<DysonExactFluidStorageCellRecipe>>
            DYSON_EXACT_FLUID_STORAGE_CELL_RECIPE_SERIALIZER = RECIPE_SERIALIZERS.register(
                    "dyson_exact_fluid_storage_cell", DysonExactFluidStorageCellRecipe.Serializer::new);

    private AE2Integration() {
    }

    public static void init() {
        DysonAETerminalPart.registerModels();
    }

    public static void register(IEventBus modEventBus) {
        OreProcessingHubBlockEntity.setProcessingCellFactory(DysonOreProcessingCellInput::open);
        BiologicalCatchHubBlockEntity.setAE2OutputHandler(
                BiologicalAE2Output::pushCapture, BiologicalAE2Output::isConnected);
        BiologicalProcessingHubBlockEntity.setAE2OutputHandler(
                BiologicalAE2Output::pushProcessed, BiologicalAE2Output::isConnected);
        MiningGridBlockEntity.setGridFactory(owner -> new MiningGridBridge(owner, createMiningStorage(owner)));
        com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity.setAE2OutputHandlers(
                MiningHubAE2Output::push, MiningHubAE2Output::options, MiningHubAE2Output::bind);
        com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity
                .setAE2ConnectionPredicate(MiningHubAE2Output::connected);
        RECIPE_SERIALIZERS.register(modEventBus);
        MENU_TYPES.register(modEventBus);
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
        modEventBus.addListener(AE2Integration::commonSetup);
        MinecraftForge.EVENT_BUS.addGenericListener(BlockEntity.class, AE2Integration::attachStorage);
        if (net.minecraftforge.fml.loading.FMLEnvironment.dist == net.minecraftforge.api.distmarker.Dist.CLIENT) {
            com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client.AE2ClientIntegration.register(modEventBus);
        }
        DysonAETerminalPart.registerModels();
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            StorageCells.addCellHandler(DysonStorageCellHandler.INSTANCE);
            DysonAETerminalMenus.registerOpener();
            DysonPatternEncodingMenus.registerOpener();
        });
    }

    private static void attachStorage(AttachCapabilitiesEvent<BlockEntity> event) {
        if (!(event.getObject() instanceof MiningGridBlockEntity owner)) return;
        var storage = createMiningStorage(owner);
        class MiningCapabilities implements ICapabilityProvider {
            private LazyOptional<appeng.api.storage.MEStorage> cachedStorage = LazyOptional.empty();
            private LazyOptional<appeng.api.networking.IInWorldGridNodeHost> cachedHost = LazyOptional.empty();

            @Override
            public <T> LazyOptional<T> getCapability(Capability<T> capability, @Nullable Direction side) {
                if (capability == Capabilities.IN_WORLD_GRID_NODE_HOST) {
                    if (!cachedHost.isPresent()) cachedHost = LazyOptional.of(() -> (MiningGridBridge) owner.gridBridge());
                    return cachedHost.cast();
                }
                if (capability == Capabilities.STORAGE && storage != null) {
                    if (!cachedStorage.isPresent()) cachedStorage = LazyOptional.of(() -> storage);
                    return cachedStorage.cast();
                }
                return LazyOptional.empty();
            }

            void invalidate() {
                cachedStorage.invalidate();
                cachedHost.invalidate();
            }
        }
        MiningCapabilities capabilities = new MiningCapabilities();
        event.addCapability(new ResourceLocation(DysonCubeProject.MODID, "ae2_storage"), capabilities);
        event.addListener(capabilities::invalidate);
    }

    private static appeng.api.storage.MEStorage createMiningStorage(MiningGridBlockEntity owner) {
        if (owner instanceof MiningItemOutputPortBlockEntity port) {
            return new MiningPortMEStorage(port::findHub, MiningPortMEStorage.Kind.ITEM);
        }
        if (owner instanceof MiningFluidOutputPortBlockEntity port) {
            return new MiningPortMEStorage(port::findHub, MiningPortMEStorage.Kind.FLUID);
        }
        return owner instanceof OreProcessingHubBlockEntity hub ? new OreProcessingMEStorage(hub) : null;
    }
}

