import com.android.build.api.variant.FilterConfiguration
import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val splitAbiEnabled = providers.gradleProperty("splitAbi").orNull?.toBoolean() == true
// CI passes deterministic values from scripts/resolve-version.sh. Local builds fall back to
// the historical v0.1.0 defaults so offline builds stay reproducible without running git.
val baseVersionCode = providers.gradleProperty("versionCode").orNull?.toInt() ?: 3
val maxBaseVersionCode = 214_748_364 // baseVersionCode * 10 + 2 must fit in Int.MAX_VALUE
require(baseVersionCode in 1..maxBaseVersionCode) {
    "versionCode ($baseVersionCode) must be in 1..$maxBaseVersionCode"
}
val resolvedVersionName = providers.gradleProperty("versionName").orNull ?: "0.1.0"

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropertiesFile.isFile) {
        keystorePropertiesFile.inputStream().use(::load)
    }
}
val releaseStorePath = System.getenv("PINNACE_KEYSTORE_PATH")
    ?: keystoreProps.getProperty("storeFile")
val releaseStorePassword = System.getenv("PINNACE_KEYSTORE_PASSWORD")
    ?: keystoreProps.getProperty("storePassword")
val releaseKeyAlias = System.getenv("PINNACE_KEY_ALIAS")
    ?: keystoreProps.getProperty("keyAlias")
val releaseKeyPassword = System.getenv("PINNACE_KEY_PASSWORD")
    ?: keystoreProps.getProperty("keyPassword")
val hasReleaseSigning = !releaseStorePath.isNullOrBlank() &&
    !releaseStorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()

android {
    namespace = "app.pinnace.android"
    compileSdk = libs.versions.compileSdk.get().toInt()
    compileSdkMinor = libs.versions.compileSdkMinor.get().toInt()

    defaultConfig {
        applicationId = "io.github.mouse233.pinnace"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = baseVersionCode
        versionName = resolvedVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The release label. The debug build type overrides it with a Debug-suffixed name.
        manifestPlaceholders["appLabel"] = "@string/app_name"
        // A release build that wants Cloudflare remote access supplies its OAuth client here.
        // Cloudflare does not accept a client secret from a native app, so this value is public.
        val cloudflareClientId = System.getenv("PINNACE_CLOUDFLARE_CLIENT_ID")
            ?: providers.gradleProperty("pinnaceCloudflareClientId").orNull
            ?: ""
        buildConfigField("String", "PINNACE_CLOUDFLARE_CLIENT_ID", "\"${cloudflareClientId.replace("\"", "\\\"")}\"")
        if (!splitAbiEnabled) {
            ndk {
                // arm64-v8a is the shipping target; x86_64 exists for the emulator. No 32-bit ABIs.
                abiFilters += listOf("arm64-v8a", "x86_64")
            }
        }
    }

    splits {
        abi {
            isEnable = splitAbiEnabled
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            // Debug builds install and run beside a release build: the suffixed application
            // ID gives each its own sandbox, identity and launcher entry, and the label makes
            // the two obvious in the launcher. Release identity, signing and versioning stay
            // untouched.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appLabel"] = "@string/app_name_debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        generateLocaleConfig = true
    }

    packaging {
        jniLibs {
            // JNA's AAR ships 32-bit and MIPS dispatch libraries; exclude them so universal APKs
            // under splits.abi only package arm64-v8a and x86_64.
            excludes += setOf(
                "lib/armeabi/**",
                "lib/armeabi-v7a/**",
                "lib/mips/**",
                "lib/mips64/**",
                "lib/x86/**",
            )
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// The About page shows the license text that ships with the source tree. Copying it into generated
// assets at build time avoids a second copy in the repository that would silently drift.
abstract class SyncLegalAssets : DefaultTask() {
    @get:InputFile
    abstract val license: RegularFileProperty

    @get:InputFile
    abstract val notices: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val dir = outputDir.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        license.get().asFile.copyTo(dir.resolve("LICENSE.txt"))
        notices.get().asFile.copyTo(dir.resolve("THIRD_PARTY_NOTICES.md"))
    }
}

val syncLegalAssets = tasks.register<SyncLegalAssets>("syncLegalAssets") {
    license.set(rootProject.file("LICENSE"))
    notices.set(rootProject.file("THIRD_PARTY_NOTICES.md"))
    outputDir.set(layout.buildDirectory.dir("generated/legalAssets"))
}

val abiCodeOffsets = mapOf(
    null to 0,          // universal
    "arm64-v8a" to 1,
    "x86_64" to 2,
)

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(syncLegalAssets) { it.outputDir }
        if (splitAbiEnabled) {
            variant.outputs.forEach { output ->
                val abi = output.filters.find {
                    it.filterType == FilterConfiguration.FilterType.ABI
                }?.identifier
                val offset = abiCodeOffsets[abi] ?: 0
                output.versionCode.set(baseVersionCode * 10 + offset)
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core:protocol"))
    implementation(project(":core:wireguard"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    // Stacked column chart for the Data Usage screen.
    implementation(libs.vico.compose.m3)
    // Pure-Java QR decoding for WireGuard config import; no Google Play services.
    implementation(libs.zxing.core)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // AGP's consistent resolution copies the app runtime version into androidTest. Compose
    // 1.14's ui-test needs concurrent-futures 1.2.0, so align both classpaths here.
    constraints {
        implementation(libs.androidx.concurrent.futures)
    }

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
