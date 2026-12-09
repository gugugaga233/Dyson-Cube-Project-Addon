package com.gugugaga233.dysoncubeprojectaddon.overhaul.block;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import org.junit.jupiter.api.Test;

class BiologicalHubInteractionTest {
    @Test
    void clientPredictionDoesNotLookUpOrChangeServerHubState() {
        BooleanSupplier unexpectedInteraction = () -> {
            throw new AssertionError("Client prediction executed a server interaction");
        };

        assertEquals(InteractionResult.SUCCESS,
                BiologicalHubInteraction.useWithoutItem(true, unexpectedInteraction));
        assertEquals(ItemInteractionResult.SUCCESS,
                BiologicalHubInteraction.useItemOn(true, unexpectedInteraction));
    }

    @Test
    void emptyHandOpensOnceOnTheServerAndConsumesTheInteraction() {
        AtomicInteger snapshots = new AtomicInteger();

        InteractionResult result = BiologicalHubInteraction.useWithoutItem(false, () -> {
            snapshots.incrementAndGet();
            return true;
        });

        assertEquals(InteractionResult.CONSUME, result);
        assertEquals(1, snapshots.get());
    }

    @Test
    void eitherHandCanOpenWithoutNeedingDefaultBlockInteraction() {
        for (InteractionHand hand : InteractionHand.values()) {
            AtomicInteger snapshots = new AtomicInteger();

            ItemInteractionResult result = BiologicalHubInteraction.useItemOn(false, () -> {
                snapshots.incrementAndGet();
                return true;
            });

            assertEquals(ItemInteractionResult.CONSUME, result, hand.toString());
            assertTrue(result.consumesAction(), hand.toString());
            assertEquals(1, snapshots.get(), hand.toString());
        }
    }

    @Test
    void consumedMainHandPreventsDefaultUseAndOffhandReplay() {
        AtomicInteger snapshots = new AtomicInteger();
        AtomicInteger handAttempts = new AtomicInteger();
        AtomicInteger defaultAttempts = new AtomicInteger();
        for (InteractionHand hand : InteractionHand.values()) {
            handAttempts.incrementAndGet();
            ItemInteractionResult result = BiologicalHubInteraction.useItemOn(false, () -> {
                snapshots.incrementAndGet();
                return true;
            });
            if (result.consumesAction()) break;
            if (result == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
                    && hand == InteractionHand.MAIN_HAND) {
                defaultAttempts.incrementAndGet();
                BiologicalHubInteraction.useWithoutItem(false, () -> {
                    snapshots.incrementAndGet();
                    return true;
                });
            }
        }

        assertEquals(1, snapshots.get());
        assertEquals(1, handAttempts.get());
        assertEquals(0, defaultAttempts.get());
    }

    @Test
    void deniedOrMissingHubDoesNotFallThroughToDefaultUseOrHeldItemPlacement() {
        AtomicInteger attempts = new AtomicInteger();
        BooleanSupplier unavailableHub = () -> {
            attempts.incrementAndGet();
            return false;
        };

        assertEquals(InteractionResult.FAIL,
                BiologicalHubInteraction.useWithoutItem(false, unavailableHub));
        ItemInteractionResult itemResult = BiologicalHubInteraction.useItemOn(false, unavailableHub);

        assertEquals(ItemInteractionResult.CONSUME_PARTIAL, itemResult);
        assertTrue(itemResult.consumesAction());
        assertFalse(itemResult == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION);
        assertEquals(2, attempts.get());
    }
}
