package com.gtnhvr.gui;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.network.GTNHVRNetwork;
import com.gtnhvr.server.VRPlayerPoseTracker;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.List;

/**
 * Syncs local VR head/hand poses to multiplayer servers (~20Hz) and renders
 * other VR players' tracked hands in world space (1.7.10 port of Visor's
 * VRPlayerRendererHandsOnly).
 */
@Lwjgl3Aware
public final class VRRemotePlayerRenderer {

    private static final long SEND_INTERVAL_MS = 50L;
    private static long lastSendMs = 0L;
    private static Object lastWorld = null;

    private VRRemotePlayerRenderer() {}

    public static void updateAndSync(Minecraft mc, Vector3f hmdPos, float partialTicks) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) {
            if (lastWorld != null) {
                lastWorld = null;
                VRPlayerPoseTracker.getInstance().clear();
            }
            return;
        }
        if (mc.theWorld != lastWorld) {
            lastWorld = mc.theWorld;
            VRPlayerPoseTracker.getInstance().clear();
        }
        if (mc.isSingleplayer() && mc.theWorld.playerEntities.size() <= 1) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastSendMs < SEND_INTERVAL_MS) return;
        lastSendMs = now;

        VRControllerHandler handler = VRControllerHandler.getInstance();
        Vector3f lp = handler.getLeftHandWorldPos(partialTicks);
        Vector3f rp = handler.getRightHandWorldPos(partialTicks);
        Quaternionf lq = handler.getLeftHandRot();
        Quaternionf rq = handler.getRightHandRot();
        if (lp == null || rp == null || lq == null || rq == null) return;

        float hx = (float) mc.thePlayer.posX + (hmdPos != null ? hmdPos.x : 0.0F);
        float hy = (float) mc.thePlayer.posY + (hmdPos != null ? hmdPos.y : 1.62F);
        float hz = (float) mc.thePlayer.posZ + (hmdPos != null ? hmdPos.z : 0.0F);

        GTNHVRNetwork.sendPlayerVRPose(
                hx, hy, hz,
                lp.x, lp.y, lp.z, lq.x, lq.y, lq.z, lq.w,
                rp.x, rp.y, rp.z, rq.x, rq.y, rq.z, rq.w,
                VRClientSettings.leftHanded);
    }

    public static void render(Minecraft mc, int eyeIndex, float partialTicks) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) return;
        @SuppressWarnings("unchecked")
        List<EntityPlayer> players = mc.theWorld.playerEntities;
        if (players == null || players.size() <= 1) return;

        Entity renderEntity = mc.renderViewEntity != null ? mc.renderViewEntity : mc.thePlayer;
        double camX = renderEntity.prevPosX + (renderEntity.posX - renderEntity.prevPosX) * partialTicks;
        double camY = renderEntity.prevPosY + (renderEntity.posY - renderEntity.prevPosY) * partialTicks;
        double camZ = renderEntity.prevPosZ + (renderEntity.posZ - renderEntity.prevPosZ) * partialTicks;

        VRPlayerPoseTracker tracker = VRPlayerPoseTracker.getInstance();
        boolean pushed = false;

        try {
            for (EntityPlayer player : players) {
                if (player == null || player == mc.thePlayer || player.isDead) continue;
                VRPlayerPoseTracker.PoseData pose = tracker.getPose(player.getUniqueID());
                if (pose == null) continue;

                if (!pushed) {
                    pushed = true;
                    GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
                    GLStateManager.glPushMatrix();
                    FloatBuffer proj = OpenXRRuntime.getEyeProjectionBuffer(eyeIndex, 0.05F, 100.0F);
                    if (proj != null) GLStateManager.glLoadMatrix(proj);

                    GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
                    GLStateManager.glPushMatrix();
                    FloatBuffer mv = OpenXRRuntime.getEyeModelViewBuffer(eyeIndex, partialTicks);
                    if (mv != null) GLStateManager.glLoadMatrix(mv);

                    GLStateManager.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
                    GLStateManager.glDisable(GL11.GL_LIGHTING);
                    GLStateManager.glDisable(GL11.GL_TEXTURE_2D);
                    GLStateManager.glEnable(GL11.GL_DEPTH_TEST);
                    GLStateManager.glDisable(GL11.GL_CULL_FACE);
                }

                renderHandBox(pose.leftX - camX, pose.leftY - camY, pose.leftZ - camZ,
                        pose.leftQx, pose.leftQy, pose.leftQz, pose.leftQw,
                        0.92F, 0.78F, 0.68F);
                renderHandBox(pose.rightX - camX, pose.rightY - camY, pose.rightZ - camZ,
                        pose.rightQx, pose.rightQy, pose.rightQz, pose.rightQw,
                        0.92F, 0.78F, 0.68F);
            }
        } finally {
            if (pushed) {
                GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                GLStateManager.glPopAttrib();
                GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
                GLStateManager.glPopMatrix();
                GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
                GLStateManager.glPopMatrix();
                GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
            }
        }
    }

    private static void renderHandBox(double rx, double ry, double rz,
                                      float qx, float qy, float qz, float qw,
                                      float r, float g, float b) {
        GLStateManager.glPushMatrix();
        GLStateManager.glTranslatef((float) rx, (float) ry, (float) rz);
        Quaternionf q = new Quaternionf(qx, qy, qz, qw);
        float w = Math.max(-1.0F, Math.min(1.0F, q.w));
        float angle = (float) (2.0D * Math.acos(w));
        float s = (float) Math.sqrt(Math.max(0.0D, 1.0D - w * w));
        if (s > 1e-4F) {
            GLStateManager.glRotatef((float) Math.toDegrees(angle), q.x / s, q.y / s, q.z / s);
        }

        float hw = 0.05F;
        float hh = 0.05F;
        float len = 0.24F;
        Tessellator tess = Tessellator.instance;
        GLStateManager.glColor4f(r, g, b, 1.0F);
        tess.startDrawingQuads();
        // Front
        tess.addVertex(-hw, -hh, 0); tess.addVertex(hw, -hh, 0); tess.addVertex(hw, hh, 0); tess.addVertex(-hw, hh, 0);
        // Back
        tess.addVertex(hw, -hh, len); tess.addVertex(-hw, -hh, len); tess.addVertex(-hw, hh, len); tess.addVertex(hw, hh, len);
        // Top
        tess.addVertex(-hw, hh, 0); tess.addVertex(hw, hh, 0); tess.addVertex(hw, hh, len); tess.addVertex(-hw, hh, len);
        // Bottom
        tess.addVertex(-hw, -hh, len); tess.addVertex(hw, -hh, len); tess.addVertex(hw, -hh, 0); tess.addVertex(-hw, -hh, 0);
        // Left
        tess.addVertex(-hw, -hh, len); tess.addVertex(-hw, -hh, 0); tess.addVertex(-hw, hh, 0); tess.addVertex(-hw, hh, len);
        // Right
        tess.addVertex(hw, -hh, 0); tess.addVertex(hw, -hh, len); tess.addVertex(hw, hh, len); tess.addVertex(hw, hh, 0);
        tess.draw();

        GLStateManager.glPopMatrix();
    }
}
