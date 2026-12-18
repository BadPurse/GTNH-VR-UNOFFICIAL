package com.gtnhvr.test.harness;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.nio.FloatBuffer;

/**
 * 6-DoF OpenXR Camera and Tracking Simulator for Headless Unit and E2E Tests.
 * Simulates head pose, dual-eye stereoscopic disparity (IPD 0.064m), perspective projection,
 * and 6-DoF hand controller poses.
 */
public class VRCameraSim {

    public static final float DEFAULT_IPD = 0.064f; // 64mm interpupillary distance
    public static final float DEFAULT_NEAR_PLANE = 0.05f;
    public static final float DEFAULT_FAR_PLANE = 256.0f;
    public static final float DEFAULT_FOV_Y_DEG = 90.0f;

    private final Vector3f headPos = new Vector3f(0.0f, 1.7f, 0.0f); // Default standing eye height ~1.7m
    private final Quaternionf headRot = new Quaternionf(); // Identity orientation (looking along -Z)

    private float ipd = DEFAULT_IPD;

    private final Vector3f rightControllerPos = new Vector3f(0.25f, 1.2f, -0.3f);
    private final Quaternionf rightControllerRot = new Quaternionf();
    private boolean rightControllerTracked = true;

    private final Vector3f leftControllerPos = new Vector3f(-0.25f, 1.2f, -0.3f);
    private final Quaternionf leftControllerRot = new Quaternionf();
    private boolean leftControllerTracked = true;

    public VRCameraSim() {}

    public void setHeadPose(Vector3f pos, Quaternionf rot) {
        this.headPos.set(pos);
        this.headRot.set(rot);
    }

    public void setHeadPose(float px, float py, float pz, float yawDeg, float pitchDeg, float rollDeg) {
        this.headPos.set(px, py, pz);
        this.headRot.identity()
                .rotateY((float) Math.toRadians(yawDeg))
                .rotateX((float) Math.toRadians(pitchDeg))
                .rotateZ((float) Math.toRadians(rollDeg));
    }

    public Vector3f getHeadPos() {
        return new Vector3f(headPos);
    }

    public Quaternionf getHeadRot() {
        return new Quaternionf(headRot);
    }

    public void setIpd(float ipd) {
        this.ipd = ipd;
    }

    public float getIpd() {
        return ipd;
    }

    public Vector3f getEyePos(int eyeIndex) {
        float eyeOffset = (eyeIndex == 0) ? -ipd / 2.0f : ipd / 2.0f; // Eye 0 = left, Eye 1 = right
        Vector3f offsetInHeadSpace = new Vector3f(eyeOffset, 0.0f, 0.0f);
        Vector3f rotatedOffset = headRot.transform(offsetInHeadSpace, new Vector3f());
        return new Vector3f(headPos).add(rotatedOffset);
    }

    public Vector3f getLeftEyePos() {
        return getEyePos(0);
    }

    public Vector3f getRightEyePos() {
        return getEyePos(1);
    }

    public void setControllerPose(boolean leftHand, Vector3f pos, Quaternionf rot, boolean tracked) {
        if (leftHand) {
            this.leftControllerPos.set(pos);
            this.leftControllerRot.set(rot);
            this.leftControllerTracked = tracked;
        } else {
            this.rightControllerPos.set(pos);
            this.rightControllerRot.set(rot);
            this.rightControllerTracked = tracked;
        }
    }

    public void setControllerPose(boolean leftHand, Vector3f pos, Quaternionf rot) {
        setControllerPose(leftHand, pos, rot, true);
    }

    public Vector3f getControllerPos(boolean leftHand) {
        return leftHand ? new Vector3f(leftControllerPos) : new Vector3f(rightControllerPos);
    }

    public Quaternionf getControllerRot(boolean leftHand) {
        return leftHand ? new Quaternionf(leftControllerRot) : new Quaternionf(rightControllerRot);
    }

    public boolean isControllerTracked(boolean leftHand) {
        return leftHand ? leftControllerTracked : rightControllerTracked;
    }

    public Vector3f getControllerDir(boolean leftHand) {
        Quaternionf rot = leftHand ? leftControllerRot : rightControllerRot;
        // In OpenXR / OpenGL convention, forward aim points along -Z
        return rot.transform(new Vector3f(0.0f, 0.0f, -1.0f), new Vector3f()).normalize();
    }

