package com.gtnhvr.gui.ar;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.OpenXRRuntime;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.shader.Framebuffer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.nio.FloatBuffer;

/**
 * Shared offscreen FBO and 6-DoF stereoscopic quad renderer for VR AR overlay panels.
 * Used by HoloInventory, Thaumcraft Visor HUD, and AE2 Network Visualizer HUD to avoid
 * duplicating FBO management, billboarding, and smooth-follow visor logic.
 */
@Lwjgl3Aware
public final class VRArPanelRenderer {

    public static final class SmoothFollowState {
        public final Quaternionf currentRot = new Quaternionf();
        public final Vector3f currentPos = new Vector3f();
        public boolean initialized = false;
        private long lastTimeNanos = 0L;

        public void reset() {
            initialized = false;
            lastTimeNanos = 0L;
        }

        public float stepDeltaSeconds() {
            long now = System.nanoTime();
            if (lastTimeNanos == 0L) {
                lastTimeNanos = now;
                return 0.016F;
            }
            float dt = (now - lastTimeNanos) * 1.0e-9F;
            lastTimeNanos = now;
            return Math.max(0.001F, Math.min(0.1F, dt));
        }
    }

    private int fbo = 0;
    private int texture = 0;
    private int depthRb = 0;
    private int width = 0;
    private int height = 0;

    private boolean capturing = false;
    private Framebuffer savedMinecraftFramebuffer = null;
    private int savedDisplayWidth = -1;
    private int savedDisplayHeight = -1;

    private final FloatBuffer matrixBuf = BufferUtils.createFloatBuffer(16);

