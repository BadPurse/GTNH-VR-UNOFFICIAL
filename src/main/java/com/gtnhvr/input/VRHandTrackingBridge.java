package com.gtnhvr.input;

import com.gtnhvr.settings.VRClientSettings;

/**
 * Runtime state and multiplier bridge for OpenXR hand tracking, full-body trackers,
 * and VR treadmill locomotion speed scaling.
 */
public final class VRHandTrackingBridge {

    private static volatile boolean handTrackingExtensionAvailable = false;
    private static volatile boolean fbtExtensionAvailable = false;

    private VRHandTrackingBridge() {}

    public static void setExtensionSupport(boolean handTrackingExt, boolean fbtExt) {
        handTrackingExtensionAvailable = handTrackingExt;
        fbtExtensionAvailable = fbtExt;
    }

    public static boolean isHandTrackingActive() {
        return VRClientSettings.handTracking && handTrackingExtensionAvailable;
    }

    public static boolean isFullBodyTrackingActive() {
        return VRClientSettings.fullBodyTracking && fbtExtensionAvailable;
    }

    /**
     * Returns the locomotion speed multiplier when VR treadmill mode is enabled.
     */
    public static float getTreadmillSpeedMultiplier() {
        if (!VRClientSettings.treadmillEnabled) {
            return 1.0F;
        }
        return Math.max(0.25F, Math.min(3.0F, VRClientSettings.treadmillSpeedScale));
    }
}
