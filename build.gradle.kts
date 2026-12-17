import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.0"
    kotlin("plugin.serialization") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
}

group = "com.novanex.vpnpro"
version = "2.0.0"

kotlin {
    jvmToolchain(17)
}

dependencies {
    // Compose Multiplatform Desktop & Material 3
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    // Coroutines (Desktop Swing dispatcher for Compose UI)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")

    // JSON Serialization & Networking
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // QR Code decoding from image files
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.google.zxing:javase:3.5.3")
}

compose.desktop {
    application {
        mainClass = "MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "NOVANEX VPN Pro"
            packageVersion = "2.0.0"
            description = "NOVANEX VPN Pro Desktop Client powered by sing-box"
            vendor = "NOVANEX"
            copyright = "Copyright (c) 2026 NOVANEX"

            modules(
                "java.naming",
                "java.management",
                "jdk.unsupported",
                "java.desktop"
            )

            // Packages app-resources/windows/sing-box.exe into the final .exe/.msi/distributable
            appResourcesRootDir.set(project.layout.projectDirectory.dir("app-resources"))

            windows {
                menuGroup = "NOVANEX"
                shortcut = true
                perUserInstall = true
                upgradeUuid = "a7e9b4c2-6f1d-4e3a-9c8b-2d5f1e7a3b9c"
                iconFile.set(project.file("app-resources/windows/novanex.ico"))
            }
        }
    }
}
