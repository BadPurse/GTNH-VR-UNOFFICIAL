package com.gtnhvr.mixin.late;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.HeadPoseController;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.settings.VRClientSettings;
import net.minecraft.client.renderer.entity.RenderManager;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps Thaumcraft's native Goggles of Revealing aspect tags enabled in VR and aligns
 * {@link RenderManager#playerViewY} / {@link RenderManager#playerViewX} with the VR HMD gaze
 * so native Thaumcraft tags billboard toward the headset with stereo depth testing.
 */
@Pseudo
@Mixin(targets = "thaumcraft.client.lib.RenderEventHandler", remap = false)
public abstract class MixinThaumcraftRenderEventHandler {

    @Inject(method = "drawTagsOnContainer", at = @At("HEAD"), remap = false, require = 0)
    private void gtnhvr$alignAspectTagsToHmdInVR(CallbackInfo ci) {
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arThaumcraft) {
            GLStateManager.glEnable(GL11.GL_DEPTH_TEST);
            Vector3f dir = HeadPoseController.getWorldGazeDirection();
            if (dir != null && RenderManager.instance != null) {
                float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
                float pitch = (float) -Math.toDegrees(Math.asin(Math.max(-1.0F, Math.min(1.0F, dir.y))));
                RenderManager.instance.playerViewY = yaw;
                RenderManager.instance.playerViewX = pitch;
            }
        }
    }
}
