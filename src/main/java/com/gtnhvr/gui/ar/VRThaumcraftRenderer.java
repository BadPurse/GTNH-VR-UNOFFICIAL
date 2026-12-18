package com.gtnhvr.gui.ar;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.StatCollector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Stereoscopic 3D AR renderer for Thaumcraft Aura Nodes, Aspect Containers, and Goggles of Revealing.
 * Uses reflection against Thaumcraft API interfaces so GTNH-VR compiles cleanly even without Thaumcraft
 * on the compile classpath, while supporting full runtime inspection in GTNH 2.9.0.
 */
@Lwjgl3Aware
public final class VRThaumcraftRenderer {

    private static final VRThaumcraftRenderer INSTANCE = new VRThaumcraftRenderer();

    private static final int GUI_W = 188;
    private static final int GUI_H = 114;
    private static final int FBO_W = GUI_W * 3;
    private static final int FBO_H = GUI_H * 3;

    public static final class AspectEntry {
        public final String tag;
        public final String displayName;
        public final int amount;
        public final int color;

        public AspectEntry(String tag, String displayName, int amount, int color) {
            this.tag = tag;
            this.displayName = displayName;
            this.amount = amount;
            this.color = color;
        }
    }

    private final VRArPanelRenderer panel = new VRArPanelRenderer();
    private final VRArPanelRenderer.SmoothFollowState followState = new VRArPanelRenderer.SmoothFollowState();

    private boolean hasActiveData = false;
    private String headerTitle = "Aura Node";
    private String subTitle = "";
    private final List<AspectEntry> aspects = new ArrayList<>();

    private double targetWorldX = 0.0D;
    private double targetWorldY = 0.0D;
    private double targetWorldZ = 0.0D;

    private long lastSeenTick = -1L;
    private float currentAlpha = 0.0F;

