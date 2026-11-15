package com.gtnhvr.mixin.early;

import com.gtnhvr.input.VRMouseBridge;
import net.minecraft.client.gui.inventory.GuiContainerCreative;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * GuiContainerCreative (scroll bar) polls Mouse.isButtonDown(0) from drawScreen to detect clicks and drags, which never
 * sees the VR pointer. lwjgl3ify may rewrite org.lwjgl.input.Mouse to org.lwjglx.input.Mouse
 * before or after Mixin runs, so both call owners are redirected (require = 0 keeps the one
 * that is absent from failing the config).
 *
 * Caches CreativeTabs icons and background textures to eliminate repetitive dynamic ItemStack/NBT construction
 * and resource thrashing on every frame.
 */
@Mixin(GuiContainerCreative.class)
public abstract class MixinGuiContainerCreative {

    private static final Map<CreativeTabs, ItemStack> gtnhvr$tabIconCache = new IdentityHashMap<>();
    private static final Map<String, ResourceLocation> gtnhvr$tabBgCache = new HashMap<>();

    @Redirect(method = {"drawScreen", "func_73863_a"},
            at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;isButtonDown(I)Z", remap = false),
            require = 0)
    private boolean gtnhvr$vrMouseDownLwjgl(int button) {
        return VRMouseBridge.isButtonDown(button);
    }

    @Redirect(method = {"drawScreen", "func_73863_a"},
            at = @At(value = "INVOKE", target = "Lorg/lwjglx/input/Mouse;isButtonDown(I)Z", remap = false),
            require = 0)
    private boolean gtnhvr$vrMouseDownLwjglx(int button) {
        return VRMouseBridge.isButtonDown(button);
    }

    @Redirect(method = {"func_147051_a"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/creativetab/CreativeTabs;getIconItemStack()Lnet/minecraft/item/ItemStack;"),
            require = 0)
    private ItemStack gtnhvr$getCachedTabIcon(CreativeTabs tab) {
        if (tab == null) return null;
        ItemStack cached = gtnhvr$tabIconCache.get(tab);
        if (cached == null) {
            try {
                cached = tab.getIconItemStack();
                if (cached != null) {
                    gtnhvr$tabIconCache.put(tab, cached);
                }
            } catch (Throwable t) {
                return tab.getIconItemStack();
            }
        }
        return cached;
    }

    @Redirect(method = {"func_147051_a"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/creativetab/CreativeTabs;func_151244_d()Lnet/minecraft/item/ItemStack;"),
            require = 0)
    private ItemStack gtnhvr$getCachedTabIconSrg(CreativeTabs tab) {
        return gtnhvr$getCachedTabIcon(tab);
    }

    @Redirect(method = {"drawGuiContainerBackgroundLayer", "func_146976_a"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/texture/TextureManager;bindTexture(Lnet/minecraft/util/ResourceLocation;)V"),
            require = 0)
    private void gtnhvr$redirectBindTexture(net.minecraft.client.renderer.texture.TextureManager tm, ResourceLocation loc) {
        if (loc != null) {
            String path = loc.getResourcePath();
            ResourceLocation cached = gtnhvr$tabBgCache.computeIfAbsent(path, p -> loc);
            tm.bindTexture(cached);
        }
    }
}
