import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.pinnace.core.protocol"
    compileSdk = libs.versions.compileSdk.get().toInt()
    compileSdkMinor = libs.versions.compileSdkMinor.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // libpinnace_ffi.so is prebuilt and committed under src/main/jniLibs;
    // scripts/build-native.sh refreshes it when the core or toolchain changes.
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // Generated UniFFI bindings annotate the API 34+ SystemCleaner with @RequiresApi.
    implementation(libs.androidx.annotation)
    // The generated UniFFI bindings use kotlinx.coroutines for suspend functions.
    api(libs.kotlinx.coroutines.core)
    // UniFFI's Kotlin runtime calls into Rust through JNA; Android needs the AAR variant.
    implementation(libs.jna) { artifact { type = "aar" } }
}
