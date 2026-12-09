package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.CosmicMiningHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingEnergyReservations.Phase;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputInventory;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.Action;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingInputTransactions.State;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.mining.OreProcessingParallelQuota;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Order;
import com.gugugaga233.dysoncubeprojectaddon.world.OreProcessingOrderJournal.Stage;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class DysonCookingProcessingOrders {
    private static final int MAX_OUTPUT_TRANSFERS = 32;

    private DysonCookingProcessingOrders() {
    }

    public static Result submit(ServerLevel level, IGrid grid, IActionSource actionSource,
                                OreProcessingOrderJournal journal, Player player, UUID terminal,
                                CookingProcessingMachineAdapter.Quote quote, IPatternDetails pattern) {
        if (level == null || grid == null || actionSource == null || journal == null || player == null
                || player.level() != level || terminal == null || quote == null || pattern == null
                || !onGrid(quote.machine(), grid) || !visible(grid, pattern, quote.recipe().output())
                || !grid.getEnergyService().isNetworkPowered()
                || !quote.isReadyAndCurrent(quote.machine(), player, pattern)) return Result.rejected("stale");
        var machine = quote.machine();
        var source = quote.state().source();
        UUID inputIdentity = quote.state().inventory().processingInputIdentity();
        UUID account = quote.state().parallelAccount();
        UUID hubAccount = source.localProcessingEnergyAccountId();
        if (inputIdentity == null || account == null || hubAccount == null) return Result.rejected("source");
        UUID id = UUID.randomUUID();
        Order prepared = new Order(id, player.getUUID(), terminal,
                machine.getLevel().dimension().location(), machine.getBlockPos().asLong(), account,
                source.getLevel().dimension().location(), source.getBlockPos().asLong(), inputIdentity,
                quote.recipe().recipeId(), BatchItemIdentity.token(quote.recipe().input()),
                BatchItemIdentity.token(quote.recipe().output()), quote.inputAmount(), quote.inputAmount(),
                quote.energyRequiredFe(), quote.outputAmount(), quote.outputAmount(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Stage.PREPARED, 0L,
                null, false, false, false, hubAccount);
        try {
            journal.prepare(prepared);
        } catch (RuntimeException unavailable) {
            Order current = journal.get(id);
            return current == null ? Result.rejected("busy") : result(current);
        }
        return resume(level, grid, actionSource, journal, player, terminal, id);
    }

    public static Result resume(ServerLevel level, IGrid grid, IActionSource source,
                                OreProcessingOrderJournal journal, Player player, UUID terminal, UUID id) {
        if (!authorized(level, grid, source, journal, player, terminal, id)) return Result.rejected("invalid");
        Order order = journal.get(id);
        if (order != null) releaseConfirmed(level, grid, journal, order);
        order = journal.get(id);
        if (!order.stage().pending() || order.stage() == Stage.NEEDS_REVIEW) return result(order);
        try {
            if (order.stage() == Stage.PREPARED) {
                journal.transition(id, Stage.ACQUIRING);
                order = journal.get(id);
            }
            if (order.stage() == Stage.ACQUIRING) {
                if (!acquire(level, grid, journal, player, order)) return result(journal.get(id));
                order = journal.get(id);
            }
            if (order.stage() == Stage.COMMITTING || order.stage() == Stage.REFUNDING) {
                if (!settle(level, grid, journal, order)) return result(journal.get(id));
                order = journal.get(id);
            }
            if (order.stage() == Stage.OUTPUT_PENDING) return deliver(grid, source, journal, id);
            return result(order);
        } catch (RuntimeException interrupted) {
            Order current = journal.get(id);
            if (current != null && current.inFlight() != null
                    && !current.inFlight().exact() && !current.inFlight().settled()) {
                journal.markNeedsReview(id);
            }
            return result(journal.get(id));
        } finally {
            grid.getStorageService().invalidateCache();
        }
    }

    public static Result cancel(ServerLevel level, IGrid grid, IActionSource source,
                                OreProcessingOrderJournal journal, Player player, UUID terminal, UUID id) {
        if (!authorized(level, grid, source, journal, player, terminal, id)) return Result.rejected("invalid");
        Order order = journal.get(id);
        if (order.stage() == Stage.PREPARED || order.stage() == Stage.ACQUIRING) {
            journal.transition(id, Stage.REFUNDING);
        }
        return resume(level, grid, source, journal, player, terminal, id);
    }

    static boolean onGrid(OreProcessingHubBlockEntity machine, IGrid grid) {
        if (machine == null || grid == null || machine.isRemoved()) return false;
        for (var node : grid.getNodes()) {
            if (node.isActive() && node.isOnline() && node.getGrid() == grid
                    && node.getOwner() == machine) return true;
        }
        return false;
    }

    private static boolean visible(IGrid grid, IPatternDetails pattern, AEItemKey output) {
        return grid.getCraftingService().getCraftingFor(output).stream()
                .anyMatch(current -> current == pattern || current.getClass() == pattern.getClass()
                        && current.getDefinition().equals(pattern.getDefinition()));
    }

    private static boolean acquire(ServerLevel level, IGrid grid, OreProcessingOrderJournal journal,
                                    Player player, Order order) {
        OreProcessingHubBlockEntity machine = machine(level, order);
        CosmicMiningHubBlockEntity hub = hub(level, order);
        if (machine == null || hub == null || !onGrid(machine, grid)
                || !grid.getEnergyService().isNetworkPowered()) return false;
        if (!currentTerms(grid, player, machine, hub, order)) {
            journal.transition(order.id(), Stage.REFUNDING);
            return true;
        }
        AEItemKey input = BatchItemIdentity.resolve(order.input());
        OreProcessingInputInventory inventory = input(machine, hub, order);
        if (inventory == null || input == null) return false;
        journal.protectSources(order.id());
        if (!machine.retainCookingInput(order.parallelAccount(), order.inputIdentity(), order.inputTransaction(), hub, true)
                || !hub.retainProcessingEnergyReservation(order.energyReservation(), true)
                || !machine.retainCookingParallel(order.parallelAccount(), order.parallelReservation(), true)) {
            journal.transition(order.id(), Stage.REFUNDING);
            return true;
        }
        var inputReceipt = inventory.processingInputReceipt(order.inputTransaction());
        if (inputReceipt != null && (!inputReceipt.input().equals(order.input())
                || !inputReceipt.amount().equals(order.inputAmount()) || inputReceipt.state() != State.DEBITED)) {
            journal.markNeedsReview(order.id());
            return false;
        }
        if (!machine.reserveCookingParallel(order.parallelAccount(), order.parallelReservation(),
                player, input.getItem(), order.recipe(), order.operations().toFluxValue())) {
            journal.transition(order.id(), Stage.REFUNDING);
            return true;
        }
        if (!hub.prepareOreProcessingEnergy(order.energyReservation(), order.energyAmount().toFluxValue())) {
            journal.transition(order.id(), Stage.REFUNDING);
            return true;
        }
        var reserved = hub.applyOreProcessingEnergyReservation(order.energyReservation(), Action.DEBIT);
        if (reserved.phase() == Phase.REFUNDING || reserved.phase() == Phase.REFUNDED) {
            journal.transition(order.id(), Stage.REFUNDING);
            return true;
        }
        if (!reserved.reserved()) return false;
        if (!machine.applyCookingInput(order.parallelAccount(), order.inputIdentity(),
                order.inputTransaction(), hub, order.input(), order.inputAmount().toFluxValue(), Action.DEBIT)) {
            journal.transition(order.id(), Stage.REFUNDING);
            return true;
        }
        journal.transition(order.id(), Stage.COMMITTING);
        return true;
    }

    private static boolean currentTerms(IGrid grid, Player player, OreProcessingHubBlockEntity machine,
                                         CosmicMiningHubBlockEntity hub, Order order) {
        AEItemKey input = BatchItemIdentity.resolve(order.input());
        AEItemKey output = BatchItemIdentity.resolve(order.output());
        if (!BatchItemIdentity.isSupportedOutput(input) || !BatchItemIdentity.isSupportedOutput(output)) return false;
        var state = machine.previewCookingBatch(player, input.getItem(), order.recipe());
        if (state == null || state.source() != hub || !order.recipe().equals(state.recipe().id())
                || !order.inputIdentity().equals(state.inventory().processingInputIdentity())
                || !order.energyAmount().equals(CraftingQuantity.from(
                state.terms().energyCost(order.inputAmount().toFluxValue())))
                || !order.outputAmount().equals(CraftingQuantity.from(state.terms().outputAmount(
                order.inputAmount().toFluxValue(), state.output().getCount())))) return false;
        return grid.getCraftingService().getCraftingFor(output).stream().anyMatch(pattern -> {
            var verified = CookingProcessingPatternAdmission.verify(pattern,
                    (ServerLevel) machine.getLevel(), order.recipe());
            return verified != null && verified.input().equals(input) && verified.output().equals(output);
        });
    }

    private static boolean settle(ServerLevel level, IGrid grid, OreProcessingOrderJournal journal, Order initial) {
        boolean refund = initial.stage() == Stage.REFUNDING;
        Action action = refund ? Action.REFUND : Action.COMPLETE;
        Order order = initial;
        OreProcessingHubBlockEntity machine = machine(level, order);
        CosmicMiningHubBlockEntity hub = hub(level, order);
        journal.protectSources(order.id());
        if (!order.inputSettled()) {
            var inventory = input(machine, hub, order);
            if (inventory == null) return false;
            var receipt = inventory.processingInputReceipt(order.inputTransaction());
            if (receipt != null) {
                if (!receipt.input().equals(order.input()) || !receipt.amount().equals(order.inputAmount())
                        || machine == null || !machine.retainCookingInput(order.parallelAccount(), order.inputIdentity(),
                        order.inputTransaction(), hub, true) || !machine.applyCookingInput(order.parallelAccount(),
                        order.inputIdentity(), order.inputTransaction(), hub, order.input(),
                        order.inputAmount().toFluxValue(), action)) return false;
            } else if (!refund) return false;
            journal.confirmSettlement(order.id(), "input");
            order = journal.get(order.id());
            releaseConfirmed(level, grid, journal, order);
        }
        if (!order.energySettled()) {
            if (hub == null) return false;
            var reservation = hub.processingEnergyReservation(order.energyReservation());
            if (reservation != null) {
                if (!reservation.amount().equals(order.energyAmount())) return false;
                if (!hub.retainProcessingEnergyReservation(order.energyReservation(), true)) return false;
                var settlement = hub.applyOreProcessingEnergyReservation(order.energyReservation(), action);
                if (settlement.blocked() != com.gugugaga233.dysoncubeprojectaddon.overhaul.mining
                        .OreProcessingEnergyReservations.Blocked.NONE
                        || settlement.phase() != (refund ? Phase.REFUNDED : Phase.COMPLETED)) return false;
            } else if (!refund) return false;
            journal.confirmSettlement(order.id(), "energy");
            order = journal.get(order.id());
            releaseConfirmed(level, grid, journal, order);
        }
        if (!order.parallelSettled()) {
            if (machine == null) return false;
            var receipt = machine.cookingParallelReceipt(order.parallelAccount(), order.parallelReservation());
            if (receipt != null) {
                if (!receipt.amount().equals(order.operations())
                        || !machine.retainCookingParallel(order.parallelAccount(), order.parallelReservation(), true)
                        || (refund ? !machine.refundCookingParallel(order.parallelAccount(), order.parallelReservation())
                        : !machine.completeCookingParallel(order.parallelAccount(), order.parallelReservation(),
                                order.input(), order.energyAmount().toFluxValue()))) return false;
            } else if (!refund) return false;
            journal.confirmSettlement(order.id(), "parallel");
            releaseConfirmed(level, grid, journal, journal.get(order.id()));
        }
        journal.transition(order.id(), refund ? Stage.REFUNDED : Stage.OUTPUT_PENDING);
        return true;
    }

    static Result deliver(IGrid grid, IActionSource source, OreProcessingOrderJournal journal, UUID id) {
        Order order = journal.get(id);
        if (order == null || order.stage() != Stage.OUTPUT_PENDING
                || !grid.getEnergyService().isNetworkPowered()) return result(order);
        AEItemKey key = BatchItemIdentity.resolve(order.output());
        if (!BatchItemIdentity.isSupportedOutput(key)) return result(order);
        if (order.inFlight() != null && !recoverOutput(grid, source, journal, order, key)) {
            return result(journal.get(id));
        }
        order = journal.get(id);
        if (order.stage() != Stage.OUTPUT_PENDING) return result(order);
        var targets = DysonProcessingNetworkOutput.targets(grid, source, key, order.remainingOutput());
        int transfers = 0;
        for (var target : targets) {
            order = journal.get(id);
            if (order.stage() != Stage.OUTPUT_PENDING || order.inFlight() != null
                    || transfers++ >= MAX_OUTPUT_TRANSFERS) break;
            var protection = journal.protection(id);
            if (protection != null && protection.output() != null) break;
            CraftingQuantity amount = order.remainingOutput().min(target.amount());
            if (amount.isZero()) break;
            journal.startOutput(id, target.locator(), order.output(), amount, target.inventory() != null);
            order = journal.get(id);
            CraftingQuantity accepted;
            if (target.inventory() != null) {
                accepted = DysonProcessingNetworkOutput.applyExact(target, order.inFlight().id(),
                        key, amount, source, false) ? amount : CraftingQuantity.zero();
            } else {
                accepted = DysonProcessingNetworkOutput.applyOrdinary(grid,
                        new DysonProcessingNetworkOutput.Target("", target.mount(), amount, null), key, source);
            }
            journal.settleOutput(id, accepted);
            if (!recoverOutput(grid, source, journal, journal.get(id), key)) break;
        }
        return result(journal.get(id));
    }

    private static boolean recoverOutput(IGrid grid, IActionSource source, OreProcessingOrderJournal journal,
                                           Order order, AEItemKey key) {
        var transfer = order.inFlight();
        if (transfer == null) return true;
        if (!transfer.exact()) {
            if (!transfer.settled()) {
                journal.markNeedsReview(order.id());
                return false;
            }
            journal.acknowledgeOutput(order.id(), transfer.id());
            return true;
        }
        var target = DysonProcessingNetworkOutput.exactTarget(grid, transfer.locator(), transfer.amount());
        if (target == null) return false;
        if (!transfer.settled()) {
            if (!DysonProcessingNetworkOutput.applyExact(target, transfer.id(), key,
                    transfer.amount(), source, false)) return false;
            journal.settleOutput(order.id(), transfer.amount());
            transfer = journal.get(order.id()).inFlight();
        }
        if (!transfer.accepted().isZero() && !DysonProcessingNetworkOutput.applyExact(
                target, transfer.id(), key, transfer.amount(), source, true)) return false;
        journal.acknowledgeOutput(order.id(), transfer.id());
        if (DysonProcessingNetworkOutput.releaseExact(target, transfer.id())) {
            journal.releaseProtection(order.id(), "output");
        }
        return true;
    }

    static void releaseConfirmed(ServerLevel level, IGrid grid, OreProcessingOrderJournal journal,
                                 UUID owner, UUID terminal) {
        for (Order order : journal.protectedOrders(owner, terminal)) releaseConfirmed(level, grid, journal, order);
    }

    private static void releaseConfirmed(ServerLevel level, IGrid grid, OreProcessingOrderJournal journal, Order order) {
        var protection = journal.protection(order.id());
        if (protection == null) return;
        if (!(protection.input() && order.inputSettled() || protection.energy() && order.energySettled()
                || protection.parallel() && order.parallelSettled()
                || protection.output() != null && order.inFlight() == null)) return;
        OreProcessingHubBlockEntity machine = machine(level, order);
        CosmicMiningHubBlockEntity hub = hub(level, order);
        if (protection.input() && order.inputSettled() && machine != null) {
            release(journal, order.id(), "input", () -> machine.retainCookingInput(order.parallelAccount(),
                    order.inputIdentity(), order.inputTransaction(), hub, false));
        }
        if (protection.energy() && order.energySettled() && hub != null) {
            release(journal, order.id(), "energy", () -> hub.retainProcessingEnergyReservation(order.energyReservation(), false));
        }
        if (protection.parallel() && order.parallelSettled() && machine != null) {
            release(journal, order.id(), "parallel", () -> machine.retainCookingParallel(
                    order.parallelAccount(), order.parallelReservation(), false));
        }
        if (protection.output() != null && order.inFlight() == null) {
            var transfer = protection.output();
            var target = DysonProcessingNetworkOutput.exactTarget(grid, transfer.locator(), transfer.amount());
            if (target != null) release(journal, order.id(), "output",
                    () -> DysonProcessingNetworkOutput.releaseExact(target, transfer.id()));
        }
    }

    private static void release(OreProcessingOrderJournal journal, UUID id, String account,
                                 java.util.function.BooleanSupplier action) {
        try {
            if (action.getAsBoolean()) journal.releaseProtection(id, account);
        } catch (RuntimeException interrupted) {
        }
    }

    private static OreProcessingInputInventory input(OreProcessingHubBlockEntity machine,
                                                      CosmicMiningHubBlockEntity hub, Order order) {
        return machine == null ? null : machine.cookingInputInventory(
                order.parallelAccount(), order.inputIdentity(), hub);
    }

    private static OreProcessingHubBlockEntity machine(ServerLevel level, Order order) {
        BlockEntity entity = loaded(level, order.machineDimension(), order.machinePosition());
        return entity instanceof OreProcessingHubBlockEntity machine
                && order.parallelAccount().equals(machine.cookingParallelAccountId()) ? machine : null;
    }

    private static CosmicMiningHubBlockEntity hub(ServerLevel level, Order order) {
        BlockEntity entity = loaded(level, order.hubDimension(), order.hubPosition());
        return entity instanceof CosmicMiningHubBlockEntity hub
                && order.hubAccount().equals(hub.localProcessingEnergyAccountId()) ? hub : null;
    }

    private static BlockEntity loaded(ServerLevel level, ResourceLocation dimension, long position) {
        ServerLevel target = level.getServer().getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        BlockPos blockPos = BlockPos.of(position);
        return target != null && target.hasChunkAt(blockPos) ? target.getBlockEntity(blockPos) : null;
    }

    private static boolean authorized(ServerLevel level, IGrid grid, IActionSource source,
                                        OreProcessingOrderJournal journal, Player player, UUID terminal, UUID id) {
        if (level == null || grid == null || source == null || journal == null || player == null
                || player.level() != level || terminal == null || id == null) return false;
        Order order = journal.get(id);
        return order != null && order.owner().equals(player.getUUID()) && order.terminal().equals(terminal);
    }

    private static Result result(Order order) {
        if (order == null) return Result.rejected("invalid");
        String status = switch (order.stage()) {
            case DELIVERED -> "delivered";
            case REFUNDED -> "refunded";
            case NEEDS_REVIEW -> "review";
            case MANUALLY_RESOLVED -> "review_resolved";
            case REFUNDING -> "refund_pending";
            case OUTPUT_PENDING -> "output_pending";
            default -> "pending";
        };
        return new Result(status, order.id());
    }

    public record Result(String status, UUID id) {
        static Result rejected(String status) { return new Result(status, null); }
    }
}
