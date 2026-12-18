package com.gtnhvr.gui.ar;

/**
 * Targeting trigger source for Augmented Reality (AR) in-world overlays.
 * Strictly explicit selection without priority fallback per Requirement R5.
 */
public enum ArTriggerSource {
    GAZE_ONLY("gaze_only"),
    CONTROLLER_ONLY("controller_only");

    private final String key;

    ArTriggerSource(String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
