package com.gtnhvr.gui;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.GTNHVRLog;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraftforge.client.IItemRenderer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Automatic runtime geometry & sprite analyzer for ALL Minecraft / GTNH mod items.
 * - For 2D/extruded items (IIcon): inspects actual opaque pixels in the bound item atlas.
 * - For custom 3D IItemRenderers: performs a one-time 64x64 orthographic FBO silhouette probe
 *   from Front (+Z) and Side (+X) views to extract exact 3D bounds, elongation axis, and grip pivot.
 * Results are cached per item+damage so runtime overhead is zero after the first frame.
 */
@Lwjgl3Aware
public final class VRItemAutoAnalyzer {

    public enum GripStance {
        SWING,      // Swords, pickaxes, axes, shovels (~55 deg forward-up)
        THRUST,     // Rapiers, daggers, spears, Thaumcraft wands/staves, drills (~18 deg forward)
        UPRIGHT,    // Torches, lanterns, candles (vertical +Y)
        PALM,       // Food, ingots, circuits, generic items (centered in palm)
        BLOCK       // 3D blocks / machines
    }

    public static final class AnalyzedPose {
        public final float pivotX;
        public final float pivotY;
        public final float pivotZ;
        public final float span;
        public final float xyAngleDeg; // Angle of item elongation in XY plane (0 = +X, 90 = +Y)
        public final float zyAngleDeg; // Angle of item elongation in ZY plane
        public final GripStance defaultStance;

        public AnalyzedPose(float pivotX, float pivotY, float pivotZ, float span,
                            float xyAngleDeg, float zyAngleDeg, GripStance defaultStance) {
            this.pivotX = pivotX;
            this.pivotY = pivotY;
            this.pivotZ = pivotZ;
            this.span = Math.max(0.15F, span);
            this.xyAngleDeg = xyAngleDeg;
            this.zyAngleDeg = zyAngleDeg;
            this.defaultStance = defaultStance;
        }
    }

    private static final int PROBE_SIZE = 64;
    private static final float PROBE_HALF_EXTENT = 3.5F; // covers [-3.5 .. +3.5] in model units (wands, staves, large tools)

    private static final Map<String, AnalyzedPose> CACHE = new HashMap<>();
    private static final Map<Integer, int[]> ATLAS_CACHE = new HashMap<>();
    private static final Map<Integer, int[]> ATLAS_SIZE = new HashMap<>();
    private static final Map<String, GripStance> STANCE_OVERRIDES = new HashMap<>();

    private static int probeFbo = 0;
    private static int probeColorTex = 0;
    private static int probeDepthRb = 0;
    private static boolean probeFailed = false;

    private VRItemAutoAnalyzer() {}

    public static void clearCache() {
        CACHE.clear();
        ATLAS_CACHE.clear();
        ATLAS_SIZE.clear();
    }

    public static String getItemKey(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return "null";
        Item item = stack.getItem();
        Object reg = Item.itemRegistry.getNameForObject(item);
        String name = (reg != null) ? reg.toString() : item.getClass().getName();
        int meta = item.getHasSubtypes() ? stack.getItemDamage() : 0;
        return name + "@" + meta;
    }

    public static void setStanceOverride(ItemStack stack, GripStance stance) {
        if (stack == null || stack.getItem() == null) return;
        String key = getItemKey(stack);
        if (stance == null) {
            STANCE_OVERRIDES.remove(key);
        } else {
            STANCE_OVERRIDES.put(key, stance);
        }
    }

    public static GripStance getEffectiveStance(ItemStack stack, VRHandRenderer.VRItemCategory cat) {
        String key = getItemKey(stack);
        GripStance override = STANCE_OVERRIDES.get(key);
        if (override != null) return override;
        return detectStance(stack, cat);
    }

