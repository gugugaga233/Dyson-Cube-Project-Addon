package com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams;

import java.util.UUID;

public final class FTBTeamsAccessPolicy {
    private FTBTeamsAccessPolicy() {
    }

    public static boolean allows(UUID owner, UUID player, boolean sameTeam,
                                 boolean ownerIsMember, boolean playerIsMember) {
        if (owner == null || player == null) return false;
        return owner.equals(player) || sameTeam && ownerIsMember && playerIsMember;
    }
}
