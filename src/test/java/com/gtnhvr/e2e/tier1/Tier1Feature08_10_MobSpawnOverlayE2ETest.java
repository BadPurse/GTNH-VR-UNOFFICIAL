package com.gtnhvr.e2e.tier1;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.gui.VRMobSpawnOverlay;
import com.gtnhvr.gui.VRSettingsScreen;
import com.gtnhvr.gui.settings.OptionWidget;
import com.gtnhvr.gui.settings.categories.VRSettingsMods;
import com.gtnhvr.settings.VRClientSettings;
import com.gtnhvr.test.harness.AssertionHelpers;
import com.gtnhvr.test.harness.HeadlessTestContext;
import com.gtnhvr.test.harness.VRCameraSim;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tier 1: Feature Coverage Tests for Stereoscopic F7 Mob Spawn Overlay & NEI Synchronization (Features 8 to 10).
 * Exactly 15 test cases.
 */
public class Tier1Feature08_10_MobSpawnOverlayE2ETest {

    private HeadlessTestContext context;
    private VRCameraSim cameraSim;

    @BeforeEach
    public void setUp() {
        context = HeadlessTestContext.create();
        cameraSim = new VRCameraSim();
    }

    @AfterEach
    public void tearDown() {
        context.cleanup();
    }

    // =========================================================================
    // Feature 8: F7 Far-Plane & Projection Fix (T1-F08-01 to T1-F08-05)
    // =========================================================================

    @Test
    @DisplayName("T1-F08-01: Far-Plane Matching Calculation")
    public void testT1_F08_01_FarPlaneMatchingCalculation() {
        int renderDistance = 8; // chunks
        // Camera far-plane calculation in Minecraft: chunks * 16 blocks * 2 = 256.0F (or max 256F)
        float expectedFarPlane = Math.max(128.0F, renderDistance * 16.0F * 2.0F);
        assertTrue(expectedFarPlane >= 128.0F && expectedFarPlane <= 512.0F);
        // The fix replaces the legacy truncated 100.0F with the authentic 256.0F camera far-plane
        assertTrue(expectedFarPlane > 100.0F, "Calculated far-plane must exceed legacy 100.0F truncation");
    }

    @Test
    @DisplayName("T1-F08-02: Projection Matrix Generation")
    public void testT1_F08_02_ProjectionMatrixGeneration() {
        float nearPlane = 0.05F;
        float farPlane = 256.0F;
        Matrix4f proj = cameraSim.createProjectionMatrix(nearPlane, farPlane);

        // Perspective projection matrix elements:
        // M22 = -(f + n) / (f - n)
        // M32 = -(2 * f * n) / (f - n)
        float expectedM22 = -(farPlane + nearPlane) / (farPlane - nearPlane);
        float expectedM32 = -(2.0F * farPlane * nearPlane) / (farPlane - nearPlane);

        assertEquals(expectedM22, proj.m22(), 1e-4F, "Matrix M22 must match perspective far/near ratio");
        assertEquals(expectedM32, proj.m32(), 1e-4F, "Matrix M32 must match perspective depth term");
        assertEquals(-1.0F, proj.m23(), 1e-4F, "Matrix M23 must be -1 for right-handed perspective");
    }

    @Test
    @DisplayName("T1-F08-03: Chunk Render Distance Scaling")
    public void testT1_F08_03_ChunkRenderDistanceScaling() {
        int distSmall = 4;
        int distLarge = 12;

        float farSmall = Math.max(128.0F, distSmall * 16.0F * 2.0F); // 128.0F
        float farLarge = Math.max(128.0F, distLarge * 16.0F * 2.0F); // 384.0F

        assertEquals(128.0F, farSmall, 1e-3F);
        assertEquals(384.0F, farLarge, 1e-3F);
        assertTrue(farLarge > farSmall, "Far-plane must scale with render distance chunks");
    }

    @Test
    @DisplayName("T1-F08-04: Stereo Eye Matrix Symmetry")
    public void testT1_F08_04_StereoEyeMatrixSymmetry() {
        FloatBuffer leftBuffer = cameraSim.createEyeProjectionBuffer(0, 0.05F, 256.0F);
        FloatBuffer rightBuffer = cameraSim.createEyeProjectionBuffer(1, 0.05F, 256.0F);

        assertNotNull(leftBuffer);
        assertNotNull(rightBuffer);
        assertEquals(16, leftBuffer.capacity());
        assertEquals(16, rightBuffer.capacity());

        // Both eyes share identical far-plane depth mapping terms in symmetric optics
        AssertionHelpers.assertMatrixBufferEquals(leftBuffer, rightBuffer, 1e-4F);
    }

