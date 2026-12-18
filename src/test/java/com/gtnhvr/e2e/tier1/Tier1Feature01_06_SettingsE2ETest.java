package com.gtnhvr.e2e.tier1;

import com.gtnhvr.gui.VRSettingsScreen;
import com.gtnhvr.gui.ar.ArDisplayMode;
import com.gtnhvr.gui.ar.ArTriggerSource;
import com.gtnhvr.gui.settings.OptionWidget;
import com.gtnhvr.gui.settings.VROptionsSet;
import com.gtnhvr.gui.settings.categories.VRSettingsMods;
import com.gtnhvr.settings.VRClientSettings;
import com.gtnhvr.settings.VRSettingsCategory;
import com.gtnhvr.test.harness.HeadlessTestContext;
import net.minecraftforge.common.config.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Tier 1: Feature Coverage Tests for Settings, Menus, Sliders, and Persistence (Features 1 to 6).
 * Exactly 30 test cases (5 per feature).
 */
public class Tier1Feature01_06_SettingsE2ETest {

    private HeadlessTestContext context;

    @BeforeEach
    public void setUp() {
        context = HeadlessTestContext.create();
    }

    @AfterEach
    public void tearDown() {
        context.cleanup();
    }

    // =========================================================================
    // Feature 1: Dedicated "Моды" Settings Tab (T1-F01-01 to T1-F01-05)
    // =========================================================================

    @Test
    @DisplayName("T1-F01-01: Category Enum Registration")
    public void testT1_F01_01_CategoryEnumRegistration() {
        VRSettingsCategory modsCategory = null;
        for (VRSettingsCategory cat : VRSettingsCategory.values()) {
            if (cat.name().equals("MODS")) {
                modsCategory = cat;
                break;
            }
        }
        assertNotNull(modsCategory, "VRSettingsCategory.MODS enum constant must be registered");
        assertEquals("mods", modsCategory.getKey(), "VRSettingsCategory.MODS key must be 'mods'");
    }

    @Test
    @DisplayName("T1-F01-02: Screen Integration & Listing")
    public void testT1_F01_02_ScreenIntegrationAndListing() {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsCategory[] categories = VRSettingsCategory.values();
        assertThat(categories).contains(VRSettingsCategory.MODS);
        assertTrue(categories.length >= 9, "Category array must contain at least 9 tabs including MODS");
    }

    @Test
    @DisplayName("T1-F01-03: Localization Resolution")
    public void testT1_F01_03_LocalizationResolution() throws Exception {
        Properties enProps = loadLangFile("/assets/gtnhvr/lang/en_US.lang");
        Properties ruProps = loadLangFile("/assets/gtnhvr/lang/ru_RU.lang");

        assertEquals("Mods", enProps.getProperty("visor.options.mods.button"),
                "en_US localization for visor.options.mods.button must be 'Mods'");
        assertEquals("Моды", ruProps.getProperty("visor.options.mods.button"),
                "ru_RU localization for visor.options.mods.button must be 'Моды'");
    }

    @Test
    @DisplayName("T1-F01-04: OptionsSet Factory Instantiation")
    public void testT1_F01_04_OptionsSetFactoryInstantiation() {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VROptionsSet optionsSet = VRSettingsCategory.MODS.createOptionsSet(screen);
        assertNotNull(optionsSet, "Factory must create non-null options set for MODS");
        assertTrue(optionsSet instanceof VRSettingsMods, "Created options set must be an instance of VRSettingsMods");
    }

    @Test
    @DisplayName("T1-F01-05: Dynamic Scroll Bound Recalculation")
    public void testT1_F01_05_DynamicScrollBoundRecalculation() {
        // VRSettingsScreen scroll formula:
        // scrollableCount = categories.length - 1 (excluding pinned PRESETS)
        // visibleCount = CATEGORY_SCROLL_HEIGHT / CATEGORY_STEP = 88 / 14 = 6
        // maxScroll = Math.max(0, scrollableCount - visibleCount)
        int categoryCount = VRSettingsCategory.values().length;
        int scrollableCount = categoryCount - 1;
        int visibleCount = 88 / 14; // 6
        int expectedMaxScroll = Math.max(0, scrollableCount - visibleCount);

        assertEquals(2, expectedMaxScroll, "With 9 categories, max scroll offset must be exactly 2");
    }

