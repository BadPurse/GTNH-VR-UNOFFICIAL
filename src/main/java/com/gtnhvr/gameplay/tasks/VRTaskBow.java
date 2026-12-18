package com.gtnhvr.gameplay.tasks;

import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.settings.VRClientSettings;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemStack;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import org.joml.Vector3f;

/**
 * Physical two-handed bow. With a bow in the main hand, the off hand grabs the string by pulling
 * the off hand trigger close to the bow hand. The distance between the hands sets the draw
 * strength, the line from the off hand to the bow hand sets the shot direction and releasing
 * the trigger shoots. Draw strength is applied to the arrow through Forge's ArrowLooseEvent
 * (integrated server), the direction through the player look direction at release time.
 */
@Lwjgl3Aware
public class VRTaskBow {
    private static final VRTaskBow INSTANCE = new VRTaskBow();

    /** Maximum hand distance (metres) at which the string can be grabbed. */
    private static final float GRAB_DISTANCE = 0.28F;
    /** Hand distance of an undrawn string and of a fully drawn bow. */
    private static final float MIN_PULL = 0.10F;
    private static final float FULL_PULL = 0.55F;
    private static final float TRIGGER_GRAB = 0.60F;
    private static final float TRIGGER_RELEASE = 0.30F;
    /** Vanilla charge in ticks that equals a fully drawn bow. */
    private static final float FULL_CHARGE_TICKS = 20.0F;
    /** Time after the release during which the shot still uses the VR draw data. */
    private static final long RELEASE_WINDOW_MS = 1500L;
    private static final long AIM_HOLD_MS = 1000L;

    private static final float MIN_DRAW_SHOOT_TENSION = 0.10F;
    private static final long NOTCH_DEBOUNCE_MS = 250L;
    private static final double AIM_CROSSHAIR_MAX_DIST = 64.0D;

    private volatile boolean drawing = false;
    private volatile boolean notched = false;
    private long holdBowTimeMs = 0L;
    /** true when the bow is held by the main/right controller, false for the offhand/left controller. */
    private volatile boolean bowInMainHand = true;
    private volatile float tension = 0.0F;
    private float grabStartDistance = MIN_PULL;
    private volatile long releasedAtMs = 0L;
    private final Vector3f aimRoomDir = new Vector3f(0.0F, 0.0F, -1.0F);
    private long lastHapticMs = 0L;

    private final java.util.List<Vector3f> trajectoryPoints = new java.util.ArrayList<>();
    private Vector3f hitPointRoom = null;

    private VRTaskBow() {}

    public static VRTaskBow getInstance() {
        return INSTANCE;
    }

    public static boolean isBowItem(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        Item item = stack.getItem();
        if (item instanceof ItemBow) return true;
        if (stack.getItemUseAction() == EnumAction.bow) return true;
        String cls = item.getClass().getName().toLowerCase();
        String unloc = (item.getUnlocalizedName() != null) ? item.getUnlocalizedName().toLowerCase() : "";
        boolean hasBowWord = (cls.contains("bow") && !cls.contains("bowl") && !cls.contains("elbow") && !cls.contains("rainbow"))
                || (unloc.contains("bow") && !unloc.contains("bowl") && !unloc.contains("elbow") && !unloc.contains("rainbow"));
        return hasBowWord;
    }

    /** True when a physical two-handed bow can be controlled by the tracked controllers. */
    public boolean isBowHeld(Minecraft mc) {
        if (!VRClientSettings.worldTwoHanded || !com.gtnhvr.server.GTNHVRServerConfig.serverAllowsBetterBow
                || mc == null || mc.thePlayer == null || mc.currentScreen != null) {
            return false;
        }
        VRControllerHandler handler = VRControllerHandler.getInstance();
        if (!handler.isRightHandTracked() || !handler.isLeftHandTracked()) {
            return false;
        }

        ItemStack main = mc.thePlayer.getHeldItem();
        if (isBowItem(main)) {
            bowInMainHand = true;
            return true;
        }

        ItemStack offhand = com.gtnhvr.gui.VRHotbarSelector.getInstance().getOffhandItemStack(mc);
        if (isBowItem(offhand)) {
            bowInMainHand = false;
            return true;
        }
        return false;
    }

    public Vector3f getAimRoomDir() {
        return new Vector3f(aimRoomDir);
    }

    public boolean isBowInMainHand() {
        return bowInMainHand;
    }

    public boolean isDrawing() {
        return drawing;
    }

    public boolean isNotched() {
        return notched || drawing;
    }

    public float getTension() {
        return tension;
    }

