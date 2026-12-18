package com.gtnhvr.gui.settings.categories.controls;

import com.gtnhvr.gui.VRSettingsScreen;
import com.gtnhvr.gui.VRVirtualKeyboard;
import com.gtnhvr.gui.settings.OptionWidget;
import com.gtnhvr.gui.settings.OptionWidgetPosition;
import com.gtnhvr.gui.settings.VROptionsSet;
import com.gtnhvr.settings.VRClientSettings;
import me.eigenraven.lwjgl3ify.api.Lwjgl3Aware;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * Visor-style controller bindings screen organized into clear sections
 * (Buttons / Sticks / Shoulders / All) with conflict highlighting and a
 * {@link VRSettingsSelectKeyMapping} picker backed by all GTNH KeyBindings
 * (with VR virtual keyboard fallback).
 */
@Lwjgl3Aware
public final class VRSettingsControllerBindings extends VROptionsSet {
    private static final int NO_CAPTURE = -1;

    private enum Section {
        BUTTONS("Buttons"),
        STICKS("Sticks"),
        SHOULDERS("Shoulders"),
        ALL("All");

        final String label;
        Section(String label) { this.label = label; }
    }

    private static final class Binding {
        final int id;
        final Section section;
        final String labelKey;
        final IntSupplier getter;
        final IntConsumer setter;
        final boolean hasDefaultAction;

        Binding(int id, Section section, String labelKey, IntSupplier getter, IntConsumer setter, boolean hasDefaultAction) {
            this.id = id;
            this.section = section;
            this.labelKey = labelKey;
            this.getter = getter;
            this.setter = setter;
            this.hasDefaultAction = hasDefaultAction;
        }
    }

    private static final Binding[] BINDINGS = new Binding[] {
        new Binding(0, Section.BUTTONS, "gtnhvr.bindings.right_trigger",
                () -> VRClientSettings.controllerRightTriggerKeyCode, v -> VRClientSettings.controllerRightTriggerKeyCode = v, true),
        new Binding(1, Section.BUTTONS, "gtnhvr.bindings.left_trigger",
                () -> VRClientSettings.controllerLeftTriggerKeyCode, v -> VRClientSettings.controllerLeftTriggerKeyCode = v, true),
        new Binding(2, Section.BUTTONS, "gtnhvr.bindings.right_a",
                () -> VRClientSettings.controllerRightAKeyCode, v -> VRClientSettings.controllerRightAKeyCode = v, true),
        new Binding(3, Section.BUTTONS, "gtnhvr.bindings.right_b",
                () -> VRClientSettings.controllerRightBKeyCode, v -> VRClientSettings.controllerRightBKeyCode = v, true),
        new Binding(4, Section.BUTTONS, "gtnhvr.bindings.left_x",
                () -> VRClientSettings.controllerLeftXKeyCode, v -> VRClientSettings.controllerLeftXKeyCode = v, true),
        new Binding(5, Section.BUTTONS, "gtnhvr.bindings.left_y",
                () -> VRClientSettings.controllerLeftYKeyCode, v -> VRClientSettings.controllerLeftYKeyCode = v, true),
        new Binding(6, Section.BUTTONS, "gtnhvr.bindings.left_menu",
                () -> VRClientSettings.controllerLeftMenuKeyCode, v -> VRClientSettings.controllerLeftMenuKeyCode = v, true),
        new Binding(7, Section.BUTTONS, "gtnhvr.bindings.right_stick_click",
                () -> VRClientSettings.controllerRightStickClickKeyCode, v -> VRClientSettings.controllerRightStickClickKeyCode = v, true),
        new Binding(8, Section.BUTTONS, "gtnhvr.bindings.left_stick_click",
                () -> VRClientSettings.controllerLeftStickClickKeyCode, v -> VRClientSettings.controllerLeftStickClickKeyCode = v, true),
        new Binding(9, Section.BUTTONS, "gtnhvr.bindings.right_grip",
                () -> VRClientSettings.controllerRightGripKeyCode, v -> VRClientSettings.controllerRightGripKeyCode = v, true),
        new Binding(10, Section.BUTTONS, "gtnhvr.bindings.left_grip",
                () -> VRClientSettings.controllerLeftGripKeyCode, v -> VRClientSettings.controllerLeftGripKeyCode = v, true),
        new Binding(11, Section.SHOULDERS, "gtnhvr.controls.shoulder.right_to_left",
                () -> VRClientSettings.shoulderRightToLeftKeyCode, v -> VRClientSettings.shoulderRightToLeftKeyCode = v, false),
        new Binding(12, Section.SHOULDERS, "gtnhvr.controls.shoulder.left_to_right",
                () -> VRClientSettings.shoulderLeftToRightKeyCode, v -> VRClientSettings.shoulderLeftToRightKeyCode = v, false),
        new Binding(13, Section.STICKS, "gtnhvr.bindings.left_stick_up",
                () -> VRClientSettings.controllerLeftStickUpKeyCode, v -> VRClientSettings.controllerLeftStickUpKeyCode = v, true),
        new Binding(14, Section.STICKS, "gtnhvr.bindings.left_stick_down",
                () -> VRClientSettings.controllerLeftStickDownKeyCode, v -> VRClientSettings.controllerLeftStickDownKeyCode = v, true),
        new Binding(15, Section.STICKS, "gtnhvr.bindings.left_stick_left",
                () -> VRClientSettings.controllerLeftStickLeftKeyCode, v -> VRClientSettings.controllerLeftStickLeftKeyCode = v, true),
        new Binding(16, Section.STICKS, "gtnhvr.bindings.left_stick_right",
                () -> VRClientSettings.controllerLeftStickRightKeyCode, v -> VRClientSettings.controllerLeftStickRightKeyCode = v, true),
        new Binding(17, Section.STICKS, "gtnhvr.bindings.right_stick_up",
                () -> VRClientSettings.controllerRightStickUpKeyCode, v -> VRClientSettings.controllerRightStickUpKeyCode = v, true),
        new Binding(18, Section.STICKS, "gtnhvr.bindings.right_stick_down",
                () -> VRClientSettings.controllerRightStickDownKeyCode, v -> VRClientSettings.controllerRightStickDownKeyCode = v, true),
        new Binding(19, Section.STICKS, "gtnhvr.bindings.right_stick_left",
                () -> VRClientSettings.controllerRightStickLeftKeyCode, v -> VRClientSettings.controllerRightStickLeftKeyCode = v, true),
        new Binding(20, Section.STICKS, "gtnhvr.bindings.right_stick_right",
                () -> VRClientSettings.controllerRightStickRightKeyCode, v -> VRClientSettings.controllerRightStickRightKeyCode = v, true)
    };

