package com.gtnhvr.gui.ar;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.WorldServer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * Triggers HoloInventory's native {@code doEvent} inside each VR stereo eye pass so
 * HoloInventory's own server sync and 3D world hologram render natively in both eyes.
 */
@Lwjgl3Aware
public final class VRHoloInventoryRenderer {

    private static final VRHoloInventoryRenderer INSTANCE = new VRHoloInventoryRenderer();

    private static boolean reflectionInit = false;
    private static Object holoRendererInstance = null;
    private static Method doEventMethod = null;
    private static Object holoServerEventHandler = null;
    private static Method scheduleMethod = null;
    private static Method handleLookedAtBlockMethod = null;
    private static Map<?, ?> tileInventoryMap = null;
    private static Constructor<?> coordCtor = null;

    private static int lastSyncedX = Integer.MIN_VALUE;
    private static int lastSyncedY = Integer.MIN_VALUE;
    private static int lastSyncedZ = Integer.MIN_VALUE;
    private static long lastSyncTick = -1L;

    private static volatile boolean inStereoEyePass = false;
    private static int currentEyeIndex = 0;
    private static float currentPartialTicks = 1.0F;

    public static boolean isInStereoEyePass() { return inStereoEyePass; }
    public static int getCurrentEyeIndex() { return currentEyeIndex; }
    public static float getCurrentPartialTicks() { return currentPartialTicks; }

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

    private static void initReflection() {
        if (reflectionInit) return;
        reflectionInit = true;
        try {
            Class<?> rendererCls = Class.forName("net.dries007.holoInventory.client.Renderer");
            holoRendererInstance = rendererCls.getField("INSTANCE").get(null);
            doEventMethod = rendererCls.getDeclaredMethod("doEvent", float.class);
            doEventMethod.setAccessible(true);

            tileInventoryMap = (Map<?, ?>) rendererCls.getField("tileInventoryMap").get(null);
            Class<?> coordCls = Class.forName("net.dries007.holoInventory.util.Coord");
            coordCtor = coordCls.getConstructor(int.class, MovingObjectPosition.class);

            Class<?> srvHandlerCls = Class.forName("net.dries007.holoInventory.server.ServerHandler");
            holoServerEventHandler = srvHandlerCls.getField("serverEventHandler").get(null);
            if (holoServerEventHandler != null) {
                scheduleMethod = holoServerEventHandler.getClass().getMethod("schedule", EntityPlayerMP.class, Runnable.class);
                handleLookedAtBlockMethod = holoServerEventHandler.getClass().getDeclaredMethod(
                        "handleLookedAtBlock", WorldServer.class, EntityPlayerMP.class, MovingObjectPosition.class);
                handleLookedAtBlockMethod.setAccessible(true);
            }
        } catch (Throwable ignored) {}
    }

    public void updateAndCapture(Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        // Native HoloInventory renders directly per eye in renderWorld; no offscreen FBO capture needed.
    }

