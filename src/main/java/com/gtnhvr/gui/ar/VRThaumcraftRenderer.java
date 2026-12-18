package com.gtnhvr.gui.ar;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders Thaumcraft aspect indicators and scan progress directly onto the purple glass
 * of the handheld Thaumometer in VR (no separate floating text window).
 */
@Lwjgl3Aware
public final class VRThaumcraftRenderer {

    private static final VRThaumcraftRenderer INSTANCE = new VRThaumcraftRenderer();

    private static final int GUI_W = 128;
    private static final int GUI_H = 96;
    private static final int FBO_W = GUI_W * 3;
    private static final int FBO_H = GUI_H * 3;

    public static final class AspectEntry {
        public final String tag;
        public final int amount;
        public final int color;
        public final ResourceLocation image;

        public AspectEntry(String tag, int amount, int color, ResourceLocation image) {
            this.tag = tag;
            this.amount = amount;
            this.color = color;
            this.image = image;
        }
    }

    private final VRArPanelRenderer panel = new VRArPanelRenderer();
    private boolean hasActiveData = false;
    private float scanProgress = 0.0F;
    private String targetName = "";
    private final List<AspectEntry> aspects = new ArrayList<>();

    private static boolean reflectionInit = false;
    private static Class<?> clsINode;
    private static Class<?> clsIAspectContainer;
    private static Method mGetAspects;
    private static Method mGetObjectAspects;
    private static Method mAspectListGetAspects;
    private static Method mAspectListGetAmount;
    private static Method mAspectGetTag;
    private static Method mAspectGetColor;
    private static Method mAspectGetImage;

    private VRThaumcraftRenderer() {}

    public static VRThaumcraftRenderer getInstance() {
        return INSTANCE;
    }

    private static void initReflection() {
        if (reflectionInit) return;
        reflectionInit = true;
        try {
            clsINode = Class.forName("thaumcraft.api.nodes.INode");
        } catch (Throwable ignored) {}
        try {
            clsIAspectContainer = Class.forName("thaumcraft.api.aspects.IAspectContainer");
            mGetAspects = clsIAspectContainer.getMethod("getAspects");
        } catch (Throwable ignored) {}
        try {
            Class<?> clsApiHelper = Class.forName("thaumcraft.api.ThaumcraftApiHelper");
            mGetObjectAspects = clsApiHelper.getMethod("getObjectAspects", ItemStack.class);
        } catch (Throwable ignored) {}
        try {
            Class<?> clsAspectList = Class.forName("thaumcraft.api.aspects.AspectList");
            Class<?> clsAspect = Class.forName("thaumcraft.api.aspects.Aspect");
            mAspectListGetAspects = clsAspectList.getMethod("getAspects");
            mAspectListGetAmount = clsAspectList.getMethod("getAmount", clsAspect);
            mAspectGetTag = clsAspect.getMethod("getTag");
            mAspectGetColor = clsAspect.getMethod("getColor");
            mAspectGetImage = clsAspect.getMethod("getImage");
        } catch (Throwable ignored) {}
    }

    public static boolean isThaumometerStack(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        String unloc = stack.getUnlocalizedName();
        String cls = stack.getItem().getClass().getName();
        return (unloc != null && unloc.toLowerCase().contains("thaumometer"))
                || cls.contains("ItemThaumometer");
    }

    public static Vector3f getWandHandWorldPos(float partialTicks) {
        VRControllerHandler handler = VRControllerHandler.getInstance();
        return VRClientSettings.leftHanded
                ? handler.getLeftHandWorldPos(partialTicks)
                : handler.getRightHandWorldPos(partialTicks);
    }

