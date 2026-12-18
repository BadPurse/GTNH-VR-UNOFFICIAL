package com.gtnhvr.mixin.late;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.gui.ar.VRHoloInventoryRenderer;
import com.gtnhvr.settings.VRClientSettings;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts HoloInventory's 2D ElementType.HELMET overlay in VR so it is captured
 * into {@link VRHoloInventoryRenderer}'s stereoscopic 3D AR panel instead of flat 2D HUD.
 */
@Pseudo
@Mixin(targets = "net.dries007.holoInventory.client.Renderer", remap = false)
public abstract class MixinHoloInventoryRenderer {

    @Inject(method = "renderEvent", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$cancelFlatHoloInventoryInVR(RenderGameOverlayEvent.Post event, CallbackInfo ci) {
        VRHoloInventoryRenderer.setHoloRendererInstance(this);
        if (event != null
                && event.type == RenderGameOverlayEvent.ElementType.HELMET
                && OpenXRRuntime.isVRStereoActive()
                && VRClientSettings.arHoloInventory
                && !VRHoloInventoryRenderer.isCapturingNative()) {
            ci.cancel();
        }
    }
}
