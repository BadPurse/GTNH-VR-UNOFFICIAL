package com.gtnhvr.gui.ar;

import com.gtnhvr.HeadPoseController;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.VRHandAimPicker;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import org.joml.Vector3f;
import org.lwjgl.openxr.XrPosef;

/**
 * Unified 6-DoF raycasting and target inspector for Augmented Reality (AR) in-world overlays.
 * Strictly respects {@link ArTriggerSource} (GAZE_ONLY vs CONTROLLER_ONLY) without priority fallback per Requirement R5.
 */
@Lwjgl3Aware
public final class VRTargetInspector {

    private VRTargetInspector() {}

    public enum TargetType {
        NONE,
        BLOCK,
        TILE_ENTITY,
        ENTITY
    }

    public static class TargetHit {
        public MovingObjectPosition mop;
        public MovingObjectPosition hit;
        public Vec3 hitVec;
        public Vec3 hitPos;
        public TargetType type = TargetType.NONE;
        public int blockX;
        public int blockY;
        public int blockZ;
        public int sideHit = -1;
        public TileEntity tileEntity;
        public Entity entity;
        public Vector3f rayOrigin;
        public Vector3f rayDirection;

        public boolean hasTarget() {
            return type != TargetType.NONE;
        }

        public boolean isBlock() {
            return type == TargetType.BLOCK || type == TargetType.TILE_ENTITY;
        }

        public boolean isTileEntity() {
            return type == TargetType.TILE_ENTITY;
        }

        public boolean isEntity() {
            return type == TargetType.ENTITY;
        }
    }

    /**
     * Subclass alias for TargetHit to support any upstream or downstream naming references.
     */
    public static class InspectionResult extends TargetHit {}

    /**
     * Casts an AR targeting ray based strictly on the configured {@link VRClientSettings#arTriggerSource}.
     *
     * @param mc           Minecraft client instance
     * @param partialTicks render partial ticks
     * @return TargetHit containing hit info, or null if session is not active or ray misses
     */
    public static TargetHit inspect(Minecraft mc, float partialTicks) {
        double reach = 10.0D * Math.max(0.25F, Math.min(4.0F, VRClientSettings.worldScale));
        return inspect(mc, partialTicks, reach);
    }

    /**
     * Casts an AR targeting ray with a custom reach distance.
     *
     * @param mc           Minecraft client instance
     * @param partialTicks render partial ticks
     * @param reach        maximum raycast reach in meters/blocks
     * @return TargetHit containing hit info, or null if session is not active or ray misses
     */
    public static TargetHit inspect(Minecraft mc, float partialTicks, double reach) {
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) return null;
        if (!OpenXRRuntime.isSessionRunning()) return null;

        Vector3f origin = null;
        Vector3f direction = null;
        VRHandAimPicker.TraceResult trace = null;

        if (VRClientSettings.arTriggerSource == ArTriggerSource.GAZE_ONLY) {
            // Strictly Gaze Only — no fallback to controller
            XrPosef headPose = OpenXRRuntime.getHeadPose();
            if (headPose == null) return null;
            Vector3f headRoomPos = new Vector3f(
                    headPose.position$().x(),
                    headPose.position$().y(),
                    headPose.position$().z()
            );
            Vec3 headWorldVec = VRControllerHandler.getInstance().roomToWorld(headRoomPos, partialTicks);
            origin = new Vector3f((float) headWorldVec.xCoord, (float) headWorldVec.yCoord, (float) headWorldVec.zCoord);
            direction = HeadPoseController.getWorldGazeDirection();
            if (direction != null) {
                trace = VRHandAimPicker.traceRay(mc, origin, direction, reach);
            }
        } else {
            // Strictly Controller Only — check primary hand first, then secondary hand (no gaze fallback)
            VRControllerHandler handler = VRControllerHandler.getInstance();
            boolean primaryLeft = VRClientSettings.leftHanded;
            for (int attempt = 0; attempt < 2; attempt++) {
                boolean useLeft = (attempt == 0) ? primaryLeft : !primaryLeft;
                if (useLeft ? !handler.isLeftHandTracked() : !handler.isRightHandTracked()) {
                    continue;
                }
                Vector3f candOrigin = useLeft ? handler.getLeftHandWorldPos(partialTicks) : handler.getRightHandWorldPos(partialTicks);
                Vector3f candDir = useLeft ? handler.getLeftHandWorldDir() : handler.getRightHandWorldDir();
                if (candOrigin == null || candDir == null) continue;
                VRHandAimPicker.TraceResult candTrace = VRHandAimPicker.traceRay(mc, candOrigin, candDir, reach);
                if (candTrace != null && candTrace.hit != null) {
                    origin = candOrigin;
                    direction = candDir;
                    trace = candTrace;
                    break;
                }
            }
        }

        if (origin == null || direction == null || trace == null || trace.hit == null) return null;

        TargetHit result = new TargetHit();
        result.mop = trace.hit;
        result.hit = trace.hit;
        result.hitVec = (trace.hit.hitVec != null) ? trace.hit.hitVec : trace.aimPos;
        result.hitPos = result.hitVec;
        result.rayOrigin = origin;
        result.rayDirection = direction;

        if (trace.hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            result.blockX = trace.hit.blockX;
            result.blockY = trace.hit.blockY;
            result.blockZ = trace.hit.blockZ;
            result.sideHit = trace.hit.sideHit;
            result.tileEntity = mc.theWorld.getTileEntity(trace.hit.blockX, trace.hit.blockY, trace.hit.blockZ);
            result.type = (result.tileEntity != null) ? TargetType.TILE_ENTITY : TargetType.BLOCK;
        } else if (trace.hit.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
            result.type = TargetType.ENTITY;
            result.entity = (trace.hit.entityHit != null) ? trace.hit.entityHit : trace.entity;
        }

        return result;
    }
}
