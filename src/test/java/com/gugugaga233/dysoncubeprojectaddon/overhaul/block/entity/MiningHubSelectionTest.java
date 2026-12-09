package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class MiningHubSelectionTest {
    private static final UUID FIRST_OWNER = UUID.fromString("1b42baf7-cab8-4ff9-83ee-5c6a260667dd");
    private static final UUID SECOND_OWNER = UUID.fromString("7dd72881-46b4-4d49-a759-cd87fb659b91");

    @Test
    void legacyOwnerIsInferredOnlyFromOneActiveHub() {
        HubCandidate hub = new HubCandidate(FIRST_OWNER, true);

        assertSame(hub, select(List.of(hub), null));
    }

    @Test
    void legacyOwnerDoesNotSelectTheFirstOfSeveralPlayers() {
        HubCandidate first = new HubCandidate(FIRST_OWNER, true);
        HubCandidate second = new HubCandidate(SECOND_OWNER, true);

        assertNull(select(List.of(first, second), null));
    }

    @Test
    void explicitOwnerSelectsOnlyTheirUniqueActiveHub() {
        HubCandidate other = new HubCandidate(SECOND_OWNER, true);
        HubCandidate owned = new HubCandidate(FIRST_OWNER, true);

        assertSame(owned, select(List.of(other, owned), FIRST_OWNER));
    }

    @Test
    void duplicateReferencesDoNotCreateFalseAmbiguity() {
        HubCandidate hub = new HubCandidate(FIRST_OWNER, true);

        assertSame(hub, select(List.of(hub, hub), null));
    }

    @Test
    void portWithoutOwnerSelectsOneActiveHubRegardlessOfOwner() {
        HubCandidate hub = new HubCandidate(FIRST_OWNER, true);

        assertSame(hub, selectPortTarget(List.of(hub), null));
    }

    @Test
    void portWithoutOwnerCanRecoverOneLegacyOwnerlessHub() {
        HubCandidate legacy = new HubCandidate(null, true);

        assertSame(legacy, selectPortTarget(List.of(legacy), null));
    }

    @Test
    void portWithoutOwnerRejectsHubsFromMultiplePlayers() {
        HubCandidate first = new HubCandidate(FIRST_OWNER, true);
        HubCandidate second = new HubCandidate(SECOND_OWNER, true);

        assertNull(selectPortTarget(List.of(first, second), null));
    }

    @Test
    void portWithoutOwnerRejectsInactiveHub() {
        HubCandidate inactive = new HubCandidate(FIRST_OWNER, false);

        assertNull(selectPortTarget(List.of(inactive), null));
    }

    @Test
    void inactiveOrOwnerlessCandidatesCannotBeClaimedByProximity() {
        HubCandidate inactive = new HubCandidate(FIRST_OWNER, false);
        HubCandidate ownerless = new HubCandidate(null, true);

        assertNull(select(List.of(inactive, ownerless), FIRST_OWNER));
    }

    @Test
    void knownOwnerCanRecoverOneLegacyOwnerlessHub() {
        HubCandidate legacy = new HubCandidate(null, true);

        assertSame(legacy, MiningHubSelection.uniqueOrLegacyOwnerless(List.of(legacy), FIRST_OWNER,
                HubCandidate::active, HubCandidate::ownerUuid));
    }

    @Test
    void knownOwnerCanClaimLegacyHubBeforeOwnershipRecordIsActive() {
        HubCandidate legacy = new HubCandidate(null, false);

        assertSame(legacy, MiningHubSelection.uniqueOrLegacyOwnerless(List.of(legacy), FIRST_OWNER,
                HubCandidate::active, HubCandidate::ownerUuid));
    }

    @Test
    void knownOwnerCannotRecoverAmbiguousLegacyHubs() {
        HubCandidate first = new HubCandidate(null, true);
        HubCandidate second = new HubCandidate(null, true);

        assertNull(MiningHubSelection.uniqueOrLegacyOwnerless(List.of(first, second), FIRST_OWNER,
                HubCandidate::active, HubCandidate::ownerUuid));
    }

    @Test
    void adjacentSourceLookupNeverQueriesAnUnloadedPosition() {
        BlockPos center = BlockPos.ZERO;
        BlockPos loadedPosition = center.relative(Direction.EAST);
        HubCandidate expected = new HubCandidate(FIRST_OWNER, true, false);
        List<BlockPos> queried = new ArrayList<>();

        HubCandidate selected = MiningHubSelection.firstAdjacent(center,
                loadedPosition::equals, pos -> {
                    queried.add(pos);
                    return expected;
                }, HubCandidate::active);

        assertSame(expected, selected);
        assertEquals(List.of(loadedPosition), queried);
    }

    @Test
    void adjacentSourceLookupSkipsForeignAndInactiveHubsBeforeSelectingTeammate() {
        BlockPos center = BlockPos.ZERO;
        Map<BlockPos, HubCandidate> candidates = new HashMap<>();
        for (Direction direction : Direction.values()) {
            candidates.put(center.relative(direction), new HubCandidate(SECOND_OWNER, true, false));
        }
        candidates.put(center.relative(Direction.UP), new HubCandidate(FIRST_OWNER, false, false));
        HubCandidate teammate = new HubCandidate(SECOND_OWNER, true, true);
        candidates.put(center.relative(Direction.SOUTH), teammate);

        HubCandidate selected = MiningHubSelection.firstAdjacent(center, ignored -> true,
                candidates::get, source -> BiologicalHubBlockEntity.sameOwnerOrTeam(
                        FIRST_OWNER, source.ownerUuid(), () -> source.sameTeam()) && source.active());

        assertSame(teammate, selected);
    }

    private static HubCandidate select(List<HubCandidate> candidates, UUID ownerUuid) {
        return MiningHubSelection.unique(candidates, ownerUuid,
                HubCandidate::active, HubCandidate::ownerUuid);
    }

    private static HubCandidate selectPortTarget(List<HubCandidate> candidates, UUID ownerUuid) {
        return MiningHubSelection.uniqueOrLegacyOwnerless(candidates, ownerUuid,
                HubCandidate::active, HubCandidate::ownerUuid);
    }

    private record HubCandidate(UUID ownerUuid, boolean active, boolean sameTeam) {
        private HubCandidate(UUID ownerUuid, boolean active) {
            this(ownerUuid, active, false);
        }
    }
}
