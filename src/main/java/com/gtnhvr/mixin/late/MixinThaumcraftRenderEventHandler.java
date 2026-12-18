package com.gtnhvr.mixin.late;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.settings.VRClientSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses Thaumcraft's flat 1-DoF container aspect tags in VR when the 6-DoF
 * {@link com.gtnhvr.gui.ar.VRThaumcraftRenderer} AR overlay is active.
 */
@Pseudo
@Mixin(targets = "thaumcraft.client.lib.RenderEventHandler", remap = false)
public abstract class MixinThaumcraftRenderEventHandler {

    @Inject(method = "drawTagsOnContainer", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$cancelFlatAspectTagsInVR(CallbackInfo ci) {
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arThaumcraft) {
            ci.cancel();
        }
    }
}
