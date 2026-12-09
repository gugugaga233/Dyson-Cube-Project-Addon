package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.BatchOrderPage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BatchOrdersSelectionTest {
    @Test
    void openingAndWaitingForAPageNeverAuthorizeAnOldSelection() {
        var selection = new BatchOrdersScreen.Selection();
        var first = row("PREPARED");
        var response = page(first);

        assertFalse(selection.select(first.id()));
        assertFalse(selection.canAct("cancel"));
        assertTrue(selection.receive(response));
        assertTrue(selection.select(first.id()));
        assertTrue(selection.canAct("cancel"));

        selection.requestPage();

        assertNull(selection.selected());
        assertFalse(selection.receive(response));
        assertFalse(selection.select(first.id()));
        assertFalse(selection.canAct("cancel"));
        assertTrue(selection.receive(page(first)));
        assertNull(selection.selected());
        assertTrue(selection.select(first.id()));
    }

    @Test
    void onlyTheClickedOrderIsSelectedAndItsLargeAmountsStayExact() {
        var selection = new BatchOrdersScreen.Selection();
        var first = row("PREPARED");
        var second = new BatchOrderPage.Row(UUID.randomUUID().toString(), "minecraft:iron_ingot",
                "1e(1e11)", "OUTPUT_PENDING", "12345678901234567890123456789012345678901234567890", 2, 3);
        selection.receive(page(first, second));

        assertTrue(selection.select(second.id()));
        assertEquals(second, selection.selected());
        assertFalse(selection.canAct("cancel"));
        assertEquals("1e(1e11)", selection.selected().amount());
        assertEquals(second.remaining(), selection.selected().remaining());
        assertTrue(selection.select(first.id()));
        assertEquals(first, selection.selected());
        assertTrue(selection.canAct("cancel"));
        assertFalse(selection.select(UUID.randomUUID().toString()));
        assertEquals(first, selection.selected());
    }

    @ParameterizedTest
    @CsvSource({"PREPARED,true,true,false", "EXTRACTING,true,true,false", "OUTPUT_PENDING,true,false,false",
            "REFUND_PENDING,true,false,false", "NEEDS_REVIEW,false,false,true",
            "COMMITTED,false,false,false", "ROLLED_BACK,false,false,false", "MANUALLY_RESOLVED,false,false,false"})
    void availableActionsFollowTheSelectedOrderState(String state, boolean resume, boolean cancel, boolean review) {
        var selection = new BatchOrdersScreen.Selection();
        var order = row(state);
        selection.receive(page(order));
        selection.select(order.id());

        assertEquals(resume, selection.canAct("resume"));
        assertEquals(cancel, selection.canAct("cancel"));
        assertEquals(review, selection.canAct("review"));
        assertFalse(selection.canAct("cancel_all"));
    }

    @Test
    void unchangedAutomaticBroadcastPreservesSelectionAndReviewConfirmation() {
        var selection = new BatchOrdersScreen.Selection();
        var order = row("NEEDS_REVIEW");
        var response = page(order);
        selection.receive(response);
        selection.select(order.id());

        assertFalse(selection.confirmReview());
        assertFalse(selection.receive(new BatchOrderPage.Response(response.id(), "ready", 0, 1, 1, List.of(order))));
        assertEquals(order, selection.selected());
        assertTrue(selection.confirmReview());
    }

    @Test
    void reviewNeedsTwoClicksAndChangingSelectionOrRefreshingDisarmsIt() {
        var selection = new BatchOrdersScreen.Selection();
        var first = row("NEEDS_REVIEW");
        var second = row("NEEDS_REVIEW");
        selection.receive(page(first, second));
        selection.select(first.id());

        assertFalse(selection.confirmReview());
        assertTrue(selection.confirmReview());
        selection.select(first.id());
        assertFalse(selection.confirmReview());
        selection.select(second.id());
        assertFalse(selection.confirmReview());
        selection.requestPage();
        selection.receive(page(first, second));
        selection.select(second.id());
        assertFalse(selection.confirmReview());
    }

    @Test
    void newSnapshotEvenWithIdenticalRowsInvalidatesSelectionAndConfirmation() {
        var selection = new BatchOrdersScreen.Selection();
        var order = row("NEEDS_REVIEW");
        selection.receive(page(order));
        selection.select(order.id());
        selection.confirmReview();

        assertTrue(selection.receive(page(order)));
        assertNull(selection.selected());
        assertFalse(selection.canAct("review"));
        selection.select(order.id());
        assertFalse(selection.confirmReview());
    }

    @Test
    void changedStateCannotRetainAnOldCancelableSelection() {
        var selection = new BatchOrdersScreen.Selection();
        var order = row("PREPARED");
        var response = page(order);
        selection.receive(response);
        selection.select(order.id());
        var delivery = new BatchOrderPage.Row(order.id(), order.item(), order.amount(),
                "OUTPUT_PENDING", order.remaining(), order.outputKinds(), order.refundKinds());

        selection.receive(new BatchOrderPage.Response(response.id(), "ready", 0, 1, 1, List.of(delivery)));

        assertNull(selection.selected());
        assertFalse(selection.canAct("cancel"));
        selection.select(delivery.id());
        assertTrue(selection.canAct("resume"));
        assertFalse(selection.canAct("cancel"));
    }

    @Test
    void waitingForAnActionBlocksAllOrdersEvenWhenANewPageArrives() {
        var selection = new BatchOrdersScreen.Selection();
        var first = row("PREPARED");
        var second = row("NEEDS_REVIEW");
        selection.receive(page(first, second));
        selection.select(first.id());
        selection.beginAction();
        selection.receive(page(second));

        assertNull(selection.selected());
        assertFalse(selection.select(second.id()));
        assertFalse(selection.canAct("resume"));
        assertFalse(selection.canAct("cancel"));
        assertFalse(selection.canAct("review"));
        assertFalse(selection.confirmReview());
    }

    @Test
    void aBudgetLimitedPageUsesTheReportedPageCountAndRequiresFreshSelection() {
        var selection = new BatchOrdersScreen.Selection();
        var first = row("PREPARED");
        var second = row("PREPARED");
        selection.receive(new BatchOrderPage.Response(UUID.randomUUID().toString(), "ready", 0, 4, 7,
                List.of(first, second)));
        selection.select(first.id());
        selection.requestPage();

        assertFalse(selection.select(first.id()));
        assertTrue(selection.receive(new BatchOrderPage.Response(UUID.randomUUID().toString(), "ready", 1, 4, 7,
                List.of(second))));
        assertNull(selection.selected());
        assertFalse(selection.select(first.id()));
        assertTrue(selection.select(second.id()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"network", "invalid", "busy"})
    void recoverablePageErrorsClearTheSelectedOrder(String status) {
        var selection = new BatchOrdersScreen.Selection();
        var order = row("NEEDS_REVIEW");
        selection.receive(page(order));
        selection.select(order.id());
        selection.confirmReview();
        selection.receive(new BatchOrderPage.Response("", status, 0, 1, 0, List.of()));

        assertNull(selection.selected());
        assertFalse(selection.canAct("review"));
        assertFalse(selection.select(order.id()));
        selection.requestPage();
        selection.receive(page(order));
        selection.select(order.id());
        assertFalse(selection.confirmReview());
    }

    private static BatchOrderPage.Row row(String state) {
        return new BatchOrderPage.Row(UUID.randomUUID().toString(), "minecraft:iron_ingot", "64", state, "64", 1, 1);
    }

    private static BatchOrderPage.Response page(BatchOrderPage.Row... rows) {
        return new BatchOrderPage.Response(UUID.randomUUID().toString(), "ready", 0, 1, rows.length, List.of(rows));
    }
}
