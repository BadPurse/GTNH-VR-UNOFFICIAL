package com.gtnhvr.gui.ar;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.WorldServer;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.lang.reflect.Method;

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

    private static void requestIntegratedServerSync(Minecraft mc, VRTargetInspector.TargetHit hit) {
        if (holoServerEventHandler == null || scheduleMethod == null || handleLookedAtBlockMethod == null) {
            return;
        }
        long nowTick = mc.theWorld.getTotalWorldTime();
        boolean sameBlock = (hit.blockX == lastSyncedX && hit.blockY == lastSyncedY && hit.blockZ == lastSyncedZ);
        if (sameBlock && lastSyncTick >= 0L && (nowTick - lastSyncTick) < 5L) {
            return;
        }
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.getConfigurationManager() == null) {
            return;
        }
        EntityPlayerMP playerMP = server.getConfigurationManager().func_152612_a(mc.thePlayer.getCommandSenderName());
        if (playerMP == null || !(playerMP.worldObj instanceof WorldServer)) {
            return;
        }

        lastSyncedX = hit.blockX;
        lastSyncedY = hit.blockY;
        lastSyncedZ = hit.blockZ;
        lastSyncTick = nowTick;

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
            requestIntegratedServerSync(mc, hit);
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