    /**
     * A short one-shot launch window. The ItemBow mixin temporarily applies the controller
     * direction while vanilla constructs the projectile, then restores the player's view angles.
     */
    public boolean hasRecentLaunchAim() {
        long age = System.currentTimeMillis() - releasedAtMs;
        return !drawing && releasedAtMs > 0L && age >= 0L && age < 500L && tension > 0.05F;
    }

    /** True while the hands decide where the player aims (drawing and a moment after the release). */
    public boolean hasAim() {
        return drawing || (System.currentTimeMillis() - releasedAtMs) < AIM_HOLD_MS;
    }

    /** Shot direction in Minecraft world space. */
    public Vector3f getAimDirectionWorld(VRControllerHandler handler) {
        return handler.roomDirectionToWorld(new Vector3f(aimRoomDir));
    }

    public void update(Minecraft mc, VRControllerHandler handler) {
        if (!isBowHeld(mc)) {
            // Losing the bow, a tracked hand, or the active screen is cancellation, not a shot.
            // Do not leave a stale release timestamp that can affect the next vanilla arrow.
            if (drawing) clear();
            return;
        }

        // Match Visor's bow task: either controller may hold the bow, and the opposite
        // hand controls the string trigger. Map logical bowInMainHand -> physical controller side
        // so left-handed mode (Visor f5add3b) reads the correct hand.
        boolean bowPhysicalRight = VRClientSettings.leftHanded ? !bowInMainHand : bowInMainHand;
        Vector3f bowPos = bowPhysicalRight ? handler.getRightHandPos() : handler.getLeftHandPos();
        Vector3f stringPos = bowPhysicalRight ? handler.getLeftHandPos() : handler.getRightHandPos();
        org.joml.Quaternionf bowRot = bowPhysicalRight ? handler.getRightHandRot() : handler.getLeftHandRot();

        // VisorEssentials BowItemTask: check distance to the center of the bow arc, not raw controller origin
        Vector3f bowCenterOffset = bowRot.transform(new Vector3f(0.0F, 0.14F, 0.0F), new Vector3f());
        Vector3f bowCenter = new Vector3f(bowPos).add(bowCenterOffset);
        float distanceToCenter = stringPos.distance(bowCenter);
        float distance = bowPos.distance(stringPos);
        float stringTrigger = bowPhysicalRight ? handler.getLeftTriggerValue() : handler.getRightTriggerValue();

        long nowCheck = System.currentTimeMillis();
        if (distanceToCenter <= GRAB_DISTANCE) {
            notched = true;
            holdBowTimeMs = nowCheck;
        } else if (!drawing && (nowCheck - holdBowTimeMs) > NOTCH_DEBOUNCE_MS) {
            notched = false;
        }

        if (!drawing) {
            if (stringTrigger > TRIGGER_GRAB && notched) {
                drawing = true;
                grabStartDistance = distance;
                tension = 0.0F;
                handler.triggerHaptic(bowPhysicalRight, 10_000_000L, 0.60F, 0);
            }
            return;
        }

        // VisorEssentials BowAimCrosshairRenderer: the bow controller's forward direction defines
        // the aim so the bow model, crosshair, and arrow always align 1:1; hand distance controls tension.
        org.joml.Quaternionf bowAimRotation = bowPhysicalRight
                ? handler.getRightHandRot() : handler.getLeftHandRot();
        Vector3f aim = bowAimRotation.transform(new Vector3f(0.0F, 0.0F, -1.0F));
        if (aim.lengthSquared() > 1.0E-6F) {
            aimRoomDir.set(aim).normalize();
        }
        tension = Math.max(0.0F, Math.min(1.0F, (distance - grabStartDistance) / 0.40F));

        // Haptic feedback in the hand that holds the bow, matching Visor's two-hand pose.
        long now = System.currentTimeMillis();
        if (tension > 0.05F && now - lastHapticMs > 60L) {
            lastHapticMs = now;
            handler.triggerHaptic(!bowPhysicalRight, 20_000_000L, 0.15F + 0.45F * tension, 0);
        }

        // Calculate arrow trajectory arc in Minecraft world (1:1 with Visor bow aiming).
        trajectoryPoints.clear();
        hitPointRoom = null;
        if (tension > 0.05F && mc.theWorld != null) {
            float charge = tension * FULL_CHARGE_TICKS;
            // Exact ItemBow 1.7.10 charge curve: f = charge / 20, then
            // f = (f*f + 2*f)/3. The old expression overcharged weak pulls.
            float f = charge / 20.0F;
            f = (f * f + f * 2.0F) / 3.0F;
            if (f > 1.0F) f = 1.0F;
            float speed = f * 2.0F;

            // Vanilla 1.7.10 ItemBow creates EntityArrow at the player's eye position,
            // offset slightly behind the look direction. Match that origin and speed so
            // the preview predicts the projectile rather than starting at the controller.
            Vector3f worldAim = handler.roomDirectionToWorld(new Vector3f(aimRoomDir)).normalize();
            float launchYawRad = (float) Math.atan2(-worldAim.x, worldAim.z);
            // Vanilla EntityArrow(world, player, speed) spawns at this eye-height origin,
            // offset by 0.16 blocks using the same yaw that sets the launch direction.
            net.minecraft.util.Vec3 curWorld = net.minecraft.util.Vec3.createVectorHelper(
                    mc.thePlayer.posX - Math.cos(launchYawRad) * 0.16D,
                    mc.thePlayer.posY + mc.thePlayer.getEyeHeight() - 0.1D,
                    mc.thePlayer.posZ - Math.sin(launchYawRad) * 0.16D);

            double vx = worldAim.x * speed;
            double vy = worldAim.y * speed;
            double vz = worldAim.z * speed;

            float baseYawRad = (float) Math.toRadians(com.gtnhvr.HeadPoseController.getBaseYaw());
            float cos = (float) Math.cos(-baseYawRad);
            float sin = (float) Math.sin(-baseYawRad);
            double px = mc.thePlayer.posX;
            double py = mc.thePlayer.posY;
            double pz = mc.thePlayer.posZ;

            // Include the real projectile spawn point as the first visible trajectory vertex.
            double startDx = curWorld.xCoord - px;
            double startDy = curWorld.yCoord - py;
            double startDz = curWorld.zCoord - pz;
            float startRx = (float) (startDx * cos - startDz * sin);
            float startRy = (float) startDy;
            float startRz = (float) (startDx * sin + startDz * cos);
            trajectoryPoints.add(new Vector3f(startRx, startRy, startRz));

            for (int step = 0; step < 30; step++) {
                net.minecraft.util.Vec3 nextWorld = net.minecraft.util.Vec3.createVectorHelper(
                        curWorld.xCoord + vx,
                        curWorld.yCoord + vy,
                        curWorld.zCoord + vz
                );
                net.minecraft.util.MovingObjectPosition hit = mc.theWorld.func_147447_a(curWorld, nextWorld, false, true, false);
                net.minecraft.util.Vec3 pt = (hit != null) ? hit.hitVec : nextWorld;
                double dx = pt.xCoord - px;
                double dy = pt.yCoord - py;
                double dz = pt.zCoord - pz;
                float rx = (float) (dx * cos - dz * sin);
                float ry = (float) dy;
                float rz = (float) (dx * sin + dz * cos);
                Vector3f ptRoom = new Vector3f(rx, ry, rz);
                trajectoryPoints.add(ptRoom);

                if (hit != null) {
                    hitPointRoom = ptRoom;
                    break;
                }

                curWorld = nextWorld;
                vy -= 0.05D;
                vx *= 0.99D;
                vy *= 0.99D;
                vz *= 0.99D;
            }
        }

        if (stringTrigger < TRIGGER_RELEASE) {
            if (tension >= MIN_DRAW_SHOOT_TENSION) {
                finishDraw();
                handler.triggerHaptic(bowInMainHand, 15_000_000L, 0.70F, 0);
            } else {
                cancelDraw();
            }
        }
    }

