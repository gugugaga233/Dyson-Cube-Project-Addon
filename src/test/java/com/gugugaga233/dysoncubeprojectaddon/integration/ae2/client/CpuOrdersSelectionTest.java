package com.gugugaga233.dysoncubeprojectaddon.integration.ae2.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.integration.ae2.CpuOrderPage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CpuOrdersSelectionTest {
    @Test
    void openingAndReopeningRequireANewSnapshotBeforeAnythingCanBeSelected() {
        var selection = new CpuOrderSelectionState();
        var order = row(false, true);
        var oldPage = page(order);

        assertFalse(selection.select(order.cpu(), order.id()));
        assertNull(selection.beginAction("cancel"));
        selection.requestPage(oldPage);
        assertFalse(selection.receive(oldPage));
        assertFalse(selection.select(order.cpu(), order.id()));

        assertTrue(selection.receive(page(order)));
        assertTrue(selection.select(order.cpu(), order.id()));
        assertTrue(selection.canAct("cancel"));
        selection.unavailable();
        assertNull(selection.selected());
        assertFalse(selection.receive(page(order)));

        var menuPageOnReopen = page(order);
        selection.requestPage(menuPageOnReopen);
        assertFalse(selection.receive(menuPageOnReopen));
        assertFalse(selection.select(order.cpu(), order.id()));
        assertTrue(selection.receive(page(order)));
        assertNull(selection.selected());
    }

    @Test
    void ordersOnTheSameCpuAndEqualRequestIdsOnDifferentCpusStayIsolated() {
        var selection = new CpuOrderSelectionState();
        var first = row(false, true);
        var sameCpu = new CpuOrderPage.Row(first.cpu(), UUID.randomUUID().toString(), first.cpuName(),
                "Second product", "1e(1e11)", true, false);
        var otherCpu = new CpuOrderPage.Row(UUID.randomUUID().toString(), first.id(), "Other CPU",
                first.itemName(), first.amount(), false, true);
        var response = page(first, sameCpu, otherCpu);
        selection.receive(response);

        assertTrue(selection.select(sameCpu.cpu(), sameCpu.id()));
        assertEquals(sameCpu, selection.selected());
        assertFalse(selection.canAct("cancel"));
        assertTrue(selection.canAct("resume"));
        assertFalse(selection.select(otherCpu.cpu(), sameCpu.id()));
        assertEquals(sameCpu, selection.selected());
        assertTrue(selection.select(otherCpu.cpu(), otherCpu.id()));
        assertEquals(otherCpu, selection.selected());

        var command = selection.beginAction("pause");
        assertNotNull(command);
        assertEquals(response.id(), command.snapshotId());
        assertEquals(otherCpu.cpu(), command.cpuId());
        assertEquals(otherCpu.id(), command.requestId());
        assertEquals("pause", command.action());
        assertEquals(first, response.rows().getFirst());
        assertEquals(sameCpu, response.rows().get(1));
    }

    @ParameterizedTest
    @CsvSource({"false,false,true,false,false", "false,true,true,false,true",
            "true,false,false,true,false", "true,true,false,true,true"})
    void pauseResumeAndCancelFollowTheSelectedRowFlags(boolean suspended, boolean cancellable,
                                                       boolean pause, boolean resume, boolean cancel) {
        var selection = new CpuOrderSelectionState();
        var order = row(suspended, cancellable);
        selection.receive(page(order));
        selection.select(order.cpu(), order.id());

        assertEquals(pause, selection.canAct("pause"));
        assertEquals(resume, selection.canAct("resume"));
        assertEquals(cancel, selection.canAct("cancel"));
        assertFalse(selection.canAct("cancel_all"));
        assertFalse(selection.canAct("review"));
        assertNull(selection.beginAction("cancel_all"));
        assertEquals(order, selection.selected());
    }

    @Test
    void unchangedAutomaticBroadcastKeepsTheSelectionButANewSnapshotClearsIt() {
        var selection = new CpuOrderSelectionState();
        var order = row(false, true);
        var response = page(order);
        selection.receive(response);
        selection.select(order.cpu(), order.id());

        assertFalse(selection.receive(new CpuOrderPage.Response(response.id(), "ready", 0, 1, 1, List.of(order))));
        assertEquals(order, selection.selected());
        assertTrue(selection.receive(page(order)));
        assertNull(selection.selected());
        assertFalse(selection.canAct("pause"));
        assertFalse(selection.canAct("cancel"));
        assertFalse(selection.receive(response));
        assertNull(selection.selected());
    }

    @Test
    void changedRowFlagsInvalidateTheSelectionEvenWhenASnapshotIdIsReused() {
        var selection = new CpuOrderSelectionState();
        var order = row(false, true);
        var response = page(order);
        selection.receive(response);
        selection.select(order.cpu(), order.id());
        var changed = new CpuOrderPage.Row(order.cpu(), order.id(), order.cpuName(), order.itemName(),
                order.amount(), true, false);

        assertTrue(selection.receive(new CpuOrderPage.Response(response.id(), "ready", 0, 1, 1, List.of(changed))));
        assertNull(selection.selected());
        assertFalse(selection.canAct("cancel"));
        assertTrue(selection.select(changed.cpu(), changed.id()));
        assertTrue(selection.canAct("resume"));
        assertFalse(selection.canAct("pause"));
        assertFalse(selection.canAct("cancel"));
    }

    @Test
    void requestingAnotherPageClearsSelectionAndRejectsThePreviousSnapshot() {
        var selection = new CpuOrderSelectionState();
        var first = row(false, true);
        var second = row(true, false);
        var response = page(first);
        selection.receive(response);
        selection.select(first.cpu(), first.id());
        selection.requestPage(response);

        assertNull(selection.selected());
        assertFalse(selection.receive(response));
        assertFalse(selection.select(first.cpu(), first.id()));
        assertTrue(selection.receive(new CpuOrderPage.Response(UUID.randomUUID().toString(), "ready",
                1, 2, CpuOrderPage.PAGE_SIZE + 1, List.of(second))));
        assertFalse(selection.select(first.cpu(), first.id()));
        assertNull(selection.selected());
        assertTrue(selection.select(second.cpu(), second.id()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"pause", "resume", "cancel"})
    void startingAnActionClearsSelectionAndBlocksDuplicateOrOtherOrderClicks(String action) {
        var selection = new CpuOrderSelectionState();
        var first = row(action.equals("resume"), true);
        var second = row(false, true);
        selection.receive(page(first, second));
        selection.select(first.cpu(), first.id());

        assertNotNull(selection.beginAction(action));
        assertNull(selection.selected());
        assertNull(selection.beginAction(action));
        assertFalse(selection.select(second.cpu(), second.id()));
        assertFalse(selection.receive(page(second)));
        assertFalse(selection.canAct("pause"));
        assertFalse(selection.canAct("resume"));
        assertFalse(selection.canAct("cancel"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"network", "invalid", "busy", "limit"})
    void pageFailuresClearSelectionAndRequireAnExplicitRefresh(String status) {
        var selection = new CpuOrderSelectionState();
        var order = row(false, true);
        selection.receive(page(order));
        selection.select(order.cpu(), order.id());

        assertTrue(selection.receive(new CpuOrderPage.Response("", status, 0, 1, 0, List.of())));
        assertNull(selection.selected());
        assertFalse(selection.select(order.cpu(), order.id()));
        assertNull(selection.beginAction("cancel"));
        var unsolicited = page(order);
        assertFalse(selection.receive(unsolicited));
        selection.requestPage(unsolicited);
        assertFalse(selection.receive(unsolicited));
        assertTrue(selection.receive(page(order)));
        assertNull(selection.selected());
    }

    @Test
    void invalidationWhileWaitingNeverRestoresAnOldSelection() {
        var selection = new CpuOrderSelectionState();
        var order = row(false, true);
        var response = page(order);
        selection.receive(response);
        selection.select(order.cpu(), order.id());
        assertNotNull(selection.beginAction("cancel"));
        selection.unavailable();

        assertNull(selection.selected());
        assertFalse(selection.receive(response));
        assertFalse(selection.receive(page(order)));
        assertNull(selection.beginAction("cancel"));
        selection.requestPage(response);
        assertFalse(selection.receive(response));
        assertTrue(selection.receive(page(order)));
        assertNull(selection.selected());
        assertTrue(selection.select(order.cpu(), order.id()));
    }

    @Test
    void resizingDiscardsSelectionWithoutReusingItForAnAction() {
        var selection = new CpuOrderSelectionState();
        var order = row(false, true);
        selection.receive(page(order));
        selection.select(order.cpu(), order.id());

        selection.clearSelection();

        assertNull(selection.selected());
        assertNull(selection.beginAction("cancel"));
        assertTrue(selection.select(order.cpu(), order.id()));
    }

    @ParameterizedTest
    @CsvSource({"9,0,-10,false", "10,0,-10,true", "19,0,10,false", "20,0,10,true",
            "29,20,10,false", "30,20,10,true", "9,10,0,false"})
    void refreshAndActionsShareTheTenTickCooldown(int tick, int requestTick, int actionTick, boolean ready) {
        assertEquals(ready, CpuOrderUiText.cooledDown(tick, requestTick, actionTick));
    }

    private static CpuOrderPage.Row row(boolean suspended, boolean cancellable) {
        return new CpuOrderPage.Row(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                "Dyson CPU", "Iron ingot", "1e(1e11)", suspended, cancellable);
    }

    private static CpuOrderPage.Response page(CpuOrderPage.Row... rows) {
        return new CpuOrderPage.Response(UUID.randomUUID().toString(), "ready", 0, 1, rows.length, List.of(rows));
    }
}
