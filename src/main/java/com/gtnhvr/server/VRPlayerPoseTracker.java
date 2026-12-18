package com.gtnhvr.server;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks VR head and hand poses of players for multiplayer synchronization
 * (1.7.10 port of Visor's PlayerPoseServerImpl / ServerHandsPose).
 */
public final class VRPlayerPoseTracker {

    private static final VRPlayerPoseTracker INSTANCE = new VRPlayerPoseTracker();
    private static final long STALE_TIMEOUT_MS = 5000L;

    public static final class PoseData {
        public final float headX, headY, headZ;
        public final float leftX, leftY, leftZ;
        public final float rightX, rightY, rightZ;
        public final float leftQx, leftQy, leftQz, leftQw;
        public final float rightQx, rightQy, rightQz, rightQw;
        public final boolean leftHanded;
        public final long updatedAtMs;

        public PoseData(float headX, float headY, float headZ,
                        float leftX, float leftY, float leftZ,
                        float leftQx, float leftQy, float leftQz, float leftQw,
                        float rightX, float rightY, float rightZ,
                        float rightQx, float rightQy, float rightQz, float rightQw,
                        boolean leftHanded, long updatedAtMs) {
            this.headX = headX;
            this.headY = headY;
            this.headZ = headZ;
            this.leftX = leftX;
            this.leftY = leftY;
            this.leftZ = leftZ;
            this.leftQx = leftQx;
            this.leftQy = leftQy;
            this.leftQz = leftQz;
            this.leftQw = leftQw;
            this.rightX = rightX;
            this.rightY = rightY;
            this.rightZ = rightZ;
            this.rightQx = rightQx;
            this.rightQy = rightQy;
            this.rightQz = rightQz;
            this.rightQw = rightQw;
            this.leftHanded = leftHanded;
            this.updatedAtMs = updatedAtMs;
        }
    }

    private final Map<UUID, PoseData> poses = new ConcurrentHashMap<>();

    private VRPlayerPoseTracker() {}

    public static VRPlayerPoseTracker getInstance() {
        return INSTANCE;
    }

    public void updatePose(UUID playerId, PoseData data) {
        if (playerId == null || data == null) return;
        poses.put(playerId, data);
    }

    public PoseData getPose(UUID playerId) {
        if (playerId == null) return null;
        PoseData data = poses.get(playerId);
        if (data == null) return null;
        if (System.currentTimeMillis() - data.updatedAtMs > STALE_TIMEOUT_MS) {
            poses.remove(playerId);
            return null;
        }
        return data;
    }

    public void remove(UUID playerId) {
        if (playerId != null) {
            poses.remove(playerId);
        }
    }

    public void clear() {
        poses.clear();
    }
}
