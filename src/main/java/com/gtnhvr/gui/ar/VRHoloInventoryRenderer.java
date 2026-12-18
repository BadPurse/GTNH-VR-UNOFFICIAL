package com.gtnhvr.gui.ar;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Method;

/**
 * Captures the real HoloInventory mod's native hologram ({@code net.dries007.holoInventory.client.Renderer})
 * into an offscreen FBO using {@link VRTargetInspector} as the targeting source, and renders it
 * stereoscopically in 3D at the block or on the VR Visor HUD.
 */
@Lwjgl3Aware
public final class VRHoloInventoryRenderer {

    private static final VRHoloInventoryRenderer INSTANCE = new VRHoloInventoryRenderer();

    private static final int GUI_W = 320;
    private static final int GUI_H = 200;
    private static final int FBO_W = GUI_W * 3;
    private static final int FBO_H = GUI_H * 3;

    private final VRArPanelRenderer panel = new VRArPanelRenderer();
    private final VRArPanelRenderer.SmoothFollowState followState = new VRArPanelRenderer.SmoothFollowState();

    private static volatile boolean capturingNative = false;
    private static Object holoRendererInstance = null;
    private static Method holoRenderEventMethod = null;

    private boolean hasActiveData = false;
    private double targetWorldX = 0.0D;
    private double targetWorldY = 0.0D;
    private double targetWorldZ = 0.0D;

    private long lastSeenTick = -1L;
    private float currentAlpha = 0.0F;

    private VRHoloInventoryRenderer() {}

    public static VRHoloInventoryRenderer getInstance() {
        return INSTANCE;
    }

    public static boolean isCapturingNative() {
        return capturingNative;
    }

