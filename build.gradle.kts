buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
}

// Versao unica do projeto (desktop e Android). Pode ser sobrescrita com -Pargos.version=1.2.3
val argosVersion: String = providers.gradleProperty("argos.version").orElse("1.0.0").get()
allprojects {
    extra["argosVersion"] = argosVersion
}
