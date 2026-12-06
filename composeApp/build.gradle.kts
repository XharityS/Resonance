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

version = "0.2.0"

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
            versionCode = 1
            versionName = project.version.toString()
            testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
            packageName = "echostats"
            packageVersion = project.version.toString()
            modules("java.sql", "jdk.unsupported")
            macOS {
                bundleID = "app.echostats"
                // jpackage requires a positive major version for a macOS bundle.
                val (major, remainder) = project.version.toString().split('.', limit = 2)
                dmgPackageVersion = "${major.toInt() + 1}.$remainder"
            }
        }
    }
}
