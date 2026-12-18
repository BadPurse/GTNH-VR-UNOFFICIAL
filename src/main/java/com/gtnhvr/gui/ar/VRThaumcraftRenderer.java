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

        public AspectEntry(String tag, int amount, int color) {
            this.tag = tag;
            this.amount = amount;
            this.color = color;
        }
    }

    private final VRArPanelRenderer panel = new VRArPanelRenderer();

    private boolean hasActiveData = false;
    private float scanProgress = 0.0F;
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

        boolean holdingThaumo = isThaumometerStack(mc.thePlayer.getHeldItem());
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
        VRTargetInspector.TargetHit hit = VRTargetInspector.inspect(mc, partialTicks);
        if (hit != null && hit.isBlock()) {
            if (hit.tileEntity != null) {
                extractAspectsFromList(getContainerAspects(hit.tileEntity));
            }
            if (aspects.isEmpty() && mGetObjectAspects != null) {
                net.minecraft.block.Block blk = mc.theWorld.getBlock(hit.blockX, hit.blockY, hit.blockZ);
                if (blk != null) {
                    int meta = mc.theWorld.getBlockMetadata(hit.blockX, hit.blockY, hit.blockZ);
                    try {
                        Object list = mGetObjectAspects.invoke(null, new ItemStack(blk, 1, meta));
                        extractAspectsFromList(list);
                    } catch (Throwable ignored) {}
                }
            }
        }

        if (aspects.isEmpty() && scanProgress <= 0.01F) {
            hasActiveData = false;
            return;
        }

        hasActiveData = true;
        renderToFbo(mc);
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
                    aspects.add(new AspectEntry(tag, amt, color));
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

            // Compact aspect badges rendered directly onto the purple glass (transparent background)
            int cols = 3;
            int cellW = 38;
            int cellH = 28;
            int startX = 8;
            int startY = 10;

            int maxShow = Math.min(aspects.size(), 6);
            for (int i = 0; i < maxShow; i++) {
                AspectEntry entry = aspects.get(i);
                int col = i % cols;
                int row = i / cols;
                int cx = startX + col * cellW;
                int cy = startY + row * cellH;

                int badgeColor = 0xDD000000 | (entry.color & 0x00FFFFFF);
                Gui.drawRect(cx + 6, cy, cx + 26, cy + 16, badgeColor);
                String shortTag = entry.tag.length() > 3 ? entry.tag.substring(0, 3).toUpperCase() : entry.tag.toUpperCase();
                fr.drawStringWithShadow(shortTag, cx + 8, cy + 4, 0xFFFFFFFF);

                String amtStr = String.valueOf(entry.amount);
                fr.drawStringWithShadow(amtStr, cx + 16 - fr.getStringWidth(amtStr) / 2, cy + 18, 0xFFEEDDFF);
            }

            if (scanProgress > 0.01F) {
                int barW = GUI_W - 24;
                int barX = 12;
                int barY = GUI_H - 14;
                Gui.drawRect(barX, barY, barX + barW, barY + 6, 0xAA220A38);
                Gui.drawRect(barX, barY, barX + Math.round(barW * scanProgress), barY + 6, 0xFFD980FF);
            }
        } finally {
            panel.endCapture(mc);
        }
    }

    /**
     * Renders the captured aspect badges directly inside the purple glass frame of the Thaumometer
     * in its local model space (called from {@link com.gtnhvr.gui.VRHandRenderer}).
     */
    public void renderOnThaumometerGlass() {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arThaumcraft) return;
        if (!hasActiveData || panel.getTextureId() == 0) return;

        GLStateManager.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GLStateManager.glPushMatrix();
        try {
            GLStateManager.glDisable(GL11.GL_LIGHTING);
            GLStateManager.glDisable(GL11.GL_CULL_FACE);
            GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
            GLStateManager.glEnable(GL11.GL_BLEND);
            GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GLStateManager.glDisable(GL11.GL_DEPTH_TEST);
            GLStateManager.glDepthMask(false);

            GLStateManager.glBindTexture(GL11.GL_TEXTURE_2D, panel.getTextureId());
            GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 0.95F);

            // Positioned at the center of scanner.obj's purple glass lens (0.5, 0.5, 0.5)
            float hw = 0.34F;
            float hh = 0.26F;
            Tessellator tess = Tessellator.instance;
            tess.startDrawingQuads();
            tess.addVertexWithUV(0.5D - hw, 0.5D - hh, 0.53D, 0.0D, 0.0D);
            tess.addVertexWithUV(0.5D + hw, 0.5D - hh, 0.53D, 1.0D, 0.0D);
            tess.addVertexWithUV(0.5D + hw, 0.5D + hh, 0.53D, 1.0D, 1.0D);
            tess.addVertexWithUV(0.5D - hw, 0.5D + hh, 0.53D, 0.0D, 1.0D);
            tess.draw();
        } finally {
            GLStateManager.glDepthMask(true);
            GLStateManager.glPopMatrix();
            GLStateManager.glPopAttrib();
        }
    }

    public void renderWorld(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        // Native Thaumcraft 6-DoF world rendering handles Aura Nodes & Goggles of Revealing tags
    }

    public void renderVisor(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        // Aspects are rendered directly on the purple Thaumometer glass, not in a separate Visor window
    }
}
