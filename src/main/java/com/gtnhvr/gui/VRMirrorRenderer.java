package com.gtnhvr.gui;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.settings.MirrorMode;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import org.lwjgl.opengl.GL11;

/**
 * Desktop mirror window viewport & camera parameter helper for Third Person and Mixed Reality modes.
 * Backs {@code thirdPersonCameraPosX/Y/Z}, {@code thirdPersonFov}, and all {@code mixedReality*} settings.
 */
@Lwjgl3Aware
public final class VRMirrorRenderer {

    private VRMirrorRenderer() {}

    public static boolean isThirdPersonMirror() {
        return VRClientSettings.mirrorMode == MirrorMode.THIRD_PERSON;
    }

    public static boolean isMixedRealityMirror() {
        return VRClientSettings.mirrorMode == MirrorMode.MIXED_REALITY;
    }

    public static float getActiveMirrorFov() {
        if (isThirdPersonMirror()) {
            return Math.max(30.0F, Math.min(130.0F, VRClientSettings.thirdPersonFov));
        }
        if (isMixedRealityMirror()) {
            return Math.max(30.0F, Math.min(130.0F, VRClientSettings.mixedRealityFov));
        }
        return 70.0F;
    }

    /**
     * Applies the third-person mirror camera offset relative to the player/HMD.
     */
    public static void applyThirdPersonCameraTransform() {
        if (!isThirdPersonMirror()) return;
        GLStateManager.glTranslatef(
                -VRClientSettings.thirdPersonCameraPosX,
                -VRClientSettings.thirdPersonCameraPosY,
                -VRClientSettings.thirdPersonCameraPosZ);
    }

    /**
     * Sets the OpenGL viewport for Mixed Reality mirror composition (2x2 grid or 2-column split).
     *
     * @param quadrant 0 = foreground/main, 1 = background/alpha mask, 2 = first-person inset, 3 = spare
     */
    public static void applyMixedRealityViewport(int winW, int winH, int quadrant) {
        if (!isMixedRealityMirror() || winW <= 0 || winH <= 0) {
            GLStateManager.glViewport(0, 0, Math.max(1, winW), Math.max(1, winH));
            return;
        }
        float targetAspect = Math.max(0.5F, VRClientSettings.mixedRealityAspectRatio);
        if (VRClientSettings.mixedRealityAsGrid2x2) {
            int hw = winW / 2;
            int hh = winH / 2;
            switch (quadrant) {
                case 0 -> GLStateManager.glViewport(0, hh, hw, hh);
                case 1 -> GLStateManager.glViewport(hw, hh, hw, hh);
                case 2 -> GLStateManager.glViewport(0, 0, hw, hh);
                default -> GLStateManager.glViewport(hw, 0, hw, hh);
            }
        } else {
            int hw = winW / 2;
            int vh = Math.min(winH, Math.round(hw / targetAspect));
            int vy = (winH - vh) / 2;
            if (quadrant == 0) {
                GLStateManager.glViewport(0, vy, hw, vh);
            } else {
                GLStateManager.glViewport(hw, vy, hw, vh);
            }
        }
    }

    public static boolean shouldRenderMixedRealityHands() {
        return !isMixedRealityMirror() || VRClientSettings.mixedRealityRenderHands;
    }

    public static boolean shouldRenderMixedRealityFirstPerson() {
        return isMixedRealityMirror() && VRClientSettings.mixedRealityWithFirstPerson;
    }

    public static boolean shouldUseMixedRealityAlphaMask() {
        return isMixedRealityMirror() && VRClientSettings.mixedRealityAlphaMask;
    }
}
