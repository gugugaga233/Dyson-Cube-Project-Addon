package com.gugugaga233.dysoncubeprojectaddon.overhaul.client.gui;

import net.minecraft.client.Minecraft;

final class DCPUiScale {
    private DCPUiScale() {
    }

    static float fitScale(int viewportWidth, int viewportHeight, int contentWidth,
                          int contentHeight, int margin) {
        if (contentWidth <= 0 || contentHeight <= 0 || margin < 0) return 1.0F;
        int availableWidth = Math.max(1, viewportWidth - margin);
        int availableHeight = Math.max(1, viewportHeight - margin);
        return Math.min(1.0F, Math.min((float) availableWidth / contentWidth,
                (float) availableHeight / contentHeight));
    }

    static float pixelAlignedScale(float requestedScale) {
        if (!Float.isFinite(requestedScale) || requestedScale <= 0.0F) {
            return 1.0F;
        }
        double guiScale = Minecraft.getInstance().getWindow().getGuiScale();
        if (!Double.isFinite(guiScale) || guiScale <= 0.0D) {
            return requestedScale;
        }
        double physicalScale = Math.floor(requestedScale * guiScale + 1.0E-4D);
        if (physicalScale >= 1.0D) {
            return (float) (physicalScale / guiScale);
        }
        return requestedScale;
    }

    static int guiScaledWidth(int fallback) {
        int scaledWidth = Minecraft.getInstance().getWindow().getGuiScaledWidth();
        return scaledWidth > 0 ? scaledWidth : Math.max(1, fallback);
    }

    static int guiScaledHeight(int fallback) {
        int scaledHeight = Minecraft.getInstance().getWindow().getGuiScaledHeight();
        return scaledHeight > 0 ? scaledHeight : Math.max(1, fallback);
    }

    static float responsiveScale(float requestedScale) {
        if (!Float.isFinite(requestedScale) || requestedScale <= 0.0F) {
            return 1.0F;
        }
        return requestedScale;
    }

    static float responsiveTextScale(float requestedScale) {
        if (!Float.isFinite(requestedScale) || requestedScale <= 0.0F) {
            return 0.0F;
        }
        return requestedScale >= 1.0F ? requestedScale : pixelAlignedTextScale(requestedScale);
    }

    static float pixelAlignedFontSize(float requestedFontSize) {
        if (!Float.isFinite(requestedFontSize) || requestedFontSize <= 0.0F) {
            return 9.0F;
        }
        double guiScale = Minecraft.getInstance().getWindow().getGuiScale();
        if (!Double.isFinite(guiScale) || guiScale <= 0.0D) {
            return requestedFontSize;
        }
        double requestedScale = requestedFontSize / 9.0D;
        int physicalScale = Math.max(1, (int) Math.round(requestedScale * guiScale));
        return (float) (physicalScale * 9.0D / guiScale);
    }

    static float pixelAlignedTextScale(float requestedScale) {
        if (!Float.isFinite(requestedScale) || requestedScale <= 0.0F) {
            return 0.0F;
        }
        if (requestedScale >= 1.0F) {
            return 1.0F;
        }
        double guiScale = Minecraft.getInstance().getWindow().getGuiScale();
        if (!Double.isFinite(guiScale) || guiScale <= 0.0D) {
            return 0.0F;
        }
        int physicalScale = (int) Math.floor(requestedScale * guiScale + 1.0E-4D);
        return physicalScale > 0 ? (float) (physicalScale / guiScale) : 0.0F;
    }
}
