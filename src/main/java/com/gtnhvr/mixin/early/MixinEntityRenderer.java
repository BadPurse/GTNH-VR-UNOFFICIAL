package com.gtnhvr.mixin.early;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.gui.VRGuiRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.FloatBuffer;

@Mixin(EntityRenderer.class)
public abstract class MixinEntityRenderer {

    @Inject(method = {"updateCameraAndRender", "func_78480_b"}, at = @At("HEAD"))
    private void gtnhvr$noPauseOnLostFocusInVR(float partialTicks, CallbackInfo ci) {
        if (OpenXRRuntime.isSessionRunning()) {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null) {
                if (mc.gameSettings != null && mc.gameSettings.pauseOnLostFocus) {
                    mc.gameSettings.pauseOnLostFocus = false;
                }
                mc.displayWidth = VRGuiRenderer.VR_GUI_WIDTH;
                mc.displayHeight = VRGuiRenderer.VR_GUI_HEIGHT;
            }
        }
    }

    @Inject(method = {"setupCameraTransform", "func_78479_a"}, at = @At("TAIL"))
    private void gtnhvr$applyVREyeCamera(float partialTicks, int pass, CallbackInfo ci) {
        if (!OpenXRRuntime.isVRStereoActive()) return;

        int eyeIndex = OpenXRRuntime.getCurrentEyeIndex();

        Minecraft mc = Minecraft.getMinecraft();
        float farPlane = (mc != null && mc.gameSettings != null)
                ? Math.max(128.0F, mc.gameSettings.renderDistanceChunks * 32.0F)
                : 256.0F;

        // Set eye swapchain viewport to native headset resolution
        GLStateManager.glViewport(0, 0, OpenXRRuntime.getEyeWidth(eyeIndex), OpenXRRuntime.getEyeHeight(eyeIndex));

        // 1. Asymmetric OpenXR optical FOV projection matrix
        GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
        FloatBuffer proj = OpenXRRuntime.getEyeProjectionBuffer(eyeIndex, 0.05F, farPlane);
        if (proj != null) {
            GLStateManager.glLoadMatrix(proj);
        }

        // 2. 6-DoF OpenXR eye orientation and IPD translation
        GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
        FloatBuffer modelView = OpenXRRuntime.getEyeModelViewBuffer(eyeIndex, partialTicks);
        if (modelView != null) {
            GLStateManager.glLoadMatrix(modelView);
        }

        // 3. Update ActiveRenderInfo so Angelica and vanilla frustum culling use eye matrices
        if (mc != null && mc.thePlayer != null) {
            net.minecraft.client.renderer.ActiveRenderInfo.updateRenderInfo(mc.thePlayer, false);
        }

        // 4. Update Angelica's RenderingState directly with eye matrices
        try {
            if (proj != null) com.gtnewhorizons.angelica.rendering.RenderingState.INSTANCE.setProjectionMatrix(proj);
            if (modelView != null) com.gtnewhorizons.angelica.rendering.RenderingState.INSTANCE.setModelViewMatrix(modelView);
        } catch (Throwable ignored) {}
    }

    @Inject(method = {"renderWorld", "func_78471_a"}, at = @At("HEAD"), cancellable = true)
    private void gtnhvr$renderVRStereo(float partialTicks, long finishTimeNano, CallbackInfo ci) {
        if (!OpenXRRuntime.isSessionRunning()) return;
        if (OpenXRRuntime.isRenderingEyePass()) return;

        // Cancel the flat 2D single pass
        ci.cancel();

        // Run authentic dual-pass stereoscopic world render for Left and Right eyes
        OpenXRRuntime.renderVRStereoWorld((EntityRenderer) (Object) this, partialTicks, finishTimeNano);
    }

    /**
     * Interpose on the actual screen draw so capture setup and mouse-coordinate conversion
     * happen in a single ordered path, independent of the desktop window dimensions.
     */
    @Redirect(method = {"updateCameraAndRender", "func_78480_b"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiScreen;drawScreen(IIF)V"),
            require = 0)
    private void gtnhvr$drawVirtualGuiScreen(net.minecraft.client.gui.GuiScreen screen,
                                               int mouseX, int mouseY, float partialTicks) {
        Minecraft mc = Minecraft.getMinecraft();
        if (OpenXRRuntime.isSessionRunning() && mc != null && mc.currentScreen == screen
                && !VRGuiRenderer.isCapturing()) {
            // This catches GTNH's CustomMainMenu too; its implementation need not extend GuiMainMenu.
            boolean mainMenu = mc.theWorld == null;
            VRGuiRenderer.begin(VRGuiRenderer.getCaptureWidth(), VRGuiRenderer.getCaptureHeight(), mainMenu);
        }

        int targetMouseX = mouseX;
        int targetMouseY = mouseY;
        if (OpenXRRuntime.isSessionRunning()) {
            com.gtnhvr.VRControllerHandler h = com.gtnhvr.VRControllerHandler.getInstance();
            if (h != null && h.isPointerActive() && mc != null) {
                net.minecraft.client.gui.ScaledResolution scaled =
                        new net.minecraft.client.gui.ScaledResolution(mc, VRGuiRenderer.VR_GUI_WIDTH, VRGuiRenderer.VR_GUI_HEIGHT);
                int scaledW = scaled.getScaledWidth();
                int scaledH = scaled.getScaledHeight();
                targetMouseX = h.getPointerScreenX() * scaledW / VRGuiRenderer.VR_GUI_WIDTH;
                targetMouseY = scaledH - h.getPointerGlY() * scaledH / VRGuiRenderer.VR_GUI_HEIGHT - 1;
            }
        }

        screen.drawScreen(targetMouseX, targetMouseY, partialTicks);
    }

    // Keep the capture open until updateCameraAndRender TAIL: NEI and other Forge GUI listeners
    // draw after GuiScreen.drawScreen / DrawScreenEvent.Post.

    @Inject(method = {"updateCameraAndRender", "func_78480_b"}, at = @At("TAIL"))
    private void gtnhvr$onUpdateCameraAndRenderTail(float partialTicks, CallbackInfo ci) {
        if (OpenXRRuntime.isSessionRunning() && VRGuiRenderer.isCapturing()) {
            VRGuiRenderer.end();
        }
    }


    @Inject(method = {"renderHand", "func_78476_b"}, at = @At("HEAD"), cancellable = true)
    private void gtnhvr$cancelFlatHand(float partialTicks, int pass, CallbackInfo ci) {
        if (OpenXRRuntime.isSessionRunning()) {
            ci.cancel();
        }
    }
    /**
     * Redirects Minecraft 1.7.10 raycasting (mining, block placing, mob attacking, reach)
     * from headset view to the 6-DoF right controller hand aim ray (1:1 Visor VRAimPicker).
     */
    @Inject(method = {"getMouseOver", "func_78473_a"}, at = @At("HEAD"), cancellable = true)
    private void gtnhvr$onGetMouseOverHead(float partialTicks, CallbackInfo ci) {
        if (!OpenXRRuntime.isSessionRunning()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.renderViewEntity == null || mc.theWorld == null) return;
        com.gtnhvr.VRControllerHandler handler = com.gtnhvr.VRControllerHandler.getInstance();
        if (!handler.isRightHandTracked()) return;

        com.gtnhvr.VRHandAimPicker.update(mc, partialTicks);
        ci.cancel();
    }
}