    private void cancelDraw() {
        drawing = false;
        notched = false;
        tension = 0.0F;
        trajectoryPoints.clear();
        hitPointRoom = null;
        com.gtnhvr.network.GTNHVRNetwork.sendBowDrawCancel();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
            mc.thePlayer.clearItemInUse();
        }
    }

    private void finishDraw() {
        float releaseTension = tension;
        drawing = false;
        notched = false;
        releasedAtMs = System.currentTimeMillis();
        trajectoryPoints.clear();
        hitPointRoom = null;

        com.gtnhvr.network.GTNHVRNetwork.sendBowTension(releaseTension);

        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            Vector3f aim = getAimDirectionWorld(VRControllerHandler.getInstance());
            if (aim != null && aim.lengthSquared() > 1.0E-6F) {
                aim.normalize();
                float aimYaw = (float) Math.toDegrees(Math.atan2(-aim.x, aim.z));
                float aimPitch = (float) -Math.toDegrees(Math.asin(Math.max(-1.0F, Math.min(1.0F, aim.y))));
                mc.thePlayer.rotationYaw = aimYaw;
                mc.thePlayer.rotationPitch = aimPitch;
                if (mc.thePlayer.sendQueue != null) {
                    mc.thePlayer.sendQueue.addToSendQueue(
                            new net.minecraft.network.play.client.C03PacketPlayer.C05PacketPlayerLook(
                                    aimYaw, aimPitch, mc.thePlayer.onGround));
                }
            }
            if (mc.playerController != null && mc.thePlayer.isUsingItem()) {
                net.minecraft.client.settings.KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
                mc.playerController.onStoppedUsingItem(mc.thePlayer);
            }
        }
    }

    public void clear() {
        drawing = false;
        notched = false;
        tension = 0.0F;
        releasedAtMs = 0L;
        trajectoryPoints.clear();
        hitPointRoom = null;
    }

    public void renderTrajectoryArc() {
        if (!drawing || trajectoryPoints.size() < 2) return;

        com.gtnewhorizons.angelica.glsm.GLStateManager.glPushAttrib(org.lwjgl.opengl.GL11.GL_ALL_ATTRIB_BITS);
        com.gtnewhorizons.angelica.glsm.GLStateManager.glPushMatrix();

        try {
            com.gtnewhorizons.angelica.glsm.GLStateManager.glDisable(org.lwjgl.opengl.GL11.GL_TEXTURE_2D);
            com.gtnewhorizons.angelica.glsm.GLStateManager.glDisable(org.lwjgl.opengl.GL11.GL_LIGHTING);
            com.gtnewhorizons.angelica.glsm.GLStateManager.glEnable(org.lwjgl.opengl.GL11.GL_BLEND);
            com.gtnewhorizons.angelica.glsm.GLStateManager.glBlendFunc(org.lwjgl.opengl.GL11.GL_SRC_ALPHA, org.lwjgl.opengl.GL11.GL_ONE);
            com.gtnewhorizons.angelica.glsm.GLStateManager.glLineWidth(3.5F);

            // Vibrant gradient: cyan transitioning to gold at full tension
            float r = 0.20F + 0.80F * tension;
            float g = 0.85F - 0.20F * tension;
            float b = 0.90F - 0.70F * tension;
            com.gtnewhorizons.angelica.glsm.GLStateManager.glColor4f(r, g, b, 0.85F);

            com.gtnewhorizons.angelica.glsm.GLStateManager.glBegin(org.lwjgl.opengl.GL11.GL_LINE_STRIP);
            for (Vector3f pt : trajectoryPoints) {
                com.gtnewhorizons.angelica.glsm.GLStateManager.glVertex3f(pt.x, pt.y, pt.z);
            }
            com.gtnewhorizons.angelica.glsm.GLStateManager.glEnd();

            // Hit target marker ring
            if (hitPointRoom != null) {
                com.gtnewhorizons.angelica.glsm.GLStateManager.glPushMatrix();
                com.gtnewhorizons.angelica.glsm.GLStateManager.glTranslatef(hitPointRoom.x, hitPointRoom.y + 0.01F, hitPointRoom.z);
                com.gtnewhorizons.angelica.glsm.GLStateManager.glRotatef(90.0F, 1.0F, 0.0F, 0.0F);

                com.gtnewhorizons.angelica.glsm.GLStateManager.glColor4f(r, g, b, 0.75F);
                com.gtnewhorizons.angelica.glsm.GLStateManager.glBegin(org.lwjgl.opengl.GL11.GL_LINE_LOOP);
                int segments = 16;
                float radius = 0.20F;
                for (int s = 0; s < segments; s++) {
                    double theta = 2.0 * Math.PI * s / segments;
                    com.gtnewhorizons.angelica.glsm.GLStateManager.glVertex2d(Math.cos(theta) * radius, Math.sin(theta) * radius);
                }
                com.gtnewhorizons.angelica.glsm.GLStateManager.glEnd();
                com.gtnewhorizons.angelica.glsm.GLStateManager.glPopMatrix();
            }

        } finally {
            com.gtnewhorizons.angelica.glsm.GLStateManager.glPopMatrix();
            com.gtnewhorizons.angelica.glsm.GLStateManager.glPopAttrib();
        }
    }

    /** Applies the physical draw strength to the arrow of the local player. */
    @SubscribeEvent
    public void onArrowLoose(ArrowLooseEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null || event.entityPlayer == null) {
            return;
        }
        if (!mc.thePlayer.getCommandSenderName().equals(event.entityPlayer.getCommandSenderName())) {
            return;
        }
        boolean recentlyReleased = (System.currentTimeMillis() - releasedAtMs) < RELEASE_WINDOW_MS;
        if (!drawing && !recentlyReleased) {
            return;
        }
        event.charge = Math.round(tension * FULL_CHARGE_TICKS);
        Vector3f aim = getAimDirectionWorld(VRControllerHandler.getInstance());
        if (aim != null && aim.lengthSquared() > 1.0E-6F) {
            aim.normalize();
            event.entityPlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(-aim.x, aim.z));
            event.entityPlayer.rotationPitch = (float) -Math.toDegrees(Math.asin(Math.max(-1.0F, Math.min(1.0F, aim.y))));
        }
    }
}