    private Section activeSection = Section.BUTTONS;
    private int captureTarget = NO_CAPTURE;

    public VRSettingsControllerBindings(VRSettingsScreen screen, VROptionsSet previousSet) {
        super(screen, previousSet);
    }

    @Override
    protected void buildWidgets() {
        // Row 0: Section selector tabs (Buttons / Sticks / Shoulders / All)
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.LEFT, 0,
                () -> (activeSection == Section.BUTTONS ? "§a" : "") + "[ " + Section.BUTTONS.label + " ]",
                () -> { activeSection = Section.BUTTONS; init(); },
                "Show main controller buttons, triggers, and grips"
        ));
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.RIGHT, 0,
                () -> (activeSection == Section.STICKS ? "§a" : "") + "[ " + Section.STICKS.label + " ]",
                () -> { activeSection = Section.STICKS; init(); },
                "Show thumbstick directional bindings"
        ));
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.LEFT, 1,
                () -> (activeSection == Section.SHOULDERS ? "§a" : "") + "[ " + Section.SHOULDERS.label + " ]",
                () -> { activeSection = Section.SHOULDERS; init(); },
                "Show shoulder gesture bindings and tuning"
        ));
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.RIGHT, 1,
                () -> (activeSection == Section.ALL ? "§a" : "") + "[ " + Section.ALL.label + " ]",
                () -> { activeSection = Section.ALL; init(); },
                "Show every binding in one list"
        ));

        int row = 2;
        if (activeSection == Section.SHOULDERS || activeSection == Section.ALL) {
            widgets.add(new OptionWidget.ToggleWidget(
                    OptionWidgetPosition.CENTER, row++,
                    I18n.format("gtnhvr.controls.shoulder.master"),
                    () -> VRClientSettings.shoulderGesturesEnabled,
                    value -> {
                        VRClientSettings.shoulderGesturesEnabled = value;
                        VRClientSettings.save();
                    },
                    I18n.format("gtnhvr.controls.shoulder.master.tooltip")
            ));

            widgets.add(new OptionWidget.ToggleWidget(
                    OptionWidgetPosition.LEFT, row,
                    I18n.format("gtnhvr.controls.shoulder.right_to_left.enabled"),
                    () -> VRClientSettings.shoulderRightToLeftEnabled,
                    value -> {
                        VRClientSettings.shoulderRightToLeftEnabled = value;
                        VRClientSettings.save();
                    },
                    I18n.format("gtnhvr.controls.shoulder.right_to_left.enabled.tooltip")
            ));

            widgets.add(new OptionWidget.ToggleWidget(
                    OptionWidgetPosition.RIGHT, row++,
                    I18n.format("gtnhvr.controls.shoulder.left_to_right.enabled"),
                    () -> VRClientSettings.shoulderLeftToRightEnabled,
                    value -> {
                        VRClientSettings.shoulderLeftToRightEnabled = value;
                        VRClientSettings.save();
                    },
                    I18n.format("gtnhvr.controls.shoulder.left_to_right.enabled.tooltip")
            ));
        }

        List<Binding> visible = new ArrayList<>();
        for (Binding b : BINDINGS) {
            if (activeSection == Section.ALL || b.section == activeSection) {
                visible.add(b);
            }
        }

        for (int i = 0; i < visible.size(); i++) {
            final Binding binding = visible.get(i);
            OptionWidgetPosition position = (i % 2 == 0)
                    ? OptionWidgetPosition.LEFT : OptionWidgetPosition.RIGHT;
            int r = row + i / 2;
            widgets.add(new OptionWidget.ButtonWidget(
                    position, r,
                    () -> {
                        if (captureTarget == binding.id) {
                            return I18n.format("gtnhvr.bindings.press_key");
                        }
                        String conflictPrefix = hasConflict(binding) ? "§c! " : "";
                        return conflictPrefix + I18n.format(binding.labelKey) + ": " + formatKey(binding);
                    },
                    () -> openPicker(binding),
                    hasConflict(binding)
                            ? "§cConflict: another controller input uses the same key!"
                            : I18n.format("gtnhvr.bindings.key.tooltip")
            ));
        }

        if (activeSection == Section.SHOULDERS || activeSection == Section.ALL) {
            int sliderRow = row + (visible.size() + 1) / 2;
            widgets.add(new OptionWidget.SliderWidget(
                    OptionWidgetPosition.LEFT, sliderRow,
                    I18n.format("gtnhvr.controls.shoulder.distance"),
                    0.10F, 0.45F, 0.01F,
                    () -> VRClientSettings.shoulderGestureDistance,
                    value -> {
                        VRClientSettings.shoulderGestureDistance = value;
                        VRClientSettings.save();
                    },
                    value -> String.format("%.0f cm", value * 100.0F),
                    I18n.format("gtnhvr.controls.shoulder.distance.tooltip")
            ));

            widgets.add(new OptionWidget.SliderWidget(
                    OptionWidgetPosition.RIGHT, sliderRow,
                    I18n.format("gtnhvr.controls.shoulder.hold"),
                    0.25F, 2.50F, 0.25F,
                    () -> VRClientSettings.shoulderGestureHoldSeconds,
                    value -> {
                        VRClientSettings.shoulderGestureHoldSeconds = value;
                        VRClientSettings.save();
                    },
                    value -> String.format("%.2f s", value),
                    I18n.format("gtnhvr.controls.shoulder.hold.tooltip")
            ));
        }
    }

    private void openPicker(Binding binding) {
        screen.pushOptionsSet(new VRSettingsSelectKeyMapping(
                screen,
                this,
                I18n.format(binding.labelKey),
                keyCode -> {
                    binding.setter.accept(Math.max(0, keyCode));
                    VRClientSettings.save();
                },
                () -> beginCapture(binding.id)
        ));
    }

    private static boolean hasConflict(Binding binding) {
        int code = binding.getter.getAsInt();
        if (code <= 0) return false;
        for (Binding other : BINDINGS) {
            if (other.id != binding.id && other.getter.getAsInt() == code) {
                return true;
            }
        }
        return false;
    }

    private void beginCapture(int target) {
        captureTarget = target;
        VRVirtualKeyboard.getInstance().showForBindingCapture();
    }

    private static String formatKey(Binding binding) {
        int keyCode = binding.getter.getAsInt();
        if (keyCode <= 0) {
            return binding.hasDefaultAction
                    ? I18n.format("gtnhvr.bindings.default")
                    : I18n.format("gtnhvr.controls.shoulder.unassigned");
        }
        String name = Keyboard.getKeyName(keyCode);
        return name == null || name.isEmpty() ? "KEY " + keyCode : name;
    }

    public boolean isCapturingBinding() {
        return captureTarget != NO_CAPTURE;
    }

    /** Called by the existing virtual keyboard; Escape and Backspace can both be assigned. */
    public boolean handleVirtualKeyboardKey(int keyCode) {
        if (captureTarget == NO_CAPTURE) return false;
        if (keyCode > 0) {
            assignKeyCode(keyCode);
        }
        return true;
    }

    /** Separate CLEAR control on the VR keyboard, so Backspace remains assignable. */
    public void clearBindingFromVirtualKeyboard() {
        if (captureTarget != NO_CAPTURE) {
            assignKeyCode(0);
        }
    }

    /** Close button on the VR keyboard cancels rather than leaving capture armed. */
    public void cancelVirtualKeyboardCapture() {
        captureTarget = NO_CAPTURE;
    }

    @Override
    public boolean handleKeyTyped(char typedChar, int keyCode) {
        if (captureTarget == NO_CAPTURE) return false;

        if (keyCode == Keyboard.KEY_ESCAPE) {
            finishCapture();
            return true;
        }
        if (keyCode == Keyboard.KEY_BACK || keyCode == Keyboard.KEY_DELETE) {
            assignKeyCode(0);
            return true;
        }
        if (keyCode > 0) {
            assignKeyCode(keyCode);
        }
        return true;
    }

    private void assignKeyCode(int keyCode) {
        for (Binding binding : BINDINGS) {
            if (binding.id == captureTarget) {
                binding.setter.accept(Math.max(0, keyCode));
                break;
            }
        }
        VRClientSettings.save();
        finishCapture();
    }

    private void finishCapture() {
        captureTarget = NO_CAPTURE;
        VRVirtualKeyboard.getInstance().hideForBindingCapture();
    }
}
