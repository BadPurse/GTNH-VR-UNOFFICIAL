package com.gtnhvr.gui;

import com.gtnewhorizons.angelica.glsm.GLStateManager;
import com.gtnhvr.settings.VROverlayConfig;
import com.gtnhvr.OpenXRRuntime;
import com.gtnhvr.VRControllerHandler;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.Minecraft;
import java.nio.FloatBuffer;
import net.minecraft.block.Block;
import net.minecraft.block.BlockTorch;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemShears;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemTool;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;

/**
 * 3D VR Hand & Pointer Renderer:
 * - In-Game: Authentic player skin arms for BOTH Left and Right hands matching player skin texture
 *   (1:1 Visor VRHandRenderer / CenteredArmsPlayerMesh design).
 * - Menus / Settings: Sleek controller pointer tool with laser beam originating
 *   from its forward tip along -Z (1:1 Visor renderGuiHand design).
 * - Aim Crosshair: Visor 1:1 inverting 3D '+' crosshair rendered at block face or entity hit point.
 * - Solid skin rendering with glDisable(GL_BLEND) so black skin pixels NEVER become transparent.
 * - Pure OpenGL calls for 100% compatibility with Angelica & Celeritas.
 */
@Lwjgl3Aware
public final class VRHandRenderer {

    private static final ResourceLocation DEFAULT_STEVE = new ResourceLocation("textures/entity/steve.png");
    private static final ResourceLocation ICONS_TEX = new ResourceLocation("textures/gui/icons.png");

    private VRHandRenderer() {}

    public static void render(int eyeIndex, Vector3f hmdPos, Quaternionf hmdRot) {
        VRControllerHandler handler = VRControllerHandler.getInstance();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;

        boolean inMenu = (mc.theWorld == null || mc.currentScreen != null);
        boolean isItemOffsetsScreen = false;
        if (mc.currentScreen instanceof VRSettingsScreen) {
            VRSettingsScreen ss = (VRSettingsScreen) mc.currentScreen;
            if (ss.getCurrentOptionsSet() instanceof com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets) {
                isItemOffsetsScreen = true;
            }
        }

        String body = (VRClientSettings.vrBodyModel != null) ? VRClientSettings.vrBodyModel : VRClientSettings.defaultVrBody;
        boolean hidden = (body != null && (body.equalsIgnoreCase("Hidden") || body.equalsIgnoreCase("hidden")));
        boolean isSlim = (body != null && (body.toLowerCase().contains("alex") || body.toLowerCase().contains("slim")));

        GLStateManager.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GLStateManager.glPushMatrix();

        try {
            GLStateManager.glEnable(GL11.GL_DEPTH_TEST);
            GLStateManager.glDepthFunc(GL11.GL_LEQUAL);

            if (inMenu && !isItemOffsetsScreen) {
                // ---- MENU STAGE: Render Sleek Pointer Tool from Visor ----
                if (handler.isRightHandTracked()) {
                    Vector3f rightPos = handler.getRightHandPos();
                    Quaternionf rightRot = handler.getRightHandRot();
                    renderPointerTool(rightPos, rightRot, true);
                }
                if (handler.isLeftHandTracked()) {
                    Vector3f leftPos = handler.getLeftHandPos();
                    Quaternionf leftRot = handler.getLeftHandRot();
                    renderPointerTool(leftPos, leftRot, false);
                }
            } else if (!hidden || isItemOffsetsScreen) {
                // ---- WORLD STAGE / ITEM OFFSETS SCREEN: Render Solid Player Skin Arms from Visor ----
                ResourceLocation skin = getPlayerSkin(mc);

                // Aim pose is for pointing. Held items and their hand model belong at
                // the physical grip pose; using the aim origin encouraged compensating offsets.
                // Keep aim poses as fallback for runtimes without valid grip tracking.
                if (handler.isLeftHandTracked()) {
                    Vector3f leftAimPos = handler.getLeftHandPos();
                    Quaternionf leftAimRot = handler.getLeftHandRot();
                    Vector3f leftPos = handler.isLogicalGripHandTracked(false)
                            ? handler.getLogicalGripHandPos(false) : leftAimPos;
                    Quaternionf leftRot = handler.isLogicalGripHandOrientationTracked(false)
                            ? handler.getLogicalGripHandRot(false) : leftAimRot;
                    renderSkinArm(leftPos, leftRot, skin, false, mc, isSlim);
                }

                if (handler.isRightHandTracked()) {
                    Vector3f rightAimPos = handler.getRightHandPos();
                    Quaternionf rightAimRot = handler.getRightHandRot();
                    Vector3f rightPos = handler.isLogicalGripHandTracked(true)
                            ? handler.getLogicalGripHandPos(true) : rightAimPos;
                    Quaternionf rightRot = handler.isLogicalGripHandOrientationTracked(true)
                            ? handler.getLogicalGripHandRot(true) : rightAimRot;
                    renderSkinArm(rightPos, rightRot, skin, true, mc, isSlim);
                }
            }

        } finally {
            GLStateManager.glPopMatrix();
            GLStateManager.glPopAttrib();
        }
    }

    /**
     * Renders authentic Visor 3D '+' Crosshair (HandEffectCrosshair) at the targeted block or entity.
     * Uses vanilla textures/gui/icons.png with color-inverting blend mode, aligned with block face normal.
     * Renders in WORLD CAMERA SPACE so crosshair matches targeted block position 1:1 with zero offset!
     */
    /**
     * Renders authentic Visor 3D '+' Crosshair (HandEffectCrosshair) for BOTH Hands.
     * Uses vanilla textures/gui/icons.png with color-inverting blend mode, aligned with block face normal.
     * Active hand is rendered with full brightness (1.0F / 0.5F on miss).
     * Inactive hand is dimmed to 0.4F (1:1 Visor INACTIVE_BRIGHTNESS = 0.4F).
     * Renders in WORLD CAMERA SPACE so crosshair matches targeted block position 1:1 with zero offset!
     */
    public static void renderCrosshair(Minecraft mc, int eyeIndex, float partialTicks) {
        if (mc == null || mc.theWorld == null || mc.currentScreen != null) return;

        VRControllerHandler handler = VRControllerHandler.getInstance();
        if (!handler.isRightHandTracked() && !handler.isLeftHandTracked()) return;

        net.minecraft.entity.Entity renderEntity = mc.renderViewEntity != null ? mc.renderViewEntity : mc.thePlayer;
        if (renderEntity == null) return;
        double camX = renderEntity.prevPosX + (renderEntity.posX - renderEntity.prevPosX) * (double) partialTicks;
        double camY = renderEntity.prevPosY + (renderEntity.posY - renderEntity.prevPosY) * (double) partialTicks;
        double camZ = renderEntity.prevPosZ + (renderEntity.posZ - renderEntity.prevPosZ) * (double) partialTicks;

        // Switch to World Camera Space for crosshair and laser rendering
        GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
        GLStateManager.glPushMatrix();
        FloatBuffer proj = OpenXRRuntime.getEyeProjectionBuffer(eyeIndex, 0.05F, 100.0F);
        if (proj != null) GLStateManager.glLoadMatrix(proj);

        GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
        GLStateManager.glPushMatrix();
        FloatBuffer mv = OpenXRRuntime.getEyeModelViewBuffer(eyeIndex, partialTicks);
        if (mv != null) GLStateManager.glLoadMatrix(mv);

        try {
            boolean mainThaumo = (mc.thePlayer != null && isThaumometer(mc.thePlayer.getHeldItem()));
            boolean offThaumo = (mc.thePlayer != null && isThaumometer(VRHotbarSelector.getInstance().getOffhandItemStack(mc)));
            boolean holdingThaumo = mainThaumo || offThaumo;
            // Render Right Hand Crosshair & Laser (or only one crosshair when holding Thaumometer)
            String crossAnchor = VROverlayConfig.get(VROverlayConfig.CROSSHAIR).anchor;
            boolean showRight = !crossAnchor.equals("OFFHAND") && (!holdingThaumo || mainThaumo);
            boolean showLeft = !crossAnchor.equals("MAIN_HAND") && (!holdingThaumo || (!mainThaumo && offThaumo));
            if (showRight && handler.isRightHandTracked()) {
                renderSingleHandCrosshair(mc, handler, eyeIndex, false, partialTicks, camX, camY, camZ);
            }
            // Render Left Hand Crosshair & Laser
            if (showLeft && handler.isLeftHandTracked()) {
                renderSingleHandCrosshair(mc, handler, eyeIndex, true, partialTicks, camX, camY, camZ);
            }
        } finally {
            GLStateManager.glPopMatrix(); // Pop world MODELVIEW
            GLStateManager.glMatrixMode(GL11.GL_PROJECTION);
            GLStateManager.glPopMatrix(); // Pop world PROJECTION
            GLStateManager.glMatrixMode(GL11.GL_MODELVIEW);
        }
    }