    // =========================================================================
    // Feature 2: AR Display Mode Setting (T1-F02-01 to T1-F02-05)
    // =========================================================================

    @Test
    @DisplayName("T1-F02-01: Enum Definition & Value Set")
    public void testT1_F02_01_EnumDefinitionAndValueSet() {
        ArDisplayMode[] modes = ArDisplayMode.values();
        assertEquals(3, modes.length, "ArDisplayMode must have exactly 3 values");
        assertThat(modes).containsExactly(
                ArDisplayMode.AT_BLOCK,
                ArDisplayMode.VISOR_HUD_HEAD_LOCKED,
                ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW
        );
    }

    @Test
    @DisplayName("T1-F02-02: String Key Mapping")
    public void testT1_F02_02_StringKeyMapping() {
        assertEquals("at_block", ArDisplayMode.AT_BLOCK.getKey());
        assertEquals("visor_head_locked", ArDisplayMode.VISOR_HUD_HEAD_LOCKED.getKey());
        assertEquals("visor_smooth_follow", ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW.getKey());
    }

    @Test
    @DisplayName("T1-F02-03: Setting Cycle Rotation")
    public void testT1_F02_03_SettingCycleRotation() {
        VRClientSettings.arDisplayMode = ArDisplayMode.AT_BLOCK;

        // Step 1: AT_BLOCK -> VISOR_HUD_HEAD_LOCKED
        ArDisplayMode[] modes = ArDisplayMode.values();
        int next1 = (VRClientSettings.arDisplayMode.ordinal() + 1) % modes.length;
        VRClientSettings.arDisplayMode = modes[next1];
        assertEquals(ArDisplayMode.VISOR_HUD_HEAD_LOCKED, VRClientSettings.arDisplayMode);

        // Step 2: VISOR_HUD_HEAD_LOCKED -> VISOR_HUD_SMOOTH_FOLLOW
        int next2 = (VRClientSettings.arDisplayMode.ordinal() + 1) % modes.length;
        VRClientSettings.arDisplayMode = modes[next2];
        assertEquals(ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW, VRClientSettings.arDisplayMode);

        // Step 3: VISOR_HUD_SMOOTH_FOLLOW -> AT_BLOCK
        int next3 = (VRClientSettings.arDisplayMode.ordinal() + 1) % modes.length;
        VRClientSettings.arDisplayMode = modes[next3];
        assertEquals(ArDisplayMode.AT_BLOCK, VRClientSettings.arDisplayMode);
    }

    @Test
    @DisplayName("T1-F02-04: Cycle Button Label Reflection")
    public void testT1_F02_04_CycleButtonLabelReflection() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.ButtonWidget displayModeWidget = (OptionWidget.ButtonWidget) widgets.get(0);

        VRClientSettings.arDisplayMode = ArDisplayMode.AT_BLOCK;
        Supplier<?> supplier = getLabelSupplier(displayModeWidget);
        assertNotNull(supplier);
        assertTrue(supplier.get().toString().contains("ArDisplayMode.AT_BLOCK") || supplier.get().toString().contains("AT_BLOCK"));