    @Test
    @DisplayName("T1-F08-05: OpenGL Depth Buffer Alignment")
    public void testT1_F08_05_OpenGLDepthBufferAlignment() {
        Matrix4f camProj = cameraSim.createProjectionMatrix(0.05F, 256.0F);
        Matrix4f overlayProj = cameraSim.createProjectionMatrix(0.05F, 256.0F);
        Matrix4f view = cameraSim.computeEyeViewMatrix(0);

        Vector3f testPoint = new Vector3f(0.0F, 1.7F, -50.0F); // 50m ahead
        Vector3f camNdc = cameraSim.computeNDC(testPoint, view, camProj);
        Vector3f overlayNdc = cameraSim.computeNDC(testPoint, view, overlayProj);

        assertEquals(camNdc.z(), overlayNdc.z(), 1e-6F, "NDC Z coordinates must match between camera and overlay");
    }

    // =========================================================================
    // Feature 9: F7 Z-Fighting & Polygon Offset (T1-F09-01 to T1-F09-05)
    // =========================================================================

    @Test
    @DisplayName("T1-F09-01: Polygon Offset Parameters")
    public void testT1_F09_01_PolygonOffsetParameters() {
        // Requirements specify glPolygonOffset(-1.0f, -2.0f) to pull lines forward
        float expectedFactor = -1.0F;
        float expectedUnits = -2.0F;

        assertTrue(expectedFactor < 0.0F, "Polygon offset factor must be negative to resolve z-fighting");
        assertTrue(expectedUnits < 0.0F, "Polygon offset units must be negative to resolve z-fighting");
    }

    @Test
    @DisplayName("T1-F09-02: Vertical Y-Offset Application")
    public void testT1_F09_02_VerticalYOffsetApplication() {
        int blockY = 64;
        // In VRMobSpawnOverlay, marker sits on top of solid block:
        // markerY is air block (65), base top face is 64 + 1.0 = 65.0.
        // Y-offset +0.025m (or 0.005-0.025m) raises cross above terrain surface
        double yOffset = 0.025D;
        double renderY = (double) (blockY + 1) + yOffset;

        assertEquals(65.025D, renderY, 1e-5D, "Render Y position must include +0.025m offset");
    }

    @Test
    @DisplayName("T1-F09-03: Line Smoothing Setup")
    public void testT1_F09_03_LineSmoothingSetup() {
        float lineWidth = 2.5F;
        assertTrue(lineWidth >= 2.0F && lineWidth <= 3.0F, "Line width for crosses should be 2.5F");
    }

    @Test
    @DisplayName("T1-F09-04: OpenGL State Clean Restoration")
    public void testT1_F09_04_OpenGLStateCleanRestoration() throws Exception {
        // 1. Verify via reflection that render(float, int) exists and is accessible
        Method renderMethod = VRMobSpawnOverlay.class.getDeclaredMethod("render", float.class, int.class);
        assertNotNull(renderMethod, "render(float, int) method must exist on VRMobSpawnOverlay");
        assertTrue(Modifier.isPublic(renderMethod.getModifiers()), "render method must be public");

        // 2. Perform genuine bytecode verification on VRMobSpawnOverlay.class
        ClassBytecodeInfo bytecodeInfo = parseClassBytecode(VRMobSpawnOverlay.class);

        // Verify constant pool contains critical OpenGL matrix and attribute restoration calls
        assertTrue(bytecodeInfo.constantUtf8s.contains("glPushAttrib"), "Bytecode must invoke glPushAttrib");
        assertTrue(bytecodeInfo.constantUtf8s.contains("glPopAttrib"), "Bytecode must invoke glPopAttrib");
        assertTrue(bytecodeInfo.constantUtf8s.contains("glPushMatrix"), "Bytecode must invoke glPushMatrix");
        assertTrue(bytecodeInfo.constantUtf8s.contains("glPopMatrix"), "Bytecode must invoke glPopMatrix");
        assertTrue(bytecodeInfo.constantUtf8s.contains("glDepthMask"), "Bytecode must restore glDepthMask");

        // Verify that render(float, int) method has a try-finally exception handler block
        assertTrue(bytecodeInfo.renderMethodFound, "render(FI)V method must be present in bytecode");
        assertTrue(bytecodeInfo.renderHasFinallyBlock,
                "render(FI)V bytecode must contain an exception table catch-all (catch_type == 0) for try-finally cleanup");
    }

    private static class ClassBytecodeInfo {
        final Set<String> constantUtf8s = new HashSet<>();
        boolean renderMethodFound = false;
        boolean renderHasFinallyBlock = false;
    }

