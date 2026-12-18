package com.gtnhvr.mixin.late;

import com.gtnhvr.HeadPoseController;
import com.gtnhvr.OpenXRRuntime;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
    private static double renderPosX;

    @Shadow(remap = false)
    private static double renderPosY;

    @Shadow(remap = false)
    private static double renderPosZ;

    private static volatile boolean gtnhvr$inStereoEyePass = false;
    private static int gtnhvr$currentEyeIndex = 0;
    private static float gtnhvr$currentPartialTicks = 1.0F;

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

    @Inject(method = "doRenderHologram", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$onDoRenderHologramHead(CallbackInfo ci) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arHoloInventory) {
            return;
        }
        if (!gtnhvr$inStereoEyePass) {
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
        if (RenderManager.instance != null) {
            gtnhvr$savedViewY = RenderManager.instance.playerViewY;
            gtnhvr$savedViewX = RenderManager.instance.playerViewX;
        }
        gtnhvr$stateSaved = true;

        float farPlane = (mc.gameSettings != null)
                ? Math.max(128.0F, mc.gameSettings.renderDistanceChunks * 32.0F)
                : 256.0F;
        FloatBuffer eyeProj = OpenXRRuntime.getEyeProjectionBuffer(gtnhvr$currentEyeIndex, 0.05F, farPlane);
        FloatBuffer eyeMv = OpenXRRuntime.getEyeModelViewBuffer(gtnhvr$currentEyeIndex, gtnhvr$currentPartialTicks);
        gtnhvr$copyBuffer(eyeProj, gtnhvr$ariProjBuf);
        gtnhvr$copyBuffer(eyeMv, gtnhvr$ariMvBuf);

        EntityLivingBase viewEntity = (mc.renderViewEntity != null) ? mc.renderViewEntity : mc.thePlayer;
        if (viewEntity != null) {
            renderPosX = viewEntity.prevPosX + (viewEntity.posX - viewEntity.prevPosX) * (double) gtnhvr$currentPartialTicks;
            renderPosY = viewEntity.prevPosY + (viewEntity.posY - viewEntity.prevPosY) * (double) gtnhvr$currentPartialTicks;
            renderPosZ = viewEntity.prevPosZ + (viewEntity.posZ - viewEntity.prevPosZ) * (double) gtnhvr$currentPartialTicks;
        }

        Vector3f gaze = HeadPoseController.getWorldGazeDirection();
        if (gaze != null && RenderManager.instance != null) {
            RenderManager.instance.playerViewY = (float) Math.toDegrees(Math.atan2(-gaze.x, gaze.z));
            RenderManager.instance.playerViewX = (float) -Math.toDegrees(Math.asin(Math.max(-1.0F, Math.min(1.0F, gaze.y))));
        }
    }

    @Inject(method = "doRenderHologram", at = @At("RETURN"), remap = false, require = 0)
    private void gtnhvr$onDoRenderHologramReturn(CallbackInfo ci) {
        if (!gtnhvr$stateSaved) return;
        gtnhvr$stateSaved = false;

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
        if (OpenXRRuntime.isVRStereoActive() && VRClientSettings.arHoloInventory && !gtnhvr$inStereoEyePass) {
            ci.cancel();
        }
    }

    public static void beginStereoEyePass(int eyeIndex, float partialTicks) {
        gtnhvr$currentEyeIndex = eyeIndex;
        gtnhvr$currentPartialTicks = partialTicks;
        gtnhvr$inStereoEyePass = true;
    }

    public static void endStereoEyePass() {
        gtnhvr$inStereoEyePass = false;
    }
}
