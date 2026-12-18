package com.gtnhvr.gui.settings.categories.controls;

import com.gtnhvr.gui.VRSettingsScreen;
import com.gtnhvr.gui.settings.OptionWidget;
import com.gtnhvr.gui.settings.OptionWidgetPosition;
import com.gtnhvr.gui.settings.VROptionsSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Scrollable picker for Minecraft & modded {@link KeyBinding}s, modeled after
 * Visor's VRSettingsSelectKeyMapping. Lets players pick a binding by readable
 * action name (e.g. "Inventory", "NEI Recipe") instead of guessing raw LWJGL keys.
 */
public final class VRSettingsSelectKeyMapping extends VROptionsSet {

    private final String bindingTitle;
    private final IntConsumer onSelectKeyCode;
    private final Runnable onUseVirtualKeyboard;

    public VRSettingsSelectKeyMapping(VRSettingsScreen screen,
                                        VROptionsSet previousSet,
                                        String bindingTitle,
                                        IntConsumer onSelectKeyCode,
                                        Runnable onUseVirtualKeyboard) {
        super(screen, previousSet);
        this.bindingTitle = bindingTitle;
        this.onSelectKeyCode = onSelectKeyCode;
        this.onUseVirtualKeyboard = onUseVirtualKeyboard;
    }

    @Override
    protected void buildWidgets() {
        // Row 0: Quick actions (Default/Clear & Virtual Keyboard fallback)
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.LEFT, 0,
                () -> "§e" + I18n.format("gtnhvr.bindings.default") + " / Clear",
                () -> {
                    onSelectKeyCode.accept(0);
                    screen.popOptionsSet();
                },
                "Clear this controller binding (restore default action)"
        ));

        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.RIGHT, 0,
                () -> "§bVR Keyboard...",
                () -> {
                    screen.popOptionsSet();
                    if (onUseVirtualKeyboard != null) {
                        onUseVirtualKeyboard.run();
                    }
                },
                "Pick a raw key using the in-world VR keyboard"
        ));

        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.gameSettings == null || mc.gameSettings.keyBindings == null) {
            return;
        }

        List<KeyBinding> sorted = new ArrayList<>();
        for (KeyBinding kb : mc.gameSettings.keyBindings) {
            if (kb != null && kb.getKeyCode() > 0) {
                sorted.add(kb);
            }
        }
        sorted.sort(Comparator
                .comparing((KeyBinding kb) -> safeFormat(kb.getKeyCategory()))
                .thenComparing(kb -> safeFormat(kb.getKeyDescription())));

        String lastCategory = null;
        int row = 1;
        int col = 0;

        for (KeyBinding kb : sorted) {
            String cat = safeFormat(kb.getKeyCategory());
            if (!cat.equals(lastCategory)) {
                if (col == 1) {
                    row++;
                    col = 0;
                }
                final String header = "§6[ " + cat + " ]";
                widgets.add(new OptionWidget.ButtonWidget(
                        OptionWidgetPosition.CENTER, row,
                        () -> header,
                        () -> {},
                        bindingTitle
                ));
                row++;
                lastCategory = cat;
            }

            final int keyCode = kb.getKeyCode();
            final String desc = safeFormat(kb.getKeyDescription());
            final String keyName = Keyboard.getKeyName(keyCode);
            final String label = desc + " §7[" + (keyName != null ? keyName : keyCode) + "]";

            OptionWidgetPosition pos = (col == 0) ? OptionWidgetPosition.LEFT : OptionWidgetPosition.RIGHT;
            widgets.add(new OptionWidget.ButtonWidget(
                    pos, row,
                    () -> label,
                    () -> {
                        onSelectKeyCode.accept(keyCode);
                        screen.popOptionsSet();
                    },
                    cat + " — " + desc
            ));

            col++;
            if (col >= 2) {
                col = 0;
                row++;
            }
        }
    }

    private static String safeFormat(String key) {
        if (key == null || key.isEmpty()) return "Other";
        String formatted = I18n.format(key);
        return (formatted == null || formatted.isEmpty()) ? key : formatted;
    }
}
