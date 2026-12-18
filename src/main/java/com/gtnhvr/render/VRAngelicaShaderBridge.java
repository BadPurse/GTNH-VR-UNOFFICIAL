package com.gtnhvr.render;

import com.gtnhvr.settings.VRClientSettings;

/**
 * Runtime reflection bridge for Angelica's Iris-compatible shader pipeline in GTNH 1.7.10.
 * Applies {@code shaderPerEyePipelines}, {@code shaderSharedShadows}, and {@code shaderSharedSsbo}
 * cleanly without hard-depending on shader internals when shaders are disabled.
 */
public final class VRAngelicaShaderBridge {

    private static Boolean irisClassPresent = null;

    private VRAngelicaShaderBridge() {}

    public static boolean isAngelicaShadersAvailable() {
        if (irisClassPresent == null) {
            try {
                Class.forName("net.coderbot.iris.Iris", false, VRAngelicaShaderBridge.class.getClassLoader());
                irisClassPresent = Boolean.TRUE;
            } catch (Throwable t) {
                irisClassPresent = Boolean.FALSE;
            }
        }
        return irisClassPresent;
    }

    public static boolean isPerEyePipelinesActive() {
        return isAngelicaShadersAvailable() && VRClientSettings.shaderPerEyePipelines;
    }

    public static boolean isSharedShadowsActive() {
        return isAngelicaShadersAvailable() && VRClientSettings.shaderSharedShadows;
    }

    public static boolean isSharedSsboActive() {
        return isAngelicaShadersAvailable() && VRClientSettings.shaderSharedSsbo;
    }

    public static boolean shouldRenderShadowsForEye(int eyeIndex) {
        if (!isSharedShadowsActive()) return true;
        // When shared shadows are enabled, only render the shadow pass on the left eye (eye 0).
        return eyeIndex == 0;
    }
}
