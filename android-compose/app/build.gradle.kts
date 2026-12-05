import org.degen.view.gradle.PackageRustAndroidTask

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.degen.view"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "org.degen.view"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

val rustBridgeDir = rootProject.projectDir.resolve("rust-bridge")
val rustOutputDir = rootProject.layout.buildDirectory.dir("boltffi")

val packageRustAndroid = tasks.register<PackageRustAndroidTask>("packageRustAndroid") {
    rustProjectDirectory.set(rustBridgeDir)
    inputFiles.from(
        rustBridgeDir.resolve("boltffi.toml"),
        rustBridgeDir.resolve("Cargo.toml"),
        rustBridgeDir.resolve("Cargo.lock"),
        rustBridgeDir.resolve("src"),
        rootProject.projectDir.parentFile.resolve("Cargo.toml"),
        rootProject.projectDir.parentFile.resolve("crates/market-core/Cargo.toml"),
        rootProject.projectDir.parentFile.resolve("crates/market-core/src")
    )
    kotlinSourcesDirectory.set(rustOutputDir.map { it.dir("kotlin") })
    jniLibrariesDirectory.set(rustOutputDir.map { it.dir("jniLibs") })
    includeDirectory.set(rustOutputDir.map { it.dir("include") })
}

androidComponents {
    onVariants { variant ->
        variant.sources.kotlin?.addGeneratedSourceDirectory(
            packageRustAndroid,
            PackageRustAndroidTask::kotlinSourcesDirectory
        )
        variant.sources.jniLibs?.addGeneratedSourceDirectory(
            packageRustAndroid,
            PackageRustAndroidTask::jniLibrariesDirectory
        )
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.okhttp)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