    public static GripStance detectStance(ItemStack stack, VRHandRenderer.VRItemCategory cat) {
        if (stack == null || stack.getItem() == null) return GripStance.PALM;
        Item item = stack.getItem();
        String cls = item.getClass().getName().toLowerCase();
        String unloc = (item.getUnlocalizedName() != null) ? item.getUnlocalizedName().toLowerCase() : "";

        // Thrust / Point items: rapiers, daggers, spears, wands, staves, drills, lasers, guns
        if (cls.contains("rapier") || unloc.contains("rapier")
                || cls.contains("dagger") || unloc.contains("dagger")
                || cls.contains("spear") || unloc.contains("spear")
                || cls.contains("lance") || unloc.contains("lance")
                || cls.contains("wand") || unloc.contains("wand")
                || cls.contains("staff") || unloc.contains("staff")
                || cls.contains("scepter") || unloc.contains("scepter")
                || cls.contains("drill") || unloc.contains("drill")
                || cls.contains("laser") || unloc.contains("laser")
                || cls.contains("gun") || unloc.contains("gun")
                || cls.contains("casting") || unloc.contains("casting")) {
            return GripStance.THRUST;
        }

        return switch (cat) {
            case BLOCK_3D -> GripStance.BLOCK;
            case TORCH -> GripStance.UPRIGHT;
            case SWORD, TOOL, TINKER -> GripStance.SWING;
            case BOW -> GripStance.THRUST;
            case CONSUMABLE, GENERIC -> GripStance.PALM;
        };
    }

    public static AnalyzedPose getOrAnalyze2D(Minecraft mc, ItemStack stack, VRHandRenderer.VRItemCategory cat) {
        String key = "2d:" + getItemKey(stack);
        AnalyzedPose cached = CACHE.get(key);
        if (cached != null) return cached;

        GripStance stance = detectStance(stack, cat);
        AnalyzedPose result = analyze2DSprite(mc, stack, stance);
        CACHE.put(key, result);
        return result;
    }

    public static AnalyzedPose getOrAnalyze3D(Minecraft mc, ItemStack stack, IItemRenderer renderer,
                                              RenderBlocks rb, VRHandRenderer.VRItemCategory cat) {
        String key = "3d:" + getItemKey(stack);
        AnalyzedPose cached = CACHE.get(key);
        if (cached != null) return cached;

        GripStance stance = detectStance(stack, cat);
        // FlexibleToolRenderer (Tinkers' Construct) renders multi-layer NBT icons in [-0.5..+0.5, -0.25..+0.75];
        // ToolCore.getIconIndex() only returns a partial/placeholder icon, so use exact FlexibleToolRenderer geometry.
        if (cat == VRHandRenderer.VRItemCategory.TINKER) {
            AnalyzedPose tconPose = new AnalyzedPose(
                    0.34F,
                    -0.10F,
                    -0.03125F,
                    1.40F,
                    135.0F,
                    90.0F,
                    stance);
            CACHE.put(key, tconPose);
            return tconPose;
        }

        AnalyzedPose result = analyze3DRenderer(mc, stack, renderer, rb, stance, cat);
        CACHE.put(key, result);
        return result;
    }

