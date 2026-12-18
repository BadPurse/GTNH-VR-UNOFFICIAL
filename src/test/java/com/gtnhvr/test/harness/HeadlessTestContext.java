package com.gtnhvr.test.harness;

import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.settings.VRClientSettings;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.EnumSkyBlock;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.openxr.XrPosef;

import java.lang.reflect.Field;
import java.util.*;

/**
 * Headless test harness providing synthetic in-memory Minecraft, World, OpenXR, and VR tracking context.
 * Enables 100% deterministic, offline execution under JDK 25 without requiring OpenXR hardware or Mockito agents.
 */
public class HeadlessTestContext {

    private final Minecraft mockMinecraft;
    private final TestWorldDouble mockWorld;
    private final TestPlayerDouble mockPlayer;
    private final GameSettings mockSettings;

    private final Map<String, TileEntity> tileEntities = new HashMap<>();
    private final Map<String, Block> blocks = new HashMap<>();
    private final Map<String, int[]> lightLevels = new HashMap<>(); // key -> [blockLight, skyLight]
    private final List<Entity> entities = new ArrayList<>();
    private MovingObjectPosition forcedRayHit = null;

    private XrPosef currentHeadPose;

    private static final sun.misc.Unsafe UNSAFE;
    static {
        try {
            Field theUnsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            UNSAFE = (sun.misc.Unsafe) theUnsafe.get(null);
        } catch (Exception e) {
            throw new RuntimeException("Failed to access sun.misc.Unsafe", e);
        }
    }

    public static class TestWorldDouble extends WorldClient {
        private HeadlessTestContext context;

        public TestWorldDouble() {
            super(null, null, 0, null, null);
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return context.tileEntities.get(coordKey(x, y, z));
        }

        @Override
        public Block getBlock(int x, int y, int z) {
            Block b = context.blocks.get(coordKey(x, y, z));
            if (b != null) return b;
            return context.tileEntities.containsKey(coordKey(x, y, z)) ? Blocks.stone : Blocks.air;
        }

        @Override
        public int getSavedLightValue(EnumSkyBlock type, int x, int y, int z) {
            int[] lights = context.lightLevels.get(coordKey(x, y, z));
            if (lights == null) return 0;
            return (type == EnumSkyBlock.Block) ? lights[0] : lights[1];
        }

        @Override
        public MovingObjectPosition func_147447_a(Vec3 start, Vec3 end, boolean b1, boolean b2, boolean b3) {
            if (context.forcedRayHit != null) {
                return context.forcedRayHit;
            }

            MovingObjectPosition closestHit = null;
            double closestDistSq = Double.MAX_VALUE;

            for (Map.Entry<String, TileEntity> entry : context.tileEntities.entrySet()) {
                String[] parts = entry.getKey().split(":");
                int bx = Integer.parseInt(parts[0]);
                int by = Integer.parseInt(parts[1]);
                int bz = Integer.parseInt(parts[2]);

                AxisAlignedBB aabb = AxisAlignedBB.getBoundingBox(bx, by, bz, bx + 1.0D, by + 1.0D, bz + 1.0D);
                MovingObjectPosition hit = aabb.calculateIntercept(start, end);
                if (hit != null) {
                    hit.blockX = bx;
                    hit.blockY = by;
                    hit.blockZ = bz;
                    double dSq = start.squareDistanceTo(hit.hitVec);
                    if (dSq < closestDistSq) {
                        closestDistSq = dSq;
                        closestHit = hit;
                    }
                }
            }

            return closestHit;
        }

        @Override
        public List getEntitiesWithinAABBExcludingEntity(Entity entity, AxisAlignedBB aabb) {
            List<Entity> result = new ArrayList<>();
            for (Entity e : context.entities) {
                if (e != entity && e.boundingBox != null && e.boundingBox.intersectsWith(aabb)) {
                    result.add(e);
                }
            }
            return result;
        }
    }

    public static class TestPlayerDouble extends EntityClientPlayerMP {
        public TestPlayerDouble() {
            super(null, null, null, null, null);
        }
    }

