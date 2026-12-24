import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

val argosVersion = rootProject.extra["argosVersion"] as String

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.jna.platform)
}

val generateVersion = tasks.register("generateVersion") {
    val out = layout.buildDirectory.dir("generated/version")
    val v = argosVersion
    inputs.property("version", v)
    outputs.dir(out)
    doLast {
        val f = out.get().file("io/github/ald3b4r4n/argos/desktop/BuildInfo.kt").asFile
        f.parentFile.mkdirs()
        f.writeText("package io.github.ald3b4r4n.argos.desktop\n\nobject BuildInfo {\n    const val VERSION = \"$v\"\n}\n")
    }
}
sourceSets["main"].kotlin.srcDir(generateVersion)

compose.desktop {
    application {
        mainClass = "io.github.ald3b4r4n.argos.desktop.MainKt"
        jvmArgs += listOf("-Xms64m", "-Xmx768m", "-Dfile.encoding=UTF-8", "-Dsun.stdout.encoding=UTF-8")

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Argos"
            packageVersion = argosVersion
            // ASCII puro: jpackage grava a descricao no .exe sem UTF-8.
            description = "Argos Screen Recorder"
            vendor = "A&R Software Development"
            copyright = "Copyright 2026 Antonio Rafael. MIT License."
            licenseFile.set(rootProject.file("LICENSE"))
            modules("java.naming", "jdk.unsupported", "java.prefs", "java.management", "jdk.crypto.ec")
            appResourcesRootDir.set(project.layout.projectDirectory.dir("engine-resources"))

            windows {
                iconFile.set(rootProject.file("art/argos.ico"))
                menuGroup = "Argos"
                menu = true
                shortcut = true
                dirChooser = true
                perUserInstall = true
                // UUID fixo para atualizacao por cima da instalacao anterior.
                upgradeUuid = "a8e4c1b7-92d5-4f38-8a1c-6e2b7d9f4a12"
            }
        }
    }
}