    public void renderWorld(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arHoloInventory) {
            return;
        }
        if (VRClientSettings.arDisplayMode != ArDisplayMode.AT_BLOCK) {
            return;
        }
        invokeNativeHolo(eyeIndex, mc, partialTicks);
    }

    private static void requestServerSyncIfMissing(Minecraft mc, VRTargetInspector.TargetHit hit) {
        if (mc.theWorld == null || mc.thePlayer == null || hit.mop == null) return;

        // Check if HoloInventory client cache already has this block
        if (tileInventoryMap != null && coordCtor != null) {
            try {
                Object coord = coordCtor.newInstance(mc.theWorld.provider.dimensionId, hit.mop);
                if (tileInventoryMap.containsKey(coord)) {
                    return;
                }
            } catch (Throwable ignored) {}
        }

        long nowTick = mc.theWorld.getTotalWorldTime();
        boolean sameBlock = (hit.blockX == lastSyncedX && hit.blockY == lastSyncedY && hit.blockZ == lastSyncedZ);
        if (sameBlock && lastSyncTick >= 0L && (nowTick - lastSyncTick) < 4L) {
            return;
        }
        lastSyncedX = hit.blockX;
        lastSyncedY = hit.blockY;
        lastSyncedZ = hit.blockZ;
        lastSyncTick = nowTick;

        // 1. Integrated server (Singleplayer)
        MinecraftServer server = MinecraftServer.getServer();
        if (server != null && server.getConfigurationManager() != null
                && holoServerEventHandler != null && scheduleMethod != null && handleLookedAtBlockMethod != null) {
            EntityPlayerMP playerMP = server.getConfigurationManager().func_152612_a(mc.thePlayer.getCommandSenderName());
            if (playerMP != null && playerMP.worldObj instanceof WorldServer) {
                final MovingObjectPosition mopCopy = new MovingObjectPosition(
                        hit.blockX, hit.blockY, hit.blockZ, hit.sideHit, hit.mop.hitVec, true);
                try {
                    scheduleMethod.invoke(holoServerEventHandler, playerMP, (Runnable) () -> {
                        try {
                            if (playerMP.worldObj instanceof WorldServer ws) {
                                handleLookedAtBlockMethod.invoke(holoServerEventHandler, ws, playerMP, mopCopy);
                            }
                        } catch (Throwable ignored) {}
                    });
                } catch (Throwable ignored) {}
                return;
            }
        }

        // 2. Dedicated server: send look packet aimed from player's server eye to the target block
        // without altering the local client camera, so ServerEventHandler's raycast hits it.
        if (mc.thePlayer.sendQueue != null) {
            double dx = (hit.blockX + 0.5D) - mc.thePlayer.posX;
            double dy = (hit.blockY + 0.5D) - (mc.thePlayer.posY + mc.thePlayer.getEyeHeight());
            double dz = (hit.blockZ + 0.5D) - mc.thePlayer.posZ;
            double horiz = Math.sqrt(dx * dx + dz * dz);
            if (horiz > 1.0e-4D || Math.abs(dy) > 1.0e-4D) {
                float aimYaw = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
                float aimPitch = (float) -(Math.atan2(dy, horiz) * 180.0D / Math.PI);
                mc.thePlayer.sendQueue.addToSendQueue(
                        new C03PacketPlayer.C05PacketPlayerLook(aimYaw, aimPitch, mc.thePlayer.onGround));
            }
        }
    }

    public void renderVisor(int eyeIndex, Minecraft mc, Vector3f hmdPos, Quaternionf hmdRot, float partialTicks) {
        if (!OpenXRRuntime.isVRStereoActive() || !VRClientSettings.arHoloInventory) {
            return;
        }
        if (VRClientSettings.arDisplayMode == ArDisplayMode.AT_BLOCK) {
            return;
        }
        invokeNativeHolo(eyeIndex, mc, partialTicks);
    }

    private void invokeNativeHolo(int eyeIndex, Minecraft mc, float partialTicks) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || mc.currentScreen != null) {
            return;
        }

        initReflection();
        if (holoRendererInstance == null || doEventMethod == null) {
            return;
        }

        VRTargetInspector.TargetHit hit = VRTargetInspector.inspect(mc, partialTicks);
        if (hit == null || !hit.hasTarget() || hit.mop == null) {
            return;
        }

        if (eyeIndex == 0 && hit.isTileEntity()) {
            requestServerSyncIfMissing(mc, hit);
        }

        MovingObjectPosition savedMop = mc.objectMouseOver;
        currentEyeIndex = eyeIndex;
        currentPartialTicks = partialTicks;
        inStereoEyePass = true;
        try {
            mc.objectMouseOver = hit.mop;
            doEventMethod.invoke(holoRendererInstance, partialTicks);
        } catch (Throwable ignored) {
        } finally {
            inStereoEyePass = false;
            mc.objectMouseOver = savedMop;
        }
    }
}
