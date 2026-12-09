import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

// The Go library is built by scripts/build-wireguard.sh, which unpacks gomobile's
// AAR into build/generated/wireguard. The AAR itself is not a Gradle dependency:
// an Android library cannot repackage a local AAR transitively, so the generated
// classes.jar and jniLibs are consumed directly.
val generated = layout.projectDirectory.dir("build/generated/wireguard")
val generatedJar = generated.file("classes.jar")
val generatedJni = rootProject.layout.projectDirectory.dir("core/wireguard/src/main/jniLibs")
val wireGuardScript = rootProject.layout.projectDirectory.file("scripts/build-wireguard.sh")
val wireGuardSources = rootProject.layout.projectDirectory.dir("native/wireguard")

android {
    namespace = "app.pinnace.wireguard"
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

    packaging {
        jniLibs {
            // Keep the .so files page-aligned for Android's 16 KB page-size requirement.
            useLegacyPackaging = false
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

val buildWireGuardNative = tasks.register<Exec>("buildWireGuardNative") {
    group = "build"
    description = "Builds the pinned wireguard-go + gVisor library for arm64-v8a and x86_64"
    workingDir(rootProject.projectDir)
    inputs.files(
        rootProject.fileTree(wireGuardSources) {
            include("*.go", "go.mod", "go.sum")
            exclude("**/*_test.go")
        },
    )
    inputs.file(wireGuardScript)
    outputs.file(generatedJar)
    outputs.dir(generatedJni)
    commandLine("bash", wireGuardScript.asFile.absolutePath)
}

tasks.named("preBuild").configure {
    dependsOn(buildWireGuardNative)
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    implementation(files(generatedJar).builtBy(buildWireGuardNative))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
