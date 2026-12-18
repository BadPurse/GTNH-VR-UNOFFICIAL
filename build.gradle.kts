
plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

repositories {
    maven {
        name = "GTNH Maven"
        url = uri("https://nexus.gtnewhorizons.com/repository/public/")
    }
    mavenCentral()
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.withType<Jar>().configureEach {
    manifest {
        attributes(
            "Lwjgl3ify-Aware" to "true"
        )
    }
}

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    relocate("org.lwjgl.openxr", "com.gtnhvr.openxr")
}

val unsealedLwjgl = tasks.register<Jar>("unsealedLwjgl") {
    val lwjglConfig = configurations.detachedConfiguration(
        dependencies.create("org.lwjgl.lwjgl:lwjgl:2.9.4-nightly-20150209")
    ).apply { isTransitive = false }
    val lwjgl2 = lwjglConfig.singleFile
    from(zipTree(lwjgl2)) {
        exclude("META-INF/**")
    }
    archiveFileName.set("unsealed-lwjgl.jar")
    destinationDirectory.set(layout.buildDirectory.dir("unsealed"))
}

tasks.withType<Test>().configureEach {
    dependsOn(unsealedLwjgl)
    classpath = files(unsealedLwjgl.map { it.archiveFile }) + classpath + files(sourceSets["main"].output.resourcesDir)
    useJUnitPlatform()
    systemProperty("java.awt.headless", "true")
    jvmArgs(
        "--enable-native-access=ALL-UNNAMED",
        "-XX:+EnableDynamicAgentLoading",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang.reflect=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang.invoke=ALL-UNNAMED",
        "--add-opens", "java.base/java.io=ALL-UNNAMED",
        "--add-opens", "java.base/java.nio=ALL-UNNAMED",
        "--add-opens", "java.base/java.util=ALL-UNNAMED",
        "--add-opens", "java.base/sun.nio.ch=ALL-UNNAMED"
    )
    testLogging {
        showStandardStreams = true
        events(
            org.gradle.api.tasks.testing.logging.TestLogEvent.PASSED,
            org.gradle.api.tasks.testing.logging.TestLogEvent.SKIPPED,
            org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED
        )
        showExceptions = true
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}





