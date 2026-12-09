package com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import net.minecraftforge.fml.ModList;

public final class FTBTeamsHubAccess {
    private static final String API = "dev.ftb.mods.ftbteams.api.";

    private FTBTeamsHubAccess() {
    }

    public static boolean canAccess(UUID player, UUID owner) {
        if (player == null || owner == null) return false;
        if (owner.equals(player)) return true;
        if (!ModList.get().isLoaded("ftbteams")) return false;
        return Bridge.METHODS != null && Bridge.METHODS.isTeamMember(player, owner);
    }

    private static final class Bridge {
        private static final Methods METHODS = Methods.load();
    }

    private record Methods(Method api, Method isLoaded, Method manager, Method teamOf,
                           Method teamId, Method rank, Method isMember) {
        static Methods load() {
            try {
                Class<?> root = Class.forName(API + "FTBTeamsAPI");
                Class<?> access = Class.forName(API + "FTBTeamsAPI$API");
                Class<?> teamManager = Class.forName(API + "TeamManager");
                Class<?> team = Class.forName(API + "Team");
                Class<?> teamRank = Class.forName(API + "TeamRank");
                return new Methods(root.getMethod("api"), access.getMethod("isManagerLoaded"),
                        access.getMethod("getManager"), teamManager.getMethod("getTeamForPlayerID", UUID.class),
                        team.getMethod("getId"), team.getMethod("getRankForPlayer", UUID.class),
                        teamRank.getMethod("isMemberOrBetter"));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                return null;
            }
        }

        boolean isTeamMember(UUID player, UUID owner) {
            try {
                Object service = api.invoke(null);
                if (service == null || !Boolean.TRUE.equals(isLoaded.invoke(service))) return false;
                Object teamManager = manager.invoke(service);
                Optional<?> ownerTeam = (Optional<?>) teamOf.invoke(teamManager, owner);
                Optional<?> playerTeam = (Optional<?>) teamOf.invoke(teamManager, player);
                if (ownerTeam.isEmpty() || playerTeam.isEmpty()) return false;
                Object shared = ownerTeam.get();
                return teamId.invoke(shared).equals(teamId.invoke(playerTeam.get()))
                        && Boolean.TRUE.equals(isMember.invoke(rank.invoke(shared, owner)))
                        && Boolean.TRUE.equals(isMember.invoke(rank.invoke(shared, player)));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                return false;
            }
        }
    }
}
