package com.gtnhvr.mixin.late;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.settings.VRClientSettings;
import net.minecraft.tileentity.TileEntity;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures Thaumcraft Aura Node rendering in VR respects the stereo depth buffer
 * (eliminating through-wall bleed) while preserving blend states.
 */
@Pseudo
@Mixin(targets = "thaumcraft.client.renderers.tile.TileNodeRenderer", remap = false)
public abstract class MixinThaumcraftTileNodeRenderer {

    @Inject(method = "renderTileEntityAt", at = @At("HEAD"), remap = false, require = 0)
    private void gtnhvr$enforceDepthTestOnNodeRender(TileEntity tile, double x, double y, double z, float partialTicks, CallbackInfo ci) {
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arThaumcraft) {
            GLStateManager.glEnable(GL11.GL_DEPTH_TEST);
        }
    }
}
