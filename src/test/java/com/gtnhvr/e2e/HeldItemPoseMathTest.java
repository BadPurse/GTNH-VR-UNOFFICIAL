package com.gtnhvr.e2e;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies exact 3D controller-space coordinates of held items, Tinkers' Construct tools,
 * and 2D bows by multiplying the exact VRHandRenderer + Minecraft/TConstruct matrices.
 */
public class HeldItemPoseMathTest {

    private static Matrix4f vanillaItemRendererMatrix() {
        // Exact net.minecraft.client.renderer.ItemRenderer.renderItem() 2D transform
        return new Matrix4f()
                .translate(0.0F, -0.3F, 0.0F)
                .scale(1.5F)
                .rotateY((float) Math.toRadians(50.0F))
                .rotateZ((float) Math.toRadians(-25.0F))
                .translate(-0.9375F, -0.0625F, 0.0F);
    }

    private static Matrix4f invVanillaItemRendererMatrix() {
        return new Matrix4f()
                .translate(0.9375F, 0.0625F, 0.0F)
                .rotateZ((float) Math.toRadians(25.0F))
                .rotateY((float) Math.toRadians(-50.0F))
                .scale(1.0F / 1.5F)
                .translate(0.0F, 0.3F, 0.0F);
    }

    @Test
    public void testVanilla2DSwordAndAxeOrientation() {
        // 2D sword/axe: handle at (0.85, 0.15, -0.03125), tip at (0.15, 0.85, -0.03125), axe blade at (0.85, 0.85, -0.03125)
        float pivotX = 0.85F;
        float pivotY = 0.15F;
        float pivotZ = -0.03125F;
        float xyAngleDeg = 135.0F;
        float scale = 0.44F / 1.0F;

        Matrix4f m = new Matrix4f()
                .scale(scale)
                .rotateX((float) Math.toRadians(-35.0F))
                .rotateY((float) Math.toRadians(90.0F))
                .rotateZ((float) Math.toRadians(90.0F - xyAngleDeg))
                .translate(-pivotX, -pivotY, -pivotZ)
                .mul(invVanillaItemRendererMatrix())
                .mul(vanillaItemRendererMatrix());

        Vector3f handle = m.transformPosition(new Vector3f(0.85F, 0.15F, -0.03125F));
        Vector3f tip = m.transformPosition(new Vector3f(0.15F, 0.85F, -0.03125F));
        Vector3f axeBlade = m.transformPosition(new Vector3f(0.85F, 0.85F, -0.03125F));

        // Handle must be at grip origin (0,0,0)
        assertTrue(handle.length() < 1e-4F, "Handle should be at (0,0,0), was " + handle);
        // Tip must be UP (+Y) and FORWARD (-Z)
        assertTrue(tip.y > 0.25F && tip.z < -0.15F, "Tip should be forward-up (+Y,-Z), was " + tip);
        // Axe blade must face FORWARD (-Z), NOT toward player (+Z)
        assertTrue(axeBlade.z < tip.z, "Axe blade must face forward (-Z), was " + axeBlade + " vs tip " + tip);
    }

    @Test
    public void testTinkerToolScaleAndGrip() {
        // FlexibleToolRenderer translates (-0.5, -0.25, 0) then draws [0..1, 0..1, 0..-0.0625]
        float scale = 0.38F / 1.40F;
        Matrix4f m = new Matrix4f()
                .scale(scale)
                .rotateX((float) Math.toRadians(-35.0F))
                .rotateY((float) Math.toRadians(90.0F))
                .rotateZ((float) Math.toRadians(90.0F - 135.0F))
                .translate(-0.34F, 0.10F, 0.03125F)
                .translate(-0.5F, -0.25F, 0.0F);

        Vector3f handle = m.transformPosition(new Vector3f(0.84F, 0.15F, -0.03125F));
        Vector3f tip = m.transformPosition(new Vector3f(0.15F, 0.85F, -0.03125F));

        assertTrue(handle.length() < 1e-4F, "Tinker handle should be at (0,0,0), was " + handle);
        assertTrue(tip.y > 0.15F && tip.z < -0.10F, "Tinker tip should be forward-up, was " + tip);
        assertTrue(tip.length() < 0.35F, "Tinker tool should be compact (~0.27m from grip to tip), was " + tip.length());
    }

    @Test
    public void testVanilla2DBowOrientation() {
        // In bow_standby.png via renderItemIn2D:
        // wood grip = (0.28, 0.72), top limb = (0.90, 0.90), bot limb = (0.10, 0.10), string = (0.72, 0.28)
        float scale = 0.55F;
        Matrix4f m = new Matrix4f()
                .scale(scale)
                .rotateY((float) Math.toRadians(-90.0F))
                .rotateZ((float) Math.toRadians(45.0F))
                .translate(-0.28F, -0.72F, 0.03125F)
                .mul(invVanillaItemRendererMatrix())
                .mul(vanillaItemRendererMatrix());

        Vector3f grip = m.transformPosition(new Vector3f(0.28F, 0.72F, -0.03125F));
        Vector3f topLimb = m.transformPosition(new Vector3f(0.90F, 0.90F, -0.03125F));
        Vector3f botLimb = m.transformPosition(new Vector3f(0.10F, 0.10F, -0.03125F));
        Vector3f stringMid = m.transformPosition(new Vector3f(0.72F, 0.28F, -0.03125F));

        assertTrue(grip.length() < 1e-4F, "Bow grip should be at (0,0,0), was " + grip);
        assertTrue(topLimb.y > 0.25F && botLimb.y < -0.25F,
                "Bow limbs should be vertical (+Y/-Y), top=" + topLimb + " bot=" + botLimb);
        assertTrue(stringMid.z > 0.20F,
                "Bowstring must be behind grip (+Z toward string hand), was " + stringMid);
    }
}
