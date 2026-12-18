package com.gtnhvr.mixin.late;

import com.gtnhvr.HeadPoseController;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.gui.ar.VRHoloInventoryRenderer;
import com.gtnhvr.settings.VRClientSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.EntityLivingBase;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.nio.FloatBuffer;

/**
 * Adapts HoloInventory's native 3D world-space hologram ({@code doRenderHologram}) directly to
 * GTNH-VR's OpenXR stereoscopic eye passes by supplying each eye's projection/modelview matrices
 * and HMD gaze billboarding instead of creating a separate custom UI.
 */
@Pseudo
@Mixin(targets = "net.dries007.holoInventory.client.Renderer", remap = false)
public abstract class MixinHoloInventoryRenderer {

    @Shadow(remap = false)
    private double hologramX;

    @Shadow(remap = false)
    private double hologramY;

    @Shadow(remap = false)
    private double hologramZ;

    @Shadow(remap = false)
    private static double renderPosX;

    @Shadow(remap = false)
    private static double renderPosY;

    @Shadow(remap = false)
    private static double renderPosZ;

    private static boolean gtnhvr$ariInit = false;
    private static FloatBuffer gtnhvr$ariProjBuf;
    private static FloatBuffer gtnhvr$ariMvBuf;

    private static final float[] gtnhvr$savedProjArr = new float[16];
    private static final float[] gtnhvr$savedMvArr = new float[16];
    private static final float[] gtnhvr$tmpArr = new float[16];
    private static float gtnhvr$savedViewY;
    private static float gtnhvr$savedViewX;
    private static double gtnhvr$savedRenderPosX;
    private static double gtnhvr$savedRenderPosY;
    private static double gtnhvr$savedRenderPosZ;
    private static double gtnhvr$savedHoloX;
    private static double gtnhvr$savedHoloY;
    private static double gtnhvr$savedHoloZ;
    private static boolean gtnhvr$stateSaved = false;

    private static void gtnhvr$initActiveRenderInfo() {
        if (gtnhvr$ariInit) return;
        gtnhvr$ariInit = true;
        gtnhvr$ariProjBuf = gtnhvr$findBufferField("projection", "field_74595_k");
        gtnhvr$ariMvBuf = gtnhvr$findBufferField("modelview", "field_74594_j");
    }

