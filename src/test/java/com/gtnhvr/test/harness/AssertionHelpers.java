package com.gtnhvr.test.harness;

import net.minecraft.util.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Assertions;

import java.nio.FloatBuffer;

/**
 * Precision-tolerant assertion utilities for 6-DoF vectors, quaternions, and matrices.
 */
public final class AssertionHelpers {

    public static final float DEFAULT_EPSILON = 1e-4f;
    public static final double DEFAULT_DOUBLE_EPSILON = 1e-4d;

    private AssertionHelpers() {}

    /**
     * Asserts that two JOML Vector3f instances are component-wise equal within epsilon.
     */
    public static void assertVectorEquals(Vector3f expected, Vector3f actual, float epsilon) {
        Assertions.assertNotNull(expected, "Expected vector must not be null");
        Assertions.assertNotNull(actual, "Actual vector must not be null");
        Assertions.assertEquals(expected.x(), actual.x(), epsilon,
                String.format("Vector X mismatch: expected %f, got %f", expected.x(), actual.x()));
        Assertions.assertEquals(expected.y(), actual.y(), epsilon,
                String.format("Vector Y mismatch: expected %f, got %f", expected.y(), actual.y()));
        Assertions.assertEquals(expected.z(), actual.z(), epsilon,
                String.format("Vector Z mismatch: expected %f, got %f", expected.z(), actual.z()));
    }

    public static void assertVectorEquals(Vector3f expected, Vector3f actual) {
        assertVectorEquals(expected, actual, DEFAULT_EPSILON);
    }

    /**
     * Asserts that two Minecraft Vec3 instances are component-wise equal within epsilon.
     */
    public static void assertVectorEquals(Vec3 expected, Vec3 actual, double epsilon) {
        Assertions.assertNotNull(expected, "Expected Vec3 must not be null");
        Assertions.assertNotNull(actual, "Actual Vec3 must not be null");
        Assertions.assertEquals(expected.xCoord, actual.xCoord, epsilon,
                String.format("Vec3 X mismatch: expected %f, got %f", expected.xCoord, actual.xCoord));
        Assertions.assertEquals(expected.yCoord, actual.yCoord, epsilon,
                String.format("Vec3 Y mismatch: expected %f, got %f", expected.yCoord, actual.yCoord));
        Assertions.assertEquals(expected.zCoord, actual.zCoord, epsilon,
                String.format("Vec3 Z mismatch: expected %f, got %f", expected.zCoord, actual.zCoord));
    }

    public static void assertVectorEquals(Vec3 expected, Vec3 actual) {
        assertVectorEquals(expected, actual, DEFAULT_DOUBLE_EPSILON);
    }

    /**
     * Asserts that two quaternions represent the same 3D orientation within epsilon.
     * In unit quaternion representation, q and -q represent the exact same rotation.
     */
    public static void assertQuaternionEquals(Quaternionf expected, Quaternionf actual, float epsilon) {
        Assertions.assertNotNull(expected, "Expected quaternion must not be null");
        Assertions.assertNotNull(actual, "Actual quaternion must not be null");
        float dot = Math.abs(expected.x() * actual.x() +
                             expected.y() * actual.y() +
                             expected.z() * actual.z() +
                             expected.w() * actual.w());
        Assertions.assertTrue(dot >= (1.0f - epsilon),
                String.format("Quaternion orientation mismatch: dot product was %f (expected >= %f)", dot, (1.0f - epsilon)));
    }

    public static void assertQuaternionEquals(Quaternionf expected, Quaternionf actual) {
        assertQuaternionEquals(expected, actual, DEFAULT_EPSILON);
    }

    /**
     * Asserts that two 4x4 matrices are element-wise equal within epsilon.
     */
    public static void assertMatrixEquals(Matrix4f expected, Matrix4f actual, float epsilon) {
        Assertions.assertNotNull(expected, "Expected matrix must not be null");
        Assertions.assertNotNull(actual, "Actual matrix must not be null");
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                float expVal = expected.get(row, col);
                float actVal = actual.get(row, col);
                Assertions.assertEquals(expVal, actVal, epsilon,
                        String.format("Matrix element [%d,%d] mismatch: expected %f, got %f", row, col, expVal, actVal));
            }
        }
    }

    public static void assertMatrixEquals(Matrix4f expected, Matrix4f actual) {
        assertMatrixEquals(expected, actual, DEFAULT_EPSILON);
    }

    /**
     * Asserts that two 16-element FloatBuffers are element-wise equal within epsilon.
     */
    public static void assertMatrixBufferEquals(FloatBuffer expected, FloatBuffer actual, float epsilon) {
        Assertions.assertNotNull(expected, "Expected buffer must not be null");
        Assertions.assertNotNull(actual, "Actual buffer must not be null");
        Assertions.assertEquals(expected.capacity(), actual.capacity(), "Buffer capacity mismatch");
        for (int i = 0; i < expected.capacity(); i++) {
            float expVal = expected.get(i);
            float actVal = actual.get(i);
            Assertions.assertEquals(expVal, actVal, epsilon,
                    String.format("Buffer index %d mismatch: expected %f, got %f", i, expVal, actVal));
        }
    }

    /**
     * Asserts that two 3D vectors are parallel (or anti-parallel if allowOpposite is true) within epsilon.
     */
    public static void assertParallel(Vector3f v1, Vector3f v2, boolean allowOpposite, float epsilon) {
        Vector3f n1 = new Vector3f(v1).normalize();
        Vector3f n2 = new Vector3f(v2).normalize();
        float dot = n1.dot(n2);
        if (allowOpposite) {
            Assertions.assertTrue(Math.abs(Math.abs(dot) - 1.0f) <= epsilon,
                    String.format("Vectors are not parallel: |dot| = %f (expected ~1.0)", Math.abs(dot)));
        } else {
            Assertions.assertTrue((dot >= (1.0f - epsilon)),
                    String.format("Vectors are not parallel in same direction: dot = %f (expected >= %f)", dot, (1.0f - epsilon)));
        }
    }

    public static void assertParallel(Vector3f v1, Vector3f v2, float epsilon) {
        assertParallel(v1, v2, false, epsilon);
    }

    public static void assertParallel(Vector3f v1, Vector3f v2) {
        assertParallel(v1, v2, false, DEFAULT_EPSILON);
    }

    /**
     * Asserts that two 3D vectors are orthogonal within epsilon (dot product ~ 0).
     */
    public static void assertOrthogonal(Vector3f v1, Vector3f v2, float epsilon) {
        Vector3f n1 = new Vector3f(v1).normalize();
        Vector3f n2 = new Vector3f(v2).normalize();
        float dot = n1.dot(n2);
        Assertions.assertTrue(Math.abs(dot) <= epsilon,
                String.format("Vectors are not orthogonal: dot = %f (expected ~0.0)", dot));
    }
}
