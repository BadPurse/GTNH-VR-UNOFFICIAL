package com.gtnhvr.gui.ar;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.tileentity.TileEntity;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Method;

/**
 * Stereoscopic 3D AR renderer for Applied Energistics 2 cables, buses, and Network Visualizer HUD.
 * Uses reflection against AE2 interfaces so GTNH-VR compiles cleanly without AE2 on the compile classpath.
 */
@Lwjgl3Aware
public final class VRAE2NetworkRenderer {

    private static final VRAE2NetworkRenderer INSTANCE = new VRAE2NetworkRenderer();

    private static final int GUI_W = 188;
    private static final int GUI_H = 82;
    private static final int FBO_W = GUI_W * 3;
    private static final int FBO_H = GUI_H * 3;

    private final VRArPanelRenderer panel = new VRArPanelRenderer();
    private final VRArPanelRenderer.SmoothFollowState followState = new VRArPanelRenderer.SmoothFollowState();

    private boolean hasActiveData = false;
    private String cableLabel = "ME Cable";
    private int usedChannels = 0;
    private int maxChannels = 8;
    private int connectedDevices = 0;

    private double targetWorldX = 0.0D;
    private double targetWorldY = 0.0D;
    private double targetWorldZ = 0.0D;

    private long lastSeenTick = -1L;
    private float currentAlpha = 0.0F;

    private static boolean reflectionInit = false;
    private static Class<?> clsIGridHost;
    private static Class<?> clsTileCableBus;
    private static Method mGetCableBus;
    private static Class<?> clsForgeDir;
    private static Object unknownDir;

    private VRAE2NetworkRenderer() {}

    public static VRAE2NetworkRenderer getInstance() {
        return INSTANCE;
    }

    private static void initReflection() {
        if (reflectionInit) return;
        reflectionInit = true;
        try {
            clsIGridHost = Class.forName("appeng.api.networking.IGridHost");
        } catch (Throwable ignored) {}
        try {
            clsTileCableBus = Class.forName("appeng.tile.networking.TileCableBus");
            mGetCableBus = clsTileCableBus.getMethod("getCableBus");
        } catch (Throwable ignored) {}
        try {
            clsForgeDir = Class.forName("net.minecraftforge.common.util.ForgeDirection");
            unknownDir = clsForgeDir.getField("UNKNOWN").get(null);
        } catch (Throwable ignored) {}
    }

