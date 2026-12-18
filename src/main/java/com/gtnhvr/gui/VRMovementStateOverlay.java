package com.gtnhvr.gui;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.gameplay.tasks.VRTaskRoomClimb;
import com.gtnhvr.gameplay.tasks.VRTaskRoomCrawl;
import com.gtnhvr.gameplay.tasks.VRTaskRoomSneak;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.Tessellator;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * Compact HUD badge showing active VR movement posture (Crawling, Sneaking,
 * Swimming, Climbing, Flying) ported from Visor's VROverlayMovementState.
 */
@Lwjgl3Aware
public final class VRMovementStateOverlay {

    private VRMovementStateOverlay() {}

    public static void render(Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot) {
        if (mc == null || mc.thePlayer == null || mc.theWorld == null || mc.currentScreen != null) return;
        if (mc.gameSettings.hideGUI) return;

        String label = null;
        float r = 1.0F, g = 1.0F, b = 1.0F;
        if (VRTaskRoomCrawl.getInstance().isCrawling()) {
            label = "CRAWL";
            r = 1.0F; g = 0.65F; b = 0.25F;
        } else if (VRTaskRoomClimb.getInstance().isClimbing()) {
            label = "CLIMB";
            r = 0.45F; g = 0.90F; b = 0.55F;
        } else if (mc.thePlayer.isInWater()) {
            label = "SWIM";
            r = 0.35F; g = 0.78F; b = 1.0F;
        } else if (VRTaskRoomSneak.getInstance().isSneaking() || mc.thePlayer.isSneaking()) {
            label = "SNEAK";
            r = 0.85F; g = 0.85F; b = 1.0F;
        } else if (mc.thePlayer.capabilities != null && mc.thePlayer.capabilities.isFlying) {
            label = "FLY";
            r = 0.75F; g = 0.95F; b = 1.0F;
        }
        if (label == null || hmdPos == null || hmdRot == null) return;

        FontRenderer fr = mc.fontRenderer;
        if (fr == null) return;

        GLStateManager.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GLStateManager.glPushMatrix();
        try {
            // Anchor gently in lower-left of the HMD view
            Vector3f offset = new Vector3f(-0.28F, -0.22F, -0.78F);
            hmdRot.transform(offset);
            GLStateManager.glTranslatef(hmdPos.x + offset.x, hmdPos.y + offset.y, hmdPos.z + offset.z);

            float qx = hmdRot.x, qy = hmdRot.y, qz = hmdRot.z, qw = hmdRot.w;
            if (qw < 0.0F) { qx = -qx; qy = -qy; qz = -qz; qw = -qw; }
            float angle = (float) (2.0D * Math.acos(Math.min(1.0F, qw)));
            float s = (float) Math.sqrt(Math.max(0.0D, 1.0D - qw * qw));
            if (s > 1e-4F) {
                GLStateManager.glRotatef((float) Math.toDegrees(angle), qx / s, qy / s, qz / s);
            }

            float textScale = 0.0042F;
            int textW = fr.getStringWidth(label);
            float hw = (textW * 0.5F + 6.0F) * textScale;
            float hh = 8.0F * textScale;

            GLStateManager.glDisable(GL11.GL_LIGHTING);
            GLStateManager.glDisable(GL11.GL_DEPTH_TEST);
            GLStateManager.glEnable(GL11.GL_BLEND);
            GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GLStateManager.glDisable(GL11.GL_TEXTURE_2D);
            GLStateManager.glDisable(GL11.GL_CULL_FACE);

            Tessellator tess = Tessellator.instance;
            GLStateManager.glColor4f(0.06F, 0.08F, 0.14F, 0.65F);
            tess.startDrawingQuads();
            tess.addVertex(-hw, -hh, 0.0D);
            tess.addVertex( hw, -hh, 0.0D);
            tess.addVertex( hw,  hh, 0.0D);
            tess.addVertex(-hw,  hh, 0.0D);
            tess.draw();

            GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
            GLStateManager.glScalef(textScale, -textScale, textScale);
            int color = ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
            fr.drawStringWithShadow(label, -textW / 2, -4, color);
        } finally {
            GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GLStateManager.glPopMatrix();
            GLStateManager.glPopAttrib();
        }
    }
}