    private static void renderSingleHandCrosshair(Minecraft mc, VRControllerHandler handler, int eyeIndex, boolean isLeft, float partialTicks, double camX, double camY, double camZ) {
        Vector3f handPos = isLeft ? handler.getLeftHandWorldPos(partialTicks) : handler.getRightHandWorldPos(partialTicks);
        Vector3f handDir = isLeft ? handler.getLeftHandWorldDir() : handler.getRightHandWorldDir();

        MovingObjectPosition mop = com.gtnhvr.VRHandAimPicker.getHitResult(isLeft);
        net.minecraft.util.Vec3 aimHit = com.gtnhvr.VRHandAimPicker.getAimHitPos(isLeft);

        // When holding Thaumometer, aim the single crosshair along the perpendicular glass scan ray
        boolean holdingThaumo = mc.thePlayer != null && (isThaumometer(mc.thePlayer.getHeldItem())
                || isThaumometer(VRHotbarSelector.getInstance().getOffhandItemStack(mc)));
        if (holdingThaumo && mc.theWorld != null) {
            Vector3f scanDir = getThaumometerScanDirWorld(mc);
            if (scanDir != null) {
                double eyeX = camX;
                double eyeY = camY + (double) mc.thePlayer.getEyeHeight();
                double eyeZ = camZ;
                handPos = new Vector3f((float) eyeX, (float) eyeY, (float) eyeZ);
                handDir = scanDir;
                net.minecraft.util.Vec3 start = net.minecraft.util.Vec3.createVectorHelper(eyeX, eyeY, eyeZ);
                net.minecraft.util.Vec3 end = net.minecraft.util.Vec3.createVectorHelper(
                        eyeX + scanDir.x * 6.0D, eyeY + scanDir.y * 6.0D, eyeZ + scanDir.z * 6.0D);
                mop = mc.theWorld.rayTraceBlocks(start, end);
                aimHit = (mop != null) ? mop.hitVec : null;
            }
        }

        Vector3f crossPos = new Vector3f();
        int sideHit = -1;
        boolean isBlock = false;
        float brightness = 1.0F;

        if (mop != null && mop.typeOfHit != MovingObjectPosition.MovingObjectType.MISS && aimHit != null) {
            crossPos.set((float) aimHit.xCoord, (float) aimHit.yCoord, (float) aimHit.zCoord);
            if (mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                isBlock = true;
                sideHit = mop.sideHit;
            }
        } else {
            // In air / Miss: 4.0 meters along hand aim ray, half brightness (0.5F)
            crossPos.set(handPos).add(new Vector3f(handDir).mul(4.0F));
            brightness = 0.5F;
        }

        // 1:1 Visor INACTIVE_BRIGHTNESS (0.4F): Inactive hand crosshair is dimmed so user distinguishes active vs offhand
        boolean isActive = isLeft ? handler.isLeftHandActive() : !handler.isLeftHandActive();
        if (!isActive) {
            brightness *= 0.4F;
        }

        // Visor 1:1 LIGHT_OFFSET (-0.01m): Nudge crosshair 1cm towards hand along aim ray to eliminate z-fighting
        Vector3f aimRay = new Vector3f(crossPos).sub(handPos);
        if (aimRay.lengthSquared() > 1e-4F) {
            aimRay.normalize();
            crossPos.sub(new Vector3f(aimRay).mul(0.01F));
        }

        Vector3f relCross = new Vector3f((float) (crossPos.x - camX), (float) (crossPos.y - camY), (float) (crossPos.z - camZ));

        if (!VRClientSettings.vrCrosshair) {
            return;
        }

        // Seamless transition: when pointer aims at the wrist inventory, suppress the world block crosshair
        com.gtnhvr.gui.VRWristInventory wristInv = com.gtnhvr.gui.VRWristInventory.getInstance();
        boolean isPointerForWrist = (wristInv.isWristLeft() && !isLeft) || (!wristInv.isWristLeft() && isLeft);
        if (wristInv.isActive() && wristInv.isHoverValid() && isPointerForWrist) {
            return;
        }

        GLStateManager.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GLStateManager.glPushMatrix();

        try {
            com.gtnewhorizons.angelica.glsm.GLStateManager.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
            GLStateManager.glDisable(GL11.GL_CULL_FACE);
            GLStateManager.glDisable(GL11.GL_LIGHTING);
            GLStateManager.glDisable(GL11.GL_ALPHA_TEST);
            GLStateManager.glEnable(GL11.GL_BLEND);
            GLStateManager.glBlendFuncSeparate(
                    GL11.GL_ONE_MINUS_DST_COLOR,
                    GL11.GL_ONE_MINUS_SRC_COLOR,
                    GL11.GL_ONE,
                    GL11.GL_ZERO
            );
            GLStateManager.glEnable(GL11.GL_DEPTH_TEST);
            GLStateManager.glDepthMask(false);
            GLStateManager.glDepthFunc(GL11.GL_ALWAYS);

            GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
            mc.getTextureManager().bindTexture(ICONS_TEX);
            GLStateManager.glColor4f(brightness, brightness, brightness, 1.0F);

            GLStateManager.glTranslatef(relCross.x, relCross.y, relCross.z);

            float handYaw = isLeft ? handler.getLeftHandWorldYaw() : handler.getRightHandWorldYaw();
            float handPitch = isLeft ? handler.getLeftHandWorldPitch() : handler.getRightHandWorldPitch();

            if (isBlock) {
                // 1:1 Visor HandEffectCrosshair block face orientation in world space
                switch (sideHit) {
                    case 0: // DOWN (bottom face)
                        GLStateManager.glRotatef(handYaw, 0.0F, 1.0F, 0.0F);
                        GLStateManager.glRotatef(-90.0F, 1.0F, 0.0F, 0.0F);
                        break;
                    case 1: // UP (top face)
                        GLStateManager.glRotatef(-handYaw, 0.0F, 1.0F, 0.0F);
                        GLStateManager.glRotatef(90.0F, 1.0F, 0.0F, 0.0F);
                        break;
                    case 2: // NORTH
                        break;
                    case 3: // SOUTH
                        GLStateManager.glRotatef(180.0F, 0.0F, 1.0F, 0.0F);
                        break;
                    case 4: // WEST
                        GLStateManager.glRotatef(90.0F, 0.0F, 1.0F, 0.0F);
                        break;
                    case 5: // EAST
                        GLStateManager.glRotatef(-90.0F, 0.0F, 1.0F, 0.0F);
                        break;
                }
            } else {
                // 1:1 Visor HandEffectCrosshair: Perpendicular to hand aim in world space
                GLStateManager.glRotatef(-handYaw, 0.0F, 1.0F, 0.0F);
                GLStateManager.glRotatef(-handPitch, 1.0F, 0.0F, 0.0F);
            }

            // Crosshair Quad size (0.125m base scale)
            float s = 0.125F * VROverlayConfig.get(VROverlayConfig.CROSSHAIR).scale;
            float uv = 16.0F / 256.0F; // 16x16 pixels crosshair at top-left of icons.png

            GLStateManager.glBegin(GL11.GL_QUADS);
            GLStateManager.glTexCoord2f(0.0F, 0.0F); GLStateManager.glVertex3f(-s,  s, 0.0F);
            GLStateManager.glTexCoord2f(uv,   0.0F); GLStateManager.glVertex3f( s,  s, 0.0F);
            GLStateManager.glTexCoord2f(uv,   uv);   GLStateManager.glVertex3f( s, -s, 0.0F);
            GLStateManager.glTexCoord2f(0.0F, uv);   GLStateManager.glVertex3f(-s, -s, 0.0F);
            GLStateManager.glEnd();

        } finally {
            GLStateManager.glPopMatrix();
            GLStateManager.glPopAttrib();
        }
    }

    public static void renderLaserBeam(Vector3f start, Vector3f end, float r, float g, float b) {
        renderLaserBeam(start, end, r, g, b, 1.0F);
    }

