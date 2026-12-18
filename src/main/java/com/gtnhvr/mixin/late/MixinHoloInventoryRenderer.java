package com.gtnhvr.mixin.late;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.gui.ar.VRHoloInventoryRenderer;
import com.gtnhvr.settings.VRClientSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Allows HoloInventory's {@code renderEvent} / {@code doEvent} to run normally in VR
 * (so server sync packets and HoloGlasses checks still execute), while suppressing only
 * the flat 2D {@code doRenderHologram} output so {@link VRHoloInventoryRenderer} renders
 * the synced data in stereoscopic 3D.
 */
@Pseudo
@Mixin(targets = "net.dries007.holoInventory.client.Renderer", remap = false)
public abstract class MixinHoloInventoryRenderer {

    @Inject(method = "doRenderHologram", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$cancelFlatHoloDrawInVR(CallbackInfo ci) {
        VRHoloInventoryRenderer.setHoloRendererInstance(this);
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arHoloInventory) {
            ci.cancel();
        }
    }

    @Inject(method = "renderMerchant", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$cancelFlatMerchantDrawInVR(CallbackInfo ci) {
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arHoloInventory) {
            ci.cancel();
        }
    }
}
