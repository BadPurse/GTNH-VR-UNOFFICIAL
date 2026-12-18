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
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;
import net.minecraftforge.fluids.IFluidHandler;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Static, undistorted 3D AR renderer for HoloInventory.
 * Reads server-synced contents directly from HoloInventory's {@code Renderer.tileInventoryMap},
 * {@code tileFluidHandlerMap}, and {@code entityMap} (populated by HoloInventory's own network sync),
 * supporting >27 slots (54+ slot chests, IronChests, GregTech machines) without opening the inventory.
 */
@Lwjgl3Aware
public final class VRHoloInventoryRenderer {

    private static final VRHoloInventoryRenderer INSTANCE = new VRHoloInventoryRenderer();
    private static final RenderItem ITEM_RENDER = new RenderItem();

    private static final int MAX_COLS = 9;
    private static final int MAX_ITEMS = 54;

    private final VRArPanelRenderer panel = new VRArPanelRenderer();
    private final VRArPanelRenderer.SmoothFollowState followState = new VRArPanelRenderer.SmoothFollowState();

    private int activeGuiW = 196;
    private int activeGuiH = 80;

    private static boolean holoReflectionInit = false;
    private static Object holoRendererInstance = null;
    private static Map<?, ?> tileInventoryMap = null;
    private static Map<?, ?> tileFluidHandlerMap = null;
    private static Map<Integer, ?> entityMap = null;
    private static Constructor<?> coordCtor = null;
    private static Method shouldRenderForMethod = null;
    private static Method doEventMethod = null;
    private static Field configRequireGlassesField = null;
    private static Field namedDataField = null;
    private static Field namedNameField = null;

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
        if (instance != null && holoRendererInstance == null) {
            holoRendererInstance = instance;
        }
    }

    private static void initHoloReflection() {
        if (holoReflectionInit) return;
        holoReflectionInit = true;
        try {
            Class<?> rendererCls = Class.forName("net.dries007.holoInventory.client.Renderer");
            if (holoRendererInstance == null) {
                holoRendererInstance = rendererCls.getField("INSTANCE").get(null);
            }
            tileInventoryMap = (Map<?, ?>) rendererCls.getField("tileInventoryMap").get(null);
            tileFluidHandlerMap = (Map<?, ?>) rendererCls.getField("tileFluidHandlerMap").get(null);
            @SuppressWarnings("unchecked")
            Map<Integer, ?> entMap = (Map<Integer, ?>) rendererCls.getField("entityMap").get(null);
            entityMap = entMap;

            shouldRenderForMethod = rendererCls.getDeclaredMethod("shouldRenderFor", EntityPlayer.class);
            shouldRenderForMethod.setAccessible(true);

            doEventMethod = rendererCls.getDeclaredMethod("doEvent", float.class);
            doEventMethod.setAccessible(true);

            Class<?> coordCls = Class.forName("net.dries007.holoInventory.util.Coord");
            coordCtor = coordCls.getConstructor(int.class, MovingObjectPosition.class);

            Class<?> namedCls = Class.forName("net.dries007.holoInventory.util.NamedData");
            namedDataField = namedCls.getField("data");
            namedNameField = namedCls.getField("name");

            Class<?> cfgCls = Class.forName("net.dries007.holoInventory.Config");
            configRequireGlassesField = cfgCls.getField("requireGlasses");
        } catch (Throwable ignored) {}
    }

    private static boolean canRenderHoloForPlayer(Minecraft mc) {
        initHoloReflection();
        if (mc == null || mc.thePlayer == null) return false;
        try {
            if (configRequireGlassesField != null && !configRequireGlassesField.getBoolean(null)) {
                return true;
            }
            if (holoRendererInstance != null && shouldRenderForMethod != null) {
                return (Boolean) shouldRenderForMethod.invoke(holoRendererInstance, mc.thePlayer);
            }
        } catch (Throwable ignored) {}
        return true;
    }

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
        boolean found = false;
        if (canRenderHoloForPlayer(mc)) {
            VRTargetInspector.TargetHit hit = VRTargetInspector.inspect(mc, partialTicks);
            if (hit != null && hit.hasTarget()) {
                // Trigger HoloInventory's own server-sync packet even if angelicaOverride is true
                if (holoRendererInstance != null && doEventMethod != null && hit.mop != null) {
                    MovingObjectPosition savedMop = mc.objectMouseOver;
                    try {
                        mc.objectMouseOver = hit.mop;
                        doEventMethod.invoke(holoRendererInstance, partialTicks);
                    } catch (Throwable ignored) {
                    } finally {
                        mc.objectMouseOver = savedMop;
                    }
                }
                found = extractTargetData(mc, hit);
            }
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
                panel.updateVisorPose(hmdPos, hmdRot, dist, 0.08F, smooth, VRClientSettings.arVisorFollowSpeed, followState);
            }
        }
    }

    private boolean extractTargetData(Minecraft mc, VRTargetInspector.TargetHit hit) {
        initHoloReflection();
        items.clear();
        tanks.clear();
        String resolvedTitle = null;

        if (hit.isTileEntity() && hit.tileEntity != null) {
            TileEntity te = hit.tileEntity;
            targetWorldX = hit.blockX + 0.5D;
            targetWorldY = hit.blockY + 1.25D;
            targetWorldZ = hit.blockZ + 0.5D;

            // 1. Prefer HoloInventory's server-synced cache (works without opening chest, supports all sizes)
            if (coordCtor != null && hit.mop != null) {
                try {
                    Object coord = coordCtor.newInstance(mc.theWorld.provider.dimensionId, hit.mop);
                    if (tileInventoryMap != null) {
                        Object namedData = tileInventoryMap.get(coord);
                        if (namedData != null) {
                            Object nameObj = namedNameField.get(namedData);
                            if (nameObj != null) resolvedTitle = String.valueOf(nameObj);
                            ItemStack[] stacks = (ItemStack[]) namedDataField.get(namedData);
                            if (stacks != null) {
                                for (ItemStack stack : stacks) {
                                    addMergedStack(stack);
                                }
                            }
                        }
                    }
                    if (tileFluidHandlerMap != null) {
                        @SuppressWarnings("unchecked")
                        List<FluidTankInfo> fluidInfos = (List<FluidTankInfo>) tileFluidHandlerMap.get(coord);
                        if (fluidInfos != null) {
                            for (FluidTankInfo info : fluidInfos) {
                                if (info != null && info.capacity > 0 && tanks.size() < 4) {
                                    tanks.add(info);
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }

            // 2. Fallback to local TileEntity if HoloInventory cache has no entry yet
            if (items.isEmpty() && te instanceof IInventory inv) {
                if (resolvedTitle == null) {
                    resolvedTitle = inv.getInventoryName();
                    if (resolvedTitle != null && !inv.hasCustomInventoryName()) {
                        String translated = StatCollector.translateToLocal(resolvedTitle);
                        if (translated != null && !translated.isEmpty()) resolvedTitle = translated;
                    }
                }
                collectInventoryItems(inv);
                if (te instanceof TileEntityChest chest) {
                    TileEntityChest adj = findAdjacentChest(chest);
                    if (adj != null) {
                        collectInventoryItems(adj);
                    }
                }
            }

            if (tanks.isEmpty() && te instanceof IFluidHandler fluidHandler) {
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
            } else {
                String loc = StatCollector.translateToLocal(resolvedTitle);
                if (loc != null && !loc.isEmpty()) resolvedTitle = loc;
            }
            this.title = resolvedTitle;
            this.hasActiveData = true;
            return true;
        }

        if (hit.isEntity() && hit.entity != null) {
            targetWorldX = hit.entity.posX;
            targetWorldY = hit.entity.posY + hit.entity.height + 0.35D;
            targetWorldZ = hit.entity.posZ;

            if (entityMap != null) {
                try {
                    Object namedData = entityMap.get(hit.entity.getEntityId());
                    if (namedData != null) {
                        Object nameObj = namedNameField.get(namedData);
                        if (nameObj != null) resolvedTitle = String.valueOf(nameObj);
                        ItemStack[] stacks = (ItemStack[]) namedDataField.get(namedData);
                        if (stacks != null) {
                            for (ItemStack stack : stacks) {
                                addMergedStack(stack);
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }

            if (items.isEmpty() && hit.entity instanceof IInventory inv) {
                collectInventoryItems(inv);
                resolvedTitle = inv.getInventoryName();
            }

            if (items.isEmpty()) {
                return false;
            }
            this.title = (resolvedTitle != null && !resolvedTitle.isEmpty()) ? resolvedTitle : hit.entity.getCommandSenderName();
            this.hasActiveData = true;
            return true;
        }

        return false;
    }

    private void addMergedStack(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0) return;
        for (ItemStack existing : items) {
            if (existing.getItem() == stack.getItem()
                    && existing.getItemDamage() == stack.getItemDamage()
                    && ItemStack.areItemStackTagsEqual(existing, stack)) {
                existing.stackSize += stack.stackSize;
                return;
            }
        }
        if (items.size() < MAX_ITEMS) {
            items.add(stack.copy());
        }
    }

    private void collectInventoryItems(IInventory inv) {
        int size = inv.getSizeInventory();
        for (int i = 0; i < size; i++) {
            addMergedStack(inv.getStackInSlot(i));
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
        FontRenderer fr = mc.fontRenderer;
        String header = (title != null) ? title : "Container";
        if (header.length() > 28) {
            header = header.substring(0, 27) + "...";
        }

        int cols = items.isEmpty() ? 1 : Math.min(MAX_COLS, Math.max(1, items.size()));
        int rows = items.isEmpty() ? 0 : Math.min(6, (items.size() + cols - 1) / cols);
        int titleW = fr.getStringWidth(header) + 16;
        int gridW = items.isEmpty() ? 0 : (cols * 19 + 18);
        int tankW = tanks.isEmpty() ? 0 : 156;
        activeGuiW = Math.max(90, Math.max(titleW, Math.max(gridW, tankW)));
        activeGuiH = 22 + tanks.size() * 15 + rows * 19 + 6;

        if (!panel.beginCapture(mc, activeGuiW * 3, activeGuiH * 3, activeGuiW, activeGuiH)) {
            return;
        }
        try {
            Gui.drawRect(0, 0, activeGuiW, activeGuiH, 0xCC0D141F);
            Gui.drawRect(0, 0, activeGuiW, 2, 0xFF33C7FF);
            Gui.drawRect(0, activeGuiH - 2, activeGuiW, activeGuiH, 0xFF33C7FF);
            Gui.drawRect(0, 0, 2, activeGuiH, 0xFF33C7FF);
            Gui.drawRect(activeGuiW - 2, 0, activeGuiW, activeGuiH, 0xFF33C7FF);

            Gui.drawRect(2, 2, activeGuiW - 2, 18, 0xAA16263A);
            fr.drawStringWithShadow(header, 8, 6, 0xFFE6F7FF);

            int yCursor = 22;

            if (!tanks.isEmpty()) {
                for (FluidTankInfo info : tanks) {
                    int barX = 8;
                    int barW = activeGuiW - 16;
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
                    if (label.length() > 26) {
                        label = label.substring(0, 25) + "...";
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
                    int col = i % cols;
                    int row = i / cols;
                    int sx = startX + col * slotStep;
                    int sy = yCursor + row * slotStep;
                    if (sy + 18 > activeGuiH - 4) break;

                    Gui.drawRect(sx, sy, sx + 18, sy + 18, 0x66223344);
                    ItemStack stack = items.get(i);
                    ITEM_RENDER.renderItemAndEffectIntoGUI(fr, mc.getTextureManager(), stack, sx + 1, sy + 1);
                    String countText = (stack.stackSize > 1) ? formatCount(stack.stackSize) : "";
                    ITEM_RENDER.renderItemOverlayIntoGUI(fr, mc.getTextureManager(), stack, sx + 1, sy + 1, countText);
                }

                RenderHelper.disableStandardItemLighting();
                GLStateManager.glDisable(GL11.GL_DEPTH_TEST);
            }
        } finally {
            panel.endCapture(mc);
        }
    }

    private static String formatCount(int count) {
        if (count >= 1000) {
            return (count / 1000) + "k";
        }
        return String.valueOf(count);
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
        float widthMeters = activeGuiW * 0.0038F * VRClientSettings.arVisorHudScale;
        float heightMeters = activeGuiH * 0.0038F * VRClientSettings.arVisorHudScale;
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
        float widthMeters = activeGuiW * 0.0030F * VRClientSettings.arVisorHudScale;
        float heightMeters = activeGuiH * 0.0030F * VRClientSettings.arVisorHudScale;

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
