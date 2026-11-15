package com.gtnhvr.mixin.early;

import com.gtnhvr.OpenXRRuntime;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

@Mixin(GuiContainer.class)
public abstract class MixinGuiContainer extends GuiScreen {

    @Shadow public int guiLeft;
    @Shadow public int guiTop;
    @Shadow public int xSize;
    @Shadow public int ySize;
    @Shadow public Container inventorySlots;

    @Shadow protected abstract void handleMouseClick(Slot slot, int slotId, int clickedButton, int clickType);

    @Shadow protected boolean field_147007_t; // dragSplitting
    @Shadow protected Set field_147008_s;      // dragSplittingSlots
    @Shadow private boolean field_146995_H;   // ignoreMouseUp
    @Shadow private ItemStack field_146994_N; // shiftClickedCraftingResultStorage

    private Slot gtnhvr$findSlotAt(int mouseX, int mouseY) {
        if (this.inventorySlots == null || this.inventorySlots.inventorySlots == null) return null;
        int relX = mouseX - this.guiLeft;
        int relY = mouseY - this.guiTop;
        for (Object obj : this.inventorySlots.inventorySlots) {
            if (obj instanceof Slot slot) {
                if (relX >= slot.xDisplayPosition - 1 && relX < slot.xDisplayPosition + 16 + 1
                        && relY >= slot.yDisplayPosition - 1 && relY < slot.yDisplayPosition + 16 + 1) {
                    return slot;
                }
            }
        }
        return null;
    }

    /**
     * In VR, when the player has an item held on the cursor and clicks a slot (or outside to drop),
     * handle the click immediately on trigger squeeze instead of engaging vanilla dragSplitting.
     * This eliminates delayed placement, lost clicks, and accidental stack splitting caused by hand tremor.
     */
    @Inject(method = {"mouseClicked", "func_73864_a"}, at = @At("HEAD"), cancellable = true)
    private void gtnhvr$onMouseClickedHead(int mouseX, int mouseY, int mouseButton, CallbackInfo ci) {
        if (!OpenXRRuntime.isSessionRunning()) return;

        if (this.mc != null && this.mc.thePlayer != null && this.mc.thePlayer.inventory.getItemStack() != null) {
            if (mouseButton == 0 || mouseButton == 1) {
                super.mouseClicked(mouseX, mouseY, mouseButton);

                Slot slot = gtnhvr$findSlotAt(mouseX, mouseY);
                int k1 = (slot != null) ? slot.slotNumber : -1;
                int i1 = this.guiLeft;
                int j1 = this.guiTop;
                boolean isOutside = mouseX < i1 || mouseY < j1 || mouseX >= i1 + this.xSize || mouseY >= j1 + this.ySize;
                if (isOutside) {
                    k1 = -999;
                }

                if (k1 != -1) {
                    boolean shift = k1 != -999 && (org.lwjgl.input.Keyboard.isKeyDown(42) || org.lwjgl.input.Keyboard.isKeyDown(54));
                    if (shift) {
                        this.field_146994_N = (slot != null && slot.getHasStack()) ? slot.getStack() : null;
                    }
                    this.handleMouseClick(slot, k1, mouseButton, shift ? 1 : 0);
                    this.field_146995_H = true;
                    this.field_147007_t = false;
                    if (this.field_147008_s != null) {
                        this.field_147008_s.clear();
                    }
                    ci.cancel();
                }
            }
        }
    }

    /**
     * Suppress drag-splitting state updates from mouse movement in VR.
     * Hand micro-tremor between trigger squeeze and release would otherwise drag across adjacent slots.
     */
    @Inject(method = {"mouseClickMove", "func_146273_a"}, at = @At("HEAD"), cancellable = true)
    private void gtnhvr$onMouseClickMove(int mouseX, int mouseY, int clickedButton, long timeSinceLastClick, CallbackInfo ci) {
        if (OpenXRRuntime.isSessionRunning()) {
            this.field_147007_t = false;
            if (this.field_147008_s != null) {
                this.field_147008_s.clear();
            }
            ci.cancel();
        }
    }
}