    public static void setHoloRendererInstance(Object instance) {
        if (instance != null && holoRendererInstance == null) {
            holoRendererInstance = instance;
            try {
                holoRenderEventMethod = instance.getClass().getMethod("renderEvent", RenderGameOverlayEvent.Post.class);
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Captures HoloInventory's native overlay once per frame BEFORE left/right eye passes.
     */
    public void updateAndCapture(Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arHoloInventory) {
            hasActiveData = false;
            return;
        }
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || mc.currentScreen != null) {
            hasActiveData = false;
            return;
        }

        long nowTick = mc.theWorld.getTotalWorldTime();
        VRTargetInspector.TargetHit hit = VRTargetInspector.inspect(mc, partialTicks);
        boolean found = (hit != null && hit.hasTarget() && hit.mop != null && (hit.isTileEntity() || hit.isEntity()));

        if (found) {
            if (hit.isTileEntity()) {
                targetWorldX = hit.blockX + 0.5D;
                targetWorldY = hit.blockY + 1.25D;
                targetWorldZ = hit.blockZ + 0.5D;
            } else if (hit.entity != null) {
                targetWorldX = hit.entity.posX;
                targetWorldY = hit.entity.posY + hit.entity.height + 0.35D;
                targetWorldZ = hit.entity.posZ;
            }
            lastSeenTick = nowTick;
            currentAlpha = 1.0F;
            hasActiveData = true;
        } else if (hasActiveData && lastSeenTick >= 0L) {
            long lostTicks = Math.max(0L, nowTick - lastSeenTick);
            if (lostTicks <= 10L) {
                currentAlpha = 1.0F;
            } else if (lostTicks < 20L) {
                currentAlpha = Math.max(0.0F, 1.0F - (float) (lostTicks - 10L) / 10.0F);
            } else {
                currentAlpha = 0.0F;
                hasActiveData = false;
                followState.reset();
            }
        } else {
            currentAlpha = 0.0F;
            hasActiveData = false;
        }

        if (hasActiveData && currentAlpha > 0.01F && holoRendererInstance != null && holoRenderEventMethod != null) {
            captureNativeHoloInventory(mc, (hit != null) ? hit.mop : null, partialTicks);
        }

        if (VRClientSettings.arDisplayMode != ArDisplayMode.AT_BLOCK && hasActiveData && currentAlpha > 0.01F) {
            boolean smooth = (VRClientSettings.arDisplayMode == ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW);
            float dist = Math.max(0.5F, VRClientSettings.arVisorHudDistance);
            panel.updateVisorPose(hmdPos, hmdRot, dist, 0.06F, smooth, VRClientSettings.arVisorFollowSpeed, followState);
        }
    }

    private void captureNativeHoloInventory(Minecraft mc, MovingObjectPosition vrMop, float partialTicks) {
        if (!panel.beginCapture(mc, FBO_W, FBO_H, GUI_W, GUI_H)) {
            return;
        }
        MovingObjectPosition savedMop = mc.objectMouseOver;
        int savedGuiScale = mc.gameSettings.guiScale;
        double savedPosX = mc.thePlayer.posX;
        double savedPosY = mc.thePlayer.posY;
        double savedPosZ = mc.thePlayer.posZ;
        double savedPrevPosX = mc.thePlayer.prevPosX;
        double savedPrevPosY = mc.thePlayer.prevPosY;
        double savedPrevPosZ = mc.thePlayer.prevPosZ;
        float savedYaw = mc.thePlayer.rotationYaw;
        float savedPrevYaw = mc.thePlayer.prevRotationYaw;
        float savedPitch = mc.thePlayer.rotationPitch;
        float savedPrevPitch = mc.thePlayer.prevRotationPitch;
        int savedSideHit = (vrMop != null) ? vrMop.sideHit : -1;

        capturingNative = true;
        try {
            if (vrMop != null) {
                mc.objectMouseOver = vrMop;
                if (vrMop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                    // Pin virtual viewer 2.5m straight in front of the +Z face so HoloInventory
                    // renders a static, un-distorted, constant-scale hologram into the FBO.
                    vrMop.sideHit = 3;
                    double vx = vrMop.blockX + 0.5D;
                    double vy = vrMop.blockY + 0.5D - mc.thePlayer.getEyeHeight();
                    double vz = vrMop.blockZ + 0.5D + 2.5D;
                    mc.thePlayer.posX = vx;
                    mc.thePlayer.prevPosX = vx;
                    mc.thePlayer.posY = vy;
                    mc.thePlayer.prevPosY = vy;
                    mc.thePlayer.posZ = vz;
                    mc.thePlayer.prevPosZ = vz;
                    mc.thePlayer.rotationYaw = 180.0F;
                    mc.thePlayer.prevRotationYaw = 180.0F;
                    mc.thePlayer.rotationPitch = 0.0F;
                    mc.thePlayer.prevRotationPitch = 0.0F;
                }
            }
            mc.displayWidth = FBO_W;
            mc.displayHeight = FBO_H;
            ScaledResolution sr = new ScaledResolution(mc, GUI_W, GUI_H);
            RenderGameOverlayEvent parent = new RenderGameOverlayEvent(partialTicks, sr, 0, 0);
            RenderGameOverlayEvent.Post helmetEvent = new RenderGameOverlayEvent.Post(parent, RenderGameOverlayEvent.ElementType.HELMET);
            holoRenderEventMethod.invoke(holoRendererInstance, helmetEvent);
        } catch (Throwable ignored) {
        } finally {
            capturingNative = false;
            if (vrMop != null) {
                vrMop.sideHit = savedSideHit;
            }
            mc.thePlayer.posX = savedPosX;
            mc.thePlayer.posY = savedPosY;
            mc.thePlayer.posZ = savedPosZ;
            mc.thePlayer.prevPosX = savedPrevPosX;
            mc.thePlayer.prevPosY = savedPrevPosY;
            mc.thePlayer.prevPosZ = savedPrevPosZ;
            mc.thePlayer.rotationYaw = savedYaw;
            mc.thePlayer.prevRotationYaw = savedPrevYaw;
            mc.thePlayer.rotationPitch = savedPitch;
            mc.thePlayer.prevRotationPitch = savedPrevPitch;
            mc.objectMouseOver = savedMop;
            mc.gameSettings.guiScale = savedGuiScale;
            panel.endCapture(mc);
        }
    }

    public void renderWorld(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arHoloInventory) {
            return;
        }
        if (VRClientSettings.arDisplayMode != ArDisplayMode.AT_BLOCK || !hasActiveData || currentAlpha <= 0.01F) {
            return;
        }

        Vector3f roomPos = VRControllerHandler.getInstance().worldToRoom(targetWorldX, targetWorldY, targetWorldZ, partialTicks);
        float widthMeters = 0.96F * VRClientSettings.arVisorHudScale;
        float heightMeters = widthMeters * ((float) GUI_H / (float) GUI_W);
        panel.renderInWorld(roomPos, hmdPos, widthMeters, heightMeters, currentAlpha, true);
    }

    public void renderVisor(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arHoloInventory) {
            return;
        }
        if (VRClientSettings.arDisplayMode == ArDisplayMode.AT_BLOCK || !hasActiveData || currentAlpha <= 0.01F) {
            return;
        }

        boolean smooth = (VRClientSettings.arDisplayMode == ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW);
        float dist = Math.max(0.5F, VRClientSettings.arVisorHudDistance);
        float widthMeters = 0.80F * VRClientSettings.arVisorHudScale;
        float heightMeters = widthMeters * ((float) GUI_H / (float) GUI_W);

        panel.renderOnVisor(
                hmdPos,
                hmdRot,
                dist,
                0.06F,
                widthMeters,
                heightMeters,
                currentAlpha,
                smooth,
                VRClientSettings.arVisorFollowSpeed,
                followState
        );
    }
}