    private static FloatBuffer gtnhvr$findBufferField(String deobfName, String srgName) {
        for (String name : new String[]{deobfName, srgName}) {
            try {
                Field f = ActiveRenderInfo.class.getDeclaredField(name);
                f.setAccessible(true);
                Object val = f.get(null);
                if (val instanceof FloatBuffer fb) {
                    return fb;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static void gtnhvr$copyBuffer(FloatBuffer src, FloatBuffer dst) {
        if (src == null || dst == null) return;
        int srcPos = src.position();
        src.rewind();
        src.get(gtnhvr$tmpArr, 0, Math.min(16, src.remaining()));
        src.position(srcPos);

        dst.clear();
        dst.put(gtnhvr$tmpArr);
        dst.rewind();
    }

    @Inject(method = "distance", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$preventCloseDistanceCutoffInVR(CallbackInfoReturnable<Double> cir) {
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arHoloInventory && VRHoloInventoryRenderer.isInStereoEyePass()) {
            if (cir.getReturnValueD() < 2.0D) {
                cir.setReturnValue(2.0D);
            }
        }
    }

    @ModifyVariable(method = "doRenderHologram", at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false, require = 0)
    private double gtnhvr$pinHologramDistanceInVR(double distance) {
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arHoloInventory && VRHoloInventoryRenderer.isInStereoEyePass()) {
            return 2.0D;
        }
        return distance;
    }

    @Inject(method = "doRenderHologram", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$onDoRenderHologramHead(CallbackInfo ci) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arHoloInventory) {
            return;
        }
        if (!VRHoloInventoryRenderer.isInStereoEyePass()) {
            // Suppress non-VR / 2D pass; VR renders natively inside renderStereoOverlays per eye
            ci.cancel();
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;

        gtnhvr$initActiveRenderInfo();
        if (gtnhvr$ariProjBuf != null) {
            int p = gtnhvr$ariProjBuf.position();
            gtnhvr$ariProjBuf.rewind();
            gtnhvr$ariProjBuf.get(gtnhvr$savedProjArr);
            gtnhvr$ariProjBuf.position(p);
        }
        if (gtnhvr$ariMvBuf != null) {
            int p = gtnhvr$ariMvBuf.position();
            gtnhvr$ariMvBuf.rewind();
            gtnhvr$ariMvBuf.get(gtnhvr$savedMvArr);
            gtnhvr$ariMvBuf.position(p);
        }
        gtnhvr$savedRenderPosX = renderPosX;
        gtnhvr$savedRenderPosY = renderPosY;
        gtnhvr$savedRenderPosZ = renderPosZ;
        gtnhvr$savedHoloX = hologramX;
        gtnhvr$savedHoloY = hologramY;
        gtnhvr$savedHoloZ = hologramZ;
        if (RenderManager.instance != null) {
            gtnhvr$savedViewY = RenderManager.instance.playerViewY;
            gtnhvr$savedViewX = RenderManager.instance.playerViewX;
        }
        gtnhvr$stateSaved = true;

        float farPlane = (mc.gameSettings != null)
                ? Math.max(128.0F, mc.gameSettings.renderDistanceChunks * 32.0F)
                : 256.0F;
        int eyeIndex = VRHoloInventoryRenderer.getCurrentEyeIndex();
        float partialTicks = VRHoloInventoryRenderer.getCurrentPartialTicks();
        FloatBuffer eyeProj = OpenXRRuntime.getEyeProjectionBuffer(eyeIndex, 0.05F, farPlane);
        FloatBuffer eyeMv = OpenXRRuntime.getEyeModelViewBuffer(eyeIndex, partialTicks);
        gtnhvr$copyBuffer(eyeProj, gtnhvr$ariProjBuf);
        gtnhvr$copyBuffer(eyeMv, gtnhvr$ariMvBuf);

        EntityLivingBase viewEntity = (mc.renderViewEntity != null) ? mc.renderViewEntity : mc.thePlayer;
        if (viewEntity != null) {
            renderPosX = viewEntity.prevPosX + (viewEntity.posX - viewEntity.prevPosX) * (double) partialTicks;
            renderPosY = viewEntity.prevPosY + (viewEntity.posY - viewEntity.prevPosY) * (double) partialTicks;
            renderPosZ = viewEntity.prevPosZ + (viewEntity.posZ - viewEntity.prevPosZ) * (double) partialTicks;
        }

        if (RenderManager.instance != null) {
            if (VRClientSettings.arDisplayMode == com.gtnhvr.gui.ar.ArDisplayMode.AT_BLOCK && viewEntity != null) {
                // Aim billboard toward player's eye position (not instantaneous head tilt) so looking
                // up/down/left/right does not swing the hologram around on its -1m sphere.
                double eyeY = renderPosY + viewEntity.getEyeHeight();
                double dx = hologramX - renderPosX;
                double dy = hologramY - eyeY;
                double dz = hologramZ - renderPosZ;
                double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                if (len > 1.0e-4D) {
                    RenderManager.instance.playerViewY = (float) Math.toDegrees(Math.atan2(-dx, dz));
                    RenderManager.instance.playerViewX = (float) -Math.toDegrees(Math.asin(Math.max(-1.0D, Math.min(1.0D, dy / len))));
                }
            } else {
                Vector3f gaze = HeadPoseController.getWorldGazeDirection();
                if (gaze != null) {
                    RenderManager.instance.playerViewY = (float) Math.toDegrees(Math.atan2(-gaze.x, gaze.z));
                    RenderManager.instance.playerViewX = (float) -Math.toDegrees(Math.asin(Math.max(-1.0F, Math.min(1.0F, gaze.y))));
                }
            }
        }

        if (VRClientSettings.arDisplayMode != com.gtnhvr.gui.ar.ArDisplayMode.AT_BLOCK && viewEntity != null) {
            Vector3f gaze = HeadPoseController.getWorldGazeDirection();
            if (gaze != null) {
                // Head-locked Visor mode: place HoloInventory's native hologram in front of HMD gaze
                float dist = Math.max(0.6F, VRClientSettings.arVisorHudDistance);
                double eyeY = renderPosY + viewEntity.getEyeHeight();
                hologramX = renderPosX + gaze.x * dist;
                hologramY = eyeY + gaze.y * dist;
                hologramZ = renderPosZ + gaze.z * dist;
            }
        }
    }

    @Inject(method = "moveAndRotate", at = @At("RETURN"), remap = false, require = 0)
    private void gtnhvr$applyVrScaleToHolo(double depthOffset, CallbackInfo ci) {
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arHoloInventory && VRHoloInventoryRenderer.isInStereoEyePass()) {
            float vrScale = 0.45F * VRClientSettings.arVisorHudScale;
            org.lwjgl.opengl.GL11.glScalef(vrScale, vrScale, vrScale);
        }
    }

    @Inject(method = "doRenderHologram", at = @At("RETURN"), remap = false, require = 0)
    private void gtnhvr$onDoRenderHologramReturn(CallbackInfo ci) {
        if (!gtnhvr$stateSaved) return;
        gtnhvr$stateSaved = false;

        hologramX = gtnhvr$savedHoloX;
        hologramY = gtnhvr$savedHoloY;
        hologramZ = gtnhvr$savedHoloZ;

        if (gtnhvr$ariProjBuf != null) {
            gtnhvr$ariProjBuf.clear();
            gtnhvr$ariProjBuf.put(gtnhvr$savedProjArr);
            gtnhvr$ariProjBuf.rewind();
        }
        if (gtnhvr$ariMvBuf != null) {
            gtnhvr$ariMvBuf.clear();
            gtnhvr$ariMvBuf.put(gtnhvr$savedMvArr);
            gtnhvr$ariMvBuf.rewind();
        }
        renderPosX = gtnhvr$savedRenderPosX;
        renderPosY = gtnhvr$savedRenderPosY;
        renderPosZ = gtnhvr$savedRenderPosZ;
        if (RenderManager.instance != null) {
            RenderManager.instance.playerViewY = gtnhvr$savedViewY;
            RenderManager.instance.playerViewX = gtnhvr$savedViewX;
        }
    }

    @Inject(method = "renderMerchant", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$cancelFlatMerchantDrawInVR(CallbackInfo ci) {
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arHoloInventory && !VRHoloInventoryRenderer.isInStereoEyePass()) {
            ci.cancel();
        }
    }
}
