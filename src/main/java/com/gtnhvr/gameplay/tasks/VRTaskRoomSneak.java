package com.gtnhvr.gameplay.tasks;

import com.gtnhvr.settings.VRClientSettings;
import net.minecraft.client.Minecraft;

/**
 * Standalone room-scale sneak task ported from Visor (TaskRoomSneak).
 * Keeps sneak state cleanly separated from {@link VRTaskRoomCrawl} while sharing the
 * same calibrated height ratio.
 */
public final class VRTaskRoomSneak {

    private static final VRTaskRoomSneak INSTANCE = new VRTaskRoomSneak();
    private boolean sneaking = false;

    private VRTaskRoomSneak() {}

    public static VRTaskRoomSneak getInstance() {
        return INSTANCE;
    }

    public boolean isSneaking() {
        return sneaking;
    }

    public void update(Minecraft mc, double actualHeight, double fullHeight) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null || mc.currentScreen != null) {
            clear();
            return;
        }
        if (VRClientSettings.seated || (!VRClientSettings.roomSneakEnabled && !VRClientSettings.roomSneak)) {
            sneaking = false;
            return;
        }
        if (fullHeight <= 0.1D || VRTaskRoomCrawl.getInstance().isCrawling()) {
            sneaking = false;
            return;
        }
        double ratio = actualHeight / fullHeight;
        double threshold = VRClientSettings.roomSneakThreshold;
        double enter = threshold - 0.02D;
        double exit = threshold + 0.02D;
        sneaking = sneaking ? ratio <= exit : ratio <= enter;
    }

    public void clear() {
        sneaking = false;
    }
}
