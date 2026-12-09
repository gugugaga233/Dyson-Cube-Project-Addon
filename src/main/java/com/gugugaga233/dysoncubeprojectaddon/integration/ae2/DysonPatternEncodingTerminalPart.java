package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.parts.IPartItem;
import appeng.api.parts.IPartModel;
import appeng.api.parts.PartModels;
import appeng.helpers.IPatternTerminalLogicHost;
import appeng.helpers.IPatternTerminalMenuHost;
import appeng.parts.PartModel;
import appeng.parts.reporting.AbstractTerminalPart;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

public final class DysonPatternEncodingTerminalPart extends AbstractTerminalPart
        implements IPatternTerminalLogicHost, IPatternTerminalMenuHost {
    private static final ResourceLocation MODEL_OFF = model("dyson_pattern_encoding_terminal_off");
    private static final ResourceLocation MODEL_ON = model("dyson_pattern_encoding_terminal_on");
    private static final IPartModel MODELS_OFF = new PartModel(MODEL_BASE, MODEL_OFF, MODEL_STATUS_OFF);
    private static final IPartModel MODELS_ON = new PartModel(MODEL_BASE, MODEL_ON, MODEL_STATUS_ON);
    private static final IPartModel MODELS_CHANNEL = new PartModel(
            MODEL_BASE, MODEL_ON, MODEL_STATUS_HAS_CHANNEL);
    private static boolean modelsRegistered;
    private final DysonPatternEncodingLogic logic = new DysonPatternEncodingLogic(this);

    public DysonPatternEncodingTerminalPart(IPartItem<?> item) {
        super(item);
    }

    private static ResourceLocation model(String name) {
        return ResourceLocation.fromNamespaceAndPath(DysonCubeProject.MODID, "part/" + name);
    }

    public static synchronized void registerModels() {
        if (!modelsRegistered) {
            PartModels.registerModels(MODEL_OFF, MODEL_ON);
            modelsRegistered = true;
        }
    }

    @Override
    public DysonPatternEncodingLogic getLogic() {
        return logic;
    }

    @Override
    public void markForSave() {
        getHost().markForSave();
    }

    @Override
    public MenuType<?> getMenuType(Player player) {
        return AE2Integration.DYSON_PATTERN_ENCODING_MENU.get();
    }

    @Override
    public IPartModel getStaticModels() {
        return selectModel(MODELS_OFF, MODELS_ON, MODELS_CHANNEL);
    }

    @Override
    public void readFromNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.readFromNBT(data, registries);
        logic.readFromNBT(data, registries);
    }

    @Override
    public void writeToNBT(CompoundTag data, HolderLookup.Provider registries) {
        super.writeToNBT(data, registries);
        logic.writeToNBT(data, registries);
    }

    @Override
    public void addAdditionalDrops(List<ItemStack> drops, boolean wrenched) {
        super.addAdditionalDrops(drops, wrenched);
        for (var stack : logic.getBlankPatternInv()) if (!stack.isEmpty()) drops.add(stack.copy());
        for (var stack : logic.getEncodedPatternInv()) if (!stack.isEmpty()) drops.add(stack.copy());
    }

    @Override
    public void clearContent() {
        super.clearContent();
        logic.getBlankPatternInv().clear();
        logic.getEncodedPatternInv().clear();
    }
}
