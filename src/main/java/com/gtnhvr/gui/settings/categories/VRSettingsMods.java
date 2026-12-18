package com.gtnhvr.gui.settings.categories;

import com.gtnhvr.gui.VRMobSpawnOverlay;
import com.gtnhvr.gui.VRSettingsScreen;
import com.gtnhvr.gui.ar.ArDisplayMode;
import com.gtnhvr.gui.ar.ArTriggerSource;
import com.gtnhvr.gui.settings.OptionWidget;
import com.gtnhvr.gui.settings.OptionWidgetPosition;
import com.gtnhvr.gui.settings.VROptionsSet;
import com.gtnhvr.settings.VRClientSettings;
import net.minecraft.client.resources.I18n;

import java.util.Locale;

public class VRSettingsMods extends VROptionsSet {

    public VRSettingsMods(VRSettingsScreen screen, VROptionsSet previousSet) {
        super(screen, previousSet);
    }

    @Override
    protected void buildWidgets() {
        // Row 0: AR Display Mode & AR Trigger Source
        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.LEFT, 0,
                () -> I18n.format("visor.options.mods.display_mode") + ": " + I18n.format("visor.options.enums.ArDisplayMode." + VRClientSettings.arDisplayMode.name()),
                () -> {
                    ArDisplayMode[] modes = ArDisplayMode.values();
                    int next = (VRClientSettings.arDisplayMode.ordinal() + 1) % modes.length;
                    VRClientSettings.arDisplayMode = modes[next];
                    VRClientSettings.save();
                },
                I18n.format("visor.options.mods.display_mode.tooltip")
        ));

        widgets.add(new OptionWidget.ButtonWidget(
                OptionWidgetPosition.RIGHT, 0,
                () -> I18n.format("visor.options.mods.trigger_source") + ": " + I18n.format("visor.options.enums.ArTriggerSource." + VRClientSettings.arTriggerSource.name()),
                () -> {
                    ArTriggerSource[] sources = ArTriggerSource.values();
                    int next = (VRClientSettings.arTriggerSource.ordinal() + 1) % sources.length;
                    VRClientSettings.arTriggerSource = sources[next];
                    VRClientSettings.save();
                },
                I18n.format("visor.options.mods.trigger_source.tooltip")
        ));

        // Row 1: Mob Spawn Overlay (F7) & HoloInventory (GregTech)
        widgets.add(new OptionWidget.ToggleWidget(
                OptionWidgetPosition.LEFT, 1,
                I18n.format("visor.options.mods.mob_spawn_f7"),
                () -> VRClientSettings.arMobSpawnF7,
                v -> {
                    VRClientSettings.arMobSpawnF7 = v;
                    VRMobSpawnOverlay.getInstance().setEnabled(v);
                    VRClientSettings.save();
                },
                I18n.format("visor.options.mods.mob_spawn_f7.tooltip")
        ));

        widgets.add(new OptionWidget.ToggleWidget(
                OptionWidgetPosition.RIGHT, 1,
                I18n.format("visor.options.mods.holoinventory"),
                () -> VRClientSettings.arHoloInventory,
                v -> {
                    VRClientSettings.arHoloInventory = v;
                    VRClientSettings.save();
                },
                I18n.format("visor.options.mods.holoinventory.tooltip")
        ));

        // Row 2: Thaumcraft & AE2 Network Visualizer
        widgets.add(new OptionWidget.ToggleWidget(
                OptionWidgetPosition.LEFT, 2,
                I18n.format("visor.options.mods.thaumcraft"),
                () -> VRClientSettings.arThaumcraft,
                v -> {
                    VRClientSettings.arThaumcraft = v;
                    VRClientSettings.save();
                },
                I18n.format("visor.options.mods.thaumcraft.tooltip")
        ));

        widgets.add(new OptionWidget.ToggleWidget(
                OptionWidgetPosition.RIGHT, 2,
                I18n.format("visor.options.mods.ae2"),
                () -> VRClientSettings.arAe2,
                v -> {
                    VRClientSettings.arAe2 = v;
                    VRClientSettings.save();
                },
                I18n.format("visor.options.mods.ae2.tooltip")
        ));

        // Row 3: Visor HUD Distance & Visor HUD Scale
        widgets.add(new OptionWidget.SliderWidget(
                OptionWidgetPosition.LEFT, 3,
                I18n.format("visor.options.mods.visor_distance"),
                0.50F, 3.00F, 0.10F,
                () -> VRClientSettings.arVisorHudDistance,
                v -> {
                    VRClientSettings.arVisorHudDistance = Math.round(v * 100.0F) / 100.0F;
                    VRClientSettings.save();
                },
                v -> String.format(Locale.ROOT, "%.2f m", v),
                I18n.format("visor.options.mods.visor_distance.tooltip")
        ));

        widgets.add(new OptionWidget.SliderWidget(
                OptionWidgetPosition.RIGHT, 3,
                I18n.format("visor.options.mods.visor_scale"),
                0.50F, 2.50F, 0.10F,
                () -> VRClientSettings.arVisorHudScale,
                v -> {
                    VRClientSettings.arVisorHudScale = Math.round(v * 100.0F) / 100.0F;
                    VRClientSettings.save();
                },
                v -> String.format(Locale.ROOT, "%.2fx", v),
                I18n.format("visor.options.mods.visor_scale.tooltip")
        ));

        // Row 4: F7 Mob Spawn Shaded Area
        widgets.add(new OptionWidget.ToggleWidget(
                OptionWidgetPosition.LEFT, 4,
                I18n.format("visor.options.mods.mob_spawn_area"),
                () -> VRClientSettings.arMobSpawnArea,
                v -> {
                    VRClientSettings.arMobSpawnArea = v;
                    VRClientSettings.save();
                },
                I18n.format("visor.options.mods.mob_spawn_area.tooltip")
        ));
    }
}
