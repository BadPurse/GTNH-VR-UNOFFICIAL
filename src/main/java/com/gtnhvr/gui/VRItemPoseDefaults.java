package com.gtnhvr.gui;

import net.minecraft.block.Block;
import net.minecraft.block.BlockTorch;
import net.minecraft.item.EnumAction;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemFishingRod;
import net.minecraft.item.ItemFlintAndSteel;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemHoe;
import net.minecraft.item.ItemMapBase;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemShears;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemTool;
import net.minecraft.init.Items;
import org.joml.Quaternionf;

/**
 * 1.7.10 port of Visor's VRItemPoseDefault categories and HandRenderState pipeline.
 * Values follow Visor's aim-frame authoring convention with DEFAULT_GUN_ANGLE re-anchoring.
 */
public final class VRItemPoseDefaults {

    /** Visor VRPlayer.DEFAULT_GUN_ANGLE (Quest-family baseline aim-to-grip pitch in degrees). */
    public static final float DEFAULT_GUN_ANGLE = 67.0F;

    private VRItemPoseDefaults() {}

    public enum HandRenderState {
        OFF,
        WORLD_HAND_NO_ITEM,
        WORLD_HAND_ITEM_ONLY,
        WORLD_HAND_NORMAL,
        GUI_HAND;

        public boolean showArm() {
            return this == WORLD_HAND_NO_ITEM || this == WORLD_HAND_NORMAL;
        }

        public boolean showItem() {
            return this == WORLD_HAND_ITEM_ONLY || this == WORLD_HAND_NORMAL;
        }
    }

    public enum TransformType {
        DEFAULT,
        BLOCK_ITEM,
        BLOCK_3D,
        BLOCK_STICK,
        CONSUMABLE,
        COMPASS,
        TOOL,
        STICK,
        TORCH,
        MAP,
        FISHING_ROD,
        BOW,
        SWORD
    }

    public static final class PoseParams {
        public final float preYaw;
        public final float prePitch;
        public final float preRoll;
        public final float translateX;
        public final float translateY;
        public final float translateZ;
        public final float yaw;
        public final float pitch;
        public final float roll;
        public final float scale;

        public PoseParams(float preYaw, float prePitch, float preRoll,
                          float translateX, float translateY, float translateZ,
                          float yaw, float pitch, float roll, float scale) {
            this.preYaw = preYaw;
            this.prePitch = prePitch;
            this.preRoll = preRoll;
            this.translateX = translateX;
            this.translateY = translateY;
            this.translateZ = translateZ;
            this.yaw = yaw;
            this.pitch = pitch;
            this.roll = roll;
            this.scale = scale;
        }
    }

    public static TransformType classify(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return TransformType.DEFAULT;
        Item item = stack.getItem();
        EnumAction action = stack.getItemUseAction();
        if (action == EnumAction.eat || action == EnumAction.drink || item instanceof ItemFood || item instanceof ItemPotion) {
            return TransformType.CONSUMABLE;
        }
        if (item instanceof ItemFishingRod) {
            return TransformType.FISHING_ROD;
        }
        if (item instanceof ItemBow || action == EnumAction.bow) {
            return TransformType.BOW;
        }
        if (item instanceof ItemSword) {
            return TransformType.SWORD;
        }
        if (item instanceof ItemTool || item instanceof ItemHoe || item instanceof ItemShears || item instanceof ItemFlintAndSteel) {
            return TransformType.TOOL;
        }
        if (item instanceof ItemMapBase) {
            return TransformType.MAP;
        }
        if (item == Items.compass || item == Items.clock) {
            return TransformType.COMPASS;
        }
        if (item == Items.stick || item == Items.blaze_rod) {
            return TransformType.STICK;
        }
        if (item instanceof ItemBlock ib) {
            Block b = ib.field_150939_a;
            if (b instanceof BlockTorch) {
                return TransformType.TORCH;
            }
            return (b != null && b.renderAsNormalBlock()) ? TransformType.BLOCK_3D : TransformType.BLOCK_ITEM;
        }
        return TransformType.DEFAULT;
    }

    /**
     * Computes default Visor-compatible pose adjustment parameters for a given item type.
     * {@code physicalSign} is +1 for physical right hand, -1 for physical left hand.
     */
    public static PoseParams computeDefaults(TransformType type, float physicalSign) {
        return switch (type) {
            case BOW -> new PoseParams(0, 0, 0, physicalSign * 0.06F, 0.0F, -0.08F, 0.0F, -DEFAULT_GUN_ANGLE, physicalSign * -10.0F, 1.0F);
            case TORCH, BLOCK_STICK -> new PoseParams(0, -10.0F, 0, physicalSign * -0.01F, 0.02F, 0.02F, 0, 0, 0, 1.0F);
            case MAP -> new PoseParams(0, 0, 0, 0.0F, 0.10F, -0.05F, 0, -25.0F, 0, 1.0F);
            case CONSUMABLE, COMPASS -> new PoseParams(0, 0, 0, 0.0F, 0.005F, 0.02F, 0, 0, 0, 1.0F);
            case FISHING_ROD -> new PoseParams(0, 0, 0, 0.0F, 0.0F, 0.0F, 0, -10.0F, 0, 1.0F);
            case SWORD, TOOL -> new PoseParams(0, 0, 0, physicalSign * 0.012F, 0.010F, 0.0F, 0, 0, physicalSign * -5.0F, 1.0F);
            case BLOCK_3D -> new PoseParams(0, 0, 0, 0.0F, 0.035F, -0.080F, 0, 0, 0, 1.0F);
            case BLOCK_ITEM, STICK, DEFAULT -> new PoseParams(0, 0, 0, physicalSign * 0.012F, 0.010F, 0.0F, 0, 0, physicalSign * -5.0F, 1.0F);
        };
    }

    /**
     * Re-anchors a Visor aim-frame rotation onto the active controller's grip angle.
     */
    public static Quaternionf getAimToGripRotation(float controllerGunAngleDeg) {
        float deltaDeg = controllerGunAngleDeg - DEFAULT_GUN_ANGLE;
        return new Quaternionf().rotateX((float) Math.toRadians(deltaDeg));
    }
}
