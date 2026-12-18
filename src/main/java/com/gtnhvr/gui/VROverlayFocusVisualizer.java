package com.gtnhvr.gui;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.network.GTNHVRNetwork;
import com.gtnhvr.server.BowTensionManager;
import com.gtnhvr.server.GTNHVRServerConfig;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.List;

/**
 * Multiplayer VR overlay focus visualizer ported from VisorEssentials.
 * Broadcasts when the local player opens/closes a VR GUI screen and draws a subtle
 * floating indicator badge above other players who currently have an overlay focused.
 */
@Lwjgl3Aware
public final class VROverlayFocusVisualizer {

    private static boolean lastSentFocused = false;
    private static Object lastWorld = null;

    private VROverlayFocusVisualizer() {}

    public static void update(Minecraft mc) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) {
            if (lastWorld != null) {
                lastWorld = null;
                lastSentFocused = false;
                GTNHVRServerConfig.resetClientServerAllows();
            }
            return;
        }
        if (mc.theWorld != lastWorld) {
            lastWorld = mc.theWorld;
            lastSentFocused = false;
        }
        if (!GTNHVRServerConfig.serverAllowsOverlayFocus) {
            return;
        }
        boolean focused = (mc.currentScreen != null);
        if (focused != lastSentFocused) {
            lastSentFocused = focused;
            GTNHVRNetwork.sendOverlayFocus(focused);
        }
    }

    public static void render(Minecraft mc, int eyeIndex, float partialTicks) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) return;
        if (!GTNHVRServerConfig.serverAllowsOverlayFocus) return;

        @SuppressWarnings("unchecked")
        List<EntityPlayer> players = mc.theWorld.playerEntities;
        if (players == null || players.size() <= 1) return;

        Entity renderEntity = mc.renderViewEntity != null ? mc.renderViewEntity : mc.thePlayer;
        double camX = renderEntity.prevPosX + (renderEntity.posX - renderEntity.prevPosX) * partialTicks;
        double camY = renderEntity.prevPosY + (renderEntity.posY - renderEntity.prevPosY) * partialTicks;
        double camZ = renderEntity.prevPosZ + (renderEntity.posZ - renderEntity.prevPosZ) * partialTicks;

        BowTensionManager tracker = BowTensionManager.getInstance();
        boolean pushed = false;

        try {
            for (EntityPlayer player : players) {
                if (player == null || player == mc.thePlayer || player.isDead) continue;
                if (!tracker.isOverlayFocused(player.getUniqueID())) continue;

                double px = player.prevPosX + (player.posX - player.prevPosX) * partialTicks;
                double py = player.prevPosY + (player.posY - player.prevPosY) * partialTicks + player.height + 0.65D;
                double pz = player.prevPosZ + (player.posZ - player.prevPosZ) * partialTicks;

                float relX = (float) (px - camX);
                float relY = (float) (py - camY);
                float relZ = (float) (pz - camZ);
                float distSq = relX * relX + relY * relY + relZ * relZ;
                if (distSq > 64.0F * 64.0F) continue;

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
                    GLStateManager.glEnable(GL11.GL_BLEND);
                    GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                    GLStateManager.glDisable(GL11.GL_CULL_FACE);
                }

                float yaw = (float) Math.toDegrees(Math.atan2(-relX, -relZ));
                float pulse = 0.80F + 0.20F * (float) Math.sin(System.currentTimeMillis() * 0.004D);

                GLStateManager.glPushMatrix();
                GLStateManager.glTranslatef(relX, relY, relZ);
                GLStateManager.glRotatef(yaw, 0.0F, 1.0F, 0.0F);

                Tessellator tess = Tessellator.instance;
                // Outer glowing cyan/purple frame
                GLStateManager.glColor4f(0.45F, 0.72F, 1.0F, 0.85F * pulse);
                float hw = 0.19F;
                float hh = 0.13F;
                tess.startDrawingQuads();
                tess.addVertex(-hw, -hh, 0.0D);
                tess.addVertex( hw, -hh, 0.0D);
                tess.addVertex( hw,  hh, 0.0D);
                tess.addVertex(-hw,  hh, 0.0D);
                tess.draw();

                // Inner dark panel representing an open VR menu overlay
                GLStateManager.glColor4f(0.10F, 0.12F, 0.22F, 0.90F);
                float ihw = 0.155F;
                float ihh = 0.095F;
                tess.startDrawingQuads();
                tess.addVertex(-ihw, -ihh, 0.002D);
                tess.addVertex( ihw, -ihh, 0.002D);
                tess.addVertex( ihw,  ihh, 0.002D);
                tess.addVertex(-ihw,  ihh, 0.002D);
                tess.draw();

                // Three tiny accent dots (menu icon)
                GLStateManager.glColor4f(0.85F, 0.92F, 1.0F, 0.95F);
                for (int i = -1; i <= 1; i++) {
                    float cx = i * 0.065F;
                    float r = 0.018F;
                    tess.startDrawingQuads();
                    tess.addVertex(cx - r, -r, 0.004D);
                    tess.addVertex(cx + r, -r, 0.004D);
                    tess.addVertex(cx + r,  r, 0.004D);
                    tess.addVertex(cx - r,  r, 0.004D);
                    tess.draw();
                }

                GLStateManager.glPopMatrix();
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
}