    private static boolean reflectionInit = false;
    private static Class<?> clsINode;
    private static Class<?> clsIAspectContainer;
    private static Class<?> clsIGoggles;
    private static Class<?> clsIRevealer;
    private static Method mGetNodeType;
    private static Method mGetNodeModifier;
    private static Method mGetAspects;
    private static Method mAspectListGetAspects;
    private static Method mAspectListGetAmount;
    private static Method mAspectGetName;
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
            mGetNodeType = clsINode.getMethod("getNodeType");
            mGetNodeModifier = clsINode.getMethod("getNodeModifier");
        } catch (Throwable ignored) {}

        try {
            clsIAspectContainer = Class.forName("thaumcraft.api.aspects.IAspectContainer");
            mGetAspects = clsIAspectContainer.getMethod("getAspects");
        } catch (Throwable ignored) {}

        try {
            clsIGoggles = Class.forName("thaumcraft.api.nodes.IGoggles");
        } catch (Throwable ignored) {}

        try {
            clsIRevealer = Class.forName("thaumcraft.api.IRevealer");
        } catch (Throwable ignored) {}

        try {
            Class<?> clsAspectList = Class.forName("thaumcraft.api.aspects.AspectList");
            Class<?> clsAspect = Class.forName("thaumcraft.api.aspects.Aspect");
            mAspectListGetAspects = clsAspectList.getMethod("getAspects");
            mAspectListGetAmount = clsAspectList.getMethod("getAmount", clsAspect);
            mAspectGetName = clsAspect.getMethod("getName");
            mAspectGetTag = clsAspect.getMethod("getTag");
            mAspectGetColor = clsAspect.getMethod("getColor");
        } catch (Throwable ignored) {}
    }

    public static boolean canPlayerSeeAspects(Minecraft mc) {
        if (mc == null || mc.thePlayer == null) return false;
        initReflection();

        ItemStack helm = mc.thePlayer.getCurrentArmor(3);
        if (isRevealerItem(helm)) return true;

        ItemStack held = mc.thePlayer.getCurrentEquippedItem();
        return isRevealerItem(held);
    }

    private static boolean isRevealerItem(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        Object item = stack.getItem();
        if (clsIGoggles != null && clsIGoggles.isInstance(item)) return true;
        if (clsIRevealer != null && clsIRevealer.isInstance(item)) return true;
        String name = stack.getUnlocalizedName();
        return name != null && (name.contains("Goggles") || name.contains("Thaumometer"));
    }

    /**
     * Returns the active controller hand world position for Thaumcraft vis drain beam redirection.
     */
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
        if (VRClientSettings.arDisplayMode == ArDisplayMode.AT_BLOCK) {
            // In AT_BLOCK mode, native Thaumcraft Goggles & Aura Node world rendering handles display
            hasActiveData = false;
            followState.reset();
            return;
        }

        long nowTick = mc.theWorld.getTotalWorldTime();
        boolean found = false;

        if (canPlayerSeeAspects(mc)) {
            VRTargetInspector.TargetHit hit = VRTargetInspector.inspect(mc, partialTicks);
            if (hit != null && hit.isTileEntity() && hit.tileEntity != null) {
                found = extractThaumcraftData(hit);
            }
        }

        if (found) {
            lastSeenTick = nowTick;
            currentAlpha = 1.0F;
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

        if (hasActiveData && currentAlpha > 0.01F) {
            renderToFbo(mc);
            boolean smooth = (VRClientSettings.arDisplayMode == ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW);
            float dist = Math.max(0.5F, VRClientSettings.arVisorHudDistance);
            panel.updateVisorPose(hmdPos, hmdRot, dist, -0.14F, smooth, VRClientSettings.arVisorFollowSpeed, followState);
        }
    }

    private boolean extractThaumcraftData(VRTargetInspector.TargetHit hit) {
        initReflection();
        TileEntity te = hit.tileEntity;
        if (te == null || clsIAspectContainer == null || !clsIAspectContainer.isInstance(te)) {
            return false;
        }

        aspects.clear();
        targetWorldX = hit.blockX + 0.5D;
        targetWorldY = hit.blockY + 1.25D;
        targetWorldZ = hit.blockZ + 0.5D;

        boolean isNode = (clsINode != null && clsINode.isInstance(te));
        if (isNode) {
            headerTitle = "Aura Node";
            String typeStr = "NORMAL";
            String modStr = "";
            try {
                Object typeObj = mGetNodeType.invoke(te);
                if (typeObj != null) typeStr = typeObj.toString();
                Object modObj = mGetNodeModifier.invoke(te);
                if (modObj != null && !"NONE".equals(modObj.toString())) {
                    modStr = " (" + modObj + ")";
                }
            } catch (Throwable ignored) {}
            subTitle = typeStr + modStr;
        } else {
            headerTitle = "Aspect Container";
            subTitle = hit.blockX + ", " + hit.blockY + ", " + hit.blockZ;
        }

        try {
            Object aspectList = mGetAspects.invoke(te);
            if (aspectList != null && mAspectListGetAspects != null) {
                Object[] arr = (Object[]) mAspectListGetAspects.invoke(aspectList);
                if (arr != null) {
                    for (Object asp : arr) {
                        if (asp == null) continue;
                        int amt = (Integer) mAspectListGetAmount.invoke(aspectList, asp);
                        if (amt <= 0) continue;
                        String tag = String.valueOf(mAspectGetTag.invoke(asp));
                        String name = String.valueOf(mAspectGetName.invoke(asp));
                        String locKey = "tc.aspect." + tag;
                        String loc = StatCollector.translateToLocal(locKey);
                        String display = (loc != null && !loc.equals(locKey)) ? loc : name;
                        int color = (Integer) mAspectGetColor.invoke(asp);
                        aspects.add(new AspectEntry(tag, display, amt, color));
                    }
                }
            }
        } catch (Throwable ignored) {}

        if (aspects.isEmpty() && !isNode) {
            return false;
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

            // Thaumcraft arcane purple/gold AR panel
            Gui.drawRect(0, 0, GUI_W, GUI_H, 0xCC160F24);
            Gui.drawRect(0, 0, GUI_W, 2, 0xFFB87CFF);
            Gui.drawRect(0, GUI_H - 2, GUI_W, GUI_H, 0xFFB87CFF);
            Gui.drawRect(0, 0, 2, GUI_H, 0xFFB87CFF);
            Gui.drawRect(GUI_W - 2, 0, GUI_W, GUI_H, 0xFFB87CFF);

            Gui.drawRect(2, 2, GUI_W - 2, 18, 0xAA2A1944);
            fr.drawStringWithShadow(headerTitle, 8, 6, 0xFFEEDDFF);

            int y = 22;
            if (subTitle != null && !subTitle.isEmpty()) {
                fr.drawStringWithShadow(subTitle, 8, y, 0xFFFFD875);
                y += 12;
            }

            if (aspects.isEmpty()) {
                fr.drawStringWithShadow("No aspects", 8, y + 4, 0xFFAAAAAA);
            } else {
                int maxToShow = Math.min(aspects.size(), 6);
                for (int i = 0; i < maxToShow; i++) {
                    AspectEntry entry = aspects.get(i);
                    int swatchColor = 0xFF000000 | (entry.color & 0x00FFFFFF);
                    Gui.drawRect(8, y + 1, 16, y + 9, swatchColor);
                    fr.drawStringWithShadow(entry.displayName, 20, y + 1, 0xFFFFFFFF);
                    String amtStr = String.valueOf(entry.amount);
                    fr.drawStringWithShadow(amtStr, GUI_W - 10 - fr.getStringWidth(amtStr), y + 1, 0xFFE0C8FF);
                    y += 12;
                }
            }
        } finally {
            panel.endCapture(mc);
        }
    }

    public void renderWorld(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        // AT_BLOCK uses native Thaumcraft 6-DoF world rendering via MixinThaumcraftRenderEventHandler / MixinThaumcraftTileNodeRenderer
    }

    public void renderVisor(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arThaumcraft) {
            return;
        }
        if (VRClientSettings.arDisplayMode == ArDisplayMode.AT_BLOCK || !hasActiveData || currentAlpha <= 0.01F) {
            return;
        }

        boolean smooth = (VRClientSettings.arDisplayMode == ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW);
        float dist = Math.max(0.5F, VRClientSettings.arVisorHudDistance);
        float widthMeters = 0.54F * VRClientSettings.arVisorHudScale;
        float heightMeters = widthMeters * ((float) GUI_H / (float) GUI_W);

        panel.renderOnVisor(
                hmdPos,
                hmdRot,
                dist,
                -0.14F,
                widthMeters,
                heightMeters,
                currentAlpha,
                smooth,
                VRClientSettings.arVisorFollowSpeed,
                followState
        );
    }
}
