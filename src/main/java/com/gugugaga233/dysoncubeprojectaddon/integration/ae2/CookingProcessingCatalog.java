package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEItemKey;
import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.planning.CraftingQuantity;
import com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity.OreProcessingHubBlockEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

final class CookingProcessingCatalog {
    private CookingProcessingCatalog() {
    }

    static List<Choice> find(ServerLevel level, IGrid grid, Player player,
                             AEItemKey output, CraftingQuantity operations) {
        if (level == null || grid == null || player == null || output == null || operations == null
                || !BatchItemIdentity.isSupportedOutput(output)) return List.of();
        var machines = new LinkedHashSet<OreProcessingHubBlockEntity>();
        for (var node : grid.getNodes()) {
            if (!node.isActive() || !node.isOnline() || node.getGrid() != grid
                    || !(node.getOwner() instanceof OreProcessingHubBlockEntity machine)
                    || machine.isRemoved()) continue;
            machines.add(machine);
        }
        List<Choice> result = new ArrayList<>();
        var patterns = grid.getCraftingService().getCraftingFor(output);
        for (OreProcessingHubBlockEntity machine : machines) {
            for (IPatternDetails pattern : patterns) {
                var quote = CookingProcessingMachineAdapter.quote(machine, player, pattern, operations);
                if (quote == null) continue;
                result.add(new Choice(UUID.randomUUID(), machine, pattern, quote));
            }
        }
        result.sort(Comparator.comparing((Choice choice) -> choice.machine().getLevel().dimension().location())
                .thenComparingLong(choice -> choice.machine().getBlockPos().asLong())
                .thenComparing(choice -> choice.quote().recipe().recipeId())
                .thenComparing(choice -> BatchItemIdentity.token(choice.quote().recipe().input()).toString()));
        return List.copyOf(result);
    }

    record Choice(UUID id, OreProcessingHubBlockEntity machine, IPatternDetails pattern,
                  CookingProcessingMachineAdapter.Quote quote) {
    }
}
