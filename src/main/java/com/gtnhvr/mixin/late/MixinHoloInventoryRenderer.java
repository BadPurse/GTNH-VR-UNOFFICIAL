package com.gtnhvr.mixin.late;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.settings.VRClientSettings;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cancels HoloInventory's flat 2D ElementType.HELMET overlay in VR so it can be replaced
 * by stereoscopic 3D AR panels in {@link com.gtnhvr.gui.ar.VRHoloInventoryRenderer}.
 */
@Pseudo
@Mixin(targets = "net.dries007.holoInventory.client.Renderer", remap = false)
public abstract class MixinHoloInventoryRenderer {

    @Inject(method = "renderEvent", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$cancelFlatHoloInventoryInVR(RenderGameOverlayEvent.Post event, CallbackInfo ci) {
        if (event != null
                && event.type == RenderGameOverlayEvent.ElementType.HELMET
                && OpenXRRuntime.isVRStereoActive()
                && VRClientSettings.arHoloInventory) {
            ci.cancel();
        }
    }
}
