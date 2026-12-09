package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.junit.jupiter.api.Test;

class BiologicalHubUiAccessTest {
    private static final UUID OWNER = UUID.fromString("cd366942-727b-4a93-b763-c3cf9ac7076f");
    private static final UUID OTHER = UUID.fromString("4b5fdd4c-566e-4fd5-aab7-b6ec88ed3803");
    private static final BooleanSupplier NO_TEAM_ACCESS = () -> false;

    @Test
    void ownerAccessDoesNotRequireTheActiveProductionClaimOrTeamApi() {
        TestHub hub = new TestHub();
        hub.setOwner(OWNER);
        int activeChecks = hub.activeChecks;

        assertTrue(hub.canUse(OWNER, () -> {
            throw new AssertionError("Owner access consulted the optional team API");
        }));
        assertEquals(activeChecks, hub.activeChecks);
        assertFalse(hub.isActiveHub());
        assertNull(hub.getOutputHandler());
    }

    @Test
    void teamAccessIsReevaluatedForEachRequestWithoutAnActiveProductionClaim() {
        TestHub hub = new TestHub();
        hub.setOwner(OWNER);
        AtomicInteger accessChecks = new AtomicInteger();
        BooleanSupplier teamMembership = () -> accessChecks.incrementAndGet() == 1;
        int activeChecks = hub.activeChecks;

        assertTrue(hub.canUse(OTHER, teamMembership));
        assertFalse(hub.canUse(OTHER, teamMembership));
        assertEquals(2, accessChecks.get());
        assertEquals(activeChecks, hub.activeChecks);
        assertEquals(OWNER, hub.ownerUuid());
    }

    @Test
    void unrelatedPlayersAndOwnerlessHubsRemainInaccessible() {
        TestHub hub = new TestHub();

        assertFalse(hub.canUse(OWNER, () -> true));
        hub.setOwner(OWNER);
        assertFalse(hub.canUse(OTHER, NO_TEAM_ACCESS));
        assertFalse(hub.canUse((UUID) null, () -> true));
        assertEquals(OWNER, hub.ownerUuid());
    }

    @Test
    void releasedHubCannotBeReopenedOrReclaimedByItsOwnerOrTeam() {
        TestHub hub = new TestHub();
        hub.setOwner(OWNER);
        hub.releaseOwnership();

        assertFalse(hub.canUse(OWNER, () -> true));
        assertFalse(hub.canUse(OTHER, () -> true));
        hub.clearRemoved();
        assertFalse(hub.canUse(OWNER, NO_TEAM_ACCESS));
        assertNull(hub.getOutputHandler());
    }

    @Test
    void removedInstanceRejectsAccessUntilClearRemovedRestoresItsLifecycle() {
        TestHub hub = new TestHub();
        hub.setOwner(OWNER);
        hub.setRemoved();

        assertFalse(hub.canUse(OWNER, NO_TEAM_ACCESS));
        assertFalse(hub.canUse(OTHER, () -> true));
        hub.clearRemoved();
        assertTrue(hub.canUse(OWNER, NO_TEAM_ACCESS));
        assertFalse(hub.isActiveHub());
    }

    @Test
    void publicPlayerEntryRejectsNullPlayers() {
        TestHub hub = new TestHub();
        hub.setOwner(OWNER);

        assertFalse(hub.canUse((net.minecraft.world.entity.player.Player) null));
    }

    @Test
    void adjacentInventoryPermissionRequiresAnOwnerAndCurrentTeamMembership() {
        assertTrue(BiologicalHubBlockEntity.sameOwnerOrTeam(OWNER, OWNER, () -> {
            throw new AssertionError("Same owner consulted the optional team API");
        }));
        AtomicInteger checks = new AtomicInteger();
        BooleanSupplier membership = () -> checks.incrementAndGet() == 1;
        assertTrue(BiologicalHubBlockEntity.sameOwnerOrTeam(OWNER, OTHER, membership));
        assertFalse(BiologicalHubBlockEntity.sameOwnerOrTeam(OWNER, OTHER, membership));
        assertEquals(2, checks.get());
        assertFalse(BiologicalHubBlockEntity.sameOwnerOrTeam(OWNER, OTHER, NO_TEAM_ACCESS));
        assertFalse(BiologicalHubBlockEntity.sameOwnerOrTeam(null, OWNER, () -> true));
        assertFalse(BiologicalHubBlockEntity.sameOwnerOrTeam(OWNER, null, () -> true));
    }

    private static final class TestHub extends BiologicalHubBlockEntity {
        private int activeChecks;

        private TestHub() {
            super(BlockEntityType.CHEST, BlockPos.ZERO, Blocks.CHEST.defaultBlockState(),
                    "biological_catch_hub");
        }

        @Override
        public boolean isActiveHub() {
            activeChecks++;
            return super.isActiveHub();
        }

        @Override
        public void tick() {
        }
    }
}
