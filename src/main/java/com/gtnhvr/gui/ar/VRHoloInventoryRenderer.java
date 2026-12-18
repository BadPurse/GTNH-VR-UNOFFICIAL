package com.gtnhvr.gui.ar;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MovingObjectPosition;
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
