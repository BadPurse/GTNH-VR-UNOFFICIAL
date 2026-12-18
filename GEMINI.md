# STRICT PROJECT RULES & CONSTRAINTS: GTNH VR (GT_New_Horizons_2.9.0)

## 1. RUNTIME & JAVA VERSION (HARD REQUIREMENT)
- **TARGET JAVA: JAVA 25 (OpenJDK 25)**. See `.java-version` (25) and `gradle.properties` (`enableModernJavaSyntax = modern`).
- **ABSOLUTE BAN:** NEVER assume Java 8. NEVER propose Java 8 bytecode compatibility, downgrades, or legacy workarounds.
- **JVM INTERNALS:** Respect modern Java 25 constraints: strict encapsulation, modern Foreign Function & Memory APIs, modern JVM garbage collection (ZGC / Shenandoah), no illegal reflective access to unexported internal JDK modules.

## 2. PROJECT TOPOLOGY & PATHS
- **Instance Root:** `C:\Users\BadPurse\AppData\Roaming\PrismLauncher\instances\GT_New_Horizons_2.9.0_Java_17-26`
- **Client Game Directory:** `C:\Users\BadPurse\AppData\Roaming\PrismLauncher\instances\GT_New_Horizons_2.9.0_Java_17-26\.minecraft`
- **Server Directory:** `C:\Users\BadPurse\AppData\Roaming\PrismLauncher\instances\GT_New_Horizons_2.9.0_Java_17-26\Server`
- **Mod Development Repository:** `C:\Users\BadPurse\AppData\Roaming\PrismLauncher\instances\GT_New_Horizons_2.9.0_Java_17-26\GTNH-VR-UNOFFICIAL`

## 3. ENGINE & GRAPHICS ARCHITECTURE
- **Modpack:** GT New Horizons 2.9.0 (heavily modernized 1.7.10).
- **Windowing & GL Context:** `lwjgl3ify` (LWJGL 3 / GLFW). DO NOT assume LWJGL 2 Display / Mouse / Keyboard classes unless wrapped or bridged by lwjgl3ify.
- **Rendering Pipeline:** `Angelica` (backport of Sodium / Iris pipeline for 1.7.10). Shaders and rendering states must align with Angelica.
- **Build System:** RetroFuturaGradle (RFG) with modern Java Gradle Kotlin DSL (`build.gradle.kts`).

## 4. FOCUS TASK: VR GUI & INVENTORY STUTTERING
- **Core Mod:** Vivecraft VR 1.7.10 ported to GTNH modern stack.
- **Symptom:** Micro-stutters and frame rate drops when opening, closing, or navigating inventory screens (vanilla chests, custom GregTech machines, NEI).
- **Key Suspects to Investigate:**
  1. **FBO & Texture Uploads:** VR GUI is rendered into an off-screen Framebuffer Object (FBO) and drawn onto a 3D in-world quad. Repeated unbuffered `glBindFramebuffer`, `glTexSubImage2D`, or pipeline stalls trigger GPU/CPU sync stalls.
  2. **NEI Panel & Item Tooltips:** Thousands of items in NEI calculating tooltips/NBT/render animations every VR frame when the raycaster collides with slots.
  3. **Angelica State Conflicts:** OpenGL blend, depth, or shader state leaks between Angelica's world render and Vivecraft's 2D-in-3D GUI pass.
  4. **Mouse / Controller Event Scaling:** Raw mouse and controller raycast coordinates passing to `GuiScreen.drawScreen` (ref: commit 5884480).

## 5. REASONING & DEVELOPMENT DISCIPLINE
- Always inspect actual code in `src/main/java` before making assumptions.
- Propose verifiable, minimal changes targeted at rendering and event handling.
- Verify that changes compile cleanly under Gradle with Java 25.
