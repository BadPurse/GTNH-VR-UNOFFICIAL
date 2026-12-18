package com.gtnhvr.gui;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.gameplay.tasks.VRTaskBow;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.List;

/**
 * 64-block VR bow aiming crosshair ported from VisorEssentials (BowAimCrosshairRenderer).
 * Raycasts from the bow hand along the bow controller's forward direction against both blocks
 * and entities, rendering an inverting '+' crosshair at the impact point.
 */
@Lwjgl3Aware
public final class BowAimCrosshairRenderer {

    private static final ResourceLocation ICONS_TEX = new ResourceLocation("textures/gui/icons.png");
    private static final double MAX_AIM_DISTANCE = 64.0D;
    private static final float SCALE_REF_DISTANCE = 4.5F;
    private static final float BASE_SCALE = 0.06F;

    private BowAimCrosshairRenderer() {}

    public static void render(Minecraft mc, int eyeIndex, float partialTicks) {
        VRTaskBow bow = VRTaskBow.getInstance();
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || mc.currentScreen != null) return;
        if (!bow.isBowHeld(mc) || !bow.isNotched()) return;

        VRControllerHandler handler = VRControllerHandler.getInstance();
        boolean bowInMain = bow.isBowInMainHand();
        boolean bowPhysicalRight = com.gtnhvr.settings.VRClientSettings.leftHanded ? !bowInMain : bowInMain;
        Vector3f bowWorldPos = bowPhysicalRight ? handler.getRightHandWorldPos(partialTicks) : handler.getLeftHandWorldPos(partialTicks);
        Vector3f aimDir = bowPhysicalRight ? handler.getRightHandWorldDir() : handler.getLeftHandWorldDir();
        if (bowWorldPos == null || aimDir == null || aimDir.lengthSquared() < 1e-6F) return;
        aimDir = new Vector3f(aimDir).normalize();

        Vec3 rayStart = Vec3.createVectorHelper(bowWorldPos.x, bowWorldPos.y, bowWorldPos.z);
        Vec3 rayEnd = Vec3.createVectorHelper(
                bowWorldPos.x + aimDir.x * MAX_AIM_DISTANCE,
                bowWorldPos.y + aimDir.y * MAX_AIM_DISTANCE,
                bowWorldPos.z + aimDir.z * MAX_AIM_DISTANCE);

        MovingObjectPosition blockHit = mc.theWorld.func_147447_a(rayStart, rayEnd, false, true, false);
        Vec3 hitPos = (blockHit != null && blockHit.hitVec != null) ? blockHit.hitVec : rayEnd;
        double closestDist = rayStart.distanceTo(hitPos);
        boolean hitEntity = false;

        // Entity raycast up to block hit distance
        AxisAlignedBB box = mc.thePlayer.boundingBox.addCoord(
                aimDir.x * closestDist, aimDir.y * closestDist, aimDir.z * closestDist).expand(1.5D, 1.5D, 1.5D);
        @SuppressWarnings("unchecked")
        List<Entity> entities = mc.theWorld.getEntitiesWithinAABBExcludingEntity(mc.thePlayer, box);
        if (entities != null) {
            for (Entity e : entities) {
                if (e == null || !e.canBeCollidedWith()) continue;
                AxisAlignedBB ebb = e.boundingBox.expand(0.3D, 0.3D, 0.3D);
                MovingObjectPosition intercept = ebb.calculateIntercept(rayStart, hitPos);
                if (intercept != null && intercept.hitVec != null) {
                    double d = rayStart.distanceTo(intercept.hitVec);
                    if (d < closestDist) {
                        closestDist = d;
                        hitPos = intercept.hitVec;
                        hitEntity = true;
                    }
                }
            }
        }

        Entity renderEntity = mc.renderViewEntity != null ? mc.renderViewEntity : mc.thePlayer;
        double camX = renderEntity.prevPosX + (renderEntity.posX - renderEntity.prevPosX) * partialTicks;
        double camY = renderEntity.prevPosY + (renderEntity.posY - renderEntity.prevPosY) * partialTicks;
        double camZ = renderEntity.prevPosZ + (renderEntity.posZ - renderEntity.prevPosZ) * partialTicks;

        float dist = (float) closestDist;
        float scale = BASE_SCALE * Math.max(0.5F, dist / SCALE_REF_DISTANCE);
        float relX = (float) (hitPos.xCoord - camX);
        float relY = (float) (hitPos.yCoord - camY);
        float relZ = (float) (hitPos.zCoord - camZ);

        GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
        GLStateManager.glPushMatrix();
        FloatBuffer proj = OpenXRRuntime.getEyeProjectionBuffer(eyeIndex, 0.05F, 100.0F);
        if (proj != null) GLStateManager.glLoadMatrix(proj);

        GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
        GLStateManager.glPushMatrix();
        FloatBuffer mv = OpenXRRuntime.getEyeModelViewBuffer(eyeIndex, partialTicks);
        if (mv != null) GLStateManager.glLoadMatrix(mv);

        GLStateManager.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        try {
            GLStateManager.glDisable(GL11.GL_LIGHTING);
            GLStateManager.glDisable(GL11.GL_DEPTH_TEST);
            GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
            GLStateManager.glEnable(GL11.GL_BLEND);
            GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GLStateManager.glDisable(GL11.GL_CULL_FACE);

            GLStateManager.glTranslatef(relX, relY, relZ);
            // Billboard toward eye
            float yaw = (float) Math.toDegrees(Math.atan2(-aimDir.x, aimDir.z));
            float pitch = (float) -Math.toDegrees(Math.asin(Math.max(-1.0F, Math.min(1.0F, aimDir.y))));
            GLStateManager.glRotatef(-yaw, 0.0F, 1.0F, 0.0F);
            GLStateManager.glRotatef(pitch, 1.0F, 0.0F, 0.0F);

            mc.getTextureManager().bindTexture(ICONS_TEX);
            if (hitEntity) {
                GLStateManager.glColor4f(1.0F, 0.35F, 0.25F, 0.95F);
            } else if (blockHit != null) {
                GLStateManager.glColor4f(1.0F, 0.95F, 0.55F, 0.90F);
            } else {
                GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 0.55F);
            }

            float uvSize = 15.0F / 256.0F;
            Tessellator tess = Tessellator.instance;
            tess.startDrawingQuads();
            tess.addVertexWithUV(-scale, -scale, 0.0D, 0.0D, uvSize);
            tess.addVertexWithUV( scale, -scale, 0.0D, uvSize, uvSize);
            tess.addVertexWithUV( scale,  scale, 0.0D, uvSize, 0.0D);
            tess.addVertexWithUV(-scale,  scale, 0.0D, 0.0D, 0.0D);
            tess.draw();
        } finally {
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
