package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.gugugaga233.dysoncubeprojectaddon.util.BigNumberEnergyBuffer;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;
import sonar.fluxnetworks.api.energy.BigNumber;
import sonar.fluxnetworks.api.energy.IBigNumberEnergyStorage;

class BigNumberEnergyOutputPortDiagnosticsTest {
    @Test
    void reportsEachEnergySourceAndMostRecentAcceptedOutput() {
        BigNumber buffer = BigNumber.valueOf(11);
        BigNumber hubReported = BigNumber.valueOf(99);
        BigNumber hubProbe = BigNumber.scientific("2.5", "42");
        BigNumber rayReported = BigNumber.valueOf(0);
        BigNumber rayProbe = BigNumber.valueOf(33);
        BigNumber lastOutput = BigNumber.valueOf(7);

        Component diagnostic = BigNumberEnergyOutputPortBlockEntity.energySourceDiagnostics(
                buffer, hubReported, hubProbe, rayReported, rayProbe,
                lastOutput, Direction.EAST, 19, "world@1,2,3/old->world@1,2,3/selected",
                BigNumber.valueOf(5), 2, "world@1,2,3/old");

        assertEquals("message.dysoncubeproject.bignumber_energy_output_port.energy_diagnostics", key(diagnostic));
        assertEquals(BigNumberEnergyOutputPortBlockEntity.formatEnergyDisplay(buffer), stringArgument(diagnostic, 0));
        assertEquals(BigNumberEnergyOutputPortBlockEntity.formatEnergyDisplay(hubReported), stringArgument(diagnostic, 1));
        assertEquals(BigNumberEnergyOutputPortBlockEntity.formatEnergyDisplay(hubProbe), stringArgument(diagnostic, 2));
        assertEquals(BigNumberEnergyOutputPortBlockEntity.formatEnergyDisplay(rayReported), stringArgument(diagnostic, 3));
        assertEquals(BigNumberEnergyOutputPortBlockEntity.formatEnergyDisplay(rayProbe), stringArgument(diagnostic, 4));
        assertEquals(BigNumberEnergyOutputPortBlockEntity.formatEnergyDisplay(lastOutput), stringArgument(diagnostic, 5));
        assertEquals("direction.east", key(componentArgument(diagnostic, 6)));
        assertEquals("19", stringArgument(diagnostic, 7));
        assertEquals(" | hub=world@1,2,3/old->world@1,2,3/selected | passiveExtract="
                        + BigNumberEnergyOutputPortBlockEntity.formatEnergyDisplay(BigNumber.valueOf(5))
                        + " FE@2t | passiveHub=world@1,2,3/old",
                diagnostic.getSiblings().getFirst().getString());
    }

    @Test
    void marksMissingSourceAndOutputHistoryExplicitly() {
        Component diagnostic = BigNumberEnergyOutputPortBlockEntity.energySourceDiagnostics(
                BigNumber.valueOf(0), BigNumber.valueOf(0), BigNumber.valueOf(0),
                BigNumber.valueOf(0), BigNumber.valueOf(0), BigNumber.valueOf(0), null, -1,
                "none", BigNumber.valueOf(0), -1, "none");

        assertEquals("message.dysoncubeproject.bignumber_energy_output_port.none", key(componentArgument(diagnostic, 6)));
        assertEquals("message.dysoncubeproject.bignumber_energy_output_port.never", key(componentArgument(diagnostic, 7)));
        assertEquals(" | hub=none | passiveExtract=0 FE@never | passiveHub=none",
                diagnostic.getSiblings().getFirst().getString());
    }

    @Test
    void passiveHistoryExcludesSimulationActivePushAndEmptyAttemptsAndKeepsItsSource() {
        var history = new BigNumberEnergyOutputPortBlockEntity.PassiveExtractionHistory();
        BigNumber amount = highLayerAmount();
        history.record(amount, true, false, 1L, "hub/selected");
        history.record(amount, false, true, 2L, "hub/selected");
        history.record(new BigNumber(0), false, false, 3L, "hub/selected");
        assertTrue(history.amount.isZero());
        assertEquals(-1L, history.tick);

        history.record(amount, false, false, 4L, "hub/selected");
        amount.subtract(amount.deepCopy());
        assertTrue(history.amount.signum() > 0);
        assertEquals(4L, history.tick);
        assertEquals("hub/selected", history.sourceIdentity);
        history.record(BigNumber.valueOf(7), true, false, 5L, "hub/other");
        assertEquals(4L, history.tick);
        assertEquals("hub/selected", history.sourceIdentity);
        history.record(BigNumber.valueOf(7), false, false, 6L, "hub/other");
        assertEquals(0, BigNumber.valueOf(7).compareTo(history.amount));
        assertEquals(6L, history.tick);
        assertEquals("hub/other", history.sourceIdentity);
    }

    @Test
    void zeroReportedAmountStillGetsFiniteSimulationProbeWithoutConsumingSource() {
        BigNumberEnergyBuffer balance = new BigNumberEnergyBuffer(() -> { });
        balance.receiveEnergy(BigNumber.valueOf(33), false);
        IBigNumberEnergyStorage source = new IBigNumberEnergyStorage() {
            @Override public BigNumber receiveEnergy(BigNumber maximum, boolean simulate) { return new BigNumber(0); }
            @Override public BigNumber extractEnergy(BigNumber maximum, boolean simulate) {
                return balance.extractEnergy(maximum, simulate);
            }
            @Override public BigNumber getEnergyStored() { return new BigNumber(0); }
            @Override public boolean canExtract() { return true; }
            @Override public boolean canReceive() { return false; }
        };

        BigNumber probe = BigNumberEnergyOutputPortBlockEntity.probeAvailableEnergy(
                source, source.getEnergyStored(), new BigNumber(0));

        assertEquals(0, BigNumber.valueOf(33).compareTo(probe));
        assertEquals(0, BigNumber.valueOf(33).compareTo(balance.getEnergyStored()));
    }

    private static Object argument(Component component, int index) {
        return ((TranslatableContents) component.getContents()).getArgs()[index];
    }

    private static Component componentArgument(Component component, int index) {
        return (Component) argument(component, index);
    }

    private static String stringArgument(Component component, int index) {
        Object value = argument(component, index);
        return value instanceof Component text ? text.getString() : String.valueOf(value);
    }

    private static String key(Component component) {
        return ((TranslatableContents) component.getContents()).getKey();
    }

    private static BigNumber highLayerAmount() {
        BigNumber amount = BigNumber.valueOf(1L);
        amount.setEnergyLevel("4.41E987");
        return amount;
    }
}
