package com.gugugaga233.dysoncubeprojectaddon.integration.ftbteams;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class FTBTeamsAccessPolicyTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID MEMBER = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    void ownerAlwaysHasAccess() {
        assertTrue(FTBTeamsAccessPolicy.allows(OWNER, OWNER, false, false, false));
    }

    @Test
    void joinedPartyMembersHaveAccess() {
        assertTrue(FTBTeamsAccessPolicy.allows(OWNER, MEMBER, true, true, true));
    }

    @Test
    void nonMembersAndOtherTeamsAreDenied() {
        assertFalse(FTBTeamsAccessPolicy.allows(OWNER, MEMBER, false, true, true));
        assertFalse(FTBTeamsAccessPolicy.allows(OWNER, MEMBER, true, true, false));
        assertFalse(FTBTeamsAccessPolicy.allows(OWNER, MEMBER, true, false, true));
    }

    @Test
    void missingIdentityIsDenied() {
        assertFalse(FTBTeamsAccessPolicy.allows(null, MEMBER, true, true, true));
        assertFalse(FTBTeamsAccessPolicy.allows(OWNER, null, true, true, true));
    }
}
