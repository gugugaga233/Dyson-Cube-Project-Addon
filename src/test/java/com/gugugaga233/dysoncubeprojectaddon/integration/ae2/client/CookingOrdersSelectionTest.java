package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CookingOrderPage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CookingOrdersSelectionTest {
    @ParameterizedTest
    @CsvSource({"PREPARED,true", "ACQUIRING,true", "COMMITTING,false", "OUTPUT_PENDING,false",
            "REFUNDING,false", "NEEDS_REVIEW,false"})
    void cancellationIsLimitedToPreCommitStages(String stage, boolean allowed) {
        CookingOrdersSelection selection = selection(stage);

        assertTrue(selection.canAct(CookingOrdersSelection.Action.CANCEL, true) == allowed);
    }

    @ParameterizedTest
    @CsvSource({"PREPARED,true", "ACQUIRING,true", "COMMITTING,true", "OUTPUT_PENDING,true",
            "REFUNDING,true", "NEEDS_REVIEW,false"})
    void resumeNeverClearsReviewDebt(String stage, boolean allowed) {
        CookingOrdersSelection selection = selection(stage);

        assertTrue(selection.canAct(CookingOrdersSelection.Action.RESUME, true) == allowed);
    }

    @Test
    void disconnectedOrInvalidatedSnapshotCannotAct() {
        CookingOrdersSelection selection = selection("PREPARED");

        assertFalse(selection.canAct(CookingOrdersSelection.Action.RESUME, false));
        selection.beginPageRequest();
        assertTrue(selection.awaitingPage());
        assertFalse(selection.canAct(CookingOrdersSelection.Action.CANCEL, true));
    }

    @Test
    void actionUsesOnlyTheSelectedRowAndBlocksUntilRefresh() {
        CookingOrdersSelection selection = new CookingOrdersSelection();
        CookingOrderPage.Row prepared = row(UUID.randomUUID().toString(), "PREPARED");
        CookingOrderPage.Row review = row(UUID.randomUUID().toString(), "NEEDS_REVIEW");
        assertTrue(selection.receive(response(List.of(prepared, review))));
        assertTrue(selection.select(review.id()));
        assertFalse(selection.beginAction(CookingOrdersSelection.Action.RESUME, true));
        assertTrue(selection.select(prepared.id()));
        assertTrue(selection.beginAction(CookingOrdersSelection.Action.CANCEL, true));
        assertFalse(selection.canAct(CookingOrdersSelection.Action.CANCEL, true));
        selection.finishAction();
        selection.beginPageRequest();
        assertNotEquals(prepared.id(), selection.selectedId());
        assertFalse(selection.canAct(CookingOrdersSelection.Action.CANCEL, true));
    }

    @Test
    void automaticRefreshRetainsTheSelectedOrderAndRechecksItsStage() {
        CookingOrdersSelection selection = new CookingOrdersSelection();
        CookingOrderPage.Row first = row(UUID.randomUUID().toString(), "PREPARED");
        CookingOrderPage.Row selected = row(UUID.randomUUID().toString(), "ACQUIRING");
        selection.receive(response(List.of(first, selected)));
        selection.select(selected.id());

        assertTrue(selection.receive(response(List.of(first, row(selected.id(), "COMMITTING")))));
        assertEquals(selected.id(), selection.selectedId());
        assertTrue(selection.canAct(CookingOrdersSelection.Action.RESUME, true));
        assertFalse(selection.canAct(CookingOrdersSelection.Action.CANCEL, true));

        assertTrue(selection.receive(response(List.of(first))));
        assertNull(selection.selected());
        assertFalse(selection.canAct(CookingOrdersSelection.Action.RESUME, true));
    }

    @Test
    void automaticRefreshCannotReplaceAnOrderWhileItsActionIsInFlight() {
        CookingOrdersSelection selection = selection("ACQUIRING");
        String original = selection.selectedId();
        assertTrue(selection.beginAction(CookingOrdersSelection.Action.CANCEL, true));

        assertFalse(selection.receive(response(List.of(row(UUID.randomUUID().toString(), "PREPARED")))));
        assertEquals(original, selection.selectedId());
        assertTrue(selection.awaitingAction());
    }

    private static CookingOrdersSelection selection(String stage) {
        CookingOrdersSelection selection = new CookingOrdersSelection();
        assertTrue(selection.receive(response(List.of(row(UUID.randomUUID().toString(), stage)))));
        return selection;
    }

    private static CookingOrderPage.Response response(List<CookingOrderPage.Row> rows) {
        return new CookingOrderPage.Response(UUID.randomUUID().toString(), "ready", 0, 1, rows.size(), rows);
    }

    private static CookingOrderPage.Row row(String id, String stage) {
        return new CookingOrderPage.Row(id, "minecraft:iron_ingot", "1e10000", "1e10000", stage,
                "minecraft:overworld", 0L);
    }
}