    public Vector3f getGazeDirection() {
        // Gaze forward vector along -Z in head space
        return headRot.transform(new Vector3f(0.0f, 0.0f, -1.0f), new Vector3f()).normalize();
    }

    /**
     * Computes the 4x4 View Matrix for the given eye.
     * View = (Rotation * Translation)^-1
     */
    public Matrix4f computeEyeViewMatrix(int eyeIndex) {
        Vector3f eyePos = getEyePos(eyeIndex);
        Matrix4f view = new Matrix4f();
        // First rotate by conjugate of head rotation, then translate by negative eye position
        view.rotation(new Quaternionf(headRot).conjugate());
        view.translate(-eyePos.x, -eyePos.y, -eyePos.z);
        return view;
    }

    /**
     * Creates a standard symmetric perspective projection matrix.
     */
    public Matrix4f createProjectionMatrix(float nearPlane, float farPlane, float fovYDeg, float aspect) {
        return new Matrix4f().perspective((float) Math.toRadians(fovYDeg), aspect, nearPlane, farPlane);
    }

    public Matrix4f createProjectionMatrix(float nearPlane, float farPlane) {
        return createProjectionMatrix(nearPlane, farPlane, DEFAULT_FOV_Y_DEG, 1.0f);
    }

    /**
     * Generates a 16-float FloatBuffer for OpenGL glLoadMatrix.
     */
    public FloatBuffer createEyeProjectionBuffer(int eyeIndex, float nearPlane, float farPlane) {
        Matrix4f proj = createProjectionMatrix(nearPlane, farPlane);
        FloatBuffer buffer = java.nio.ByteBuffer.allocateDirect(16 * Float.BYTES)
                .order(java.nio.ByteOrder.nativeOrder())
                .asFloatBuffer();
        proj.get(buffer);
        buffer.rewind();
        return buffer;
    }

    /**
     * Computes Normalized Device Coordinates (NDC) of a world point.
     */
    public Vector3f computeNDC(Vector3f worldPoint, Matrix4f view, Matrix4f proj) {
        Vector4f clip = new Vector4f(worldPoint.x, worldPoint.y, worldPoint.z, 1.0f);
        Matrix4f vp = new Matrix4f(proj).mul(view);
        vp.transform(clip);
        if (Math.abs(clip.w) < 1e-6f) return new Vector3f(0, 0, 0);
        return new Vector3f(clip.x / clip.w, clip.y / clip.w, clip.z / clip.w);
    }

    /**
     * Computes stereoscopic disparity (horizontal screen space offset between left and right eyes)
     * for a given world point.
     */
    public float computeStereoDisparity(Vector3f worldPoint, float nearPlane, float farPlane) {
        Matrix4f proj = createProjectionMatrix(nearPlane, farPlane);
        Matrix4f leftView = computeEyeViewMatrix(0);
        Matrix4f rightView = computeEyeViewMatrix(1);

        Vector3f leftNdc = computeNDC(worldPoint, leftView, proj);
        Vector3f rightNdc = computeNDC(worldPoint, rightView, proj);

        return Math.abs(leftNdc.x - rightNdc.x);
    }

    /**
     * Computes 6-DoF billboarding rotation orienting an object normal directly towards a camera position.
     */
    public Quaternionf computeBillboardRotation(Vector3f objectPos, Vector3f cameraPos) {
        Vector3f dir = new Vector3f(cameraPos).sub(objectPos).normalize();
        Vector3f forward = new Vector3f(0.0f, 0.0f, 1.0f); // Default quad normal pointing +Z
        return new Quaternionf().rotateTo(forward, dir);
    }

    /**
     * Simulates smooth slerp/lerp lazy-follow over delta time dt.
     */
    public static Quaternionf slerpRotation(Quaternionf currentRot, Quaternionf targetRot, float followSpeed, float dt) {
        float boundedDt = Math.max(0.001f, Math.min(0.05f, dt));
        float rotFactor = 1.0f - (float) Math.exp(-followSpeed * boundedDt);
        return new Quaternionf(currentRot).slerp(targetRot, rotFactor);
    }

    public static Vector3f lerpPosition(Vector3f currentPos, Vector3f targetPos, float followSpeed, float dt) {
        float boundedDt = Math.max(0.001f, Math.min(0.05f, dt));
        float posFactor = 1.0f - (float) Math.exp(-followSpeed * boundedDt);
        return new Vector3f(currentPos).lerp(targetPos, posFactor);
    }
}