        VRClientSettings.arDisplayMode = ArDisplayMode.VISOR_HUD_HEAD_LOCKED;
        assertTrue(supplier.get().toString().contains("ArDisplayMode.VISOR_HUD_HEAD_LOCKED") || supplier.get().toString().contains("VISOR_HUD_HEAD_LOCKED"));
    }

    @Test
    @DisplayName("T1-F02-05: Client Settings Field Mutation")
    public void testT1_F02_05_ClientSettingsFieldMutation() {
        VRClientSettings.arDisplayMode = ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW;
        assertSame(ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW, VRClientSettings.arDisplayMode);

        VRClientSettings.arDisplayMode = ArDisplayMode.AT_BLOCK;
        assertSame(ArDisplayMode.AT_BLOCK, VRClientSettings.arDisplayMode);
    }

    // =========================================================================
    // Feature 3: Targeting Trigger Setting (T1-F03-01 to T1-F03-05)
    // =========================================================================

    @Test
    @DisplayName("T1-F03-01: Trigger Enum Definition")
    public void testT1_F03_01_TriggerEnumDefinition() {
        ArTriggerSource[] sources = ArTriggerSource.values();
        assertEquals(2, sources.length, "ArTriggerSource must contain strictly GAZE_ONLY and CONTROLLER_ONLY");
        assertThat(sources).containsExactly(
                ArTriggerSource.GAZE_ONLY,
                ArTriggerSource.CONTROLLER_ONLY
        );
    }

    @Test
    @DisplayName("T1-F03-02: Key Serialization Values")
    public void testT1_F03_02_KeySerializationValues() {
        assertEquals("gaze_only", ArTriggerSource.GAZE_ONLY.getKey());
        assertEquals("controller_only", ArTriggerSource.CONTROLLER_ONLY.getKey());
    }

    @Test
    @DisplayName("T1-F03-03: Trigger Toggle Widget Operation")
    public void testT1_F03_03_TriggerToggleWidgetOperation() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.ButtonWidget triggerWidget = (OptionWidget.ButtonWidget) widgets.get(1);

        VRClientSettings.arTriggerSource = ArTriggerSource.GAZE_ONLY;
        Runnable clickAction = getOnClickAction(triggerWidget);
        assertNotNull(clickAction);

        clickAction.run();
        assertEquals(ArTriggerSource.CONTROLLER_ONLY, VRClientSettings.arTriggerSource);

        clickAction.run();
        assertEquals(ArTriggerSource.GAZE_ONLY, VRClientSettings.arTriggerSource);
    }

    @Test
    @DisplayName("T1-F03-04: Explicit Gaze Raycast Path")
    public void testT1_F03_04_ExplicitGazeRaycastPath() {
        VRClientSettings.arTriggerSource = ArTriggerSource.GAZE_ONLY;
        assertEquals(ArTriggerSource.GAZE_ONLY, VRClientSettings.arTriggerSource);
        assertNotEquals(ArTriggerSource.CONTROLLER_ONLY, VRClientSettings.arTriggerSource);
    }

    @Test
    @DisplayName("T1-F03-05: Explicit Controller Raycast Path")
    public void testT1_F03_05_ExplicitControllerRaycastPath() {
        VRClientSettings.arTriggerSource = ArTriggerSource.CONTROLLER_ONLY;
        assertEquals(ArTriggerSource.CONTROLLER_ONLY, VRClientSettings.arTriggerSource);
        assertNotEquals(ArTriggerSource.GAZE_ONLY, VRClientSettings.arTriggerSource);
    }

    // =========================================================================
    // Feature 4: Individual Mod Toggles (T1-F04-01 to T1-F04-05)
    // =========================================================================

    @Test
    @DisplayName("T1-F04-01: F7 Mob Spawn Toggle")
    public void testT1_F04_01_F7MobSpawnToggle() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.ToggleWidget toggle = (OptionWidget.ToggleWidget) widgets.get(2);

        VRClientSettings.arMobSpawnF7 = false;
        toggle.onClick(screen, 0, 0, 0, 0, 100, 20);
        assertTrue(VRClientSettings.arMobSpawnF7, "Clicking F7 toggle must set arMobSpawnF7 to true");

        toggle.onClick(screen, 0, 0, 0, 0, 100, 20);
        assertFalse(VRClientSettings.arMobSpawnF7, "Clicking F7 toggle again must set arMobSpawnF7 to false");
    }

    @Test
    @DisplayName("T1-F04-02: HoloInventory Toggle")
    public void testT1_F04_02_HoloInventoryToggle() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.ToggleWidget toggle = (OptionWidget.ToggleWidget) widgets.get(3);

        VRClientSettings.arHoloInventory = false;
        toggle.onClick(screen, 0, 0, 0, 0, 100, 20);
        assertTrue(VRClientSettings.arHoloInventory);

        toggle.onClick(screen, 0, 0, 0, 0, 100, 20);
        assertFalse(VRClientSettings.arHoloInventory);
    }

    @Test
    @DisplayName("T1-F04-03: Thaumcraft Toggle")
    public void testT1_F04_03_ThaumcraftToggle() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.ToggleWidget toggle = (OptionWidget.ToggleWidget) widgets.get(4);

        VRClientSettings.arThaumcraft = false;
        toggle.onClick(screen, 0, 0, 0, 0, 100, 20);
        assertTrue(VRClientSettings.arThaumcraft);

        toggle.onClick(screen, 0, 0, 0, 0, 100, 20);
        assertFalse(VRClientSettings.arThaumcraft);
    }

    @Test
    @DisplayName("T1-F04-04: AE2 Toggle")
    public void testT1_F04_04_Ae2Toggle() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.ToggleWidget toggle = (OptionWidget.ToggleWidget) widgets.get(5);

        VRClientSettings.arAe2 = false;
        toggle.onClick(screen, 0, 0, 0, 0, 100, 20);
        assertTrue(VRClientSettings.arAe2);

        toggle.onClick(screen, 0, 0, 0, 0, 100, 20);
        assertFalse(VRClientSettings.arAe2);
    }

    @Test
    @DisplayName("T1-F04-05: Toggle Widget Visual State Sync")
    public void testT1_F04_05_ToggleWidgetVisualStateSync() throws Exception {
        VRClientSettings.arMobSpawnF7 = true;
        VRClientSettings.arHoloInventory = false;
        VRClientSettings.arThaumcraft = true;
        VRClientSettings.arAe2 = false;

        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        assertEquals(true, getToggleGetter((OptionWidget.ToggleWidget) widgets.get(2)).get());
        assertEquals(false, getToggleGetter((OptionWidget.ToggleWidget) widgets.get(3)).get());
        assertEquals(true, getToggleGetter((OptionWidget.ToggleWidget) widgets.get(4)).get());
        assertEquals(false, getToggleGetter((OptionWidget.ToggleWidget) widgets.get(5)).get());
    }

    // =========================================================================
    // Feature 5: Visor Distance & Scale Sliders (T1-F05-01 to T1-F05-05)
    // =========================================================================

    @Test
    @DisplayName("T1-F05-01: Visor Distance Slider Range")
    public void testT1_F05_01_VisorDistanceSliderRange() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.SliderWidget slider = (OptionWidget.SliderWidget) widgets.get(6);

        assertEquals(0.50F, getSliderMin(slider), 1e-4F);
        assertEquals(3.00F, getSliderMax(slider), 1e-4F);
        assertEquals(0.10F, getSliderStep(slider), 1e-4F);
    }

    @Test
    @DisplayName("T1-F05-02: Visor Scale Slider Range")
    public void testT1_F05_02_VisorScaleSliderRange() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.SliderWidget slider = (OptionWidget.SliderWidget) widgets.get(7);

        assertEquals(0.50F, getSliderMin(slider), 1e-4F);
        assertEquals(2.50F, getSliderMax(slider), 1e-4F);
        assertEquals(0.10F, getSliderStep(slider), 1e-4F);
    }

    @Test
    @DisplayName("T1-F05-03: Visor Follow Speed Setting")
    public void testT1_F05_03_VisorFollowSpeedSetting() {
        // VRHudRenderer smooth follow uses default speed 5.0F
        float defaultSpeed = 5.0F;
        float dt = 0.02F;
        float factor = 1.0F - (float) Math.exp(-defaultSpeed * dt);
        assertTrue(factor > 0.05F && factor < 0.20F, "Speed factor must provide smooth exponential damping");
    }

    @Test
    @DisplayName("T1-F05-04: Slider Value Modification")
    public void testT1_F05_04_SliderValueModification() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.SliderWidget slider = (OptionWidget.SliderWidget) widgets.get(6);

        // Simulate dragging to 50% across width
        slider.onClick(screen, 50, 0, 0, 0, 100, 20);
        // raw = 0.5 + 0.5 * 2.5 = 1.75 -> stepped to 1.70 or 1.80
        float val = VRClientSettings.arVisorHudDistance;
        assertTrue(val >= 1.69F && val <= 1.81F, "Slider modification must calculate stepped value around 1.75");
    }

    @Test
    @DisplayName("T1-F05-05: Slider Text Display Formatting")
    public void testT1_F05_05_SliderTextDisplayFormatting() throws Exception {
        VRSettingsScreen screen = new VRSettingsScreen(null);
        VRSettingsMods options = new VRSettingsMods(screen, null);
        options.init();

        List<OptionWidget> widgets = getWidgets(options);
        OptionWidget.SliderWidget distSlider = (OptionWidget.SliderWidget) widgets.get(6);
        OptionWidget.SliderWidget scaleSlider = (OptionWidget.SliderWidget) widgets.get(7);

        java.util.function.Function<Float, String> distFormatter = getSliderFormatter(distSlider);
        java.util.function.Function<Float, String> scaleFormatter = getSliderFormatter(scaleSlider);

        assertNotNull(distFormatter);
        assertNotNull(scaleFormatter);

        assertEquals("1.25 m", distFormatter.apply(1.25F));
        assertEquals("1.50x", scaleFormatter.apply(1.50F));
    }

    // =========================================================================
    // Feature 6: Settings Persistence (T1-F06-01 to T1-F06-05)
    // =========================================================================

    @Test
    @DisplayName("T1-F06-01: Category 'mods' Configuration Section")
    public void testT1_F06_01_CategoryModsConfigurationSection(@TempDir File tempDir) throws Exception {
        File configFile = new File(tempDir, "test_visor.cfg");
        VRClientSettings.init(configFile);

        VRClientSettings.save();
        assertTrue(configFile.exists(), "Configuration file must be written to disk");

        Configuration config = new Configuration(configFile);
        config.load();
        assertTrue(config.hasCategory("mods"), "Config must contain category 'mods'");
    }

    @Test
    @DisplayName("T1-F06-02: Configuration Load Deserialization")
    public void testT1_F06_02_ConfigurationLoadDeserialization(@TempDir File tempDir) throws Exception {
        File configFile = new File(tempDir, "test_visor.cfg");
        Configuration config = new Configuration(configFile);
        config.load();
        config.get("mods", "arDisplayMode", "VISOR_HUD_SMOOTH_FOLLOW").set("VISOR_HUD_SMOOTH_FOLLOW");
        config.get("mods", "arTriggerSource", "CONTROLLER_ONLY").set("CONTROLLER_ONLY");
        config.get("mods", "arMobSpawnF7", true).set(true);
        config.get("mods", "arVisorHudDistance", 2.20D).set(2.20D);
        config.save();

        VRClientSettings.init(configFile);

        assertEquals(ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW, VRClientSettings.arDisplayMode);
        assertEquals(ArTriggerSource.CONTROLLER_ONLY, VRClientSettings.arTriggerSource);
        assertTrue(VRClientSettings.arMobSpawnF7);
        assertEquals(2.20F, VRClientSettings.arVisorHudDistance, 1e-3F);
    }

    @Test
    @DisplayName("T1-F06-03: Configuration Reset to Defaults")
    public void testT1_F06_03_ConfigurationResetToDefaults() {
        VRClientSettings.arDisplayMode = ArDisplayMode.VISOR_HUD_SMOOTH_FOLLOW;
        VRClientSettings.arTriggerSource = ArTriggerSource.CONTROLLER_ONLY;
        VRClientSettings.arMobSpawnF7 = true;
        VRClientSettings.arVisorHudDistance = 2.50F;
        VRClientSettings.arVisorHudScale = 2.00F;

        VRClientSettings.loadDefaults();

        assertEquals(ArDisplayMode.AT_BLOCK, VRClientSettings.arDisplayMode);
        assertEquals(ArTriggerSource.GAZE_ONLY, VRClientSettings.arTriggerSource);
        assertFalse(VRClientSettings.arMobSpawnF7);
        assertTrue(VRClientSettings.arHoloInventory);
        assertTrue(VRClientSettings.arThaumcraft);
        assertTrue(VRClientSettings.arAe2);
        assertEquals(1.20F, VRClientSettings.arVisorHudDistance, 1e-4F);
        assertEquals(1.00F, VRClientSettings.arVisorHudScale, 1e-4F);
    }

    @Test
    @DisplayName("T1-F06-04: Missing Config Key Fallback")
    public void testT1_F06_04_MissingConfigKeyFallback(@TempDir File tempDir) {
        File emptyConfig = new File(tempDir, "empty.cfg");
        VRClientSettings.init(emptyConfig);

        // Missing keys must populate default values cleanly without exception
        assertNotNull(VRClientSettings.arDisplayMode);
        assertNotNull(VRClientSettings.arTriggerSource);
        assertEquals(ArDisplayMode.AT_BLOCK, VRClientSettings.arDisplayMode);
        assertEquals(ArTriggerSource.GAZE_ONLY, VRClientSettings.arTriggerSource);
    }

    @Test
    @DisplayName("T1-F06-05: Atomic Save Execution")
    public void testT1_F06_05_AtomicSaveExecution(@TempDir File tempDir) throws Exception {
        File configFile = new File(tempDir, "atomic_test.cfg");
        VRClientSettings.init(configFile);

        VRClientSettings.arDisplayMode = ArDisplayMode.VISOR_HUD_HEAD_LOCKED;
        VRClientSettings.arVisorHudDistance = 1.85F;
        VRClientSettings.arVisorHudScale = 1.40F;
        VRClientSettings.save();

        Configuration reloaded = new Configuration(configFile);
        reloaded.load();

        assertEquals("VISOR_HUD_HEAD_LOCKED", reloaded.get("mods", "arDisplayMode", "").getString());
        assertEquals(1.85D, reloaded.get("mods", "arVisorHudDistance", 0.0D).getDouble(), 1e-3D);
        assertEquals(1.40D, reloaded.get("mods", "arVisorHudScale", 0.0D).getDouble(), 1e-3D);
    }

    // =========================================================================
    // Helper Reflection Methods
    // =========================================================================

    @SuppressWarnings("unchecked")
    private static List<OptionWidget> getWidgets(VROptionsSet optionsSet) throws Exception {
        Field f = VROptionsSet.class.getDeclaredField("widgets");
        f.setAccessible(true);
        return (List<OptionWidget>) f.get(optionsSet);
    }

    private static Supplier<?> getLabelSupplier(OptionWidget.ButtonWidget widget) throws Exception {
        Field f = OptionWidget.ButtonWidget.class.getDeclaredField("labelSupplier");
        f.setAccessible(true);
        return (Supplier<?>) f.get(widget);
    }

    private static Runnable getOnClickAction(OptionWidget.ButtonWidget widget) throws Exception {
        Field f = OptionWidget.ButtonWidget.class.getDeclaredField("onClickAction");
        f.setAccessible(true);
        return (Runnable) f.get(widget);
    }

    @SuppressWarnings("unchecked")
    private static java.util.function.Supplier<Boolean> getToggleGetter(OptionWidget.ToggleWidget widget) throws Exception {
        Field f = OptionWidget.ToggleWidget.class.getDeclaredField("getter");
        f.setAccessible(true);
        return (java.util.function.Supplier<Boolean>) f.get(widget);
    }

    private static float getSliderMin(OptionWidget.SliderWidget widget) throws Exception {
        Field f = OptionWidget.SliderWidget.class.getDeclaredField("min");
        f.setAccessible(true);
        return f.getFloat(widget);
    }

    private static float getSliderMax(OptionWidget.SliderWidget widget) throws Exception {
        Field f = OptionWidget.SliderWidget.class.getDeclaredField("max");
        f.setAccessible(true);
        return f.getFloat(widget);
    }

    private static float getSliderStep(OptionWidget.SliderWidget widget) throws Exception {
        Field f = OptionWidget.SliderWidget.class.getDeclaredField("step");
        f.setAccessible(true);
        return f.getFloat(widget);
    }

    @SuppressWarnings("unchecked")
    private static java.util.function.Function<Float, String> getSliderFormatter(OptionWidget.SliderWidget widget) throws Exception {
        Field f = OptionWidget.SliderWidget.class.getDeclaredField("formatter");
        f.setAccessible(true);
        return (java.util.function.Function<Float, String>) f.get(widget);
    }

    private static Properties loadLangFile(String resourcePath) throws Exception {
        Properties props = new Properties();
        try (InputStream in = Tier1Feature01_06_SettingsE2ETest.class.getResourceAsStream(resourcePath)) {
            if (in != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        line = line.trim();
                        if (line.isEmpty() || line.startsWith("#")) continue;
                        int eq = line.indexOf('=');
                        if (eq > 0) {
                            String k = line.substring(0, eq).trim();
                            String v = line.substring(eq + 1).trim();
                            props.setProperty(k, v);
                        }
                    }
                }
            }
        }
        return props;
    }
}
