package com.gtnhvr.compat;

import com.gtnhvr.settings.VRClientSettings;

/**
 * Soft reflection bridge for Distant Horizons in case a 1.7.10 port is installed alongside GTNH-VR.
 * Honors {@code VRClientSettings.dhMirrorPasses}.
 */
public final class VRDistantHorizonsBridge {

    private static Boolean dhPresent = null;

    private VRDistantHorizonsBridge() {}

    public static boolean isDistantHorizonsLoaded() {
        if (dhPresent == null) {
            try {
                Class.forName("com.seibel.distanthorizons.core.api.internal.ClientApi",
                        false, VRDistantHorizonsBridge.class.getClassLoader());
                dhPresent = Boolean.TRUE;
            } catch (Throwable t) {
                dhPresent = Boolean.FALSE;
            }
        }
        return dhPresent;
    }

    public static boolean shouldRenderMirrorPasses() {
        return isDistantHorizonsLoaded() && VRClientSettings.dhMirrorPasses;
    }
}
