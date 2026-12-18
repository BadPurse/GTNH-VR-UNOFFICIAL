package com.gtnhvr.gui;

import com.gtnhvr.server.GTNHVRServerConfig;
import net.minecraft.client.gui.GuiScreen;

/**
 * Lightweight VR double-click detector ported from VisorEssentials (VRDoubleClick).
 * Tracks click timing, button, and screen instance so VR pointer interactions inside
 * Minecraft 1.7.10 {@link net.minecraft.client.gui.inventory.GuiContainer} screens can
 * reliably recognize double-clicks (e.g. gather-all matching stacks).
 */
public final class VRDoubleClick {

    public static final long THRESHOLD_MS = 250L;

    private long lastClickTimeMs;
    private int lastClickButton = -1;
    private int lastClickSlotId = -1;
    private GuiScreen lastClickScreen;

    /**
     * Records a VR pointer click and returns {@code true} if it qualifies as a double-click.
     */
    public boolean registerClick(GuiScreen screen, int button, int slotId) {
        if (!GTNHVRServerConfig.serverAllowsBetterInventory || screen == null) {
            reset();
            return false;
        }
        long now = System.currentTimeMillis();
        boolean isDouble = (lastClickScreen == screen)
                && (lastClickButton == button)
                && (lastClickSlotId == slotId)
                && (now - lastClickTimeMs < THRESHOLD_MS);
        lastClickTimeMs = now;
        lastClickButton = button;
        lastClickSlotId = slotId;
        lastClickScreen = screen;
        return isDouble;
    }

    public boolean registerClick(GuiScreen screen, int button) {
        return registerClick(screen, button, -1);
    }

    public void reset() {
        lastClickTimeMs = 0L;
        lastClickButton = -1;
        lastClickSlotId = -1;
        lastClickScreen = null;
    }
}