    private static AnalyzedPose analyze2DSprite(Minecraft mc, ItemStack stack, GripStance stance) {
        // Safe defaults matching standard 16x16 renderItemIn2D
        float defaultPivotX = (stance == GripStance.PALM) ? 0.50F : (stance == GripStance.UPRIGHT ? 0.50F : 0.78F);
        float defaultPivotY = (stance == GripStance.PALM) ? 0.50F : (stance == GripStance.UPRIGHT ? 0.18F : 0.22F);
        float defaultAngle = (stance == GripStance.UPRIGHT) ? 90.0F : 135.0F;
        AnalyzedPose fallback = new AnalyzedPose(defaultPivotX, defaultPivotY, -0.03125F, 1.0F, defaultAngle, 90.0F, stance);

        try {
            if (mc == null || mc.getTextureManager() == null || mc.thePlayer == null) return fallback;
            IIcon icon = mc.thePlayer.getItemIcon(stack, 0);
            if (icon == null) icon = stack.getIconIndex();
            if (icon == null) return fallback;

            TextureManager tm = mc.getTextureManager();
            tm.bindTexture(tm.getResourceLocation(stack.getItemSpriteNumber()));
            int texId = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            if (texId <= 0) return fallback;

            int[] pixels = ATLAS_CACHE.get(texId);
            int[] size = ATLAS_SIZE.get(texId);
            if (pixels == null || size == null) {
                int w = GLStateManager.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
                int h = GLStateManager.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
                if (w <= 0 || h <= 0 || w > 4096 || h > 4096) return fallback;

                ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
                GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
                pixels = new int[w * h];
                for (int i = 0; i < pixels.length; i++) {
                    int r = buf.get() & 0xFF;
                    int g = buf.get() & 0xFF;
                    int b = buf.get() & 0xFF;
                    int a = buf.get() & 0xFF;
                    pixels[i] = (a << 24) | (r << 16) | (g << 8) | b;
                }
                size = new int[]{w, h};
                ATLAS_CACHE.put(texId, pixels);
                ATLAS_SIZE.put(texId, size);
            }

            int atlasW = size[0];
            int atlasH = size[1];
            int x0 = Math.max(0, Math.min(atlasW - 1, (int) Math.floor(icon.getMinU() * atlasW)));
            int x1 = Math.max(x0 + 1, Math.min(atlasW, (int) Math.ceil(icon.getMaxU() * atlasW)));
            int y0 = Math.max(0, Math.min(atlasH - 1, (int) Math.floor(icon.getMinV() * atlasH)));
            int y1 = Math.max(y0 + 1, Math.min(atlasH, (int) Math.ceil(icon.getMaxV() * atlasH)));

            int subW = x1 - x0;
            int subH = y1 - y0;
            if (subW <= 0 || subH <= 0) return fallback;

            float minX = 1.0F, maxX = 0.0F, minY = 1.0F, maxY = 0.0F;
            double sumX = 0, sumY = 0;
            int count = 0;

            for (int py = y0; py < y1; py++) {
                for (int px = x0; px < x1; px++) {
                    int alpha = (pixels[py * atlasW + px] >>> 24) & 0xFF;
                    if (alpha > 16) {
                        // renderItemIn2D maps maxU -> x=0, minU -> x=1, minV -> y=1, maxV -> y=0
                        float rx = 1.0F - ((px - x0 + 0.5F) / (float) subW);
                        float ry = 1.0F - ((py - y0 + 0.5F) / (float) subH);
                        if (rx < minX) minX = rx;
                        if (rx > maxX) maxX = rx;
                        if (ry < minY) minY = ry;
                        if (ry > maxY) maxY = ry;
                        sumX += rx;
                        sumY += ry;
                        count++;
                    }
                }
            }

            if (count == 0) return fallback;

            float cx = (float) (sumX / count);
            float cy = (float) (sumY / count);
            float spanX = maxX - minX;
            float spanY = maxY - minY;
            float span = (float) Math.hypot(spanX, spanY);

            if (stance == GripStance.PALM || stance == GripStance.BLOCK) {
                return new AnalyzedPose((minX + maxX) * 0.5F, (minY + maxY) * 0.5F, -0.03125F,
                        Math.max(spanX, spanY), 90.0F, 90.0F, stance);
            }

            if (stance == GripStance.UPRIGHT) {
                float gripY = minY + spanY * 0.18F;
                return new AnalyzedPose(cx, gripY, -0.03125F, Math.max(0.4F, spanY), 90.0F, 90.0F, stance);
            }

            // Compute principal axis via 2D covariance (determines whether sprite is diagonal or upright)
            double sxx = 0, syy = 0, sxy = 0;
            for (int py = y0; py < y1; py++) {
                for (int px = x0; px < x1; px++) {
                    int alpha = (pixels[py * atlasW + px] >>> 24) & 0xFF;
                    if (alpha > 16) {
                        float dx = (1.0F - ((px - x0 + 0.5F) / (float) subW)) - cx;
                        float dy = (1.0F - ((py - y0 + 0.5F) / (float) subH)) - cy;
                        sxx += dx * dx;
                        syy += dy * dy;
                        sxy += dx * dy;
                    }
                }
            }

            double theta = 0.5 * Math.atan2(2.0 * sxy, sxx - syy);
            float ax = (float) Math.cos(theta);
            float ay = (float) Math.sin(theta);
            // Orient principal axis from handle toward tip (upward +Y, or left -X if nearly horizontal)
            if (ay < -0.1F || (Math.abs(ay) <= 0.1F && ax > 0.0F)) {
                ax = -ax;
                ay = -ay;
            }
            float angleDeg = (float) Math.toDegrees(Math.atan2(ay, ax));

            // Project opaque pixels along principal axis to find handle end vs tip end
            float pMin = Float.MAX_VALUE, pMax = -Float.MAX_VALUE;
            for (int py = y0; py < y1; py++) {
                for (int px = x0; px < x1; px++) {
                    int alpha = (pixels[py * atlasW + px] >>> 24) & 0xFF;
                    if (alpha > 16) {
                        float rx = 1.0F - ((px - x0 + 0.5F) / (float) subW);
                        float ry = 1.0F - ((py - y0 + 0.5F) / (float) subH);
                        float proj = (rx - cx) * ax + (ry - cy) * ay;
                        if (proj < pMin) pMin = proj;
                        if (proj > pMax) pMax = proj;
                    }
                }
            }

            // Grip is ~13% along the principal axis from the handle end (middle of handle, not guard or pommel)
            float projLen = Math.max(0.2F, pMax - pMin);
            float lo = pMin + projLen * 0.08F;
            float hi = pMin + projLen * 0.20F;
            double gx = 0, gy = 0;
            int gCount = 0;
            for (int py = y0; py < y1; py++) {
                for (int px = x0; px < x1; px++) {
                    int alpha = (pixels[py * atlasW + px] >>> 24) & 0xFF;
                    if (alpha > 16) {
                        float rx = 1.0F - ((px - x0 + 0.5F) / (float) subW);
                        float ry = 1.0F - ((py - y0 + 0.5F) / (float) subH);
                        float proj = (rx - cx) * ax + (ry - cy) * ay;
                        if (proj >= lo && proj <= hi) {
                            gx += rx;
                            gy += ry;
                            gCount++;
                        }
                    }
                }
            }

            float pivotX = (gCount > 0) ? (float) (gx / gCount) : (cx + ax * (pMin + projLen * 0.20F));
            float pivotY = (gCount > 0) ? (float) (gy / gCount) : (cy + ay * (pMin + projLen * 0.20F));
            return new AnalyzedPose(pivotX, pivotY, -0.03125F, Math.max(0.45F, projLen), angleDeg, 90.0F, stance);
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static AnalyzedPose analyze3DRenderer(Minecraft mc, ItemStack stack, IItemRenderer renderer,
                                                  RenderBlocks rb, GripStance stance, VRHandRenderer.VRItemCategory cat) {
        AnalyzedPose fallback = (cat == VRHandRenderer.VRItemCategory.TINKER)
                ? new AnalyzedPose(0.28F, -0.05F, -0.03125F, 1.0F, 135.0F, 90.0F, stance)
                : new AnalyzedPose(0.0F, 0.25F, 0.0F, 0.85F, 90.0F, 90.0F, stance);

        if (probeFailed || mc == null || renderer == null) return fallback;

        int prevFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        GLStateManager.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
        GLStateManager.glPushMatrix();
        GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
        GLStateManager.glPushMatrix();

        try {
            if (!ensureProbeFbo()) {
                probeFailed = true;
                return fallback;
            }

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, probeFbo);
            GL11.glViewport(0, 0, PROBE_SIZE, PROBE_SIZE);
            GLStateManager.glDisable(GL11.GL_LIGHTING);
            GLStateManager.glDisable(GL11.GL_FOG);
            GLStateManager.glDisable(GL11.GL_CULL_FACE);
            GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
            GLStateManager.glEnable(GL11.GL_DEPTH_TEST);
            GLStateManager.glDepthMask(true);
            GLStateManager.glEnable(GL11.GL_ALPHA_TEST);
            GLStateManager.glAlphaFunc(GL11.GL_GREATER, 0.05F);
            GLStateManager.glEnable(GL11.GL_BLEND);
            GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GLStateManager.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);

            GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
            GLStateManager.glLoadIdentity();
            GL11.glOrtho(-PROBE_HALF_EXTENT, PROBE_HALF_EXTENT, -PROBE_HALF_EXTENT, PROBE_HALF_EXTENT, -6.0, 6.0);

            mc.getTextureManager().bindTexture(mc.getTextureManager().getResourceLocation(stack.getItemSpriteNumber()));

            // 1. Front View (XY)
            GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
            GLStateManager.glLoadIdentity();
            GLStateManager.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
            GLStateManager.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            renderer.renderItem(IItemRenderer.ItemRenderType.EQUIPPED, stack, rb, mc.thePlayer);

            ByteBuffer frontBuf = BufferUtils.createByteBuffer(PROBE_SIZE * PROBE_SIZE * 4);
            GL11.glReadPixels(0, 0, PROBE_SIZE, PROBE_SIZE, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, frontBuf);

            // 2. Side View (ZY, rotated +90 deg around Y so +Z maps to -X, -Z maps to +X)
            GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
            GLStateManager.glLoadIdentity();
            GLStateManager.glRotatef(90.0F, 0.0F, 1.0F, 0.0F);
            GLStateManager.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            renderer.renderItem(IItemRenderer.ItemRenderType.EQUIPPED, stack, rb, mc.thePlayer);

            ByteBuffer sideBuf = BufferUtils.createByteBuffer(PROBE_SIZE * PROBE_SIZE * 4);
            GL11.glReadPixels(0, 0, PROBE_SIZE, PROBE_SIZE, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, sideBuf);

            // Analyze Front XY silhouette
            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
            float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            double sumX = 0, sumY = 0;
            int frontCount = 0;

            for (int py = 0; py < PROBE_SIZE; py++) {
                for (int px = 0; px < PROBE_SIZE; px++) {
                    int idx = (py * PROBE_SIZE + px) * 4;
                    int a = frontBuf.get(idx + 3) & 0xFF;
                    if (a > 10) {
                        float wx = -PROBE_HALF_EXTENT + ((px + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT);
                        float wy = -PROBE_HALF_EXTENT + ((py + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT);
                        if (wx < minX) minX = wx;
                        if (wx > maxX) maxX = wx;
                        if (wy < minY) minY = wy;
                        if (wy > maxY) maxY = wy;
                        sumX += wx;
                        sumY += wy;
                        frontCount++;
                    }
                }
            }

            // Analyze Side ZY silhouette (glRotatef(90, Y) maps model Z -> screen -X)
            float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
            double sumZ = 0;
            int sideCount = 0;

            for (int py = 0; py < PROBE_SIZE; py++) {
                for (int px = 0; px < PROBE_SIZE; px++) {
                    int idx = (py * PROBE_SIZE + px) * 4;
                    int a = sideBuf.get(idx + 3) & 0xFF;
                    if (a > 10) {
                        float sx = -PROBE_HALF_EXTENT + ((px + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT);
                        float wz = -sx;
                        if (wz < minZ) minZ = wz;
                        if (wz > maxZ) maxZ = wz;
                        sumZ += wz;
                        sideCount++;
                    }
                }
            }

            if (frontCount == 0 || sideCount == 0) {
                GTNHVRLog.warn("AutoAnalyzer 3D probe empty for %s (front=%d, side=%d)", getItemKey(stack), frontCount, sideCount);
                return fallback;
            }

            float cx = (float) (sumX / frontCount);
            float cy = (float) (sumY / frontCount);
            float cz = (float) (sumZ / sideCount);
            float spanX = maxX - minX;
            float spanY = maxY - minY;
            float spanZ = maxZ - minZ;
            float maxSpan = Math.max(spanX, Math.max(spanY, spanZ));

            if (stance == GripStance.PALM || stance == GripStance.BLOCK) {
                return new AnalyzedPose((minX + maxX) * 0.5F, (minY + maxY) * 0.5F, (minZ + maxZ) * 0.5F,
                        maxSpan, 90.0F, 90.0F, stance);
            }

            // Principal axis in XY
            double sxx = 0, syy = 0, sxy = 0;
            for (int py = 0; py < PROBE_SIZE; py++) {
                for (int px = 0; px < PROBE_SIZE; px++) {
                    int idx = (py * PROBE_SIZE + px) * 4;
                    int a = frontBuf.get(idx + 3) & 0xFF;
                    if (a > 10) {
                        float dx = (-PROBE_HALF_EXTENT + ((px + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT)) - cx;
                        float dy = (-PROBE_HALF_EXTENT + ((py + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT)) - cy;
                        sxx += dx * dx;
                        syy += dy * dy;
                        sxy += dx * dy;
                    }
                }
            }
            double theta = 0.5 * Math.atan2(2.0 * sxy, sxx - syy);
            float ax = (float) Math.cos(theta);
            float ay = (float) Math.sin(theta);
            if (ay < -0.1F || (Math.abs(ay) <= 0.1F && ax > 0.0F)) {
                ax = -ax;
                ay = -ay;
            }
            float xyAngleDeg = (float) Math.toDegrees(Math.atan2(ay, ax));

            // Find grip band along principal axis (14%..28% from handle end)
            float pMin = Float.MAX_VALUE, pMax = -Float.MAX_VALUE;
            for (int py = 0; py < PROBE_SIZE; py++) {
                for (int px = 0; px < PROBE_SIZE; px++) {
                    int idx = (py * PROBE_SIZE + px) * 4;
                    if ((frontBuf.get(idx + 3) & 0xFF) > 10) {
                        float wx = -PROBE_HALF_EXTENT + ((px + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT);
                        float wy = -PROBE_HALF_EXTENT + ((py + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT);
                        float proj = (wx - cx) * ax + (wy - cy) * ay;
                        if (proj < pMin) pMin = proj;
                        if (proj > pMax) pMax = proj;
                    }
                }
            }
            float projLen = Math.max(0.2F, pMax - pMin);
            float lo = pMin + projLen * 0.08F;
            float hi = pMin + projLen * 0.20F;
            double gx = 0, gy = 0;
            int gCount = 0;
            for (int py = 0; py < PROBE_SIZE; py++) {
                for (int px = 0; px < PROBE_SIZE; px++) {
                    int idx = (py * PROBE_SIZE + px) * 4;
                    if ((frontBuf.get(idx + 3) & 0xFF) > 10) {
                        float wx = -PROBE_HALF_EXTENT + ((px + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT);
                        float wy = -PROBE_HALF_EXTENT + ((py + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT);
                        float proj = (wx - cx) * ax + (wy - cy) * ay;
                        if (proj >= lo && proj <= hi) {
                            gx += wx;
                            gy += wy;
                            gCount++;
                        }
                    }
                }
            }
            float pivotX = (gCount > 0) ? (float) (gx / gCount) : (cx + ax * (pMin + projLen * 0.20F));
            float pivotY = (gCount > 0) ? (float) (gy / gCount) : (cy + ay * (pMin + projLen * 0.20F));

            // ZY angle (check if model leans along Z in side view)
            float zyAngleDeg = 90.0F;
            if (spanZ > spanY * 0.35F) {
                double szz = 0, syy2 = 0, szy = 0;
                for (int py = 0; py < PROBE_SIZE; py++) {
                    for (int px = 0; px < PROBE_SIZE; px++) {
                        int idx = (py * PROBE_SIZE + px) * 4;
                        if ((sideBuf.get(idx + 3) & 0xFF) > 10) {
                            float wz = -(-PROBE_HALF_EXTENT + ((px + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT));
                            float wy = -PROBE_HALF_EXTENT + ((py + 0.5F) / PROBE_SIZE) * (2.0F * PROBE_HALF_EXTENT);
                            float dz = wz - cz;
                            float dy = wy - cy;
                            szz += dz * dz;
                            syy2 += dy * dy;
                            szy += dz * dy;
                        }
                    }
                }
                double thetaZY = 0.5 * Math.atan2(2.0 * szy, szz - syy2);
                zyAngleDeg = (float) Math.toDegrees(thetaZY);
                if (Math.sin(thetaZY) < -0.1) zyAngleDeg += 180.0F;
            }

            return new AnalyzedPose(pivotX, pivotY, cz, Math.max(0.40F, Math.max(projLen, maxSpan)), xyAngleDeg, zyAngleDeg, stance);
        } catch (Throwable t) {
            GTNHVRLog.warn("AutoAnalyzer 3D probe failed for %s: %s", getItemKey(stack), t);
            return fallback;
        } finally {
            GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
            GLStateManager.glPopMatrix();
            GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
            GLStateManager.glPopMatrix();
            GLStateManager.glPopAttrib();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFbo);
        }
    }

    private static boolean ensureProbeFbo() {
        if (probeFbo != 0) return true;
        probeFbo = GL30.glGenFramebuffers();
        if (probeFbo == 0) return false;
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, probeFbo);

        probeColorTex = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, probeColorTex);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, PROBE_SIZE, PROBE_SIZE, 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, probeColorTex, 0);

        probeDepthRb = GL30.glGenRenderbuffers();
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, probeDepthRb);
        GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL11.GL_DEPTH_COMPONENT, PROBE_SIZE, PROBE_SIZE);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, probeDepthRb);

        int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
        return status == GL30.GL_FRAMEBUFFER_COMPLETE;
    }
}
