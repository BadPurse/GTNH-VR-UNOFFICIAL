package com.gtnhvr.mixin.late;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.settings.VRClientSettings;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures AE2 Network Visualizer rendering in VR enables depth testing to avoid
 * through-wall vergence strain on cable links and channel numbers.
 */
@Pseudo
@Mixin(targets = "appeng.client.render.effects.NetworkVisualiserRender", remap = false)
public abstract class MixinAE2NetworkVisualiserRender {

    @Inject(method = "renderNetwork", at = @At("HEAD"), remap = false, require = 0)
    private void gtnhvr$enableDepthTestInVR(CallbackInfo ci) {
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arAe2) {
            GLStateManager.glEnable(GL11.GL_DEPTH_TEST);
        }
    }
}
