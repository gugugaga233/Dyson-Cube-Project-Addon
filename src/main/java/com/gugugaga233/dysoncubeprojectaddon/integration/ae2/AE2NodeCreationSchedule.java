package com.gugugaga233.dysoncubeprojectaddon.integration.ae2;

final class AE2NodeCreationSchedule {
    private Object current;

    Object schedule() {
        if (current != null) return null;
        current = new Object();
        return current;
    }

    boolean isCurrent(Object ticket) {
        return current == ticket;
    }

    void cancel(Object ticket) {
        if (current == ticket) current = null;
    }

    void cancel() {
        current = null;
    }
}