    public HeadlessTestContext() {
        try {
            this.mockMinecraft = (Minecraft) UNSAFE.allocateInstance(Minecraft.class);
            this.mockWorld = (TestWorldDouble) UNSAFE.allocateInstance(TestWorldDouble.class);
            this.mockWorld.context = this;

            this.mockPlayer = (TestPlayerDouble) UNSAFE.allocateInstance(TestPlayerDouble.class);
            this.mockSettings = (GameSettings) UNSAFE.allocateInstance(GameSettings.class);
        } catch (Exception e) {
            throw new RuntimeException("Failed to allocate headless Minecraft instances", e);
        }

        this.mockMinecraft.theWorld = this.mockWorld;
        this.mockMinecraft.thePlayer = this.mockPlayer;
        this.mockMinecraft.gameSettings = this.mockSettings;

        this.mockPlayer.posX = 0.0D;
        this.mockPlayer.posY = 64.0D;
        this.mockPlayer.posZ = 0.0D;
        this.mockPlayer.rotationYaw = 0.0F;
        this.mockPlayer.rotationPitch = 0.0F;
        this.mockSettings.renderDistanceChunks = 8;
        this.mockSettings.keyBindSneak = new net.minecraft.client.settings.KeyBinding("key.sneak", 42, "key.categories.movement");
        this.mockSettings.keyBindForward = new net.minecraft.client.settings.KeyBinding("key.forward", 17, "key.categories.movement");
        this.mockSettings.keyBindBack = new net.minecraft.client.settings.KeyBinding("key.back", 31, "key.categories.movement");
        this.mockSettings.keyBindLeft = new net.minecraft.client.settings.KeyBinding("key.left", 30, "key.categories.movement");
        this.mockSettings.keyBindRight = new net.minecraft.client.settings.KeyBinding("key.right", 32, "key.categories.movement");
        this.mockSettings.keyBindJump = new net.minecraft.client.settings.KeyBinding("key.jump", 57, "key.categories.movement");
    }

    public static HeadlessTestContext create() {
        HeadlessTestContext ctx = new HeadlessTestContext();
        ctx.init();
        return ctx;
    }

    public void init() {
        setStaticField(Minecraft.class, "theMinecraft", mockMinecraft);
        setStaticField(OpenXRRuntime.class, "sessionRunning", true);
        setStaticField(OpenXRRuntime.class, "vrStereoActive", true);

        try {
            currentHeadPose = XrPosef.create();
            currentHeadPose.position$().set(0.0f, 1.7f, 0.0f);
            currentHeadPose.orientation().set(0.0f, 0.0f, 0.0f, 1.0f);
            setStaticField(OpenXRRuntime.class, "headPose", currentHeadPose);
        } catch (Throwable ignored) {
            // Native LWJGL binaries not available in headless test environment
        }

        try {
            Class<?> i18nClass = Class.forName("net.minecraft.client.resources.I18n");
            Class<?> localeClass = Class.forName("net.minecraft.client.resources.Locale");
            java.lang.reflect.Constructor<?> ctor = localeClass.getDeclaredConstructor();
            ctor.setAccessible(true);
            Object localeInstance = ctor.newInstance();
            setStaticField(i18nClass, "i18nLocale", localeInstance);
        } catch (Throwable ignored) {
            // I18n not initialized
        }

        try {
            Class<?> fmlClass = Class.forName("cpw.mods.fml.relauncher.FMLInjectionData");
            setStaticField(fmlClass, "minecraftHome", new java.io.File("."));
        } catch (Throwable ignored) {
            // FMLInjectionData fallback
        }

        try {
            Class<?> loaderClass = Class.forName("cpw.mods.fml.common.Loader");
            Field instanceField = loaderClass.getDeclaredField("instance");
            instanceField.setAccessible(true);
            if (instanceField.get(null) == null) {
                Object mockLoader = UNSAFE.allocateInstance(loaderClass);
                try {
                    instanceField.set(null, mockLoader);
                } catch (Exception ex) {
                    Object base = UNSAFE.staticFieldBase(instanceField);
                    long offset = UNSAFE.staticFieldOffset(instanceField);
                    UNSAFE.putObject(base, offset, mockLoader);
                }
            }
        } catch (Throwable ignored) {
            // Loader fallback
        }

        try {
            if (Blocks.water == null) {
                Block dummyWater = (Block) UNSAFE.allocateInstance(Block.class);
                setInstanceField(dummyWater, "unlocalizedName", "water");
                setStaticField(Blocks.class, "water", dummyWater);
            }
            if (Blocks.lava == null) {
                Block dummyLava = (Block) UNSAFE.allocateInstance(Block.class);
                setInstanceField(dummyLava, "unlocalizedName", "lava");
                setStaticField(Blocks.class, "lava", dummyLava);
            }
        } catch (Throwable ignored) {
            // Vanilla fluid blocks
        }

        VRClientSettings.loadDefaults();
    }

    public void setTileEntity(int x, int y, int z, TileEntity te) {
        tileEntities.put(coordKey(x, y, z), te);
    }

    public void setBlock(int x, int y, int z, Block block) {
        blocks.put(coordKey(x, y, z), block);
    }

    public void setLightLevels(int x, int y, int z, int blockLight, int skyLight) {
        lightLevels.put(coordKey(x, y, z), new int[]{blockLight, skyLight});
    }

    public int[] getLightLevels(int x, int y, int z) {
        return lightLevels.getOrDefault(coordKey(x, y, z), new int[]{0, 0});
    }

    public void addEntity(Entity entity) {
        entities.add(entity);
    }

    public void setForcedRayHit(MovingObjectPosition hit) {
        this.forcedRayHit = hit;
    }

