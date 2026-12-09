package com.gugugaga233.dysoncubeprojectaddon.overhaul.mining;

public enum MiningOreMode {
    NORMAL("normal"),
    GREGTECH("gregtech");

    private final String id;

    MiningOreMode(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public MiningOreMode next() {
        return this == NORMAL ? GREGTECH : NORMAL;
    }

    public static MiningOreMode byId(String id) {
        return GREGTECH.id.equals(id) ? GREGTECH : NORMAL;
    }
}
