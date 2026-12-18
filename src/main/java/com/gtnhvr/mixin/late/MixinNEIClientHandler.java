package com.gtnhvr.mixin.late;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.gui.VRMobSpawnOverlay;
import com.gtnhvr.settings.VRClientSettings;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

/**
 * Late mixin on NEI's ClientHandler to cancel flat desktop mob overlay rendering in VR
 * and synchronize F7 key state and mob overlay state between NEI and Visor VR.
 */
@Pseudo
@Mixin(targets = "codechicken.nei.ClientHandler", remap = false)
public abstract class MixinNEIClientHandler {

    private static Field gtnhvr$neiMobOverlayField;
    private static boolean gtnhvr$fieldLookupDone = false;
    private static int gtnhvr$lastKnownNeiMobOverlay = -1;

    /**
     * Cancel NEI's flat desktop mob overlay rendering in VR session to eliminate
     * double-rendering and z-fighting with the stereoscopic VR mob spawn overlay.
     */
    @Inject(method = "renderLastEvent", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void gtnhvr$cancelNeiWorldOverlayInVR(CallbackInfo ci) {
        if (OpenXRRuntime.isSessionRunning()) {
            ci.cancel();
        }
    }

    /**
     * Intercept client tick in NEI to detect F7 key presses and synchronize state
     * bidirectionally between NEI's mobOverlay and VRMobSpawnOverlay / VRClientSettings.arMobSpawnF7.
     */
    @Inject(
            method = "tickEvent(Lcpw/mods/fml/common/gameevent/TickEvent$ClientTickEvent;)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void gtnhvr$syncF7StateOnTick(CallbackInfo ci) {
        gtnhvr$syncMobOverlay();
    }

    private static void gtnhvr$initField() {
        if (!gtnhvr$fieldLookupDone) {
            gtnhvr$fieldLookupDone = true;
            try {
                Class<?> worClass = Class.forName("codechicken.nei.WorldOverlayRenderer");
                gtnhvr$neiMobOverlayField = worClass.getField("mobOverlay");
            } catch (Throwable ignored) {
                // NotEnoughItems not available or field changed
            }
        }
    }

    private static int gtnhvr$getNeiMobOverlay() {
        gtnhvr$initField();
        if (gtnhvr$neiMobOverlayField != null) {
            try {
                return gtnhvr$neiMobOverlayField.getInt(null);
            } catch (Throwable ignored) {}
        }
        return -1;
    }

    private static void gtnhvr$setNeiMobOverlay(int value) {
        gtnhvr$initField();
        if (gtnhvr$neiMobOverlayField != null) {
            try {
                gtnhvr$neiMobOverlayField.setInt(null, value);
            } catch (Throwable ignored) {}
        }
    }

    private static void gtnhvr$syncMobOverlay() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) {
            return;
        }

        int neiState = gtnhvr$getNeiMobOverlay();
        if (neiState == -1) {
            return;
        }

        VRMobSpawnOverlay vrOverlay = VRMobSpawnOverlay.getInstance();
        boolean vrEnabled = vrOverlay.isEnabled();
        int expectedNeiState = vrEnabled ? 1 : 0;

        if (gtnhvr$lastKnownNeiMobOverlay != -1 && neiState != gtnhvr$lastKnownNeiMobOverlay) {
            // NEI mobOverlay was changed (e.g. F7 key pressed in game)
            boolean newEnabled = (neiState != 0);
            vrOverlay.setEnabled(newEnabled);
            VRClientSettings.arMobSpawnF7 = newEnabled;
            gtnhvr$lastKnownNeiMobOverlay = neiState;
        } else if (neiState != expectedNeiState) {
            // VR state was toggled elsewhere (e.g. pause menu or VR settings tab)
            gtnhvr$setNeiMobOverlay(expectedNeiState);
            gtnhvr$lastKnownNeiMobOverlay = expectedNeiState;
        } else {
            gtnhvr$lastKnownNeiMobOverlay = neiState;
        }
    }

    public static void syncFromVR(boolean enabled) {
        int val = enabled ? 1 : 0;
        gtnhvr$setNeiMobOverlay(val);
        gtnhvr$lastKnownNeiMobOverlay = val;
    }
}
