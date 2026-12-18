package com.gtnhvr.gui.ar;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.entity.Entity;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Static, undistorted 3D AR renderer for containers, double chests, fluid tanks, and GregTech machines.
 * Relies on HoloInventory's server sync (triggered via {@code mc.objectMouseOver} in {@code ClientLifecycle})
 * while rendering a clean, constant-scale FBO panel without 2D flat-screen perspective distortion.
 */
@Lwjgl3Aware
public final class VRHoloInventoryRenderer {

    private static final VRHoloInventoryRenderer INSTANCE = new VRHoloInventoryRenderer();
    private static final RenderItem ITEM_RENDER = new RenderItem();

    private static final int GUI_W = 196;
    private static final int GUI_H = 112;
    private static final int FBO_W = GUI_W * 3;
    private static final int FBO_H = GUI_H * 3;

    private static final int MAX_COLS = 9;
    private static final int MAX_ITEMS = 27;

    private final VRArPanelRenderer panel = new VRArPanelRenderer();
    private final VRArPanelRenderer.SmoothFollowState followState = new VRArPanelRenderer.SmoothFollowState();

    private boolean hasActiveData = false;
    private String title = "";
    private final List<ItemStack> items = new ArrayList<>();
    private final List<FluidTankInfo> tanks = new ArrayList<>();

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
        return false;
    }

    public static void setHoloRendererInstance(Object instance) {
        // Kept for MixinHoloInventoryRenderer compatibility
    }

    /**
     * Updates target data and renders the static FBO once per frame BEFORE left/right eye passes.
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

        boolean found = false;
        if (hit != null && hit.hasTarget()) {
            found = extractTargetData(mc, hit);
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
            if (VRClientSettings.arDisplayMode != ArDisplayMode.AT_BLOCK) {
                boolean smooth = (VRClientSettings.arDisplayMode == ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW);
                float dist = Math.max(0.5F, VRClientSettings.arVisorHudDistance);
                panel.updateVisorPose(hmdPos, hmdRot, dist, 0.08F, smooth, VRClientSettings.arVisorFollowSpeed, followState);
            }
        }
    }

    private boolean extractTargetData(Minecraft mc, VRTargetInspector.TargetHit hit) {
        items.clear();
        tanks.clear();
        String resolvedTitle = null;

        if (hit.isTileEntity() && hit.tileEntity != null) {
            TileEntity te = hit.tileEntity;
            targetWorldX = hit.blockX + 0.5D;
            targetWorldY = hit.blockY + 1.25D;
            targetWorldZ = hit.blockZ + 0.5D;

            if (te instanceof IInventory inv) {
                resolvedTitle = inv.getInventoryName();
                if (resolvedTitle != null && !inv.hasCustomInventoryName()) {
                    String translated = StatCollector.translateToLocal(resolvedTitle);
                    if (translated != null && !translated.isEmpty()) {
                        resolvedTitle = translated;
                    }
                }
                collectInventoryItems(inv);

                // Support vanilla/IronChest double chests by checking adjacent chest half
                if (te instanceof TileEntityChest chest) {
                    TileEntityChest adj = findAdjacentChest(chest);
                    if (adj != null) {
                        collectInventoryItems(adj);
                        if ("container.chest".equals(chest.getInventoryName()) && !chest.hasCustomInventoryName()) {
                            String dbl = StatCollector.translateToLocal("container.chestDouble");
                            if (dbl != null && !dbl.isEmpty()) resolvedTitle = dbl;
                        }
                    }
                }
            }

            if (te instanceof IFluidHandler fluidHandler) {
                FluidTankInfo[] infos = fluidHandler.getTankInfo(null);
                if (infos != null) {
                    for (FluidTankInfo info : infos) {
                        if (info != null && info.capacity > 0 && tanks.size() < 4) {
                            tanks.add(info);
                        }
                    }
                }
            }

            if (items.isEmpty() && tanks.isEmpty()) {
                return false;
            }

            if (resolvedTitle == null || resolvedTitle.isEmpty()) {
                Block block = mc.theWorld.getBlock(hit.blockX, hit.blockY, hit.blockZ);
                resolvedTitle = (block != null) ? block.getLocalizedName() : "Container";
            }
            this.title = resolvedTitle;
            this.hasActiveData = true;
            return true;
        }

        if (hit.isEntity() && hit.entity != null && hit.entity instanceof IInventory inv) {
            targetWorldX = hit.entity.posX;
            targetWorldY = hit.entity.posY + hit.entity.height + 0.35D;
            targetWorldZ = hit.entity.posZ;
            collectInventoryItems(inv);
            if (items.isEmpty()) {
                return false;
            }
            String name = inv.getInventoryName();
            this.title = (name != null && !name.isEmpty()) ? name : hit.entity.getCommandSenderName();
            this.hasActiveData = true;
            return true;
        }

        return false;
    }

    private void collectInventoryItems(IInventory inv) {
        int size = inv.getSizeInventory();
        for (int i = 0; i < size && items.size() < MAX_ITEMS; i++) {
            ItemStack stack = inv.getStackInSlot(i);
            if (stack != null && stack.stackSize > 0) {
                items.add(stack.copy());
            }
        }
    }

    private static TileEntityChest findAdjacentChest(TileEntityChest chest) {
        chest.checkForAdjacentChests();
        if (chest.adjacentChestXNeg != null) return chest.adjacentChestXNeg;
        if (chest.adjacentChestXPos != null) return chest.adjacentChestXPos;
        if (chest.adjacentChestZNeg != null) return chest.adjacentChestZNeg;
        if (chest.adjacentChestZPos != null) return chest.adjacentChestZPos;
        return null;
    }

    private void renderToFbo(Minecraft mc) {
        if (!panel.beginCapture(mc, FBO_W, FBO_H, GUI_W, GUI_H)) {
            return;
        }
        try {
            FontRenderer fr = mc.fontRenderer;

            Gui.drawRect(0, 0, GUI_W, GUI_H, 0xCC0D141F);
            Gui.drawRect(0, 0, GUI_W, 2, 0xFF33C7FF);
            Gui.drawRect(0, GUI_H - 2, GUI_W, GUI_H, 0xFF33C7FF);
            Gui.drawRect(0, 0, 2, GUI_H, 0xFF33C7FF);
            Gui.drawRect(GUI_W - 2, 0, GUI_W, GUI_H, 0xFF33C7FF);

            Gui.drawRect(2, 2, GUI_W - 2, 18, 0xAA16263A);
            String header = (title != null) ? title : "Container";
            if (header.length() > 28) {
                header = header.substring(0, 27) + "...";
            }
            fr.drawStringWithShadow(header, 8, 6, 0xFFE6F7FF);

            int yCursor = 22;

            if (!tanks.isEmpty()) {
                for (FluidTankInfo info : tanks) {
                    int barX = 8;
                    int barW = GUI_W - 16;
                    int barH = 12;
                    Gui.drawRect(barX, yCursor, barX + barW, yCursor + barH, 0xFF1A222D);

                    int amount = (info.fluid != null) ? info.fluid.amount : 0;
                    float frac = Math.min(1.0F, Math.max(0.0F, (float) amount / (float) info.capacity));
                    int fillW = Math.round(barW * frac);
                    int fluidColor = getFluidColor(info.fluid);
                    if (fillW > 0) {
                        Gui.drawRect(barX, yCursor, barX + fillW, yCursor + barH, fluidColor);
                    }

                    String fluidName = (info.fluid != null && info.fluid.getFluid() != null)
                            ? info.fluid.getFluid().getLocalizedName(info.fluid)
                            : "Empty";
                    String label = fluidName + ": " + amount + " / " + info.capacity + " mB";
                    if (label.length() > 30) {
                        label = label.substring(0, 29) + "...";
                    }
                    fr.drawStringWithShadow(label, barX + 4, yCursor + 2, 0xFFFFFFFF);
                    yCursor += barH + 3;
                }
            }

            if (!items.isEmpty()) {
                int startX = 10;
                int slotStep = 19;
                RenderHelper.enableGUIStandardItemLighting();
                GLStateManager.glEnable(GL11.GL_DEPTH_TEST);

                for (int i = 0; i < items.size(); i++) {
                    int col = i % MAX_COLS;
                    int row = i / MAX_COLS;
                    int sx = startX + col * slotStep;
                    int sy = yCursor + row * slotStep;
                    if (sy + 18 > GUI_H - 4) break;

                    Gui.drawRect(sx, sy, sx + 18, sy + 18, 0x66223344);
                    ItemStack stack = items.get(i);
                    ITEM_RENDER.renderItemAndEffectIntoGUI(fr, mc.getTextureManager(), stack, sx + 1, sy + 1);
                    ITEM_RENDER.renderItemOverlayIntoGUI(fr, mc.getTextureManager(), stack, sx + 1, sy + 1);
                }

                RenderHelper.disableStandardItemLighting();
                GLStateManager.glDisable(GL11.GL_DEPTH_TEST);
            }
        } finally {
            panel.endCapture(mc);
        }
    }

    private static int getFluidColor(FluidStack fluid) {
        if (fluid == null || fluid.getFluid() == null) {
            return 0xFF3A7BD5;
        }
        int rgb = fluid.getFluid().getColor(fluid);
        if (rgb == 0xFFFFFF || rgb == -1) {
            String name = fluid.getFluid().getName();
            if ("lava".equals(name)) return 0xFFE65C00;
            if ("water".equals(name)) return 0xFF2E86DE;
            return 0xFF33AACC;
        }
        return 0xDD000000 | (rgb & 0x00FFFFFF);
    }

    public void renderWorld(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arHoloInventory) {
            return;
        }
        if (VRClientSettings.arDisplayMode != ArDisplayMode.AT_BLOCK || !hasActiveData || currentAlpha <= 0.01F) {
            return;
        }

        Vector3f roomPos = VRControllerHandler.getInstance().worldToRoom(targetWorldX, targetWorldY, targetWorldZ, partialTicks);
        float widthMeters = 0.72F * VRClientSettings.arVisorHudScale;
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
        float widthMeters = 0.56F * VRClientSettings.arVisorHudScale;
        float heightMeters = widthMeters * ((float) GUI_H / (float) GUI_W);

        panel.renderOnVisor(
                hmdPos,
                hmdRot,
                dist,
                0.08F,
                widthMeters,
                heightMeters,
                currentAlpha,
                smooth,
                VRClientSettings.arVisorFollowSpeed,
                followState
        );
    }
}