    public void updateAndCapture(Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arThaumcraft) {
            hasActiveData = false;
            return;
        }
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || mc.currentScreen != null) {
            hasActiveData = false;
            return;
        }

        boolean holdingThaumo = isThaumometerStack(mc.thePlayer.getHeldItem())
                || isThaumometerStack(com.gtnhvr.gui.VRHotbarSelector.getInstance().getOffhandItemStack(mc));
        if (!holdingThaumo) {
            hasActiveData = false;
            return;
        }

        scanProgress = 0.0F;
        if (mc.thePlayer.isUsingItem() && isThaumometerStack(mc.thePlayer.getItemInUse())) {
            int maxUse = mc.thePlayer.getItemInUse().getMaxItemUseDuration();
            int used = maxUse - mc.thePlayer.getItemInUseCount();
            if (maxUse > 0) {
                scanProgress = Math.max(0.0F, Math.min(1.0F, (float) used / 32.0F));
            }
        }

        aspects.clear();
        targetName = "";

        // Raycast perpendicular to the Thaumometer glass (not controller crosshair)
        MovingObjectPosition mop = null;
        Vector3f scanDir = com.gtnhvr.gui.VRHandRenderer.getThaumometerScanDirWorld(mc);
        if (scanDir != null) {
            double eyeX = mc.thePlayer.posX;
            double eyeY = mc.thePlayer.posY + (double) mc.thePlayer.getEyeHeight();
            double eyeZ = mc.thePlayer.posZ;
            Vec3 start = Vec3.createVectorHelper(eyeX, eyeY, eyeZ);
            Vec3 end = Vec3.createVectorHelper(eyeX + scanDir.x * 6.0D, eyeY + scanDir.y * 6.0D, eyeZ + scanDir.z * 6.0D);
            mop = mc.theWorld.rayTraceBlocks(start, end);
        }

        if (mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            TileEntity te = mc.theWorld.getTileEntity(mop.blockX, mop.blockY, mop.blockZ);
            if (te != null) {
                extractAspectsFromList(getContainerAspects(te));
            }
            net.minecraft.block.Block blk = mc.theWorld.getBlock(mop.blockX, mop.blockY, mop.blockZ);
            if (blk != null) {
                int meta = mc.theWorld.getBlockMetadata(mop.blockX, mop.blockY, mop.blockZ);
                try {
                    ItemStack blkStack = new ItemStack(blk, 1, meta);
                    targetName = blkStack.getDisplayName();
                    if (aspects.isEmpty() && mGetObjectAspects != null) {
                        Object list = mGetObjectAspects.invoke(null, blkStack);
                        extractAspectsFromList(list);
                    }
                } catch (Throwable ignored) {}
            }
        }

        hasActiveData = !aspects.isEmpty() || !targetName.isEmpty();
        if (hasActiveData) {
            renderToFbo(mc);
        }
    }

    private Object getContainerAspects(TileEntity te) {
        initReflection();
        if (te == null || clsIAspectContainer == null || !clsIAspectContainer.isInstance(te)) {
            return null;
        }
        try {
            return mGetAspects.invoke(te);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void extractAspectsFromList(Object aspectList) {
        initReflection();
        if (aspectList == null || mAspectListGetAspects == null) {
            return;
        }
        try {
            Object[] arr = (Object[]) mAspectListGetAspects.invoke(aspectList);
            if (arr != null) {
                for (Object asp : arr) {
                    if (asp == null) continue;
                    int amt = (Integer) mAspectListGetAmount.invoke(aspectList, asp);
                    if (amt <= 0) continue;
                    String tag = String.valueOf(mAspectGetTag.invoke(asp));
                    int color = (Integer) mAspectGetColor.invoke(asp);
                    ResourceLocation image = (mAspectGetImage != null) ? (ResourceLocation) mAspectGetImage.invoke(asp) : null;
                    aspects.add(new AspectEntry(tag, amt, color, image));
                }
            }
        } catch (Throwable ignored) {}
    }

    private void renderToFbo(Minecraft mc) {
        if (!panel.beginCapture(mc, FBO_W, FBO_H, GUI_W, GUI_H)) {
            return;
        }
        try {
            FontRenderer fr = mc.fontRenderer;

            // 1. Target name at top (2x larger, crisp, transparent background)
            if (targetName != null && !targetName.isEmpty()) {
                GLStateManager.glPushMatrix();
                GLStateManager.glTranslatef(GUI_W * 0.5F, 6.0F, 0.0F);
                GLStateManager.glScalef(1.5F, 1.5F, 1.0F);
                int w = fr.getStringWidth(targetName);
                fr.drawStringWithShadow(targetName, -w / 2, 0, 0xFFFFFFFF);
                GLStateManager.glPopMatrix();
            }

            // 2. Native Thaumcraft aspect icons + counts (2x larger)
            int maxShow = Math.min(aspects.size(), 4);
            if (maxShow > 0) {
                int iconSize = 26;
                int spacing = 30;
                int startX = (GUI_W - (maxShow - 1) * spacing) / 2;
                int cy = 44;
                Tessellator tess = Tessellator.instance;

                for (int i = 0; i < maxShow; i++) {
                    AspectEntry entry = aspects.get(i);
                    int cx = startX + i * spacing;

                    if (entry.image != null) {
                        mc.getTextureManager().bindTexture(entry.image);
                        GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
                        float r = ((entry.color >> 16) & 0xFF) / 255.0F;
                        float g = ((entry.color >> 8) & 0xFF) / 255.0F;
                        float b = (entry.color & 0xFF) / 255.0F;
                        GLStateManager.glColor4f(r, g, b, 1.0F);

                        int hs = iconSize / 2;
                        tess.startDrawingQuads();
                        tess.addVertexWithUV(cx - hs, cy - hs, 0.0D, 0.0D, 0.0D);
                        tess.addVertexWithUV(cx - hs, cy + hs, 0.0D, 0.0D, 1.0D);
                        tess.addVertexWithUV(cx + hs, cy + hs, 0.0D, 1.0D, 1.0D);
                        tess.addVertexWithUV(cx + hs, cy - hs, 0.0D, 1.0D, 0.0D);
                        tess.draw();
                    }

                    GLStateManager.glPushMatrix();
                    GLStateManager.glTranslatef(cx, cy + 16.0F, 0.0F);
                    GLStateManager.glScalef(1.5F, 1.5F, 1.0F);
                    String amtStr = String.valueOf(entry.amount);
                    fr.drawStringWithShadow(amtStr, -fr.getStringWidth(amtStr) / 2, 0, 0xFFFFFFFF);
                    GLStateManager.glPopMatrix();
                }
            }
        } finally {
            GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            panel.endCapture(mc);
        }
    }

    public void renderOnThaumometerGlass() {
        // Rendered in renderWorld() via stereo-safe FBO quad so both eyes always match.
    }

    public void renderWorld(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arThaumcraft) return;
        if (!hasActiveData || panel.getTextureId() == 0 || mc == null || mc.thePlayer == null) return;

        Vector3f tPos = new Vector3f();
        Quaternionf tRot = new Quaternionf();
        float[] outScale = new float[1];
        if (!com.gtnhvr.gui.VRHandRenderer.getActiveThaumometerPose(mc, tPos, tRot, outScale)) {
            return;
        }

        GLStateManager.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
        GLStateManager.glPushMatrix();
        java.nio.FloatBuffer proj = OpenXRRuntime.getEyeProjectionBuffer(eyeIndex, 0.05F, 100.0F);
        if (proj != null) GLStateManager.glLoadMatrix(proj);

        GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
        GLStateManager.glPushMatrix();
        java.nio.FloatBuffer mv = OpenXRRuntime.getMenuModelViewBuffer(eyeIndex);
        if (mv != null) GLStateManager.glLoadMatrix(mv);
        try {
            GLStateManager.glTranslatef(tPos.x, tPos.y, tPos.z);
            com.gtnhvr.gui.VRHandRenderer.applyQuaternionRotationPublic(tRot);
            float glassOffset = 0.045F * outScale[0];
            float hw = 0.14F * outScale[0] * 2.0F;
            float hh = 0.105F * outScale[0] * 2.0F;

            GLStateManager.glDisable(GL11.GL_LIGHTING);
            GLStateManager.glDisable(GL11.GL_CULL_FACE);
            GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
            GLStateManager.glEnable(GL11.GL_BLEND);
            GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GLStateManager.glDisable(GL11.GL_DEPTH_TEST);
            GLStateManager.glDepthMask(false);
            GLStateManager.glBindTexture(GL11.GL_TEXTURE_2D, panel.getTextureId());
            GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

            Tessellator tess = Tessellator.instance;
            tess.startDrawingQuads();
            tess.addVertexWithUV(-hw, -hh, glassOffset, 0.0D, 0.0D);
            tess.addVertexWithUV( hw, -hh, glassOffset, 1.0D, 0.0D);
            tess.addVertexWithUV( hw,  hh, glassOffset, 1.0D, 1.0D);
            tess.addVertexWithUV(-hw,  hh, glassOffset, 0.0D, 1.0D);
            tess.draw();
        } finally {
            GLStateManager.glDepthMask(true);
            GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
            GLStateManager.glPopMatrix();
            GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
            GLStateManager.glPopMatrix();
            GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
            GLStateManager.glPopAttrib();
        }
    }

    public void renderVisor(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        // Aspects are rendered directly on the purple Thaumometer glass, not in a separate Visor window
    }
}