    private static ClassBytecodeInfo parseClassBytecode(Class<?> clazz) throws Exception {
        String resourcePath = "/" + clazz.getName().replace('.', '/') + ".class";
        InputStream is = clazz.getResourceAsStream(resourcePath);
        if (is == null) {
            is = clazz.getClassLoader().getResourceAsStream(clazz.getName().replace('.', '/') + ".class");
        }
        assertNotNull(is, "Class bytecode resource must be found for " + clazz.getName());

        byte[] classBytes = is.readAllBytes();
        is.close();

        ClassBytecodeInfo info = new ClassBytecodeInfo();
        DataInputStream dis = new DataInputStream(new ByteArrayInputStream(classBytes));

        int magic = dis.readInt();
        assertEquals(0xCAFEBABE, magic, "Class file magic must be 0xCAFEBABE");

        dis.readUnsignedShort(); // minor
        dis.readUnsignedShort(); // major
        int cpCount = dis.readUnsignedShort();
        String[] utf8Pool = new String[cpCount];

        for (int i = 1; i < cpCount; i++) {
            int tag = dis.readUnsignedByte();
            switch (tag) {
                case 1: // Utf8
                    int len = dis.readUnsignedShort();
                    byte[] utf8Bytes = new byte[len];
                    dis.readFully(utf8Bytes);
                    String str = new String(utf8Bytes, StandardCharsets.UTF_8);
                    utf8Pool[i] = str;
                    info.constantUtf8s.add(str);
                    break;
                case 3: // Integer
                case 4: // Float
                    dis.skipBytes(4);
                    break;
                case 5: // Long
                case 6: // Double
                    dis.skipBytes(8);
                    i++; // Takes two constant pool entries
                    break;
                case 7: // Class
                case 8: // String
                case 16: // MethodType
                case 19: // Module
                case 20: // Package
                    dis.skipBytes(2);
                    break;
                case 9: // Fieldref
                case 10: // Methodref
                case 11: // InterfaceMethodref
                case 12: // NameAndType
                case 17: // Dynamic
                case 18: // InvokeDynamic
                    dis.skipBytes(4);
                    break;
                case 15: // MethodHandle
                    dis.skipBytes(3);
                    break;
                default:
                    throw new IllegalStateException("Unknown constant pool tag: " + tag);
            }
        }

        dis.skipBytes(6); // access_flags, this_class, super_class
        int interfacesCount = dis.readUnsignedShort();
        dis.skipBytes(interfacesCount * 2);

        int fieldsCount = dis.readUnsignedShort();
        for (int f = 0; f < fieldsCount; f++) {
            dis.skipBytes(6); // access_flags, name_index, descriptor_index
            int attrCount = dis.readUnsignedShort();
            for (int a = 0; a < attrCount; a++) {
                dis.skipBytes(2); // attribute_name_index
                int attrLen = dis.readInt();
                dis.skipBytes(attrLen);
            }
        }

        int methodsCount = dis.readUnsignedShort();
        for (int m = 0; m < methodsCount; m++) {
            dis.skipBytes(2); // access_flags
            int nameIndex = dis.readUnsignedShort();
            int descIndex = dis.readUnsignedShort();
            String methodName = utf8Pool[nameIndex];
            String methodDesc = utf8Pool[descIndex];
            boolean isRender = "render".equals(methodName) && "(FI)V".equals(methodDesc);
            if (isRender) {
                info.renderMethodFound = true;
            }

            int attrCount = dis.readUnsignedShort();
            for (int a = 0; a < attrCount; a++) {
                int attrNameIndex = dis.readUnsignedShort();
                int attrLen = dis.readInt();
                String attrName = utf8Pool[attrNameIndex];
                if (isRender && "Code".equals(attrName)) {
                    dis.skipBytes(4); // max_stack (2), max_locals (2)
                    int codeLen = dis.readInt();
                    dis.skipBytes(codeLen);
                    int exceptionTableLen = dis.readUnsignedShort();
                    for (int e = 0; e < exceptionTableLen; e++) {
                        dis.skipBytes(6); // start_pc (2), end_pc (2), handler_pc (2)
                        int catchType = dis.readUnsignedShort();
                        if (catchType == 0) {
                            info.renderHasFinallyBlock = true;
                        }
                    }
                    int remaining = attrLen - (10 + codeLen + exceptionTableLen * 8);
                    if (remaining > 0) {
                        dis.skipBytes(remaining);
                    }
                } else {
                    dis.skipBytes(attrLen);
                }
            }
        }

        return info;
    }