    private static String coordKey(int x, int y, int z) {
        return x + ":" + y + ":" + z;
    }

    public void setHeadPose(float px, float py, float pz, Quaternionf orientation) {
        if (currentHeadPose == null) {
            currentHeadPose = XrPosef.create();
        }
        currentHeadPose.position$().set(px, py, pz);
        currentHeadPose.orientation().set(orientation.x(), orientation.y(), orientation.z(), orientation.w());
        setStaticField(OpenXRRuntime.class, "headPose", currentHeadPose);
    }

    public void setControllerPose(boolean leftHand, boolean tracked, Vector3f pos, Quaternionf rot) {
        VRControllerHandler handler = VRControllerHandler.getInstance();
        setInstanceField(handler, leftHand ? "leftHandTracked" : "rightHandTracked", tracked);

        Vector3f handPos = (Vector3f) getInstanceField(handler, leftHand ? "leftHandPos" : "rightHandPos");
        if (handPos != null && pos != null) {
            handPos.set(pos);
        }

        Quaternionf handRot = (Quaternionf) getInstanceField(handler, leftHand ? "leftHandRot" : "rightHandRot");
        if (handRot != null && rot != null) {
            handRot.set(rot);
        }
    }

    public Minecraft getMinecraft() {
        return mockMinecraft;
    }

    public TestWorldDouble getWorld() {
        return mockWorld;
    }

    public TestPlayerDouble getPlayer() {
        return mockPlayer;
    }

    public void cleanup() {
        tileEntities.clear();
        blocks.clear();
        lightLevels.clear();
        entities.clear();
        forcedRayHit = null;
        setStaticField(Minecraft.class, "theMinecraft", null);
        setStaticField(OpenXRRuntime.class, "sessionRunning", false);
        setStaticField(OpenXRRuntime.class, "vrStereoActive", false);
        setStaticField(OpenXRRuntime.class, "headPose", null);
        VRClientSettings.loadDefaults();
    }

    public static void setStaticField(Class<?> clazz, String fieldName, Object value) {
        try {
            Field field = clazz.getDeclaredField(fieldName);
            field.setAccessible(true);
            try {
                field.set(null, value);
            } catch (Exception ex) {
                Object base = UNSAFE.staticFieldBase(field);
                long offset = UNSAFE.staticFieldOffset(field);
                setFieldValue(base, offset, field.getType(), value);
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to set static field " + clazz.getSimpleName() + "." + fieldName, e);
        }
    }

    public static Object getStaticField(Class<?> clazz, String fieldName) {
        try {
            Field field = clazz.getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.get(null);
        } catch (Exception e) {
            throw new RuntimeException("Failed to get static field " + clazz.getSimpleName() + "." + fieldName, e);
        }
    }

    public static void setInstanceField(Object target, String fieldName, Object value) {
        try {
            Field field = findField(target.getClass(), fieldName);
            field.setAccessible(true);
            long offset = UNSAFE.objectFieldOffset(field);
            setFieldValue(target, offset, field.getType(), value);
        } catch (Exception e) {
            throw new RuntimeException("Failed to set field " + target.getClass().getSimpleName() + "." + fieldName, e);
        }
    }

    private static void setFieldValue(Object target, long offset, Class<?> type, Object value) {
        if (type == boolean.class) {
            UNSAFE.putBoolean(target, offset, value != null && (Boolean) value);
        } else if (type == int.class) {
            UNSAFE.putInt(target, offset, value != null ? ((Number) value).intValue() : 0);
        } else if (type == float.class) {
            UNSAFE.putFloat(target, offset, value != null ? ((Number) value).floatValue() : 0.0f);
        } else if (type == double.class) {
            UNSAFE.putDouble(target, offset, value != null ? ((Number) value).doubleValue() : 0.0);
        } else if (type == long.class) {
            UNSAFE.putLong(target, offset, value != null ? ((Number) value).longValue() : 0L);
        } else if (type == byte.class) {
            UNSAFE.putByte(target, offset, value != null ? ((Number) value).byteValue() : (byte) 0);
        } else if (type == short.class) {
            UNSAFE.putShort(target, offset, value != null ? ((Number) value).shortValue() : (short) 0);
        } else if (type == char.class) {
            UNSAFE.putChar(target, offset, value != null ? (Character) value : '\0');
        } else {
            UNSAFE.putObject(target, offset, value);
        }
    }

    public static Object getInstanceField(Object target, String fieldName) {
        try {
            Field field = findField(target.getClass(), fieldName);
            field.setAccessible(true);
            return field.get(target);
        } catch (Exception e) {
            throw new RuntimeException("Failed to get field " + target.getClass().getSimpleName() + "." + fieldName, e);
        }
    }

    private static Field findField(Class<?> clazz, String fieldName) throws NoSuchFieldException {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                return current.getDeclaredField(fieldName);
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName + " in " + clazz.getName());
    }
}
