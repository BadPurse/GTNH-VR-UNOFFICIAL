package com.gtnhvr.gameplay.tasks;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.gui.VRHotbarSelector;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.openxr.XrPosef;

/**
 * Roomscale shield blocking for GTNH 1.7.10 (supports Battlegear2 shields, Backhand offhand,
 * and modded items with EnumAction.block). Automatically holds block while a shield hand is
 * raised in front of the player's chest/head.
 */
@Lwjgl3Aware
public final class VRTaskRoomShield {

    private static final VRTaskRoomShield INSTANCE = new VRTaskRoomShield();
    private boolean blocking = false;

    private VRTaskRoomShield() {}

    public static VRTaskRoomShield getInstance() {
        return INSTANCE;
    }

    public boolean isBlocking() {
        return blocking;
    }

    public static boolean isShieldItem(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        Item item = stack.getItem();
        String cls = item.getClass().getName().toLowerCase();
        String unloc = item.getUnlocalizedName() != null ? item.getUnlocalizedName().toLowerCase() : "";
        return cls.contains("shield")
                || unloc.contains("shield")
                || stack.getItemUseAction() == EnumAction.block;
    }

    public void update(Minecraft mc, VRControllerHandler handler) {
        if (!VRClientSettings.worldRoomscaleShield || mc == null || mc.thePlayer == null
                || mc.theWorld == null || mc.currentScreen != null || handler == null) {
            releaseBlock(mc);
            return;
        }

        ItemStack mainItem = mc.thePlayer.getHeldItem();
        ItemStack offItem = VRHotbarSelector.getInstance().getOffhandItemStack(mc);
        boolean shieldInMain = isShieldItem(mainItem);
        boolean shieldInOff = isShieldItem(offItem);
        if (!shieldInMain && !shieldInOff) {
            releaseBlock(mc);
            return;
        }

        // Map logical slot to physical hand respecting leftHanded (Visor f5add3b)
        boolean physicalRight;
        if (shieldInOff) {
            physicalRight = VRClientSettings.leftHanded;
        } else {
            physicalRight = !VRClientSettings.leftHanded;
        }

        if (physicalRight ? !handler.isRightHandTracked() : !handler.isLeftHandTracked()) {
            releaseBlock(mc);
            return;
        }

        XrPosef headPose = OpenXRRuntime.getHeadPose();
        if (headPose == null) {
            releaseBlock(mc);
            return;
        }

        Vector3f handPos = physicalRight ? handler.getRightHandPos() : handler.getLeftHandPos();
        if (handPos == null) {
            releaseBlock(mc);
            return;
        }

        Vector3f hmdPos = new Vector3f(headPose.position$().x(), headPose.position$().y(), headPose.position$().z());
        Quaternionf hmdRot = new Quaternionf(
                headPose.orientation().x(), headPose.orientation().y(),
                headPose.orientation().z(), headPose.orientation().w());
        Vector3f forward = hmdRot.transform(new Vector3f(0.0F, 0.0F, -1.0F));
        forward.y = 0.0F;
        if (forward.lengthSquared() < 1e-4F) {
            releaseBlock(mc);
            return;
        }
        forward.normalize();

        Vector3f rel = new Vector3f(handPos).sub(hmdPos);
        float horizForward = rel.x * forward.x + rel.z * forward.z;
        float relY = rel.y;

        // Shield raised in front of torso/face (0.18m..0.70m forward, -0.50m..+0.20m relative to eyes)
        boolean raised = (horizForward >= 0.18F && horizForward <= 0.70F) && (relY >= -0.50F && relY <= 0.20F);
        if (raised && !blocking) {
            blocking = true;
            if (mc.gameSettings != null && mc.gameSettings.keyBindUseItem != null) {
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), true);
            }
        } else if (!raised && blocking) {
            releaseBlock(mc);
        }
    }

    public void releaseBlock(Minecraft mc) {
        if (blocking) {
            blocking = false;
            if (mc != null && mc.gameSettings != null && mc.gameSettings.keyBindUseItem != null) {
                KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
            }
        }
    }
}
