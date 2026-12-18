package com.gtnhvr.e2e.tier1;

import com.gtnhvr.HeadPoseController;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.gui.ar.ArTriggerSource;
import com.gtnhvr.gui.ar.VRTargetInspector;
import com.gtnhvr.settings.VRClientSettings;
import com.gtnhvr.test.harness.AssertionHelpers;
import com.gtnhvr.test.harness.HeadlessTestContext;
import com.gtnhvr.test.harness.MockTileEntityFactory;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tier 1: Feature Coverage Tests for Unified 6-DoF Target Inspector (Feature 7).
 * Exactly 5 test cases.
 */
public class Tier1Feature07_TargetInspectorE2ETest {

    private HeadlessTestContext context;

    @BeforeEach
    public void setUp() {
        context = HeadlessTestContext.create();
    }

    @AfterEach
    public void tearDown() {
        context.cleanup();
    }

    @Test
    @DisplayName("T1-F07-01: World Block Raycast Hit")
    public void testT1_F07_01_WorldBlockRaycastHit() {
        VRClientSettings.arTriggerSource = ArTriggerSource.GAZE_ONLY;
        context.setHeadPose(0.0f, 2.0f, 0.0f, new Quaternionf());

        MovingObjectPosition blockHit = new MovingObjectPosition(0, 2, -4, 2, Vec3.createVectorHelper(0.5, 2.5, -4.0));
        context.setForcedRayHit(blockHit);

        VRTargetInspector.TargetHit hit = VRTargetInspector.inspect(context.getMinecraft(), 0.0f);

        assertNotNull(hit, "Hit result must not be null when aiming at block");
        assertTrue(hit.hasTarget(), "Hit must indicate target found");
        assertEquals(VRTargetInspector.TargetType.BLOCK, hit.type, "Target type must be BLOCK");
        assertEquals(0, hit.blockX);
        assertEquals(2, hit.blockY);
        assertEquals(-4, hit.blockZ);
        assertNull(hit.tileEntity, "Non-tile block must have null tileEntity");
    }

    @Test
    @DisplayName("T1-F07-02: Tile Entity Raycast Hit")
    public void testT1_F07_02_TileEntityRaycastHit() {
        VRClientSettings.arTriggerSource = ArTriggerSource.GAZE_ONLY;
        context.setHeadPose(0.0f, 2.0f, 0.0f, new Quaternionf());

        MockTileEntityFactory.MockInventoryTile chest = MockTileEntityFactory.createChest(27, "TestChest");
        chest.xCoord = 0;
        chest.yCoord = 2;
        chest.zCoord = -3;
        context.setTileEntity(0, 2, -3, chest);

        MovingObjectPosition tileHit = new MovingObjectPosition(0, 2, -3, 2, Vec3.createVectorHelper(0.5, 2.5, -3.0));
        context.setForcedRayHit(tileHit);

        VRTargetInspector.TargetHit hit = VRTargetInspector.inspect(context.getMinecraft(), 0.0f);

        assertNotNull(hit, "Hit result must not be null when aiming at tile entity");
        assertTrue(hit.isTileEntity(), "Hit must be a TILE_ENTITY");
        assertEquals(VRTargetInspector.TargetType.TILE_ENTITY, hit.type);
        assertSame(chest, hit.tileEntity, "Resolved tileEntity must match world tile entity");
    }

    @Test
    @DisplayName("T1-F07-03: Entity Raycast Intercept")
    public void testT1_F07_03_EntityRaycastIntercept() throws Exception {
        VRClientSettings.arTriggerSource = ArTriggerSource.CONTROLLER_ONLY;
        VRClientSettings.leftHanded = false;

        context.setControllerPose(false, true, new Vector3f(0.0f, 1.2f, 0.0f), new Quaternionf());

        // Allocate mock cow with Unsafe
        java.lang.reflect.Field theUnsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        theUnsafe.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) theUnsafe.get(null);
        EntityCow cow = (EntityCow) unsafe.allocateInstance(EntityCow.class);

        HeadlessTestContext.setInstanceField(cow, "boundingBox", AxisAlignedBB.getBoundingBox(-0.5, 0.5, -3.5, 0.5, 1.5, -2.5));
        context.addEntity(cow);

        MovingObjectPosition entityHit = new MovingObjectPosition(cow);
        entityHit.hitVec = Vec3.createVectorHelper(0.0, 1.2, -2.5);
        context.setForcedRayHit(entityHit);

        VRTargetInspector.TargetHit hit = VRTargetInspector.inspect(context.getMinecraft(), 0.0f);

        assertNotNull(hit, "Hit result must not be null when intersecting entity");
        assertTrue(hit.isEntity(), "Hit must be an ENTITY");
        assertEquals(VRTargetInspector.TargetType.ENTITY, hit.type);
        assertSame(cow, hit.entity, "Resolved entity must match intercepted entity");
    }

    @Test
    @DisplayName("T1-F07-04: 6-DoF Gaze Vector Direction")
    public void testT1_F07_04_6DoFGazeVectorDirection() {
        Quaternionf orientation = new Quaternionf()
                .rotateY((float) Math.toRadians(45.0))
                .rotateX((float) Math.toRadians(30.0));

        context.setHeadPose(0.0f, 1.7f, 0.0f, orientation);

        Vector3f gazeDir = HeadPoseController.getWorldGazeDirection();
        assertNotNull(gazeDir, "Gaze direction must not be null");
        assertEquals(1.0f, gazeDir.length(), 1e-4f, "Gaze direction must be a normalized unit vector");

        Vector3f fwd = orientation.transform(new Vector3f(0.0f, 0.0f, -1.0f), new Vector3f());
        float baseYawRad = (float) Math.toRadians(HeadPoseController.getBaseYaw());
        float cos = (float) Math.cos(baseYawRad);
        float sin = (float) Math.sin(baseYawRad);
        Vector3f expected = new Vector3f(-fwd.x * cos + fwd.z * sin, fwd.y, -fwd.x * sin - fwd.z * cos).normalize();
        AssertionHelpers.assertVectorEquals(expected, gazeDir, 1e-3f);
    }

    @Test
    @DisplayName("T1-F07-05: 6-DoF Controller Vector Direction")
    public void testT1_F07_05_6DoFControllerVectorDirection() {
        VRClientSettings.leftHanded = false;

        Vector3f pos = new Vector3f(0.2f, 1.2f, 0.3f);
        Quaternionf rot = new Quaternionf().rotateX((float) Math.toRadians(-15.0));

        context.setControllerPose(false, true, pos, rot);

        VRControllerHandler handler = VRControllerHandler.getInstance();
        assertTrue(handler.isRightHandTracked());

        Vector3f worldDir = handler.getRightHandWorldDir();
        assertNotNull(worldDir);
        assertEquals(1.0f, worldDir.length(), 1e-3f, "Controller direction must be normalized");

        Vector3f fwd = rot.transform(new Vector3f(0.0f, 0.0f, -1.0f), new Vector3f());
        float baseYawRad = (float) Math.toRadians(HeadPoseController.getBaseYaw());
        float cos = (float) Math.cos(baseYawRad);
        float sin = (float) Math.sin(baseYawRad);
        Vector3f expectedDir = new Vector3f(-fwd.x * cos + fwd.z * sin, fwd.y, -fwd.x * sin - fwd.z * cos).normalize();
        AssertionHelpers.assertVectorEquals(expectedDir, worldDir, 1e-3f);
    }
}
