package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import com.gugugaga233.dysoncubeprojectaddon.overhaul.OverhaulContent;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalCatalog;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalLootSimulator;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalTarget;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.biology.BiologicalUpgradeMath;
import java.math.BigInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Function;
import java.util.function.Supplier;
import com.gugugaga233.dysoncubeprojectaddon.DysonCubeProject;
import com.gugugaga233.dysoncubeprojectaddon.network.ClientboundOpenBiologicalHubPacket;
import com.gugugaga233.dysoncubeprojectaddon.util.NumberUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import sonar.fluxnetworks.api.energy.BigNumber;
import java.util.HashMap;
import java.util.Map;

public final class BiologicalProcessingHubBlockEntity extends BiologicalHubBlockEntity {
    private static Consumer<BiologicalProcessingHubBlockEntity> ae2OutputHandler = ignored -> { };
    private static Predicate<BiologicalProcessingHubBlockEntity> ae2TargetConnected = ignored -> false;
    private final ItemStackHandler input = new ItemStackHandler(9) {
        @Override protected void onContentsChanged(int slot) { setChanged(); }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return stack != null && !stack.isEmpty() && stack.getItem() instanceof SpawnEggItem;
        }
    };
    private final IItemHandler combinedHandler = new CombinedHandler(false);
    private final IItemHandler inputHandler = new CombinedHandler(true);
    private BigNumber processed = new BigNumber(0);
    private String status = "no_input";
    private final Map<ResourceLocation, ItemStack> selectedOutputs = new HashMap<>();

    public BiologicalProcessingHubBlockEntity(BlockPos pos, BlockState state) {
        this(OverhaulContent.getBiologicalProcessingHubBEType(), pos, state);
    }

    BiologicalProcessingHubBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state, "biological_processing_hub");
    }

    @Override
    public void tick() {
        if (level == null || level.isClientSide) return;
        if (!canOperate()) {
            status = jointControllerPosition() == null ? "inactive" : "structure_incomplete";
            return;
        }
        importLegacyProgress(new BigNumber(0), processed);
        advanceCycle();
        if (cycle() % 5L != 0L) return;
        try {
            processInput();
        } finally {
            ae2OutputHandler.accept(this);
        }
    }

    private void processInput() {
        ProcessingInput source = findInput();
        if (source == null) {
            status = "no_input";
            return;
        }
        BiologicalTarget target = BiologicalCatalog.findByEgg(source.stack()).orElse(null);
        if (target == null) {
            status = "unsupported_input";
            return;
        }
        if (!isRunning()) {
            status = "stopped";
            return;
        }
        BiologicalLootSimulator.Result prediction = BiologicalLootSimulator.predict(
                (net.minecraft.server.level.ServerLevel) level, target, worldPosition);
        settleInput(target, prediction, source.available().get(), source.reserve(), source.refund());
    }

    BigNumber protectedCaptureInput(BiologicalCatchHubBlockEntity capture, ItemStack stack, BigNumber available) {
        if (capture == null || stack == null || stack.isEmpty() || available == null || available.signum() <= 0
                || !isActiveHub() || !isRunning() || !capture.canSupply(this)
                || !(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            return new BigNumber(0);
        }
        ProcessingInput source = findInput();
        if (source == null || source.capture() != capture
                || !ItemStack.isSameItemSameComponents(stack, source.stack())) return new BigNumber(0);
        BiologicalTarget target = BiologicalCatalog.findByEgg(stack).orElse(null);
        if (target == null) return new BigNumber(0);
        BiologicalLootSimulator.Result prediction = BiologicalLootSimulator.predict(serverLevel, target, worldPosition);
        if (!prediction.supported() || selectedOutput(target.id(), prediction.drops()) == null) return new BigNumber(0);
        boolean ascension = ascensionEnabled();
        BigNumber batch = minimum(available,
                BiologicalUpgradeMath.parallel(parallelUpgradeLevel(), ascension));
        BigNumber cost = BiologicalUpgradeMath.energy(batch, energyUpgradeLevel(), ascension);
        if (batch.signum() <= 0 || getAvailableEnergy().compareTo(cost) < 0) return new BigNumber(0);
        BigNumber intervalDemand = batch.deepCopy();
        for (int cycle = 1; cycle < 4; cycle++) intervalDemand.add(batch.deepCopy());
        return minimum(available, intervalDemand);
    }

    void settleInput(BiologicalTarget target, BiologicalLootSimulator.Result prediction, BigNumber available,
                     Function<BigNumber, BigNumber> reserve, Consumer<BigNumber> refund) {
        if (!isRunning()) {
            status = "stopped";
            return;
        }
        if (!prediction.supported()) {
            status = "prediction_unsupported:" + prediction.reason();
            return;
        }
        BiologicalLootSimulator.PredictedDrop selectedDrop = selectedOutput(target.id(), prediction.drops());
        if (selectedDrop == null) {
            status = "select_output";
            return;
        }
        boolean ascension = ascensionEnabled();
        BigNumber batch = minimum(available,
                BiologicalUpgradeMath.parallel(parallelUpgradeLevel(), ascension));
        if (batch.signum() <= 0) {
            status = "no_input";
            return;
        }
        BigNumber cost = BiologicalUpgradeMath.energy(batch, energyUpgradeLevel(), ascension);
        if (getAvailableEnergy().compareTo(cost) < 0) {
            status = "no_energy";
            return;
        }
        BigNumber reserved = reserve.apply(batch.deepCopy());
        if (reserved == null || reserved.compareTo(batch) != 0) {
            if (reserved != null && reserved.signum() > 0) refund.accept(reserved);
            status = "no_input";
            return;
        }
        boolean energyConsumed;
        try {
            energyConsumed = consumeEnergy(cost);
        } catch (RuntimeException | Error failure) {
            try {
                refund.accept(reserved.deepCopy());
            } catch (RuntimeException | Error refundFailure) {
                if (refundFailure != failure) failure.addSuppressed(refundFailure);
            }
            throw failure;
        }
        if (!energyConsumed) {
            refund.accept(reserved);
            status = "no_energy";
            return;
        }
        BigNumber outputAmount = BiologicalUpgradeMath.outputAmount(batch, outputUpgradeLevel(), ascension);
        getOutputInventory().add(selectedDrop.stack(), outputAmount.deepCopy()
                .multiply(selectedDrop.amountPerInput()));
        processed.add(batch.deepCopy());
        recordProcessing(batch);
        status = "processed";
        setChanged();
    }

    private ProcessingInput findInput() {
        int slot = firstInputSlot();
        if (slot >= 0) {
            ItemStack stack = input.getStackInSlot(slot).copyWithCount(1);
            return new ProcessingInput(stack,
                    () -> BigNumber.valueOf(input.getStackInSlot(slot).getCount()),
                    amount -> reserveLocalInput(slot, stack, amount), amount -> {
                        ItemStack remainder = input.insertItem(slot, stack.copyWithCount(
                                (int) amount.quoteChunk(Integer.MAX_VALUE)), false);
                        if (!remainder.isEmpty()) getOutputInventory().add(remainder,
                                BigNumber.valueOf(remainder.getCount()));
                    }, null);
        }
        if (level == null || !isActiveHub()) return null;
        BiologicalJointControllerBlockEntity controller = jointController();
        if (controller != null && controller.operates(this)) {
            BiologicalCatchHubBlockEntity capture = controller.capture();
            ProcessingInput connected = capture == null ? null : findCaptureInput(capture);
            if (connected != null) return connected;
        }
        for (Direction direction : Direction.values()) {
            BlockPos adjacent = worldPosition.relative(direction);
            if (!level.hasChunkAt(adjacent)
                    || !(level.getBlockEntity(adjacent) instanceof BiologicalCatchHubBlockEntity capture)
                    || !capture.canSupply(this)) continue;
            ProcessingInput connected = findCaptureInput(capture);
            if (connected != null) return connected;
        }
        return null;
    }

    private BigNumber reserveLocalInput(int slot, ItemStack stack, BigNumber amount) {
        ItemStack original = input.getStackInSlot(slot).copy();
        if (!isActiveHub() || !ItemStack.isSameItemSameComponents(stack, original)) return new BigNumber(0);
        int requested = (int) amount.quoteChunk(Integer.MAX_VALUE);
        ItemStack expectedRemaining = original.copy();
        expectedRemaining.shrink(input.extractItem(slot, requested, true).getCount());
        try {
            return BigNumber.valueOf(input.extractItem(slot, requested, false).getCount());
        } catch (RuntimeException | Error failure) {
            if (ItemStack.matches(input.getStackInSlot(slot), expectedRemaining)) {
                try {
                    input.setStackInSlot(slot, original);
                } catch (RuntimeException | Error refundFailure) {
                    if (refundFailure != failure) failure.addSuppressed(refundFailure);
                }
            }
            throw failure;
        }
    }

    private ProcessingInput findCaptureInput(BiologicalCatchHubBlockEntity capture) {
        if (!capture.canSupply(this)) return null;
        for (var entry : capture.getOutputInventory().entries()) {
            ItemStack stack = entry.stack();
            if (BiologicalCatalog.findByEgg(stack).isEmpty()) continue;
            return new ProcessingInput(stack,
                    () -> capture.extractForProcessing(this, stack, entry.amount(), true),
                    amount -> capture.extractForProcessing(this, stack, amount, false),
                    amount -> {
                        capture.getOutputInventory().add(stack, amount);
                        capture.setChanged();
                    }, capture);
        }
        return null;
    }

    private int firstInputSlot() {
        for (int i = 0; i < input.getSlots(); i++) if (!input.getStackInSlot(i).isEmpty()) return i;
        return -1;
    }

    private static BigNumber minimum(BigNumber left, BigNumber right) {
        return left.compareTo(right) <= 0 ? left.deepCopy() : right.deepCopy();
    }

    public IItemHandler getItemHandler() { return isActiveHub() ? combinedHandler : null; }
    public IItemHandler getInputHandler() { return isActiveHub() ? inputHandler : null; }
    public BigNumber processed() { return processed.deepCopy(); }
    public String status() { return status; }
    public ItemStackHandler input() { return input; }

    public boolean selectOutput(int index) {
        return selectOutput(null, index);
    }

    public boolean selectOutput(ResourceLocation expectedTarget, int index) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) return false;
        BiologicalTarget target = previewTarget();
        if (target == null || expectedTarget != null && !expectedTarget.equals(target.id())) return false;
        BiologicalLootSimulator.Result prediction = BiologicalLootSimulator.predict(serverLevel, target, worldPosition);
        BiologicalLootSimulator.PredictedDrop selected = BiologicalLootSimulator.selectDrop(
                prediction.drops(), index);
        if (!prediction.supported() || selected == null) return false;
        selectOutput(target.id(), selected.stack());
        return true;
    }

    private BiologicalTarget previewTarget() {
        ProcessingInput source = findInput();
        if (source != null) return BiologicalCatalog.findByEgg(source.stack()).orElse(null);
        BiologicalJointControllerBlockEntity controller = jointController();
        return controller == null || controller.capture() == null ? null : controller.capture().selectedTarget();
    }

    void selectOutput(ResourceLocation targetId, ItemStack selected) {
        selectedOutputs.put(targetId, selected.copyWithCount(1));
        status = "output_selected";
        setChanged();
    }

    private BiologicalLootSimulator.PredictedDrop selectedOutput(
            ResourceLocation targetId, java.util.List<BiologicalLootSimulator.PredictedDrop> drops) {
        ItemStack selected = selectedOutputs.get(targetId);
        BiologicalLootSimulator.PredictedDrop matching = findDrop(drops, selected);
        if (matching == null) {
            if (selectedOutputs.remove(targetId) != null) setChanged();
            return null;
        }
        return matching;
    }

    private static BiologicalLootSimulator.PredictedDrop findDrop(
            java.util.List<BiologicalLootSimulator.PredictedDrop> drops, ItemStack selected) {
        if (selected == null || selected.isEmpty()) return null;
        for (BiologicalLootSimulator.PredictedDrop drop : drops) {
            if (ItemStack.isSameItemSameComponents(drop.stack(), selected)) return drop;
        }
        return null;
    }

    private static int selectedOutputIndex(
            java.util.List<BiologicalLootSimulator.PredictedDrop> drops, ItemStack selected) {
        if (selected == null || selected.isEmpty()) return -1;
        for (int i = 0; i < drops.size(); i++) {
            if (ItemStack.isSameItemSameComponents(drops.get(i).stack(), selected)) return i;
        }
        return -1;
    }

    public void openGui(Player player) {
        if (player instanceof ServerPlayer serverPlayer && canUse(player)) sendSnapshot(serverPlayer);
    }

    public void sendSnapshot(ServerPlayer player) {
        sendSnapshot(player, 0L);
    }

    public void sendSnapshot(ServerPlayer player, long requestId) {
        if (!canUse(player)) return;
        DysonCubeProject.NETWORK.sendTo(createSnapshot(requestId), player);
    }

    ClientboundOpenBiologicalHubPacket createSnapshot(long requestId) {
        BiologicalTarget preview = previewTarget();
        String selected = preview == null ? "" : preview.id().toString();
        CompoundTag outputOptions = new CompoundTag();
        int selectedOutputIndex = -1;
        if (!selected.isEmpty() && level instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            BiologicalTarget target = BiologicalCatalog.find(ResourceLocation.tryParse(selected)).orElse(null);
            if (target != null) {
                BiologicalLootSimulator.Result prediction = BiologicalLootSimulator.predict(
                        serverLevel, target, worldPosition);
                if (prediction.supported()) {
                    ListTag options = new ListTag();
                    for (int i = 0; i < prediction.drops().size(); i++) {
                        BiologicalLootSimulator.PredictedDrop drop = prediction.drops().get(i);
                        CompoundTag option = new CompoundTag();
                        option.put("stack", drop.stack().save(serverLevel.registryAccess()));
                        option.putString("amount", NumberUtils.getCompactBigNumber(drop.amountPerInput()));
                        options.add(option);
                    }
                    outputOptions.put("options", options);
                    selectedOutputIndex = selectedOutputIndex(prediction.drops(), selectedOutputs.get(target.id()));
                }
            }
        }
        return withMetrics(new ClientboundOpenBiologicalHubPacket(
                worldPosition.asLong(), true, selected, "", outputOptions, selectedOutputIndex, status,
                NumberUtils.getCompactBigNumber(getAvailableEnergy()), parallelUpgradeLevel().toString(),
                outputUpgradeLevel().toString(), energyUpgradeLevel().toString(),
                NumberUtils.getCompactBigNumber(getOutputInventory().total()), isRunning(), ascensionEnabled(),
                ascensionUnlocked(),
                getAE2ExportSettings().targetDimension(), getAE2ExportSettings().targetPosition(),
                isAE2Connected(), requestId), 5);
    }

    public static void setAE2OutputHandler(Consumer<BiologicalProcessingHubBlockEntity> handler,
                                           Predicate<BiologicalProcessingHubBlockEntity> connected) {
        ae2OutputHandler = handler == null ? ignored -> { } : handler;
        ae2TargetConnected = connected == null ? ignored -> false : connected;
    }

    public boolean isAE2Connected() { return ae2TargetConnected.test(this); }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.saveAdditional(tag, provider);
        saveBase(tag, provider);
        tag.put("input", input.serializeNBT(provider));
        tag.put("processed", processed.toTag());
        tag.putString("status", status);
        ListTag selections = new ListTag();
        selectedOutputs.forEach((targetId, stack) -> {
            CompoundTag selection = new CompoundTag();
            selection.putString("target", targetId.toString());
            selection.put("stack", stack.save(provider));
            selections.add(selection);
        });
        tag.put("selectedOutputs", selections);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider provider) {
        super.loadAdditional(tag, provider);
        loadBase(tag, provider);
        if (tag.contains("input", Tag.TAG_COMPOUND)) input.deserializeNBT(provider, tag.getCompound("input"));
        processed = com.gugugaga233.dysoncubeprojectaddon.overhaul.BigNumberNbt.read(
                tag, "processed", new BigNumber(0));
        status = tag.getString("status");
        if (status.isEmpty()) status = "no_input";
        selectedOutputs.clear();
        if (tag.contains("selectedOutputs", Tag.TAG_LIST)) {
            ListTag selections = tag.getList("selectedOutputs", Tag.TAG_COMPOUND);
            for (int i = 0; i < selections.size(); i++) {
                CompoundTag selection = selections.getCompound(i);
                ResourceLocation targetId = ResourceLocation.tryParse(selection.getString("target"));
                if (targetId == null || !selection.contains("stack", Tag.TAG_COMPOUND)) continue;
                ItemStack stack = ItemStack.parseOptional(provider, selection.getCompound("stack"));
                if (!stack.isEmpty()) selectedOutputs.put(targetId, stack.copyWithCount(1));
            }
        }
    }

    private record ProcessingInput(ItemStack stack, Supplier<BigNumber> available,
                                   Function<BigNumber, BigNumber> reserve, Consumer<BigNumber> refund,
                                   BiologicalCatchHubBlockEntity capture) {
    }

    private final class CombinedHandler implements IItemHandler {
        private final boolean inputOnly;

        private CombinedHandler(boolean inputOnly) {
            this.inputOnly = inputOnly;
        }

        private int outputOffset() { return input.getSlots(); }
        private boolean accessible(int slot) { return slot >= 0 && slot < getSlots() && isActiveHub(); }
        @Override public int getSlots() {
            return input.getSlots() + (inputOnly ? 0 : getOutputInventory().getSlots());
        }
        @Override public ItemStack getStackInSlot(int slot) {
            if (!accessible(slot)) return ItemStack.EMPTY;
            return slot < outputOffset() ? input.getStackInSlot(slot)
                    : getOutputInventory().getStackInSlot(slot - outputOffset());
        }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (!accessible(slot)) return stack;
            return slot < outputOffset() ? input.insertItem(slot, stack, simulate) : stack;
        }
        @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
            if (!accessible(slot)) return ItemStack.EMPTY;
            ItemStack extracted = slot < outputOffset() ? input.extractItem(slot, amount, simulate)
                    : getOutputInventory().extract(slot - outputOffset(), amount, simulate);
            if (!simulate && !extracted.isEmpty()) setChanged();
            return extracted;
        }
        @Override public int getSlotLimit(int slot) {
            if (slot < 0 || slot >= getSlots()) return 0;
            return slot < outputOffset() ? input.getSlotLimit(slot) : Integer.MAX_VALUE;
        }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return accessible(slot) && slot < outputOffset() && input.isItemValid(slot, stack);
        }
    }

}