    public int getTextureId() {
        return texture;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public void ensureFbo(int w, int h) {
        if (w <= 0) w = 512;
        if (h <= 0) h = 320;
        if (fbo != 0 && width == w && height == h) {
            return;
        }

        int restoreFbo = GLStateManager.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        int restoreTex = GLStateManager.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int restoreRb = GLStateManager.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);

        destroy();
        width = w;
        height = h;

        fbo = GLStateManager.glGenFramebuffers();
        texture = GLStateManager.glGenTextures();
        depthRb = GLStateManager.glGenRenderbuffers();

        GLStateManager.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GLStateManager.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        GLStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GLStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GLStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GLStateManager.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

        GLStateManager.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depthRb);
        GLStateManager.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH_COMPONENT24, width, height);

        GLStateManager.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GLStateManager.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
        GLStateManager.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depthRb);

        GLStateManager.glBindFramebuffer(GL30.GL_FRAMEBUFFER, restoreFbo);
        GLStateManager.glBindRenderbuffer(GL30.GL_RENDERBUFFER, restoreRb);
        GLStateManager.glBindTexture(GL11.GL_TEXTURE_2D, restoreTex);
    }

    /**
     * Begins offscreen 2D GUI capture into this panel's FBO using logical GUI coordinates.
     */
    public boolean beginCapture(Minecraft mc, int fboW, int fboH, int guiW, int guiH) {
        if (capturing || mc == null) return false;
        ensureFbo(fboW, fboH);

        GLStateManager.glPushAttrib(GL11.GL_VIEWPORT_BIT | GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_SCISSOR_BIT);
        GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
        GLStateManager.glPushMatrix();
        GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
        GLStateManager.glPushMatrix();

        savedMinecraftFramebuffer = OpenXRRuntime.getMinecraftFramebuffer(mc);
        savedDisplayWidth = mc.displayWidth;
        savedDisplayHeight = mc.displayHeight;

        GLStateManager.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GLStateManager.glViewport(0, 0, width, height);
        GLStateManager.glDisable(GL11.GL_SCISSOR_TEST);

        GLStateManager.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
        GLStateManager.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);

        GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
        GLStateManager.glLoadIdentity();
        GLStateManager.glOrtho(0.0D, guiW, guiH, 0.0D, 1000.0D, 3000.0D);

        GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
        GLStateManager.glLoadIdentity();
        GLStateManager.glTranslatef(0.0F, 0.0F, -2000.0F);

        GLStateManager.glEnable(GL11.GL_BLEND);
        GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GLStateManager.glDisable(GL11.GL_LIGHTING);

        capturing = true;
        return true;
    }

    public void endCapture(Minecraft mc) {
        if (!capturing) return;
        capturing = false;

        if (mc != null) {
            mc.displayWidth = savedDisplayWidth;
            mc.displayHeight = savedDisplayHeight;
            if (savedMinecraftFramebuffer != null) {
                OpenXRRuntime.setMinecraftFramebuffer(mc, savedMinecraftFramebuffer);
            }
        }
        int prevFbo = (savedMinecraftFramebuffer != null) ? savedMinecraftFramebuffer.framebufferObject : 0;
        GLStateManager.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
        savedMinecraftFramebuffer = null;

        GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
        GLStateManager.glPopMatrix();
        GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
        GLStateManager.glPopMatrix();
        GLStateManager.glPopAttrib();
    }

    /**
     * Computes a 6-DoF quaternion whose +Z axis points from {@code quadPos} toward {@code headPos}.
     */
    public static Quaternionf computeBillboardRotation(Vector3f quadPos, Vector3f headPos) {
        Vector3f forward = new Vector3f(headPos).sub(quadPos);
        if (forward.lengthSquared() < 1.0e-6F) {
            return new Quaternionf();
        }
        forward.normalize();

        Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
        if (Math.abs(forward.dot(up)) > 0.99F) {
            up.set(0.0F, 0.0F, 1.0F);
        }
        Vector3f right = new Vector3f(up).cross(forward).normalize();
        Vector3f orthoUp = new Vector3f(forward).cross(right).normalize();

        Matrix4f m = new Matrix4f();
        m.set(
                right.x, right.y, right.z, 0.0F,
                orthoUp.x, orthoUp.y, orthoUp.z, 0.0F,
                forward.x, forward.y, forward.z, 0.0F,
                0.0F, 0.0F, 0.0F, 1.0F
        );
        return new Quaternionf().setFromUnnormalized(m);
    }

    /**
     * Renders the panel quad in 3D room space (used for AT_BLOCK mode before depth clear).
     */
    public void renderInWorld(Vector3f panelRoomPos, Vector3f hmdRoomPos, float widthMeters, float heightMeters, float alpha, boolean depthTest) {
        if (texture == 0 || alpha <= 0.01F || panelRoomPos == null || hmdRoomPos == null) return;
        Quaternionf rot = computeBillboardRotation(panelRoomPos, hmdRoomPos);
        drawTexturedQuad(panelRoomPos, rot, widthMeters, heightMeters, alpha, depthTest);
    }

    /**
     * Updates the smooth-follow pose once per frame (before left/right eye rendering)
     * so both eyes always render the exact same quad pose with zero inter-eye drift.
     */
    public void updateVisorPose(
            Vector3f hmdRoomPos,
            Quaternionf hmdRoomRot,
            float distance,
            float verticalOffset,
            boolean smoothFollow,
            float followSpeed,
            SmoothFollowState state
    ) {
        if (hmdRoomPos == null || hmdRoomRot == null || state == null) return;

        Vector3f targetOffset = hmdRoomRot.transform(new Vector3f(0.0F, verticalOffset, -distance), new Vector3f());
        Vector3f targetPos = new Vector3f(hmdRoomPos).add(targetOffset);
        Quaternionf targetRot = new Quaternionf(hmdRoomRot);

        if (smoothFollow) {
            float dt = state.stepDeltaSeconds();
            if (!state.initialized) {
                state.currentPos.set(targetPos);
                state.currentRot.set(targetRot);
                state.initialized = true;
            } else {
                float t = 1.0F - (float) Math.exp(-Math.max(0.5F, followSpeed) * dt);
                state.currentPos.lerp(targetPos, t);
                state.currentRot.slerp(targetRot, t);
            }
        } else {
            state.currentPos.set(targetPos);
            state.currentRot.set(targetRot);
            state.initialized = true;
        }
    }

    /**
     * Renders the panel quad as a Visor HUD in front of the player's eyes (after depth clear).
     * Both eyes read the frozen pose computed by {@link #updateVisorPose}.
     */
    public void renderOnVisor(
            Vector3f hmdRoomPos,
            Quaternionf hmdRoomRot,
            float distance,
            float verticalOffset,
            float widthMeters,
            float heightMeters,
            float alpha,
            boolean smoothFollow,
            float followSpeed,
            SmoothFollowState state
    ) {
        if (texture == 0 || alpha <= 0.01F || hmdRoomPos == null || hmdRoomRot == null) return;

        if (state != null && state.initialized) {
            drawTexturedQuad(state.currentPos, state.currentRot, widthMeters, heightMeters, alpha, false);
        } else {
            Vector3f targetOffset = hmdRoomRot.transform(new Vector3f(0.0F, verticalOffset, -distance), new Vector3f());
            Vector3f targetPos = new Vector3f(hmdRoomPos).add(targetOffset);
            drawTexturedQuad(targetPos, new Quaternionf(hmdRoomRot), widthMeters, heightMeters, alpha, false);
        }
    }

    private void drawTexturedQuad(Vector3f pos, Quaternionf rot, float widthMeters, float heightMeters, float alpha, boolean depthTest) {
        GLStateManager.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GLStateManager.glPushMatrix();
        try {
            GLStateManager.glDisable(GL11.GL_LIGHTING);
            GLStateManager.glDisable(GL11.GL_CULL_FACE);
            GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
            GLStateManager.glEnable(GL11.GL_BLEND);
            GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

            if (depthTest) {
                GLStateManager.glEnable(GL11.GL_DEPTH_TEST);
                GLStateManager.glDepthMask(false);
            } else {
                GLStateManager.glDisable(GL11.GL_DEPTH_TEST);
            }

            Matrix4f mat = new Matrix4f().translation(pos).rotate(rot);
            matrixBuf.clear();
            mat.get(matrixBuf);
            GLStateManager.glMultMatrix(matrixBuf);

            GLStateManager.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, alpha);

            float hw = widthMeters * 0.5F;
            float hh = heightMeters * 0.5F;

            Tessellator tess = Tessellator.instance;
            tess.startDrawingQuads();
            tess.addVertexWithUV(-hw, -hh, 0.0D, 0.0D, 0.0D);
            tess.addVertexWithUV(hw, -hh, 0.0D, 1.0D, 0.0D);
            tess.addVertexWithUV(hw, hh, 0.0D, 1.0D, 1.0D);
            tess.addVertexWithUV(-hw, hh, 0.0D, 0.0D, 1.0D);
            tess.draw();
        } finally {
            GLStateManager.glDepthMask(true);
            GLStateManager.glPopMatrix();
            GLStateManager.glPopAttrib();
        }
    }

    public void destroy() {
        if (fbo != 0) {
            GLStateManager.glDeleteFramebuffers(fbo);
            fbo = 0;
        }
        if (texture != 0) {
            GLStateManager.glDeleteTextures(texture);
            texture = 0;
        }
        if (depthRb != 0) {
            GLStateManager.glDeleteRenderbuffers(depthRb);
            depthRb = 0;
        }
    }
}
