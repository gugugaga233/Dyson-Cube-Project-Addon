package com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

public final class FTBTeamsHubAccess {
    private static final String API_CLASS = "dev.ftb.mods.ftbteams.api.FTBTeamsAPI";
    private static final String API_INTERFACE = "dev.ftb.mods.ftbteams.api.FTBTeamsAPI$API";
    private static final String TEAM_MANAGER_INTERFACE = "dev.ftb.mods.ftbteams.api.TeamManager";
    private static final String TEAM_INTERFACE = "dev.ftb.mods.ftbteams.api.Team";
    private static final String TEAM_RANK_CLASS = "dev.ftb.mods.ftbteams.api.TeamRank";

    private FTBTeamsHubAccess() {
    }

    public static boolean canAccess(Player player, UUID owner) {
        if (player == null || owner == null) return false;
        UUID playerId = player.getUUID();
        if (owner.equals(playerId)) return true;
        if (!(player instanceof ServerPlayer serverPlayer) || !ModList.get().isLoaded("ftbteams")) return false;

        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            Class<?> apiInterface = Class.forName(API_INTERFACE);
            Class<?> managerInterface = Class.forName(TEAM_MANAGER_INTERFACE);
            Class<?> teamInterface = Class.forName(TEAM_INTERFACE);
            Class<?> rankType = Class.forName(TEAM_RANK_CLASS);
            Object api = apiClass.getMethod("api").invoke(null);
            if (api == null || !(boolean) apiInterface.getMethod("isManagerLoaded").invoke(api)) return false;
            Object manager = apiInterface.getMethod("getManager").invoke(api);
            Optional<?> ownerTeam = (Optional<?>) managerInterface
                    .getMethod("getTeamForPlayerID", UUID.class).invoke(manager, owner);
            Optional<?> playerTeam = (Optional<?>) managerInterface
                    .getMethod("getTeamForPlayer", ServerPlayer.class).invoke(manager, serverPlayer);
            if (ownerTeam.isEmpty() || playerTeam.isEmpty()) return false;

            Object team = ownerTeam.get();
            Object ownerRank = teamInterface.getMethod("getRankForPlayer", UUID.class).invoke(team, owner);
            Object playerRank = teamInterface.getMethod("getRankForPlayer", UUID.class).invoke(team, playerId);
            return FTBTeamsAccessPolicy.allows(owner, playerId,
                    teamInterface.getMethod("getId").invoke(team).equals(
                            teamInterface.getMethod("getId").invoke(playerTeam.get())),
                    isMemberOrBetter(rankType, ownerRank), isMemberOrBetter(rankType, playerRank));
        } catch (LinkageError | RuntimeException exception) {
            return false;
        } catch (ReflectiveOperationException exception) {
            return false;
        }
    }

    private static boolean isMemberOrBetter(Class<?> rankType, Object rank) throws ReflectiveOperationException {
        return rank != null && rankType.isInstance(rank)
                && (boolean) rankType.getMethod("isMemberOrBetter").invoke(rank);
    }
}
