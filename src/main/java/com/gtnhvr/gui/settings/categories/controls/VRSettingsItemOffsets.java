package com.gtnhvr.gui.settings.categories.controls;

import com.gtnhvr.gui.VRHandRenderer;
import com.gtnhvr.gui.VRHotbarSelector;
import com.gtnhvr.gui.VRSettingsScreen;
import com.gtnhvr.gui.settings.OptionWidget;
import com.gtnhvr.gui.settings.OptionWidgetPosition;
import com.gtnhvr.gui.settings.VROptionsSet;
import com.gtnhvr.settings.ItemHandOffset;
import com.gtnhvr.settings.VRClientSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class VRSettingsItemOffsets extends VROptionsSet {

    public enum OffsetCategory {
        TOOLS("visor.options.item_offsets.cat.tools"),
        TINKER("visor.options.item_offsets.cat.tinker"),
        SWORDS("visor.options.item_offsets.cat.swords"),
        BLOCKS("visor.options.item_offsets.cat.blocks"),
        TORCHES("visor.options.item_offsets.cat.torches"),
        BOWS("visor.options.item_offsets.cat.bows"),
        ITEMS("visor.options.item_offsets.cat.items");

        public final String langKey;

        OffsetCategory(String langKey) {
            this.langKey = langKey;
        }

        public String getDisplayName() {
            return I18n.format(langKey);
        }
    }

    public enum HandTarget {
        RIGHT("visor.options.item_offsets.hand.right"),
        LEFT("visor.options.item_offsets.hand.left");

        public final String langKey;

        HandTarget(String langKey) {
            this.langKey = langKey;
        }

        public String getDisplayName() {
            return I18n.format(langKey);
        }
    }

    public static class PreviewOption {
        public final String name;
        public final ItemStack stack;

        public PreviewOption(String name, ItemStack stack) {
            this.name = name;
            this.stack = stack;
        }
    }

    private static OffsetCategory currentCategory = OffsetCategory.TOOLS;
    private static HandTarget currentHand = HandTarget.RIGHT;
    private static int currentPreviewIndex = 0;

    // Floating grab-to-calibrate preview state in room space
    private static final org.joml.Vector3f previewPos = new org.joml.Vector3f();
    private static final org.joml.Quaternionf previewRot = new org.joml.Quaternionf();
    private static boolean previewInitialized = false;
    private static boolean leftGripWasDown = false;
    private static boolean rightGripWasDown = false;
    private static String grabStatusKey = "visor.options.item_offsets.grab_hint";

    public VRSettingsItemOffsets(VRSettingsScreen screen, VROptionsSet previousSet) {
        super(screen, previousSet);
    }

    public static OffsetCategory getCurrentCategory() {
        return currentCategory;
    }

    public static HandTarget getCurrentHand() {
        return currentHand;
    }

    public static boolean matchesCategory(ItemStack stack, OffsetCategory cat) {
        if (stack == null || stack.getItem() == null) return false;
        VRHandRenderer.VRItemCategory itemCat = VRHandRenderer.getItemCategory(stack);
        return switch (cat) {
            case TOOLS -> itemCat == VRHandRenderer.VRItemCategory.TOOL;
            case TINKER -> itemCat == VRHandRenderer.VRItemCategory.TINKER;
            case SWORDS -> itemCat == VRHandRenderer.VRItemCategory.SWORD;
            case BLOCKS -> itemCat == VRHandRenderer.VRItemCategory.BLOCK_3D;
            case TORCHES -> itemCat == VRHandRenderer.VRItemCategory.TORCH;
            case BOWS -> itemCat == VRHandRenderer.VRItemCategory.BOW;
            case ITEMS -> itemCat == VRHandRenderer.VRItemCategory.CONSUMABLE || itemCat == VRHandRenderer.VRItemCategory.GENERIC;
        };
    }

    private static void addTinkerPreview(List<PreviewOption> list, String registryName, String fallbackName) {
        try {
            net.minecraft.item.Item item = (net.minecraft.item.Item) net.minecraft.item.Item.itemRegistry.getObject(registryName);
            if (item != null) {
                ArrayList<ItemStack> subList = new ArrayList<>();
                try {
                    item.getSubItems(item, item.getCreativeTab(), subList);
                } catch (Throwable ignored) {}
                if (!subList.isEmpty() && subList.get(0) != null) {
                    list.add(new PreviewOption(fallbackName, subList.get(0)));
                } else {
                    list.add(new PreviewOption(fallbackName, new ItemStack(item)));
                }
            }
        } catch (Throwable ignored) {}
    }

    public static List<PreviewOption> getPreviewList(OffsetCategory cat) {
        List<PreviewOption> list = new ArrayList<>();
        Minecraft mc = Minecraft.getMinecraft();

        switch (cat) {
            case TOOLS:
                list.add(new PreviewOption("Diamond Pickaxe", new ItemStack(Items.diamond_pickaxe)));
                list.add(new PreviewOption("Diamond Axe", new ItemStack(Items.diamond_axe)));
                list.add(new PreviewOption("Diamond Shovel", new ItemStack(Items.diamond_shovel)));
                list.add(new PreviewOption("Diamond Hoe", new ItemStack(Items.diamond_hoe)));
                list.add(new PreviewOption("Iron Pickaxe", new ItemStack(Items.iron_pickaxe)));
                break;
            case TINKER:
                addTinkerPreview(list, "TConstruct:pickaxe", "Tinkers' Pickaxe");
                addTinkerPreview(list, "TConstruct:broadsword", "Tinkers' Broadsword");
                addTinkerPreview(list, "TConstruct:hatchet", "Tinkers' Hatchet");
                addTinkerPreview(list, "TConstruct:cleaver", "Tinkers' Cleaver");
                addTinkerPreview(list, "TConstruct:hammer", "Tinkers' Hammer");
                addTinkerPreview(list, "TConstruct:lumberaxe", "Tinkers' Lumber Axe");
                addTinkerPreview(list, "TConstruct:mattock", "Tinkers' Mattock");
                addTinkerPreview(list, "TConstruct:frypan", "Tinkers' Frying Pan");
                addTinkerPreview(list, "TConstruct:rapier", "Tinkers' Rapier");
                addTinkerPreview(list, "TConstruct:dagger", "Tinkers' Dagger");
                break;
            case SWORDS:
                list.add(new PreviewOption("Diamond Sword", new ItemStack(Items.diamond_sword)));
                list.add(new PreviewOption("Iron Sword", new ItemStack(Items.iron_sword)));
                list.add(new PreviewOption("Golden Sword", new ItemStack(Items.golden_sword)));
                break;
            case BLOCKS:
                list.add(new PreviewOption("Chest", new ItemStack(Blocks.chest)));
                list.add(new PreviewOption("Crafting Table", new ItemStack(Blocks.crafting_table)));
                list.add(new PreviewOption("Furnace", new ItemStack(Blocks.furnace)));
                list.add(new PreviewOption("Stone", new ItemStack(Blocks.stone)));
                list.add(new PreviewOption("Oak Log", new ItemStack(Blocks.log)));
                break;
            case TORCHES:
                list.add(new PreviewOption("Torch", new ItemStack(Blocks.torch)));
                list.add(new PreviewOption("Redstone Torch", new ItemStack(Blocks.redstone_torch)));
                break;
            case BOWS:
                list.add(new PreviewOption("Bow", new ItemStack(Items.bow)));
                break;
            case ITEMS:
                list.add(new PreviewOption("Bread", new ItemStack(Items.bread)));
                list.add(new PreviewOption("Apple", new ItemStack(Items.apple)));
                list.add(new PreviewOption("Diamond", new ItemStack(Items.diamond)));
                list.add(new PreviewOption("Stick", new ItemStack(Items.stick)));
                list.add(new PreviewOption("Glass Bottle", new ItemStack(Items.glass_bottle)));
                list.add(new PreviewOption("Potion", new ItemStack(Items.potionitem)));
                break;
        }

        // Only add held items from player inventory if they match the active category!
        if (mc != null && mc.thePlayer != null) {
            ItemStack held = mc.thePlayer.getHeldItem();
            if (matchesCategory(held, cat)) {
                String label = I18n.format("visor.options.item_offsets.preview_item.held") + " (" + held.getDisplayName() + ")";
                list.add(0, new PreviewOption(label, held));
            }

            ItemStack offhand = VRHotbarSelector.getInstance().getOffhandItemStack(mc);
            if (matchesCategory(offhand, cat) && (held == null || !ItemStack.areItemStacksEqual(held, offhand))) {
                String label = I18n.format("visor.options.item_offsets.preview_item.offhand") + " (" + offhand.getDisplayName() + ")";
                list.add(new PreviewOption(label, offhand));
            }
        }

        return list;
    }

    public static ItemStack getActivePreviewItem() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return null;
        if (!(mc.currentScreen instanceof VRSettingsScreen)) return null;
        VRSettingsScreen screen = (VRSettingsScreen) mc.currentScreen;
        if (!(screen.getCurrentOptionsSet() instanceof VRSettingsItemOffsets)) return null;

        List<PreviewOption> list = getPreviewList(currentCategory);
        if (list.isEmpty()) return null;
        int idx = Math.abs(currentPreviewIndex) % list.size();
        return list.get(idx).stack;
    }

    public static String getActivePreviewItemName() {
        List<PreviewOption> list = getPreviewList(currentCategory);
        if (list.isEmpty()) return "";
        int idx = Math.abs(currentPreviewIndex) % list.size();
        return list.get(idx).name;
    }

    public static void cyclePreviewItem() {
        List<PreviewOption> list = getPreviewList(currentCategory);
        if (!list.isEmpty()) {
            currentPreviewIndex = (currentPreviewIndex + 1) % list.size();
        }
    }

    private ItemHandOffset getActiveOffset() {
        return VRClientSettings.getHandOffset(currentCategory, true);
    }

    public static void resetPreviewPose() {
        previewInitialized = false;
        grabStatusKey = "visor.options.item_offsets.grab_hint";
    }

    /**
     * Renders the upright floating preview item in room space and handles Grip-to-grab symmetric calibration
     * when the Item Offsets settings screen is currently open.
     */
    public static void renderAndTickFloatingPreview(Minecraft mc, org.joml.Vector3f hmdPos, org.joml.Quaternionf hmdRot) {
        if (mc == null || !(mc.currentScreen instanceof VRSettingsScreen settingsScreen)) {
            previewInitialized = false;
            return;
        }
        if (!(settingsScreen.getCurrentOptionsSet() instanceof VRSettingsItemOffsets)) {
            previewInitialized = false;
            return;
        }

        ItemStack stack = getActivePreviewItem();
        if (stack == null) return;

        if (!previewInitialized && hmdPos != null && hmdRot != null) {
            org.joml.Vector3f fwd = hmdRot.transform(new org.joml.Vector3f(0.0F, 0.0F, -1.0F), new org.joml.Vector3f());
            fwd.y = 0.0F;
            if (fwd.lengthSquared() > 1e-5F) {
                fwd.normalize();
            } else {
                fwd.set(0.0F, 0.0F, -1.0F);
            }
            previewPos.set(hmdPos.x + fwd.x * 0.55F, hmdPos.y - 0.18F, hmdPos.z + fwd.z * 0.55F);
            float yawRad = (float) Math.atan2(fwd.x, fwd.z);
            previewRot.identity().rotateY(yawRad); // upright vertically, facing player
            previewInitialized = true;
        }

        if (!previewInitialized) return;

        // Poll controllers for Grip-to-grab calibration
        com.gtnhvr.VRControllerHandler handler = com.gtnhvr.VRControllerHandler.getInstance();
        float rGrip = handler.isRightHandTracked() ? handler.getRightGripValue() : 0.0F;
        float lGrip = handler.isLeftHandTracked() ? handler.getLeftGripValue() : 0.0F;

        boolean rDown = rGrip > 0.60F;
        boolean lDown = lGrip > 0.60F;

        if (rDown && !rightGripWasDown && handler.getRightHandPos() != null) {
            if (handler.getRightHandPos().distance(previewPos) < 0.45F) {
                applyGrabCalibration(false, handler.getRightHandPos(), handler.getRightHandRot());
                handler.triggerHaptic(false, 15_000_000L, 0.70F, 0);
            }
        }
        if (lDown && !leftGripWasDown && handler.getLeftHandPos() != null) {
            if (handler.getLeftHandPos().distance(previewPos) < 0.45F) {
                applyGrabCalibration(true, handler.getLeftHandPos(), handler.getLeftHandRot());
                handler.triggerHaptic(true, 15_000_000L, 0.70F, 0);
            }
        }

        rightGripWasDown = rDown;
        leftGripWasDown = lDown;

        float scale = VRClientSettings.getHandOffset(currentCategory, true).scale;
        VRHandRenderer.renderFloatingPreviewItem(mc, stack, previewPos, previewRot, scale);
    }

    private static void applyGrabCalibration(boolean isLeftHand, org.joml.Vector3f handPos, org.joml.Quaternionf handRot) {
        if (handPos == null || handRot == null) return;

        // Compute item pose relative to the grabbing controller:
        // relPos = inv(handRot) * (previewPos - handPos)
        // relRot = inv(handRot) * previewRot
        org.joml.Quaternionf invHand = new org.joml.Quaternionf(handRot).conjugate();
        org.joml.Vector3f relPos = invHand.transform(new org.joml.Vector3f(previewPos).sub(handPos), new org.joml.Vector3f());
        org.joml.Quaternionf relRot = new org.joml.Quaternionf(invHand).mul(previewRot);

        org.joml.Vector3f eulerRad = relRot.getEulerAnglesYXZ(new org.joml.Vector3f());
        float pitchDeg = (float) Math.toDegrees(eulerRad.x);
        float yawDeg = (float) Math.toDegrees(eulerRad.y);
        float rollDeg = (float) Math.toDegrees(eulerRad.z);

        ItemHandOffset grabbed = VRClientSettings.getHandOffset(currentCategory, !isLeftHand);
        grabbed.posX = relPos.x;
        grabbed.posY = relPos.y;
        grabbed.posZ = relPos.z;
        grabbed.pitch = pitchDeg;
        grabbed.yaw = yawDeg;
        grabbed.roll = rollDeg;

        // Mirror symmetrically to the opposite hand
        ItemHandOffset mirrored = VRClientSettings.getHandOffset(currentCategory, isLeftHand);
        mirrored.scale = grabbed.scale;
        mirrored.posX = -relPos.x;
        mirrored.posY = relPos.y;
        mirrored.posZ = relPos.z;
        mirrored.pitch = pitchDeg;
        mirrored.yaw = -yawDeg;
        mirrored.roll = -rollDeg;

        VRClientSettings.save();
        grabStatusKey = "visor.options.item_offsets.grab_saved";
    }

    @Override
    protected void buildWidgets() {
        widgets.clear();

        // Row 0 LEFT: Category switcher
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.LEFT, 0,
                () -> "§e" + I18n.format("visor.options.item_offsets.category", currentCategory.getDisplayName()),
                () -> {
                    OffsetCategory[] cats = OffsetCategory.values();
                    int next = (currentCategory.ordinal() + 1) % cats.length;
                    currentCategory = cats[next];
                    currentPreviewIndex = 0;
                    resetPreviewPose();
                    this.init();
                },
                I18n.format("visor.options.item_offsets.category.tooltip")
        ));

        // Row 0 RIGHT: Preview item switcher
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.RIGHT, 0,
                () -> "§b" + I18n.format("visor.options.item_offsets.preview_item", getActivePreviewItemName()),
                () -> {
                    cyclePreviewItem();
                    this.init();
                },
                I18n.format("visor.options.item_offsets.preview_item.tooltip")
        ));

        // Row 1 LEFT: Symmetric Scale slider (0.05 to 2.00)
        widgets.add(new OptionWidget.SliderWidget(
                OptionWidgetPosition.LEFT, 1,
                I18n.format("visor.options.item_offsets.scale"),
                0.05f, 2.00f, 0.01f,
                () -> getActiveOffset().scale,
                v -> {
                    VRClientSettings.getHandOffset(currentCategory, true).scale = v;
                    VRClientSettings.getHandOffset(currentCategory, false).scale = v;
                    VRClientSettings.save();
                },
                v -> String.format("%.2f", v),
                I18n.format("visor.options.item_offsets.scale.tooltip")
        ));

        // Row 1 RIGHT: Grab-to-calibrate status / recenter floating item
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.RIGHT, 1,
                () -> "§a" + I18n.format(grabStatusKey),
                () -> {
                    resetPreviewPose();
                    this.init();
                },
                I18n.format("visor.options.item_offsets.grab_hint.tooltip")
        ));

        // Row 2 LEFT: Reset defaults symmetrically for both hands
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.LEFT, 2,
                () -> "§c" + I18n.format("visor.options.item_offsets.reset"),
                () -> {
                    VRClientSettings.resetHandOffset(currentCategory, true);
                    VRClientSettings.resetHandOffset(currentCategory, false);
                    VRClientSettings.save();
                    resetPreviewPose();
                    this.init();
                },
                I18n.format("visor.options.item_offsets.reset.tooltip")
        ));

        // Row 2 RIGHT: Done / Back
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.RIGHT, 2,
                () -> "§a" + I18n.format("visor.options.item_offsets.done"),
                () -> {
                    previewInitialized = false;
                    VRClientSettings.save();
                    if (screen != null) {
                        screen.popOptionsSet();
                    }
                },
                I18n.format("visor.options.item_offsets.done.tooltip")
        ));
    }
}
