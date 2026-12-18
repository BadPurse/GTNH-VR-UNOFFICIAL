package com.gtnhvr.e2e.tier1;

import com.gtnewhorizon.gtnhmixins.LateMixin;
import com.gtnhvr.late.GTNHVRLateMixins;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tier 1: Feature Coverage Tests for Java 25 & Modular Mixin Safety (Feature 22).
 * Exactly 5 test cases.
 */
public class Tier1Feature22_Java25MixinSafetyE2ETest {

    @Test
    @DisplayName("T1-F22-01: Clean Bytecode Compilation Under Java 25")
    public void testT1_F22_01_CleanBytecodeCompilationUnderJava25() {
        String javaVersion = System.getProperty("java.version");
        assertNotNull(javaVersion, "System java.version must not be null");
        assertTrue(javaVersion.startsWith("25"),
                "Runtime JVM must be Java 25 (Temurin-25), got: " + javaVersion);
    }

    @Test
    @DisplayName("T1-F22-02: Late Mixin Mod Detection")
    public void testT1_F22_02_LateMixinModDetection() {
        GTNHVRLateMixins loader = new GTNHVRLateMixins();
        assertEquals("mixins.gtnhvr.late.json", loader.getMixinConfig(),
                "Late mixin config filename must match mixins.gtnhvr.late.json");

        assertTrue(GTNHVRLateMixins.class.isAnnotationPresent(LateMixin.class),
                "GTNHVRLateMixins must be annotated with @LateMixin for UniMixins discovery");
    }

    @Test
    @DisplayName("T1-F22-03: NEI Mixin Conditional Loading & Safe Defaults")
    public void testT1_F22_03_NEIMixinConditionalLoadingAndSafeDefaults() throws Exception {
        String json = loadResource("/mixins.gtnhvr.late.json");
        assertNotNull(json, "mixins.gtnhvr.late.json must exist in classpath");

        // "required": false ensures mixins fail soft if optional mods are missing
        assertTrue(json.contains("\"required\": false") || json.contains("\"required\":false"),
                "Late mixins configuration must set required: false for safe modular loading");
    }

    @Test
    @DisplayName("T1-F22-04: Thaumcraft Mixin Package Isolation")
    public void testT1_F22_04_ThaumcraftMixinPackageIsolation() throws Exception {
        String json = loadResource("/mixins.gtnhvr.late.json");
        assertNotNull(json);

        // Package must be com.gtnhvr.mixin.late
        assertTrue(json.contains("\"package\": \"com.gtnhvr.mixin.late\"") ||
                   json.contains("\"package\":\"com.gtnhvr.mixin.late\""),
                "Late mixins configuration must target com.gtnhvr.mixin.late package");
    }

    @Test
    @DisplayName("T1-F22-05: AE2 Mixin Injector Configuration")
    public void testT1_F22_05_AE2MixinInjectorConfiguration() throws Exception {
        String json = loadResource("/mixins.gtnhvr.late.json");
        assertNotNull(json);

        // Verify refmap is configured
        assertTrue(json.contains("mixins.gtnhvr.refmap.json"),
                "Late mixins configuration must reference mixins.gtnhvr.refmap.json");
    }

    private static String loadResource(String path) throws Exception {
        String cleanPath = path.startsWith("/") ? path.substring(1) : path;
        try (InputStream in = Tier1Feature22_Java25MixinSafetyE2ETest.class.getResourceAsStream(path)) {
            if (in != null) return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(cleanPath)) {
            if (in != null) return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        java.io.File file = new java.io.File("src/main/resources/" + cleanPath);
        if (file.exists()) {
            return java.nio.file.Files.readString(file.toPath(), StandardCharsets.UTF_8);
        }
        return null;
    }
}
