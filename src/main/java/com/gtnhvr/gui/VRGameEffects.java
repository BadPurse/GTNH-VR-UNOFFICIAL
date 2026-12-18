package com.gtnhvr.gui;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * Stereo-safe first-person VR game effects ported from Visor:
 * {@code GameEffectOnFire} and {@code GameEffectPumpkin}.
 */
@Lwjgl3Aware
public final class VRGameEffects {

    private static final ResourceLocation PUMPKIN_BLUR_TEX = new ResourceLocation("textures/misc/pumpkinblur.png");

    private VRGameEffects() {}

    public static void render(Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot) {
        if (mc == null || mc.thePlayer == null || mc.theWorld == null || hmdPos == null || hmdRot == null) return;
        if (mc.currentScreen != null) return;

        boolean burning = mc.thePlayer.isBurning();
        ItemStack helmet = mc.thePlayer.inventory != null ? mc.thePlayer.inventory.armorItemInSlot(3) : null;
        boolean pumpkin = com.gtnhvr.settings.VRClientSettings.pumpkinEffectEnabled
                && (helmet != null && helmet.getItem() == Item.getItemFromBlock(Blocks.pumpkin));
        boolean selfShadow = com.gtnhvr.settings.VRClientSettings.selfShadowEnabled;
        if (!burning && !pumpkin && !selfShadow) return;

        if (selfShadow) {
            GLStateManager.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            GLStateManager.glPushMatrix();
            try {
                // Grounded soft shadow disc directly below the player's HMD position (Visor GameEffectShadow)
                GLStateManager.glTranslatef(hmdPos.x, 0.02F, hmdPos.z);
                GLStateManager.glDisable(GL11.GL_LIGHTING);
                GLStateManager.glDisable(GL11.GL_TEXTURE_2D);
                GLStateManager.glEnable(GL11.GL_BLEND);
                GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GLStateManager.glDepthMask(false);
                GLStateManager.glDisable(GL11.GL_CULL_FACE);
                GLStateManager.glBegin(GL11.GL_TRIANGLE_FAN);
                GLStateManager.glColor4f(0.0F, 0.0F, 0.0F, 0.35F);
                GLStateManager.glVertex3f(0.0F, 0.0F, 0.0F);
                GLStateManager.glColor4f(0.0F, 0.0F, 0.0F, 0.0F);
                float r = 0.38F;
                for (int i = 0; i <= 16; i++) {
                    double a = (i / 16.0D) * Math.PI * 2.0D;
                    GLStateManager.glVertex3f((float) Math.cos(a) * r, 0.0F, (float) Math.sin(a) * r);
                }
                GLStateManager.glEnd();
            } finally {
                GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                GLStateManager.glPopMatrix();
                GLStateManager.glPopAttrib();
            }
        }
        if (!burning && !pumpkin) return;

        GLStateManager.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GLStateManager.glPushMatrix();
        try {
            Vector3f fwd = new Vector3f(0.0F, 0.0F, -0.25F);
            hmdRot.transform(fwd);
            GLStateManager.glTranslatef(hmdPos.x + fwd.x, hmdPos.y + fwd.y, hmdPos.z + fwd.z);
            float w = Math.max(-1.0F, Math.min(1.0F, hmdRot.w));
            float angle = (float) (2.0D * Math.acos(w));
            float s = (float) Math.sqrt(Math.max(0.0D, 1.0D - w * w));
            if (s > 1e-4F) {
                GLStateManager.glRotatef((float) Math.toDegrees(angle), hmdRot.x / s, hmdRot.y / s, hmdRot.z / s);
            }

            GLStateManager.glDisable(GL11.GL_LIGHTING);
            GLStateManager.glDisable(GL11.GL_DEPTH_TEST);
            GLStateManager.glEnable(GL11.GL_BLEND);
            GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GLStateManager.glDisable(GL11.GL_CULL_FACE);

            Tessellator tess = Tessellator.instance;
            if (pumpkin) {
                GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
                mc.getTextureManager().bindTexture(PUMPKIN_BLUR_TEX);
                GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 0.90F);
                float hs = 0.55F;
                tess.startDrawingQuads();
                tess.addVertexWithUV(-hs, -hs, 0.0D, 0.0D, 1.0D);
                tess.addVertexWithUV( hs, -hs, 0.0D, 1.0D, 1.0D);
                tess.addVertexWithUV( hs,  hs, 0.0D, 1.0D, 0.0D);
                tess.addVertexWithUV(-hs,  hs, 0.0D, 0.0D, 0.0D);
                tess.draw();
            }

            if (burning) {
                GLStateManager.glDisable(GL11.GL_TEXTURE_2D);
                float pulse = 0.22F + 0.10F * (float) Math.sin(System.currentTimeMillis() * 0.015D);
                // Warm orange/red fire vignette at bottom edge so center vision stays clear
                GLStateManager.glColor4f(1.0F, 0.38F, 0.04F, pulse);
                tess.startDrawingQuads();
                tess.addVertex(-0.55D, -0.55D, 0.001D);
                tess.addVertex( 0.55D, -0.55D, 0.001D);
                tess.addVertex( 0.55D, -0.10D, 0.001D);
                tess.addVertex(-0.55D, -0.10D, 0.001D);
                tess.draw();
            }
        } finally {
            GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GLStateManager.glPopMatrix();
            GLStateManager.glPopAttrib();
        }
    }
}
