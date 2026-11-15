package com.gtnhvr.mixin.early;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.gui.VRGuiRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ensures LWJGL mouse state is 100% driven by the 6-DoF VR controller pointer in VR mode,
 * completely preventing GLFW/SDL desktop window resolution clamping (e.g. 854x480).
 */
@Pseudo
@Mixin(targets = {"org.lwjglx.input.Mouse", "org.lwjgl.input.Mouse"}, remap = false)
public abstract class MixinLWJGLXMouse {

    @Inject(method = "poll", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void gtnhvr$onPoll(CallbackInfo ci) {
        if (OpenXRRuntime.isSessionRunning()) {
            // Cancel poll's clamping to desktop window dimensions (Display.getWidth()/getHeight()) in VR
            ci.cancel();
        }
    }

    @Inject(method = "getX", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void gtnhvr$getX(CallbackInfoReturnable<Integer> cir) {
        if (OpenXRRuntime.isSessionRunning()) {
            VRControllerHandler h = VRControllerHandler.getInstance();
            if (h != null && h.isPointerActive()) {
                cir.setReturnValue(h.getPointerScreenX());
            }
        }
    }

    @Inject(method = "getY", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void gtnhvr$getY(CallbackInfoReturnable<Integer> cir) {
        if (OpenXRRuntime.isSessionRunning()) {
            VRControllerHandler h = VRControllerHandler.getInstance();
            if (h != null && h.isPointerActive()) {
                cir.setReturnValue(h.getPointerGlY());
            }
        }
    }

    @Inject(method = "getEventX", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void gtnhvr$mapEventXToVirtualCanvas(CallbackInfoReturnable<Integer> cir) {
        if (OpenXRRuntime.isSessionRunning()) {
            VRControllerHandler h = VRControllerHandler.getInstance();
            if (h != null && h.isPointerActive()) {
                cir.setReturnValue(h.getPointerScreenX());
            }
        }
    }

    @Inject(method = "getEventY", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void gtnhvr$mapEventYToVirtualCanvas(CallbackInfoReturnable<Integer> cir) {
        if (OpenXRRuntime.isSessionRunning()) {
            VRControllerHandler h = VRControllerHandler.getInstance();
            if (h != null && h.isPointerActive()) {
                cir.setReturnValue(h.getPointerGlY());
            }
        }
    }

    @Inject(method = "addMoveEvent", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void gtnhvr$onAddMoveEvent(CallbackInfo ci) {
        if (OpenXRRuntime.isSessionRunning()) {
            VRControllerHandler h = VRControllerHandler.getInstance();
            if (h != null && h.isPointerActive()) {
                // Ignore physical desk mouse movements when VR laser pointer is actively hovering the virtual canvas
                ci.cancel();
            }
        }
    }
}
