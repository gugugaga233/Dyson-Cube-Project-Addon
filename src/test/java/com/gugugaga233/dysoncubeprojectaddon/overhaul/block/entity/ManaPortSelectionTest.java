package com.gugugaga233.dysoncubeprojectaddon.overhaul.block.entity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ManaPortSelectionTest {
    @Test
    void selectsAtMostSixPortsAndRotatesAcrossTheWholeNetwork() {
        List<Integer> ports = new ArrayList<>();
        for (int index = 0; index < 512; index++) ports.add(index);
        boolean[] visited = new boolean[ports.size()];

        for (int cycle = 0; cycle < ports.size(); cycle++) {
            List<Integer> selected = MiningConnectionResolver.selectPortBatch(ports, cycle, 6);
            assertTrue(selected.size() <= 6);
            for (Integer port : selected) visited[port] = true;
        }

        for (int port = 0; port < visited.length; port++) {
            assertTrue(visited[port], "Port was starved: " + port);
        }
    }

    @Test
    void wrapsAtTheEndAndHandlesEmptyLimitsAndNegativeCycles() {
        List<String> ports = List.of("north", "east", "south", "west");

        assertEquals(List.of("south", "west", "north"),
                MiningConnectionResolver.selectPortBatch(ports, 2, 3));
        assertEquals(List.of("west", "north"),
                MiningConnectionResolver.selectPortBatch(ports, -1, 2));
        assertTrue(MiningConnectionResolver.selectPortBatch(ports, 0, 0).isEmpty());
        assertTrue(MiningConnectionResolver.selectPortBatch(List.of(), 0, 6).isEmpty());
    }
}