    public static void renderLaserBeam(Vector3f start, Vector3f end, float r, float g, float b, float alpha) {
        GLStateManager.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GLStateManager.glDisable(GL11.GL_TEXTURE_2D);
        GLStateManager.glDisable(GL11.GL_LIGHTING);
        GLStateManager.glEnable(GL11.GL_BLEND);
        GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GLStateManager.glDepthMask(false);

        GLStateManager.glLineWidth(4.0F);
        GLStateManager.glBegin(GL11.GL_LINES);
        GLStateManager.glColor4f(r, g, b, 0.25F * alpha);
        GLStateManager.glVertex3f(start.x, start.y, start.z);
        GLStateManager.glColor4f(r, g, b, 0.65F * alpha);
        GLStateManager.glVertex3f(end.x, end.y, end.z);
        GLStateManager.glEnd();

        GLStateManager.glLineWidth(2.0F);
        GLStateManager.glBegin(GL11.GL_LINES);
        GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 0.70F * alpha);
        GLStateManager.glVertex3f(start.x, start.y, start.z);
        GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 0.95F * alpha);
        GLStateManager.glVertex3f(end.x, end.y, end.z);
        GLStateManager.glEnd();

        GLStateManager.glPopAttrib();
    }

    private static ResourceLocation getPlayerSkin(Minecraft mc) {
        if (mc != null && mc.thePlayer != null) {
            ResourceLocation loc = mc.thePlayer.getLocationSkin();
            if (loc != null) return loc;
        }
        return DEFAULT_STEVE;
    }

    /**
     * Renders the player's textured arm (skin) at the controller location,
     * scaled to realistic proportions (0.025F, matching Visor 1:1), with 64x64 skin
     * layout and 3D outer sleeve layers.
     */
    private static void renderSkinArm(Vector3f pos, Quaternionf rot, ResourceLocation skin, boolean isRight, Minecraft mc, boolean isSlim) {
        if (mc == null) return;

        GLStateManager.glPushMatrix();
        GLStateManager.glTranslatef(pos.x, pos.y, pos.z);

        // Apply controller orientation
        applyQuaternionRotation(rot);

        // Arm model transform: forearm extends along +Z (backward along arm)
        GLStateManager.glRotatef(-90.0F, 1.0F, 0.0F, 0.0F);

        // Scale arm cuboid: 4x12x4 units scaled to VR dimensions (~0.025F per unit -> 0.30m arm length, 1:1 Visor)
        float s = 0.025F;
        GLStateManager.glScalef(s, s, s);

        // Lateral shift for natural wrist angle (inward towards torso)
        float handFactor = isRight ? 1.0F : -1.0F;
        GLStateManager.glTranslatef(-0.20F * handFactor, 0.0F, 0.0F);

        // SOLID ARMS WITHOUT CULLING: Backface culling is disabled so wrist inside and back of arm are never hollow
        GLStateManager.glDisable(GL11.GL_LIGHTING);
        GLStateManager.glDisable(GL11.GL_BLEND);
        GLStateManager.glDisable(GL11.GL_ALPHA_TEST);
        GLStateManager.glEnable(GL11.GL_TEXTURE_2D);
        GLStateManager.glDisable(GL11.GL_CULL_FACE);
        mc.getTextureManager().bindTexture(skin);
        GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        // Check if physical hand maps to main hand (Visor f5add3b leftHanded parity)
        boolean isMainHand = isMainHand(isRight);
        ItemStack preview = com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.getActivePreviewItem();
        ItemStack heldItem = (preview != null) ? preview : (isMainHand
                ? (mc.thePlayer != null ? mc.thePlayer.getHeldItem() : null)
                : VRHotbarSelector.getInstance().getOffhandItemStack(mc));
        VRItemPoseDefaults.HandRenderState handState = getHandRenderState(mc, isMainHand, heldItem, preview);

        if (handState.showArm()) {
            int texH = GLStateManager.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
            boolean is64x64 = (texH >= 64);

            // Always draw arm skin matching the PHYSICAL side (isRight), never swapped by leftHanded!
            drawTexturedArmBox(isRight, isSlim, is64x64, false);

            // Draw Outer 3D Sleeve Layer (expanded by 0.25F with alpha transparency) if 64x64
            if (is64x64) {
                GLStateManager.glEnable(GL11.GL_BLEND);
                GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                GLStateManager.glEnable(GL11.GL_ALPHA_TEST);
                GLStateManager.glAlphaFunc(GL11.GL_GREATER, 0.1F);
                drawTexturedArmBox(isRight, isSlim, true, true);
                GLStateManager.glDisable(GL11.GL_ALPHA_TEST);
                GLStateManager.glDisable(GL11.GL_BLEND);
            }
        }

        GLStateManager.glPopMatrix(); // Pop arm matrix

        // Render Held Item / Block in Hand in Controller Root Space
        if (handState.showItem()) {
            renderHeldItem(pos, rot, isRight, isMainHand, mc);
        }
    }

    public static boolean isThaumometer(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        Item item = stack.getItem();
        String name = item.getClass().getName().toLowerCase();
        String unloc = (item.getUnlocalizedName() != null) ? item.getUnlocalizedName().toLowerCase() : "";
        return name.contains("thaumometer") || unloc.contains("thaumometer");
    }

    public static boolean isTinkersTool(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        Item item = stack.getItem();
        Class<?> cls = item.getClass();
        while (cls != null && cls != Object.class) {
            String cname = cls.getName().toLowerCase();
            if (cname.contains("toolcore")
                    || cname.startsWith("tconstruct.items.tools.")
                    || cname.startsWith("tconstruct.library.tools.")
                    || cname.startsWith("tconstruct.weaponry.")
                    || cname.startsWith("tconstruct.library.weaponry.")) {
                return true;
            }
            cls = cls.getSuperclass();
        }
        return false;
    }

    public enum VRItemCategory {
        BLOCK_3D,
        SWORD,
        TOOL,
        TINKER,
        BOW,
        TORCH,
        CONSUMABLE,
        GENERIC
    }

    public static VRItemCategory getItemCategory(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return VRItemCategory.GENERIC;
        Item item = stack.getItem();
        String name = item.getClass().getName().toLowerCase();
        String unloc = (item.getUnlocalizedName() != null) ? item.getUnlocalizedName().toLowerCase() : "";

        // Thaumometer: treat as TOOL (not block)
        if (isThaumometer(stack)) {
            return VRItemCategory.TOOL;
        }

        // Torch (upright flame) - check before 3D block
        if ((item instanceof ItemBlock && Block.getBlockFromItem(item) instanceof BlockTorch)
                || unloc.contains("torch") || name.contains("torch")) {
            return VRItemCategory.TORCH;
        }

        // Bow (vanilla + modded bows including EnumAction.bow & Tinkers' Construct bows) - check before tool
        if (com.gtnhvr.gameplay.tasks.VRTaskBow.isBowItem(stack) || name.contains("bow") || unloc.contains("bow")) {
            return VRItemCategory.BOW;
        }

        // Tinkers' Construct Tools & Weapons (ToolCore, broadswords, cleavers, hammers, pickaxes, etc.)
        if (isTinkersTool(stack)) {
            return VRItemCategory.TINKER;
        }

        // Sword (weapon: vanilla, modded swords)
        if (item instanceof ItemSword
                || name.contains("sword") || name.contains("weapon") || name.contains("rapier")
                || name.contains("cleaver") || name.contains("dagger") || name.contains("cutlass")
                || unloc.contains("sword") || unloc.contains("rapier") || unloc.contains("cleaver")) {
            return VRItemCategory.SWORD;
        }

        // Tools (pickaxes, axes, shovels, hoes, shears, full3d tools, hammers, lumber axes)
        if (item instanceof ItemTool || item instanceof ItemHoe || item instanceof ItemShears
                || item.isFull3D()
                || name.contains("tool") || name.contains("harvest") || name.contains("hammer")
                || name.contains("axe") || name.contains("pick") || name.contains("shovel")
                || name.contains("mattock") || name.contains("scythe") || name.contains("drill")
                || name.contains("chainsaw") || name.contains("wrench") || name.contains("crowbar")
                || unloc.contains("tool") || unloc.contains("pick") || unloc.contains("axe")
                || unloc.contains("shovel") || unloc.contains("hammer")) {
            return VRItemCategory.TOOL;
        }

        // 3D Block (solid cube or IItemRenderer equipped block)
        net.minecraftforge.client.IItemRenderer custom =
                net.minecraftforge.client.MinecraftForgeClient.getItemRenderer(stack, net.minecraftforge.client.IItemRenderer.ItemRenderType.EQUIPPED);
        if (custom != null && custom.shouldUseRenderHelper(net.minecraftforge.client.IItemRenderer.ItemRenderType.EQUIPPED, stack, net.minecraftforge.client.IItemRenderer.ItemRendererHelper.EQUIPPED_BLOCK)) {
            return VRItemCategory.BLOCK_3D;
        }
        if (stack.getItemSpriteNumber() == 0 && item instanceof ItemBlock) {
            Block block = Block.getBlockFromItem(item);
            if (block != null && RenderBlocks.renderItemIn3d(block.getRenderType())) {
                return VRItemCategory.BLOCK_3D;
            }
        }

        // Consumables (food, potions)
        if (item instanceof ItemFood || item instanceof ItemPotion
                || stack.getItemUseAction() == EnumAction.eat
                || stack.getItemUseAction() == EnumAction.drink) {
            return VRItemCategory.CONSUMABLE;
        }

        return VRItemCategory.GENERIC;
    }

    /**
     * Renders held items and blocks in controller root space with Visor 1:1 transforms and scale:
     * - 3D Blocks: ~0.16m mini-block resting neatly in palm, tilted towards eyes
     * - Swords: handle gripped in fist, blade extending forward along -Z aim ray (~0.42m)
     * - Tools (pickaxes, axes, shovels, hoes): handle anchored in fist, head forward (~0.39m)
     * - Bows: held vertically upright in fist (~0.38m)
     * - Torches: held upright in palm, flame on top (~0.24m)
     * - Generic items / consumables (food, potions, ingots, redstone, sticks): resting flat in palm (~0.20m)
     * - Full support for Tinkers' Construct (ToolCore) and modded Forge IItemRenderer items
     * - Multi-pass color tinting for GTNH / TConstruct tools and potions
     */
    private static java.lang.reflect.Field gtnhvr$bowItemInUseField;
    private static java.lang.reflect.Field gtnhvr$bowItemInUseCountField;
    private static boolean gtnhvr$bowUseFieldsSearched;

    private static void gtnhvr$findBowUseFields() {
        if (gtnhvr$bowUseFieldsSearched) return;
        gtnhvr$bowUseFieldsSearched = true;
        Class<?> type = net.minecraft.entity.player.EntityPlayer.class;
        while (type != null) {
            if (gtnhvr$bowItemInUseField == null) {
                for (String name : new String[] {"itemInUse", "field_71074_e"}) {
                    try {
                        gtnhvr$bowItemInUseField = type.getDeclaredField(name);
                        gtnhvr$bowItemInUseField.setAccessible(true);
                        break;
                    } catch (Throwable ignored) {}
                }
            }
            if (gtnhvr$bowItemInUseCountField == null) {
                for (String name : new String[] {"itemInUseCount", "field_71072_f"}) {
                    try {
                        gtnhvr$bowItemInUseCountField = type.getDeclaredField(name);
                        gtnhvr$bowItemInUseCountField.setAccessible(true);
                        break;
                    } catch (Throwable ignored) {}
                }
            }
            type = type.getSuperclass();
        }
    }

    /**
     * Draw the vanilla bow texture in the same pull stage as its physical VR string.
     * This is render-only: the player's actual item-use state is restored immediately.
     */
    private static void gtnhvr$renderHeldStackWithBowTension(Minecraft mc, ItemStack stack, int pass) {
        if (mc == null || mc.thePlayer == null || stack == null) return;

        if (!(stack.getItem() instanceof ItemBow)) {
            RenderManager.instance.itemRenderer.renderItem(mc.thePlayer, stack, pass);
            return;
        }

        com.gtnhvr.gameplay.tasks.VRTaskBow bow = com.gtnhvr.gameplay.tasks.VRTaskBow.getInstance();
        if (!bow.isDrawing() || !bow.isBowHeld(mc)
                || (bow.isBowInMainHand() ? mc.thePlayer.getHeldItem()
                    : VRHotbarSelector.getInstance().getOffhandItemStack(mc)) != stack) {
            RenderManager.instance.itemRenderer.renderItem(mc.thePlayer, stack, pass);
            return;
        }

        gtnhvr$findBowUseFields();
        if (gtnhvr$bowItemInUseField == null || gtnhvr$bowItemInUseCountField == null) {
            RenderManager.instance.itemRenderer.renderItem(mc.thePlayer, stack, pass);
            return;
        }

        Object oldStack = null;
        int oldCount = 0;
        boolean saved = false;
        try {
            oldStack = gtnhvr$bowItemInUseField.get(mc.thePlayer);
            oldCount = gtnhvr$bowItemInUseCountField.getInt(mc.thePlayer);
            saved = true;

            int maxUse = stack.getMaxItemUseDuration();
            int drawTicks = Math.max(0, Math.min(20, Math.round(bow.getTension() * 20.0F)));
            gtnhvr$bowItemInUseField.set(mc.thePlayer, stack);
            gtnhvr$bowItemInUseCountField.setInt(mc.thePlayer, Math.max(0, maxUse - drawTicks));
        } catch (Throwable ignored) {
            // Fall back to the normal item icon when reflective use-state fields are unavailable.
        }

        try {
            RenderManager.instance.itemRenderer.renderItem(mc.thePlayer, stack, pass);
        } finally {
            if (saved) {
                try {
                    gtnhvr$bowItemInUseField.set(mc.thePlayer, oldStack);
                    gtnhvr$bowItemInUseCountField.setInt(mc.thePlayer, oldCount);
                } catch (Throwable ignored) {}
            }
        }
    }

    /**
     * Computes the room-space pose of the Thaumometer when held (supports both 1-hand and 2-hand grip).
     * Local -Z of the returned rotation points perpendicular through the glass into the world.
     */
    private static boolean computeThaumometerPose(Vector3f handPos, Quaternionf handRot, boolean isRight,
                                                  com.gtnhvr.settings.ItemHandOffset offset,
                                                  Vector3f outPos, Quaternionf outRot) {
        VRControllerHandler handler = VRControllerHandler.getInstance();
        float mirror = isRight ? 1.0F : -1.0F;
        if (handler.isLeftHandTracked() && handler.isRightHandTracked()) {
            Vector3f lPos = handler.getLeftHandPos();
            Vector3f rPos = handler.getRightHandPos();
            if (lPos != null && rPos != null) {
                outPos.set(lPos).add(rPos).mul(0.5F);
                Vector3f right = new Vector3f(rPos).sub(lPos);
                if (right.lengthSquared() > 1e-5F) {
                    right.normalize();
                    Quaternionf lRot = handler.getLeftHandRot();
                    Quaternionf rRot = handler.getRightHandRot();
                    Vector3f handsFwd = new Vector3f();
                    if (lRot != null && rRot != null) {
                        Vector3f lf = lRot.transform(new Vector3f(0.0F, 0.0F, -1.0F), new Vector3f());
                        Vector3f rf = rRot.transform(new Vector3f(0.0F, 0.0F, -1.0F), new Vector3f());
                        handsFwd.set(lf).add(rf);
                    } else {
                        handRot.transform(new Vector3f(0.0F, 0.0F, -1.0F), handsFwd);
                    }
                    if (handsFwd.lengthSquared() < 1e-5F) {
                        handsFwd.set(0.0F, 0.0F, -1.0F);
                    } else {
                        handsFwd.normalize();
                    }
                    // right (+X) x handsFwd (-Z) = up (+Y), tilting naturally with wrists up/down
                    Vector3f up = new Vector3f(right).cross(handsFwd);
                    if (up.lengthSquared() < 1e-5F) {
                        up.set(0.0F, 1.0F, 0.0F);
                    } else {
                        up.normalize();
                    }
                    // up (+Y) x right (+X) = -Z (forward into world, perpendicular to glass)
                    Vector3f fwd = new Vector3f(up).cross(right).normalize();
                    org.joml.Matrix4f mat = new org.joml.Matrix4f().set(
                            right.x, right.y, right.z, 0.0F,
                            up.x, up.y, up.z, 0.0F,
                            -fwd.x, -fwd.y, -fwd.z, 0.0F,
                            0.0F, 0.0F, 0.0F, 1.0F
                    );
                    outRot.setFromUnnormalized(mat);
                    if (offset != null) {
                        outRot.rotateY((float) Math.toRadians(mirror * offset.yaw));
                        outRot.rotateX((float) Math.toRadians(offset.pitch));
                        outRot.rotateZ((float) Math.toRadians(mirror * offset.roll));
                    }
                    return true;
                }
            }
        }

        // Single-handed Thaumometer pose: upright in front of fist, glass facing player (+Z), scan normal (-Z)
        Vector3f localOffset = new Vector3f(
                mirror * (0.015F + (offset != null ? offset.posX : 0.0F)),
                0.065F + (offset != null ? offset.posY : 0.0F),
                -0.080F + (offset != null ? offset.posZ : 0.0F)
        );
        handRot.transform(localOffset);
        outPos.set(handPos).add(localOffset);
        outRot.set(handRot);
        if (offset != null) {
            outRot.rotateY((float) Math.toRadians(mirror * offset.yaw));
            outRot.rotateX((float) Math.toRadians(offset.pitch));
            outRot.rotateZ((float) Math.toRadians(mirror * offset.roll));
        }
        return false;
    }

    public static boolean getActiveThaumometerPose(Minecraft mc, Vector3f outPos, Quaternionf outRot, float[] outScale) {
        if (mc == null || mc.thePlayer == null) return false;
        boolean rightIsThaumo = isThaumometer(mc.thePlayer.getHeldItem());
        boolean leftIsThaumo = !rightIsThaumo && isThaumometer(VRHotbarSelector.getInstance().getOffhandItemStack(mc));
        if (!rightIsThaumo && !leftIsThaumo) return false;

        VRControllerHandler handler = VRControllerHandler.getInstance();
        boolean isRight = rightIsThaumo;
        if (isRight && !handler.isRightHandTracked()) return false;
        if (!isRight && !handler.isLeftHandTracked()) return false;

        Vector3f handPos = isRight ? handler.getRightHandPos() : handler.getLeftHandPos();
        Quaternionf handRot = isRight ? handler.getRightHandRot() : handler.getLeftHandRot();
        if (handPos == null || handRot == null) return false;

        com.gtnhvr.settings.ItemHandOffset offset = VRClientSettings.getHandOffset(
                com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory.TOOLS, isRight);
        boolean twoHanded = computeThaumometerPose(handPos, handRot, isRight, offset, outPos, outRot);
        if (outScale != null && outScale.length > 0) {
            outScale[0] = (twoHanded ? 0.48F : 0.36F) * Math.max(0.1F, offset.scale);
        }
        return true;
    }

    public static void applyQuaternionRotationPublic(Quaternionf rot) {
        applyQuaternionRotation(rot);
    }

    /**
     * Returns the Minecraft world-space direction perpendicular to the held Thaumometer glass
     * (from the player's side through the purple lens into the world), or null if not holding one.
     */
    public static Vector3f getThaumometerScanDirWorld(Minecraft mc) {
        if (mc == null || mc.thePlayer == null || mc.currentScreen != null) return null;
        ItemStack main = mc.thePlayer.getHeldItem();
        boolean rightIsThaumo = isThaumometer(main);
        boolean leftIsThaumo = !rightIsThaumo && isThaumometer(VRHotbarSelector.getInstance().getOffhandItemStack(mc));
        if (!rightIsThaumo && !leftIsThaumo) return null;

        VRControllerHandler handler = VRControllerHandler.getInstance();
        boolean isRight = rightIsThaumo;
        if (isRight && !handler.isRightHandTracked()) return null;
        if (!isRight && !handler.isLeftHandTracked()) return null;

        Vector3f handPos = isRight ? handler.getRightHandPos() : handler.getLeftHandPos();
        Quaternionf handRot = isRight ? handler.getRightHandRot() : handler.getLeftHandRot();
        if (handPos == null || handRot == null) return null;

        com.gtnhvr.settings.ItemHandOffset offset = VRClientSettings.getHandOffset(
                com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory.TOOLS, isRight);
        Vector3f dummyPos = new Vector3f();
        Quaternionf thaumoRot = new Quaternionf();
        computeThaumometerPose(handPos, handRot, isRight, offset, dummyPos, thaumoRot);

        Vector3f roomDir = thaumoRot.transform(new Vector3f(0.0F, 0.0F, -1.0F), new Vector3f());
        return com.gtnhvr.HeadPoseController.roomDirToWorldDir(roomDir);
    }

    /**
     * Renders a physical bowstring from the bow's upper/lower limb tips to the string-pulling hand,
     * plus a 3D nocked arrow shaft extending from the string hand along the aim direction.
     */
    private static void renderPhysicalBowStringAndArrow(Vector3f bowPos, Quaternionf bowRot, boolean bowIsRight,
                                                        com.gtnhvr.gameplay.tasks.VRTaskBow bowTask) {
        VRControllerHandler handler = VRControllerHandler.getInstance();
        Vector3f stringPos = bowIsRight ? handler.getLeftHandPos() : handler.getRightHandPos();
        if (stringPos == null) return;

        Vector3f topTip = bowRot.transform(new Vector3f(0.0F, 0.28F, 0.03F), new Vector3f()).add(bowPos);
        Vector3f botTip = bowRot.transform(new Vector3f(0.0F, -0.28F, 0.03F), new Vector3f()).add(bowPos);
        Vector3f aimDir = bowTask.getAimRoomDir();
        Vector3f arrowTip = new Vector3f(stringPos).add(new Vector3f(aimDir).mul(0.58F));
        Vector3f arrowTail = new Vector3f(stringPos);

        GLStateManager.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_LINE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GLStateManager.glDisable(GL11.GL_TEXTURE_2D);
        GLStateManager.glDisable(GL11.GL_LIGHTING);

        // 1. Stretched bowstring (V-shape from both limb tips to string hand)
        GLStateManager.glLineWidth(2.5F);
        GLStateManager.glColor4f(0.90F, 0.88F, 0.82F, 0.95F);
        GLStateManager.glBegin(GL11.GL_LINE_STRIP);
        GLStateManager.glVertex3f(topTip.x, topTip.y, topTip.z);
        GLStateManager.glVertex3f(stringPos.x, stringPos.y, stringPos.z);
        GLStateManager.glVertex3f(botTip.x, botTip.y, botTip.z);
        GLStateManager.glEnd();

        // 2. Nocked arrow shaft + flint arrowhead
        GLStateManager.glLineWidth(4.0F);
        GLStateManager.glColor4f(0.55F, 0.38F, 0.20F, 1.0F);
        GLStateManager.glBegin(GL11.GL_LINES);
        GLStateManager.glVertex3f(arrowTail.x, arrowTail.y, arrowTail.z);
        GLStateManager.glVertex3f(arrowTip.x, arrowTip.y, arrowTip.z);
        GLStateManager.glEnd();

        // Arrowhead marker at tip
        Vector3f headBase = new Vector3f(arrowTip).sub(new Vector3f(aimDir).mul(0.06F));
        GLStateManager.glLineWidth(6.0F);
        GLStateManager.glColor4f(0.75F, 0.78F, 0.82F, 1.0F);
        GLStateManager.glBegin(GL11.GL_LINES);
        GLStateManager.glVertex3f(headBase.x, headBase.y, headBase.z);
        GLStateManager.glVertex3f(arrowTip.x, arrowTip.y, arrowTip.z);
        GLStateManager.glEnd();

        GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GLStateManager.glPopAttrib();
    }

    /**
     * Maps a physical controller side ({@code isRight}) to the logical main/offhand slot,
     * fixing the left-handed arm/item swap bug from Visor commit f5add3b.
     */
    public static boolean isMainHand(boolean isRight) {
        return VRClientSettings.leftHanded ? !isRight : isRight;
    }

    /**
     * Computes Visor's {@link VRItemPoseDefaults.HandRenderState} for a hand.
     */
    private static VRItemPoseDefaults.HandRenderState getHandRenderState(
            Minecraft mc, boolean isMainHand, ItemStack heldItem, ItemStack preview) {
        if (preview != null) {
            return VRItemPoseDefaults.HandRenderState.WORLD_HAND_NORMAL;
        }
        if (com.gtnhvr.gameplay.tasks.VRTaskBow.isBowItem(heldItem)) {
            return VRItemPoseDefaults.HandRenderState.WORLD_HAND_ITEM_ONLY;
        }
        com.gtnhvr.gameplay.tasks.VRTaskBow bowTask = com.gtnhvr.gameplay.tasks.VRTaskBow.getInstance();
        if (bowTask.isNotched() && bowTask.isBowHeld(mc) && isMainHand != bowTask.isBowInMainHand()) {
            return VRItemPoseDefaults.HandRenderState.WORLD_HAND_NO_ITEM;
        }
        return VRItemPoseDefaults.HandRenderState.WORLD_HAND_NORMAL;
    }

    private static void renderHeldItem(Vector3f pos, Quaternionf rot, boolean isRight, boolean isMainHand, Minecraft mc) {
        if (mc == null) return;
        ItemStack preview = com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.getActivePreviewItem();
        ItemStack heldItem;
        if (preview != null) {
            heldItem = preview;
        } else {
            heldItem = isMainHand
                    ? (mc.thePlayer != null ? mc.thePlayer.getHeldItem() : null)
                    : VRHotbarSelector.getInstance().getOffhandItemStack(mc);
        }

        if (heldItem == null || heldItem.getItem() == null) return;

        // VisorEssentials HandRenderState.WORLD_HAND_NO_ITEM: hide offhand item while bow is notched/drawing.
        com.gtnhvr.gameplay.tasks.VRTaskBow bowTask = com.gtnhvr.gameplay.tasks.VRTaskBow.getInstance();
        if (preview == null && bowTask.isNotched() && bowTask.isBowHeld(mc) && isMainHand != bowTask.isBowInMainHand()) {
            return;
        }

        // Two-handed Thaumometer occupies both hands; suppress the other hand's item so it doesn't poke through the glass.
        if (preview == null && mc.thePlayer != null) {
            VRControllerHandler handler = VRControllerHandler.getInstance();
            if (handler.isLeftHandTracked() && handler.isRightHandTracked()) {
                boolean mainIsThaumo = isThaumometer(mc.thePlayer.getHeldItem());
                boolean offIsThaumo = isThaumometer(VRHotbarSelector.getInstance().getOffhandItemStack(mc));
                if ((mainIsThaumo && !isMainHand) || (!mainIsThaumo && offIsThaumo && isMainHand)) {
                    return;
                }
            }
        }

        VRItemCategory category = getItemCategory(heldItem);
        com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory offsetCat =
                switch (category) {
                    case BLOCK_3D -> com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory.BLOCKS;
                    case SWORD -> com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory.SWORDS;
                    case TOOL -> com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory.TOOLS;
                    case TINKER -> com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory.TINKER;
                    case TORCH -> com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory.TORCHES;
                    case BOW -> com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory.BOWS;
                    case CONSUMABLE, GENERIC -> com.gtnhvr.gui.settings.categories.controls.VRSettingsItemOffsets.OffsetCategory.ITEMS;
                };
        com.gtnhvr.settings.ItemHandOffset offset = VRClientSettings.getHandOffset(offsetCat, isRight);
        float mirror = isRight ? 1.0F : -1.0F;
        boolean isThaumo = isThaumometer(heldItem);

        GLStateManager.glPushMatrix();

        try {
            GLStateManager.glEnable(GL11.GL_BLEND);
            GLStateManager.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GLStateManager.glEnable(GL11.GL_ALPHA_TEST);
            GLStateManager.glAlphaFunc(GL11.GL_GREATER, 0.1F);
            GLStateManager.glDisable(GL11.GL_CULL_FACE);
            GLStateManager.glEnable(GL11.GL_DEPTH_TEST);
            GLStateManager.glDepthFunc(GL11.GL_LEQUAL);
            GLStateManager.glDepthMask(true);
            GLStateManager.glEnable(GL12.GL_RESCALE_NORMAL);
            RenderHelper.enableStandardItemLighting();

            int brightness = (mc.thePlayer != null) ? mc.thePlayer.getBrightnessForRender(1.0F) : 0xF000F0;
            int lightX = brightness % 65536;
            int lightY = brightness / 65536;
            GLStateManager.glMultiTexCoord2f(OpenGlHelper.lightmapTexUnit, (float) lightX, (float) lightY);
            GLStateManager.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

            if (isThaumo) {
                Vector3f tPos = new Vector3f();
                Quaternionf tRot = new Quaternionf();
                boolean twoHanded = computeThaumometerPose(pos, rot, isRight, offset, tPos, tRot);

                // In two-handed mode, render once from whichever hand holds the Thaumometer
                if (twoHanded && preview == null && mc.thePlayer != null) {
                    boolean mainIsThaumo = isThaumometer(mc.thePlayer.getHeldItem());
                    if ((mainIsThaumo && !isMainHand) || (!mainIsThaumo && isMainHand)) {
                        return;
                    }
                }

                GLStateManager.glTranslatef(tPos.x, tPos.y, tPos.z);
                applyQuaternionRotation(tRot);
                float thaumoScale = (twoHanded ? 0.48F : 0.36F) * Math.max(0.1F, offset.scale);
                GLStateManager.glScalef(thaumoScale, thaumoScale, thaumoScale);
                // scanner.obj has glass normal along +Y; +90° around X puts glass facing +Z (player)
                GLStateManager.glRotatef(90.0F, 1.0F, 0.0F, 0.0F);

                net.minecraftforge.client.IItemRenderer customRenderer =
                        net.minecraftforge.client.MinecraftForgeClient.getItemRenderer(heldItem, net.minecraftforge.client.IItemRenderer.ItemRenderType.ENTITY);
                if (customRenderer != null) {
                    mc.getTextureManager().bindTexture(mc.getTextureManager().getResourceLocation(heldItem.getItemSpriteNumber()));
                    RenderBlocks rb = RenderBlocks.getInstance();
                    if (rb == null && mc.theWorld != null) {
                        rb = new RenderBlocks(mc.theWorld);
                    }
                    customRenderer.renderItem(net.minecraftforge.client.IItemRenderer.ItemRenderType.ENTITY, heldItem, rb, mc.thePlayer);
                }
                return;
            }

            // 1. Controller Root Space
            boolean drawingThisBow = (category == VRItemCategory.BOW && preview == null
                    && bowTask.isDrawing() && bowTask.isBowInMainHand() == isMainHand);
            if (drawingThisBow) {
                float gunAngle = VRControllerHandler.getInstance().getControllerGunAngle(isRight);
                Quaternionf bowWorldRot = new Quaternionf(rot)
                        .rotateZ((float) Math.toRadians(mirror * (-10.0F + offset.roll)))
                        .rotateY((float) Math.toRadians(mirror * offset.yaw))
                        .rotateX((float) Math.toRadians(gunAngle - VRItemPoseDefaults.DEFAULT_GUN_ANGLE + offset.pitch));
                Vector3f bowAnchorPos = new Vector3f(mirror * (0.06F + offset.posX), offset.posY, -0.08F + offset.posZ);
                rot.transform(bowAnchorPos).add(pos);
                renderPhysicalBowStringAndArrow(bowAnchorPos, bowWorldRot, isRight, bowTask);
            }

            GLStateManager.glTranslatef(pos.x, pos.y, pos.z);
            applyQuaternionRotation(rot);

            // 2. Symmetric Hand Grip Anchor + Visor default pose + User Calibration Offset
            VRItemPoseDefaults.TransformType visorType = VRItemPoseDefaults.classify(heldItem);
            VRItemPoseDefaults.PoseParams def = VRItemPoseDefaults.computeDefaults(visorType, mirror);
            if (category == VRItemCategory.BOW) {
                // VisorEssentials BowItemPose: gunAngle - DEFAULT_GUN_ANGLE pitch, -10 deg inward roll
                float gunAngle = VRControllerHandler.getInstance().getControllerGunAngle(isRight);
                GLStateManager.glTranslatef(def.translateX + mirror * offset.posX, def.translateY + offset.posY, def.translateZ + offset.posZ);
                GLStateManager.glRotatef(def.roll + mirror * offset.roll, 0.0F, 0.0F, 1.0F);
                if (offset.yaw != 0.0F) GLStateManager.glRotatef(mirror * offset.yaw, 0.0F, 1.0F, 0.0F);
                GLStateManager.glRotatef(gunAngle - VRItemPoseDefaults.DEFAULT_GUN_ANGLE + offset.pitch, 1.0F, 0.0F, 0.0F);
            } else {
                GLStateManager.glTranslatef(def.translateX + mirror * offset.posX, def.translateY + offset.posY, def.translateZ + offset.posZ);
                if (def.prePitch != 0.0F) GLStateManager.glRotatef(def.prePitch, 1.0F, 0.0F, 0.0F);
                GLStateManager.glRotatef(def.roll + mirror * offset.roll, 0.0F, 0.0F, 1.0F);
                if (def.yaw != 0.0F || offset.yaw != 0.0F) GLStateManager.glRotatef(def.yaw + mirror * offset.yaw, 0.0F, 1.0F, 0.0F);
                if (def.pitch != 0.0F || offset.pitch != 0.0F) GLStateManager.glRotatef(def.pitch + offset.pitch, 1.0F, 0.0F, 0.0F);
            }

            // 3. Determine renderer path (always prefer EQUIPPED over EQUIPPED_FIRST_PERSON to avoid flat-screen hacks)
            net.minecraftforge.client.IItemRenderer customRenderer =
                    net.minecraftforge.client.MinecraftForgeClient.getItemRenderer(heldItem, net.minecraftforge.client.IItemRenderer.ItemRenderType.EQUIPPED);

            if (customRenderer != null) {
                mc.getTextureManager().bindTexture(mc.getTextureManager().getResourceLocation(heldItem.getItemSpriteNumber()));
                RenderBlocks rb = RenderBlocks.getInstance();
                if (rb == null && mc.theWorld != null) {
                    rb = new RenderBlocks(mc.theWorld);
                }

                boolean isEquippedBlock = customRenderer.shouldUseRenderHelper(
                        net.minecraftforge.client.IItemRenderer.ItemRenderType.EQUIPPED,
                        heldItem,
                        net.minecraftforge.client.IItemRenderer.ItemRendererHelper.EQUIPPED_BLOCK);

                if (isEquippedBlock) {
                    float s = 0.22F * Math.max(0.1F, offset.scale);
                    GLStateManager.glTranslatef(0.0F, 0.035F, -0.080F);
                    GLStateManager.glScalef(s, s, s);
                    GLStateManager.glTranslatef(-0.5F, -0.5F, -0.5F);
                    customRenderer.renderItem(net.minecraftforge.client.IItemRenderer.ItemRenderType.EQUIPPED, heldItem, rb, mc.thePlayer);
                } else {
                    VRItemAutoAnalyzer.AnalyzedPose analyzed = VRItemAutoAnalyzer.getOrAnalyze3D(mc, heldItem, customRenderer, rb, category);
                    VRItemAutoAnalyzer.GripStance stance = VRItemAutoAnalyzer.getEffectiveStance(heldItem, category);
                    float targetMeters = switch (stance) {
                        case SWING -> (category == VRItemCategory.TINKER) ? 0.38F : (category == VRItemCategory.SWORD ? 0.56F : 0.44F);
                        case THRUST -> (category == VRItemCategory.BOW) ? 0.55F : 0.42F;
                        case UPRIGHT -> 0.34F;
                        case BLOCK -> 0.22F;
                        case PALM -> 0.18F;
                    };
                    float normScale = Math.max(0.10F, Math.min(1.40F, targetMeters / analyzed.span));
                    float s = normScale * Math.max(0.1F, offset.scale);

                    if (stance == VRItemAutoAnalyzer.GripStance.PALM) {
                        GLStateManager.glTranslatef(0.0F, 0.020F, -0.050F);
                    }
                    GLStateManager.glScalef(s, s, s);

                    if (stance == VRItemAutoAnalyzer.GripStance.SWING) {
                        GLStateManager.glRotatef(-35.0F, 1.0F, 0.0F, 0.0F);
                    } else if (stance == VRItemAutoAnalyzer.GripStance.THRUST && category != VRItemCategory.BOW) {
                        GLStateManager.glRotatef(-72.0F, 1.0F, 0.0F, 0.0F);
                    }

                    if (stance == VRItemAutoAnalyzer.GripStance.PALM) {
                        GLStateManager.glRotatef(90.0F, 0.0F, 1.0F, 0.0F);
                        GLStateManager.glRotatef(20.0F, 1.0F, 0.0F, 0.0F);
                        GLStateManager.glTranslatef(-analyzed.pivotX, -analyzed.pivotY, -analyzed.pivotZ);
                    } else if (category == VRItemCategory.BOW) {
                        // Align bow limbs vertically (+Y/-Y) with belly facing forward (-Z)
                        GLStateManager.glRotatef(-90.0F, 0.0F, 1.0F, 0.0F);
                        if (isTinkersTool(heldItem)) {
                            GLStateManager.glRotatef(45.0F, 0.0F, 0.0F, 1.0F);
                            GLStateManager.glTranslatef(0.22F, -0.47F, 0.03125F);
                        } else {
                            GLStateManager.glRotatef(90.0F - analyzed.xyAngleDeg, 0.0F, 0.0F, 1.0F);
                            GLStateManager.glTranslatef(-analyzed.pivotX, -analyzed.pivotY, -analyzed.pivotZ);
                        }
                    } else {
                        // Align model elongation axis to +Y and put flat face in YZ plane (+X -> -Z forward so axe blades face away from player)
                        GLStateManager.glRotatef(90.0F, 0.0F, 1.0F, 0.0F);
                        if (Math.abs(90.0F - analyzed.zyAngleDeg) > 15.0F) {
                            GLStateManager.glRotatef(analyzed.zyAngleDeg - 90.0F, 1.0F, 0.0F, 0.0F);
                        }
                        GLStateManager.glRotatef(90.0F - analyzed.xyAngleDeg, 0.0F, 0.0F, 1.0F);
                        GLStateManager.glTranslatef(-analyzed.pivotX, -analyzed.pivotY, -analyzed.pivotZ);
                    }
                    customRenderer.renderItem(net.minecraftforge.client.IItemRenderer.ItemRenderType.EQUIPPED, heldItem, rb, mc.thePlayer);
                }
            } else if (RenderManager.instance != null && RenderManager.instance.itemRenderer != null) {
                Item item = heldItem.getItem();
                Block block = (heldItem.getItemSpriteNumber() == 0 && item instanceof ItemBlock)
                        ? Block.getBlockFromItem(item) : null;
                boolean isBlock3d = (block != null && RenderBlocks.renderItemIn3d(block.getRenderType()));

                if (isBlock3d) {
                    // RenderBlocks.renderBlockAsItem renders centered at (0, 0, 0) in [-0.5..+0.5]^3
                    float s = 0.22F * Math.max(0.1F, offset.scale);
                    GLStateManager.glTranslatef(0.0F, 0.035F, -0.080F);
                    GLStateManager.glScalef(s, s, s);
                } else {
                    // Auto-analyzed 2D sprite bounds, elongation axis, and grip pivot
                    VRItemAutoAnalyzer.AnalyzedPose analyzed = VRItemAutoAnalyzer.getOrAnalyze2D(mc, heldItem, category);
                    VRItemAutoAnalyzer.GripStance stance = VRItemAutoAnalyzer.getEffectiveStance(heldItem, category);
                    float targetMeters = switch (stance) {
                        case SWING -> (category == VRItemCategory.SWORD) ? 0.62F : 0.52F;
                        case THRUST -> (category == VRItemCategory.BOW) ? 0.55F : 0.48F;
                        case UPRIGHT -> 0.34F;
                        case BLOCK -> 0.22F;
                        case PALM -> 0.16F;
                    };
                    float normScale = Math.max(0.10F, Math.min(1.40F, targetMeters / analyzed.span));
                    float s = normScale * Math.max(0.1F, offset.scale);

                    if (stance == VRItemAutoAnalyzer.GripStance.PALM) {
                        GLStateManager.glTranslatef(0.0F, 0.020F, -0.050F);
                    }
                    GLStateManager.glScalef(s, s, s);

                    if (category == VRItemCategory.BOW) {
                        // Vanilla 2D bow: wood grip at (0.28, 0.72), limbs along +45° -> Ry(-90) * Rz(+45) puts limbs vertical and belly facing -Z
                        GLStateManager.glRotatef(-90.0F, 0.0F, 1.0F, 0.0F);
                        GLStateManager.glRotatef(45.0F, 0.0F, 0.0F, 1.0F);
                        GLStateManager.glTranslatef(-0.28F, -0.72F, 0.03125F);
                    } else {
                        if (stance == VRItemAutoAnalyzer.GripStance.SWING) {
                            GLStateManager.glRotatef(-35.0F, 1.0F, 0.0F, 0.0F);
                        } else if (stance == VRItemAutoAnalyzer.GripStance.THRUST) {
                            GLStateManager.glRotatef(-72.0F, 1.0F, 0.0F, 0.0F);
                        }

                        GLStateManager.glRotatef(90.0F, 0.0F, 1.0F, 0.0F);
                        if (stance == VRItemAutoAnalyzer.GripStance.PALM) {
                            GLStateManager.glRotatef(20.0F, 1.0F, 0.0F, 0.0F);
                        } else {
                            GLStateManager.glRotatef(90.0F - analyzed.xyAngleDeg, 0.0F, 0.0F, 1.0F);
                        }
                        GLStateManager.glTranslatef(-analyzed.pivotX, -analyzed.pivotY, -analyzed.pivotZ);
                    }

                    // Exact inverse of ItemRenderer.renderItem() 2D transform:
                    // T(0.9375, 0.0625, 0) * Rz(25) * Ry(-50) * S(1/1.5) * T(0, 0.3, 0)
                    GLStateManager.glTranslatef(0.9375F, 0.0625F, 0.0F);
                    GLStateManager.glRotatef(25.0F, 0.0F, 0.0F, 1.0F);
                    GLStateManager.glRotatef(-50.0F, 0.0F, 1.0F, 0.0F);
                    float invVanilla = 1.0F / 1.5F;
                    GLStateManager.glScalef(invVanilla, invVanilla, invVanilla);
                    GLStateManager.glTranslatef(0.0F, 0.3F, 0.0F);
                }

                int passes = heldItem.getItem().getRenderPasses(heldItem.getItemDamage());
                for (int pass = 0; pass < passes; ++pass) {
                    int color = heldItem.getItem().getColorFromItemStack(heldItem, pass);
                    float cr = (float) (color >> 16 & 255) / 255.0F;
                    float cg = (float) (color >> 8 & 255) / 255.0F;
                    float cb = (float) (color & 255) / 255.0F;
                    GLStateManager.glColor4f(cr, cg, cb, 1.0F);
                    gtnhvr$renderHeldStackWithBowTension(mc, heldItem, pass);
                }
            }
        } catch (Throwable ignored) {}

        RenderHelper.disableStandardItemLighting();
        GLStateManager.glDisable(GL12.GL_RESCALE_NORMAL);
        GLStateManager.glDisable(GL11.GL_ALPHA_TEST);
        GLStateManager.glPopMatrix();
    }

    /**
     * Draws a 4x12x4 (or 3x12x4 for slim Alex) arm cuboid with standard Minecraft skin texture coordinates:
     * - Right Arm: (40, 16), Right Sleeve: (40, 32)
     * - Left Arm: (32, 48), Left Sleeve: (48, 48) for 64x64 skins
     * - Left Arm mirrored (40, 16) for legacy 64x32 Steve skins
     * - Hand cap is mapped to the bottom face UVs, elbow cap to top face UVs.
     * - Supports sleeve expansion (+0.25F or +0.20F slim).
     */
    private static void drawTexturedArmBox(boolean isRight, boolean isSlim, boolean is64x64, boolean isSleeve) {
        float tw = 64.0F;
        float th = is64x64 ? 64.0F : 32.0F;

        float baseU;
        float baseV;

        if (isRight) {
            baseU = 40.0F;
            baseV = isSleeve ? 32.0F : 16.0F;
        } else {
            if (is64x64) {
                baseU = isSleeve ? 48.0F : 32.0F;
                baseV = 48.0F;
            } else {
                if (isSleeve) return; // Legacy 64x32 skins do not have a sleeve layer
                baseU = 40.0F;
                baseV = 16.0F;
            }
        }

        float w = isSlim ? 3.0F : 4.0F;
        float d = 4.0F;
        float h = 12.0F;

        float u0 = baseU / tw;
        float u1 = (baseU + d) / tw;
        float u2 = (baseU + d + w) / tw;
        float u3 = (baseU + d + w + d) / tw;
        float u4 = (baseU + d + w + d + w) / tw;

        float v0 = baseV / th;
        float v1 = (baseV + d) / th;
        float v2 = (baseV + d + h) / th;

        // Legacy 64x32 Steve skin: mirror U for the left arm
        if (!isRight && !is64x64) {
            float temp = u0; u0 = u4; u4 = temp;
            temp = u1; u1 = u3; u3 = temp;
        }

        // Determine UV ranges for Left Face (X = x0) and Right Face (X = x1):
        // In player space looking at hand:
        // Right Arm: Inner face (with thumb) is towards body (-X = x0), Outer face is away (+X = x1).
        // Left Arm (64x64): Outer face is away (-X = x0), Inner face (with thumb) is towards body (+X = x1).
        float uLeft0, uLeft1;
        float uRight0, uRight1;
        if (isRight || is64x64) {
            uLeft0 = u2;  uLeft1 = u3; // Inner face (thumb) for right arm; Outer face for left arm 64x64
            uRight0 = u0; uRight1 = u1; // Outer face for right arm; Inner face (thumb) for left arm 64x64
        } else {
            // Legacy 64x32 Steve mirrored left arm
            uLeft0 = u0;  uLeft1 = u1;
            uRight0 = u2; uRight1 = u3;
        }

        float x0 = isSlim ? -1.5F : -2.0F;
        float x1 = isSlim ?  1.5F :  2.0F;
        float y0 = -10.0F; // forearm towards elbow
        float y1 =   2.0F; // wrist / hand
        float z0 = -2.0F;
        float z1 =  2.0F;

        if (isSleeve) {
            float expand = isSlim ? 0.20F : 0.25F;
            x0 -= expand; x1 += expand;
            y0 -= expand; y1 += expand;
            z0 -= expand; z1 += expand;
        }

        GLStateManager.glBegin(GL11.GL_QUADS);

        // Front Face: u1..u2, v1..v2 (y0 = elbow / v1, y1 = wrist / v2)
        GLStateManager.glNormal3f(0.0F, 0.0F, 1.0F);
        GLStateManager.glTexCoord2f(u1, v1); GLStateManager.glVertex3f(x0, y0, z1);
        GLStateManager.glTexCoord2f(u2, v1); GLStateManager.glVertex3f(x1, y0, z1);
        GLStateManager.glTexCoord2f(u2, v2); GLStateManager.glVertex3f(x1, y1, z1);
        GLStateManager.glTexCoord2f(u1, v2); GLStateManager.glVertex3f(x0, y1, z1);

        // Back Face: u3..u4, v1..v2 (y0 = elbow / v1, y1 = wrist / v2)
        GLStateManager.glNormal3f(0.0F, 0.0F, -1.0F);
        GLStateManager.glTexCoord2f(u3, v1); GLStateManager.glVertex3f(x1, y0, z0);
        GLStateManager.glTexCoord2f(u4, v1); GLStateManager.glVertex3f(x0, y0, z0);
        GLStateManager.glTexCoord2f(u4, v2); GLStateManager.glVertex3f(x0, y1, z0);
        GLStateManager.glTexCoord2f(u3, v2); GLStateManager.glVertex3f(x1, y1, z0);

        // Hand End Cap (at Y = y1, pointing towards fingers): Bottom Face UVs u2..u3, v0..v1
        GLStateManager.glNormal3f(0.0F, 1.0F, 0.0F);
        GLStateManager.glTexCoord2f(u2, v0); GLStateManager.glVertex3f(x0, y1, z1);
        GLStateManager.glTexCoord2f(u3, v0); GLStateManager.glVertex3f(x1, y1, z1);
        GLStateManager.glTexCoord2f(u3, v1); GLStateManager.glVertex3f(x1, y1, z0);
        GLStateManager.glTexCoord2f(u2, v1); GLStateManager.glVertex3f(x0, y1, z0);

        // Elbow End Cap (at Y = y0, pointing backward to elbow): Top Face UVs u1..u2, v0..v1
        GLStateManager.glNormal3f(0.0F, -1.0F, 0.0F);
        GLStateManager.glTexCoord2f(u1, v0); GLStateManager.glVertex3f(x0, y0, z0);
        GLStateManager.glTexCoord2f(u2, v0); GLStateManager.glVertex3f(x1, y0, z0);
        GLStateManager.glTexCoord2f(u2, v1); GLStateManager.glVertex3f(x1, y0, z1);
        GLStateManager.glTexCoord2f(u1, v1); GLStateManager.glVertex3f(x0, y0, z1);

        // Left Side Face (X = x0, normal -1, 0, 0):
        GLStateManager.glNormal3f(-1.0F, 0.0F, 0.0F);
        GLStateManager.glTexCoord2f(uLeft0, v1); GLStateManager.glVertex3f(x0, y0, z0);
        GLStateManager.glTexCoord2f(uLeft1, v1); GLStateManager.glVertex3f(x0, y0, z1);
        GLStateManager.glTexCoord2f(uLeft1, v2); GLStateManager.glVertex3f(x0, y1, z1);
        GLStateManager.glTexCoord2f(uLeft0, v2); GLStateManager.glVertex3f(x0, y1, z0);

        // Right Side Face (X = x1, normal +1, 0, 0):
        GLStateManager.glNormal3f(1.0F, 0.0F, 0.0F);
        GLStateManager.glTexCoord2f(uRight0, v1); GLStateManager.glVertex3f(x1, y0, z1);
        GLStateManager.glTexCoord2f(uRight1, v1); GLStateManager.glVertex3f(x1, y0, z0);
        GLStateManager.glTexCoord2f(uRight1, v2); GLStateManager.glVertex3f(x1, y1, z0);
        GLStateManager.glTexCoord2f(uRight0, v2); GLStateManager.glVertex3f(x1, y1, z1);

        GLStateManager.glEnd();
    }

    /**
     * Renders the sleek menu pointer tool matching Visor's renderGuiHand:
     * Dark titanium cuboid extending FORWARD along -Z from handle (+0.02m) to tip (-0.160m), width 4cm, height 2.5cm,
     * from whose forward tip the laser beam shoots directly towards the virtual screen.
     */
    private static void renderPointerTool(Vector3f pos, Quaternionf rot, boolean isRight) {
        GLStateManager.glPushMatrix();
        GLStateManager.glTranslatef(pos.x, pos.y, pos.z);

        // Rotate into controller aim orientation
        applyQuaternionRotation(rot);

        com.gtnewhorizons.angelica.glsm.GLStateManager.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        GLStateManager.glDisable(GL11.GL_TEXTURE_2D);
        GLStateManager.glDisable(GL11.GL_LIGHTING);
        GLStateManager.glDisable(GL11.GL_FOG);
        GLStateManager.glDisable(GL11.GL_CULL_FACE);

        // Pointer cuboid extends FORWARD along -Z:
        // Tip is at z0 = -0.160F (forward towards screen), Handle is at z1 = +0.020F (at controller grip)
        float x0 = -0.020F, x1 = 0.020F;
        float y0 = -0.0125F, y1 = 0.0125F;
        float z0 = -0.160F, z1 = 0.020F;

        // 1. Dark charcoal/titanium pointer chassis
        GLStateManager.glColor4f(0.12F, 0.14F, 0.18F, 1.0F);
        drawBox(x0, y0, z0, x1, y1, z1);

        // 2. Sleek beveled edge wireframe
        GLStateManager.glLineWidth(1.5F);
        GLStateManager.glColor4f(0.25F, 0.28F, 0.35F, 0.85F);
        drawBoxWireframe(x0, y0, z0, x1, y1, z1);

        // 3. Glowing neon accent stripe (Cyan for right pointer, Amber for left pointer)
        if (isRight) {
            GLStateManager.glColor4f(0.0F, 0.85F, 1.0F, 0.95F); // Electric Cyan
        } else {
            GLStateManager.glColor4f(1.0F, 0.65F, 0.10F, 0.95F); // Warm Amber
        }
        float stripeH = 0.003F;
        drawBox(x0 - 0.0005F, -stripeH, z0 + 0.015F, x1 + 0.0005F, stripeH, z1 - 0.015F);

        // 4. Luminous emitter ring around forward tip (Z = -0.160F)
        GLStateManager.glLineWidth(2.5F);
        GLStateManager.glBegin(GL11.GL_LINE_LOOP);
        GLStateManager.glVertex3f(x0 * 0.7F, y0 * 0.7F, z0 - 0.001F);
        GLStateManager.glVertex3f(x1 * 0.7F, y0 * 0.7F, z0 - 0.001F);
        GLStateManager.glVertex3f(x1 * 0.7F, y1 * 0.7F, z0 - 0.001F);
        GLStateManager.glVertex3f(x0 * 0.7F, y1 * 0.7F, z0 - 0.001F);
        GLStateManager.glEnd();

        GLStateManager.glPopMatrix();
    }

    private static void applyQuaternionRotation(Quaternionf rot) {
        float qw = rot.w;
        float qx = rot.x;
        float qy = rot.y;
        float qz = rot.z;
        if (qw < 0.0F) {
            qw = -qw; qx = -qx; qy = -qy; qz = -qz;
        }
        float sinHalf = (float) Math.sqrt(Math.max(0.0F, 1.0F - qw * qw));
        if (sinHalf > 1e-4F) {
            float angleDeg = (float) Math.toDegrees(2.0 * Math.acos(Math.min(1.0F, qw)));
            GLStateManager.glRotatef(angleDeg, qx / sinHalf, qy / sinHalf, qz / sinHalf);
        }
    }

    private static void drawBox(float x0, float y0, float z0, float x1, float y1, float z1) {
        GLStateManager.glBegin(GL11.GL_QUADS);
        // Front (Z = z0, tip)
        GLStateManager.glNormal3f(0.0F, 0.0F, -1.0F);
        GLStateManager.glVertex3f(x0, y0, z0); GLStateManager.glVertex3f(x1, y0, z0);
        GLStateManager.glVertex3f(x1, y1, z0); GLStateManager.glVertex3f(x0, y1, z0);
        // Back (Z = z1, handle)
        GLStateManager.glNormal3f(0.0F, 0.0F, 1.0F);
        GLStateManager.glVertex3f(x1, y0, z1); GLStateManager.glVertex3f(x0, y0, z1);
        GLStateManager.glVertex3f(x0, y1, z1); GLStateManager.glVertex3f(x1, y1, z1);
        // Top (Y = y1)
        GLStateManager.glNormal3f(0.0F, 1.0F, 0.0F);
        GLStateManager.glVertex3f(x0, y1, z0); GLStateManager.glVertex3f(x1, y1, z0);
        GLStateManager.glVertex3f(x1, y1, z1); GLStateManager.glVertex3f(x0, y1, z1);
        // Bottom (Y = y0)
        GLStateManager.glNormal3f(0.0F, -1.0F, 0.0F);
        GLStateManager.glVertex3f(x0, y0, z1); GLStateManager.glVertex3f(x1, y0, z1);
        GLStateManager.glVertex3f(x1, y0, z0); GLStateManager.glVertex3f(x0, y0, z0);
        // Left (X = x0)
        GLStateManager.glNormal3f(-1.0F, 0.0F, 0.0F);
        GLStateManager.glVertex3f(x0, y0, z1); GLStateManager.glVertex3f(x0, y0, z0);
        GLStateManager.glVertex3f(x0, y1, z0); GLStateManager.glVertex3f(x0, y1, z1);
        // Right (X = x1)
        GLStateManager.glNormal3f(1.0F, 0.0F, 0.0F);
        GLStateManager.glVertex3f(x1, y0, z0); GLStateManager.glVertex3f(x1, y0, z1);
        GLStateManager.glVertex3f(x1, y1, z1); GLStateManager.glVertex3f(x1, y1, z0);
        GLStateManager.glEnd();
    }

    private static void drawBoxWireframe(float x0, float y0, float z0, float x1, float y1, float z1) {
        GLStateManager.glBegin(GL11.GL_LINE_STRIP);
        GLStateManager.glVertex3f(x0, y0, z0); GLStateManager.glVertex3f(x1, y0, z0);
        GLStateManager.glVertex3f(x1, y1, z0); GLStateManager.glVertex3f(x0, y1, z0);
        GLStateManager.glVertex3f(x0, y0, z0);
        GLStateManager.glVertex3f(x0, y0, z1); GLStateManager.glVertex3f(x1, y0, z1);
        GLStateManager.glVertex3f(x1, y1, z1); GLStateManager.glVertex3f(x0, y1, z1);
        GLStateManager.glVertex3f(x0, y0, z1);
        GLStateManager.glEnd();

        GLStateManager.glBegin(GL11.GL_LINES);
        GLStateManager.glVertex3f(x1, y0, z0); GLStateManager.glVertex3f(x1, y0, z1);
        GLStateManager.glVertex3f(x1, y1, z0); GLStateManager.glVertex3f(x1, y1, z1);
        GLStateManager.glVertex3f(x0, y1, z0); GLStateManager.glVertex3f(x0, y1, z1);
        GLStateManager.glEnd();
    }
}
