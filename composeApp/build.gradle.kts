import com.android.build.api.dsl.ApplicationExtension
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.multiplatform)
    alias(libs.plugins.compose)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.android.application) apply false
}

version = "0.4.0"

val appVersion = project.version.toString()
val generatedVersion = layout.buildDirectory.dir("generated/echostatsVersion")
val generateAppVersion by tasks.registering {
    inputs.property("version", appVersion)
    outputs.dir(generatedVersion)
    doLast {
        val file = generatedVersion.get().file("echostats/AppVersion.kt").asFile
        file.parentFile.mkdirs()
        file.writeText("package echostats\n\ninternal const val APP_VERSION = \"$appVersion\"\n")
    }
}

// Native installers use numeric versions. Reserve the last slot of each patch for the stable build.
val (major, minor, patch) = appVersion.substringBefore('-').split('.').map(String::toInt)
val buildSlot = if ('-' in appVersion) appVersion.substringAfter("-beta.").toInt().also { require(it in 1..98) } else 99
val installerPatch = patch * 100 + buildSlot
require(installerPatch <= 65535)

// Desktop builds are usable on machines that have only a JDK.
val androidEnabled = providers.gradleProperty("enableAndroid").orNull == "true"
if (androidEnabled) {
    apply(plugin = "com.android.application")
    configure<ApplicationExtension> {
        namespace = "echostats"
        compileSdk = 36
        buildToolsVersion = "35.0.0"
        defaultConfig {
            applicationId = "app.echostats"
            minSdk = 26
            targetSdk = 36
            versionCode = 3
            versionName = project.version.toString()
            testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
        // Keep the installed release unchanged until the shrunk build passes device workflow checks.
        if (providers.gradleProperty("shrinkAndroid").orNull == "true") {
            buildTypes.getByName("release") {
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            }
        }
        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        sourceSets.getByName("androidTest").assets.srcDir("src/desktopTest/resources")
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions { optIn.add("kotlin.time.ExperimentalTime") }
    jvm("desktop")
    if (androidEnabled) androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    applyDefaultHierarchyTemplate()
    sourceSets {
        commonMain.get().kotlin.srcDir(generateAppVersion)
        commonMain.dependencies {
            implementation(compose.foundation)
            implementation(compose.components.resources)
            implementation(libs.coroutines)
            implementation(libs.serialization)
            implementation(libs.datetime)
        }
        val jvmMain by creating { dependsOn(commonMain.get()) }
        if (androidEnabled) getByName("androidMain") {
            dependsOn(jvmMain)
            dependencies {
                implementation(libs.android.activity)
                implementation(libs.android.viewmodel)
                implementation(libs.android.documentfile)
                implementation(libs.android.sqlite)
            }
        }
        if (androidEnabled) getByName("androidInstrumentedTest") {
            dependencies {
                implementation(libs.android.test.core)
                implementation(libs.android.test.runner)
            }
        }
        val desktopMain by getting {
            dependsOn(jvmMain)
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.sqlite.driver)
                // Windows WAL recovery with an outstanding mapping of the shared index.
                implementation(libs.sqlite.jdbc)
                implementation(libs.jna)
            }
        }
        val desktopTest by getting {
            dependencies { implementation(kotlin("test")) }
        }
    }
}

compose.resources {
    packageOfResClass = "echostats.resources"
}

sqldelight {
    databases {
        create("EchoDatabase") { packageName.set("echostats.db") }
    }
}

compose.desktop {
    application {
        mainClass = "echostats.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "resonance"
            packageVersion = "$major.$minor.$installerPatch"
            modules("java.sql", "jdk.unsupported", "jdk.localedata")
            macOS {
                bundleID = "app.echostats"
                // jpackage requires a positive major version for a macOS bundle.
                packageVersion = "${major + 1}.$minor.$installerPatch"
            }
        }
    }
}
