package com.gtnhvr.gui.ar;

/**
 * Presentation mode for stereoscopic Augmented Reality (AR) in-world overlays.
 */
public enum ArDisplayMode {
    AT_BLOCK("at_block"),
    VISOR_HUD_HEAD_LOCKED("visor_head_locked"),
    VISOR_HUD_SMOOTH_FOLLOW("visor_smooth_follow");

    private final String key;

    ArDisplayMode(String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