    public void updateAndCapture(Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arAe2) {
            hasActiveData = false;
            return;
        }
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || mc.currentScreen != null) {
            hasActiveData = false;
            return;
        }

        long nowTick = mc.theWorld.getTotalWorldTime();
        boolean found = false;

        VRTargetInspector.TargetHit hit = VRTargetInspector.inspect(mc, partialTicks);
        if (hit != null && hit.isTileEntity() && hit.tileEntity != null) {
            found = extractAe2Data(mc, hit);
        }

        if (found) {
            lastSeenTick = nowTick;
            currentAlpha = 1.0F;
        } else if (hasActiveData && lastSeenTick >= 0L) {
            long lostTicks = Math.max(0L, nowTick - lastSeenTick);
            if (lostTicks <= 2L) {
                currentAlpha = 1.0F;
            } else if (lostTicks < 5L) {
                currentAlpha = Math.max(0.0F, 1.0F - (float) (lostTicks - 2L) / 3.0F);
            } else {
                currentAlpha = 0.0F;
                hasActiveData = false;
                followState.reset();
            }
        } else {
            currentAlpha = 0.0F;
            hasActiveData = false;
        }

        if (hasActiveData && currentAlpha > 0.01F) {
            renderToFbo(mc);
            if (VRClientSettings.arDisplayMode != ArDisplayMode.AT_BLOCK) {
                boolean smooth = (VRClientSettings.arDisplayMode == ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW);
                float dist = Math.max(0.5F, VRClientSettings.arVisorHudDistance);
                panel.updateVisorPose(hmdPos, hmdRot, dist, -0.28F, smooth, VRClientSettings.arVisorFollowSpeed, followState);
            }
        }
    }

    private boolean extractAe2Data(Minecraft mc, VRTargetInspector.TargetHit hit) {
        initReflection();
        TileEntity te = hit.tileEntity;
        if (te == null) return false;

        boolean isGridHost = (clsIGridHost != null && clsIGridHost.isInstance(te));
        boolean isCableBus = (clsTileCableBus != null && clsTileCableBus.isInstance(te));
        if (!isGridHost && !isCableBus) {
            return false;
        }

        targetWorldX = hit.blockX + 0.5D;
        targetWorldY = hit.blockY + 1.15D;
        targetWorldZ = hit.blockZ + 0.5D;

        Block block = mc.theWorld.getBlock(hit.blockX, hit.blockY, hit.blockZ);
        cableLabel = (block != null) ? block.getLocalizedName() : "ME Network";
        usedChannels = 0;
        maxChannels = 8;
        connectedDevices = 0;

        if (isCableBus && mGetCableBus != null && clsForgeDir != null && unknownDir != null) {
            try {
                Object cb = mGetCableBus.invoke(te);
                if (cb != null) {
                    Method mGetPart = cb.getClass().getMethod("getPart", clsForgeDir);
                    Object centerPart = mGetPart.invoke(cb, unknownDir);
                    if (centerPart != null) {
                        String clsName = centerPart.getClass().getSimpleName();
                        if (clsName.contains("Dense")) {
                            maxChannels = 32;
                            cableLabel = "Dense Cable (32 max)";
                        } else {
                            maxChannels = 8;
                            cableLabel = "Standard Cable (8 max)";
                        }
                        try {
                            Method mGetChannels = centerPart.getClass().getMethod("getUsedChannels");
                            usedChannels = ((Number) mGetChannels.invoke(centerPart)).intValue();
                        } catch (Throwable ignored) {}
                    }
                }
            } catch (Throwable ignored) {}
        }

        hasActiveData = true;
        return true;
    }

    private void renderToFbo(Minecraft mc) {
        if (!panel.beginCapture(mc, FBO_W, FBO_H, GUI_W, GUI_H)) {
            return;
        }
        try {
            FontRenderer fr = mc.fontRenderer;

            // AE2 tech-blue AR panel
            Gui.drawRect(0, 0, GUI_W, GUI_H, 0xCC0B1420);
            Gui.drawRect(0, 0, GUI_W, 2, 0xFF4CC3FF);
            Gui.drawRect(0, GUI_H - 2, GUI_W, GUI_H, 0xFF4CC3FF);
            Gui.drawRect(0, 0, 2, GUI_H, 0xFF4CC3FF);
            Gui.drawRect(GUI_W - 2, 0, GUI_W, GUI_H, 0xFF4CC3FF);

            Gui.drawRect(2, 2, GUI_W - 2, 18, 0xAA132740);
            String title = cableLabel;
            if (title.length() > 28) {
                title = title.substring(0, 27) + "...";
            }
            fr.drawStringWithShadow(title, 8, 6, 0xFFD9F3FF);

            // Channel utilization bar
            int barX = 8;
            int barY = 26;
            int barW = GUI_W - 16;
            int barH = 14;
            Gui.drawRect(barX, barY, barX + barW, barY + barH, 0xFF1A2636);

            float frac = maxChannels > 0 ? Math.min(1.0F, Math.max(0.0F, (float) usedChannels / (float) maxChannels)) : 0.0F;
            int fillW = Math.round(barW * frac);
            int barColor = (frac >= 0.9F) ? 0xFFE64A4A : 0xFF2FA8FF;
            if (fillW > 0) {
                Gui.drawRect(barX, barY, barX + fillW, barY + barH, barColor);
            }
            String chText = String.format("Channels: %d / %d", usedChannels, maxChannels);
            fr.drawStringWithShadow(chText, barX + 4, barY + 3, 0xFFFFFFFF);

            String devText = "Grid Host: Active";
            if (connectedDevices > 0) {
                devText = "Connected Devices: " + connectedDevices;
            }
            fr.drawStringWithShadow(devText, 8, 48, 0xFFAAD8FF);
            fr.drawStringWithShadow("ME Network Visualizer (VR)", 8, 62, 0xFF7FA6C9);
        } finally {
            panel.endCapture(mc);
        }
    }

    public void renderWorld(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arAe2) {
            return;
        }
        if (VRClientSettings.arDisplayMode != ArDisplayMode.AT_BLOCK || !hasActiveData || currentAlpha <= 0.01F) {
            return;
        }

        Vector3f roomPos = VRControllerHandler.getInstance().worldToRoom(targetWorldX, targetWorldY, targetWorldZ, partialTicks);
        float widthMeters = 0.64F * VRClientSettings.arVisorHudScale;
        float heightMeters = widthMeters * ((float) GUI_H / (float) GUI_W);
        panel.renderInWorld(roomPos, hmdPos, widthMeters, heightMeters, currentAlpha, true);
    }

    public void renderVisor(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arAe2) {
            return;
        }
        if (VRClientSettings.arDisplayMode == ArDisplayMode.AT_BLOCK || !hasActiveData || currentAlpha <= 0.01F) {
            return;
        }

        boolean smooth = (VRClientSettings.arDisplayMode == ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW);
        float dist = Math.max(0.5F, VRClientSettings.arVisorHudDistance);
        float widthMeters = 0.52F * VRClientSettings.arVisorHudScale;
        float heightMeters = widthMeters * ((float) GUI_H / (float) GUI_W);

        panel.renderOnVisor(
                hmdPos,
                hmdRot,
                dist,
                -0.28F,
                widthMeters,
                heightMeters,
                currentAlpha,
                smooth,
                VRClientSettings.arVisorFollowSpeed,
                followState
        );
    }
}