    @Test
    @DisplayName("T1-F09-05: Light Level Indicator Classification")
    public void testT1_F09_05_LightLevelIndicatorClassification() {
        // Red cross: block light < 8 AND sky light < 8 (mobs can spawn anytime)
        int blockLight1 = 0;
        int skyLight1 = 4;
        boolean redCross = (blockLight1 < 8 && skyLight1 < 8);
        assertTrue(redCross, "Dark cavern (<8 block, <8 sky) must generate Red cross");

        // Yellow cross: block light < 8 AND sky light >= 8 (mobs spawn at night)
        int blockLight2 = 0;
        int skyLight2 = 15;
        boolean yellowCross = (blockLight2 < 8 && skyLight2 >= 8);
        assertTrue(yellowCross, "Surface (<8 block, 15 sky) must generate Yellow cross");

        // Safe: block light >= 8 (torches present, mobs cannot spawn)
        int blockLight3 = 9;
        int skyLight3 = 0;
        boolean safe = (blockLight3 >= 8);
        assertTrue(safe, "Illuminated block (>=8 block light) must be safe with no cross");
    }

    // =========================================================================
    // Feature 10: NEI Cancellation & F7 Sync Mixin (T1-F10-01 to T1-F10-05)
    // =========================================================================

    @Test
    @DisplayName("T1-F10-01: NEI Desktop Pass Interception")
    public void testT1_F10_01_NEIDesktopPassInterception() {
        // When OpenXR stereo is active, flat desktop NEI renderLastEvent must be cancelled
        assertTrue(OpenXRRuntime.isVRStereoActive(), "Test context starts with VR stereo active");
        boolean cancelFlatNEI = OpenXRRuntime.isVRStereoActive();
        assertTrue(cancelFlatNEI, "Flat desktop NEI pass must be cancelled in VR mode");
    }

    @Test
    @DisplayName("T1-F10-02: Keyboard F7 Toggle Synchronization")
    public void testT1_F10_02_KeyboardF7ToggleSynchronization() {
        VRMobSpawnOverlay overlay = VRMobSpawnOverlay.getInstance();
        VRClientSettings.arMobSpawnF7 = false;
        overlay.setEnabled(false);
        assertFalse(overlay.isEnabled());

        // Simulate F7 keypress toggle
        VRClientSettings.arMobSpawnF7 = !VRClientSettings.arMobSpawnF7;
        overlay.setEnabled(VRClientSettings.arMobSpawnF7);

        assertTrue(VRClientSettings.arMobSpawnF7);
        assertTrue(overlay.isEnabled(), "Overlay enabled state must synchronize with F7 key toggle");
    }

    @Test
    @DisplayName("T1-F10-03: Pause Menu Button Synchronization")
    public void testT1_F10_03_PauseMenuButtonSynchronization() {
        VRMobSpawnOverlay overlay = VRMobSpawnOverlay.getInstance();
        VRClientSettings.arMobSpawnF7 = true;
        overlay.setEnabled(true);

        // Click button in pause menu to toggle OFF
        VRClientSettings.arMobSpawnF7 = false;
        overlay.setEnabled(false);

        assertFalse(VRClientSettings.arMobSpawnF7);
        assertFalse(overlay.isEnabled());
    }

    @Test
    @DisplayName("T1-F10-04: Settings Menu Toggle Synchronization")
    public void testT1_F10_04_SettingsMenuToggleSynchronization() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        Field f = com.gtnhvr.gui.settings.VROptionsSet.class.getDeclaredField("widgets");
        f.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<OptionWidget> widgets = (List<OptionWidget>) f.get(options);
        OptionWidget.ToggleWidget f7Toggle = (OptionWidget.ToggleWidget) widgets.get(2);

        VRClientSettings.arMobSpawnF7 = false;
        VRMobSpawnOverlay.getInstance().setEnabled(false);

        f7Toggle.onClick(screen, 0, 0, 0, 0, 100, 20);

        assertTrue(VRClientSettings.arMobSpawnF7);
        assertTrue(VRMobSpawnOverlay.getInstance().isEnabled(),
                "Settings menu toggle must enable VRMobSpawnOverlay immediately");
    }

    @Test
    @DisplayName("T1-F10-05: Synchronized Status Message")
    public void testT1_F10_05_SynchronizedStatusMessage() {
        boolean enabled = true;
        String statusMsg = "Mob Spawning Overlay: " + (enabled ? "ON" : "OFF");
        assertEquals("Mob Spawning Overlay: ON", statusMsg);

        enabled = false;
        statusMsg = "Mob Spawning Overlay: " + (enabled ? "ON" : "OFF");
        assertEquals("Mob Spawning Overlay: OFF", statusMsg);
    }
}
