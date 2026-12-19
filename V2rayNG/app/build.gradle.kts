plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    id("com.jaredsburrows.license")
}

fun getVersionName(project: Project): String {
    // VISORAA: gradle.properties carries the version we ship, so a build never depends on which tag
    // happens to be nearest to the commit.
    val own = (project.findProperty("visoraaVersion") as? String)?.removePrefix("v")
    if (!own.isNullOrEmpty()) return own
    val override = (project.findProperty("VERSION_NAME") as? String)?.removePrefix("v")
        ?: (project.findProperty("versionName") as? String)?.removePrefix("v")
    if (!override.isNullOrEmpty()) return override
    return try {
        val process = ProcessBuilder("git", "describe", "--tags", "--abbrev=0", "--match", "v*").start()
        val version = process.inputStream.bufferedReader().readText().trim().removePrefix("v")
        if (version.isEmpty()) "1.0.4" else version
    } catch (e: Exception) {
        "1.0.4"
    }
}

fun getVersionCodeFromGit(): Int {
    return try {
        val process = ProcessBuilder("git", "rev-list", "--count", "HEAD").start()
        val count = process.inputStream.bufferedReader().readText().trim().toIntOrNull()
        count ?: 712
    } catch (e: Exception) {
        712
    }
}

android {
    // The namespace generates the R/BuildConfig classes and 65 source files import
    // com.kiktor.v2whitelist.R, so it stays as the code package; applicationId below is what
    // identifies the app on a device (and it is what the store/update path sees).
    namespace = "com.kiktor.v2whitelist"
    compileSdk = 36

    lint {
        disable.add("MissingTranslation")
        abortOnError = false
    }

    // Payment requisites are never baked in: the SBP link is passed at build time and defaults to empty,
    // so a build without verified payment instructions ships no payment details whatsoever.
    val visoraaSbpUrl: String =
        (System.getenv("VISORAA_SBP_URL") ?: (project.findProperty("visoraa.sbpUrl") as String?) ?: "").trim()

    defaultConfig {
        applicationId = "com.visoraa.vpn"
        minSdk = 24
        targetSdk = 36
        buildConfigField("String", "PAY_SBP_URL", "\"${visoraaSbpUrl.replace("\"", "")}\"")
        buildConfigField("Boolean", "PAY_SBP_ENABLED", visoraaSbpUrl.isNotBlank().toString())
        versionCode = getVersionCodeFromGit()
        versionName = getVersionName(project)
        multiDexEnabled = true

        val abiFilterList = (properties["ABI_FILTERS"] as? String)?.split(';')
        splits {
            abi {
                isEnable = true
                reset()
                if (abiFilterList != null && abiFilterList.isNotEmpty()) {
                    include(*abiFilterList.toTypedArray())
                } else {
                    include(
                        "arm64-v8a",
                        "armeabi-v7a",
                        "x86_64",
                        "x86"
                    )
                }
                isUniversalApk = abiFilterList.isNullOrEmpty()
            }
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val enableR8 = (project.findProperty("ENABLE_R8") as? String)?.toBoolean()
        ?: (project.findProperty("enableR8") as? String)?.toBoolean()
        ?: false

    // Signing material comes from the environment (CI secrets or a local export). This repository is
    // public: anything committed here must be assumed leaked, so no keystore and no password is tracked.
    val visoraaStorePass = System.getenv("VISORAA_STORE_PASSWORD").orEmpty()
    val visoraaKeyPass = System.getenv("VISORAA_KEY_PASSWORD").orEmpty()
    val visoraaKeyAlias = System.getenv("VISORAA_KEY_ALIAS") ?: "visoraa"
    val visoraaKeystore = System.getenv("VISORAA_KEYSTORE")?.let { file(it) }
        ?: rootProject.file("signing/visoraa-release.p12")
    val hasReleaseSigning = visoraaStorePass.isNotEmpty() && visoraaKeyPass.isNotEmpty() &&
        visoraaKeystore.exists()

    signingConfigs {
        if (hasReleaseSigning) {
            create("visoraa") {
                storeFile = visoraaKeystore
                storePassword = visoraaStorePass
                keyAlias = visoraaKeyAlias
                keyPassword = visoraaKeyPass
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        debug {
            signingConfig = if (hasReleaseSigning) signingConfigs.getByName("visoraa")
            else signingConfigs.getByName("debug")
            isMinifyEnabled = enableR8
            if (enableR8) {
                proguardFiles(
                    getDefaultProguardFile("proguard-android-optimize.txt"),
                    "proguard-rules.pro"
                )
            }
        }
        release {
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("visoraa")
            isShrinkResources = true
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    flavorDimensions.add("distribution")
    productFlavors {
        create("fdroid") {
            dimension = "distribution"
            applicationIdSuffix = ".fdroid"
            buildConfigField("String", "DISTRIBUTION", "\"F-Droid\"")
        }
        create("playstore") {
            dimension = "distribution"
            buildConfigField("String", "DISTRIBUTION", "\"Play Store\"")
        }
    }

    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("libs")
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    applicationVariants.all {
        val variant = this
        val isFdroid = variant.productFlavors.any { it.name == "fdroid" }
        if (isFdroid) {
            val versionCodes =
                mapOf(
                    "armeabi-v7a" to 2, "arm64-v8a" to 1, "x86" to 4, "x86_64" to 3, "universal" to 0
                )

            variant.outputs
                .map { it as com.android.build.gradle.internal.api.ApkVariantOutputImpl }
                .forEach { output ->
                    val abi = output.getFilter("ABI") ?: "universal"
                    output.outputFileName = "v2whitelist_${variant.versionName}-fdroid_${abi}.apk"
                    if (versionCodes.containsKey(abi)) {
                        output.versionCodeOverride =
                            (100 * variant.versionCode + versionCodes[abi]!!).plus(5000000)
                    } else {
                        return@forEach
                    }
                }
        } else {
            val versionCodes =
                mapOf("armeabi-v7a" to 4, "arm64-v8a" to 4, "x86" to 4, "x86_64" to 4, "universal" to 4)

            variant.outputs
                .map { it as com.android.build.gradle.internal.api.ApkVariantOutputImpl }
                .forEach { output ->
                    val abi = if (output.getFilter("ABI") != null)
                        output.getFilter("ABI")
                    else
                        "universal"

                    output.outputFileName = "v2whitelist_${variant.versionName}_${abi}.apk"
                    if (versionCodes.containsKey(abi)) {
                        output.versionCodeOverride =
                            (1000000 * versionCodes[abi]!!).plus(variant.versionCode)
                    } else {
                        return@forEach
                    }
                }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

}
// Release builds may only be produced with the real signing key: keep the check at project level
// (a tasks { } reference inside android { } does not compile in the Kotlin DSL).
tasks.matching { it.name.startsWith("assemble") && it.name.contains("Release") }.configureEach {
    doFirst {
        val pass = System.getenv("VISORAA_STORE_PASSWORD").orEmpty()
        val key = System.getenv("VISORAA_KEY_PASSWORD").orEmpty()
        val ks = System.getenv("VISORAA_KEYSTORE")?.let { file(it) } ?: rootProject.file("signing/visoraa-release.p12")
        if (pass.isEmpty() || key.isEmpty() || !ks.exists()) {
            throw GradleException(
                "Release signing is not configured. Export VISORAA_KEYSTORE, VISORAA_STORE_PASSWORD and " +
                    "VISORAA_KEY_PASSWORD (CI: repository secrets). Refusing to build an unsigned/debug-signed release."
            )
        }
    }
}


dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:config"))
    implementation(project(":core:subscription"))
    implementation(project(":core:domain"))
    implementation(project(":core:repository"))

    // Core Libraries
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar", "*.jar"))))

    // AndroidX Core Libraries
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.preference.ktx)
    implementation(libs.recyclerview)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.viewpager2)
    implementation(libs.androidx.fragment)

    // UI Libraries
    implementation(libs.material)
    implementation(libs.toasty)
    implementation(libs.editorkit)
    implementation(libs.flexbox)

    // Data and Storage Libraries
    implementation(libs.mmkv.static)
    implementation(libs.gson)
    implementation(libs.okhttp)

    // Reactive and Utility Libraries
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // Language and Processing Libraries
    implementation(libs.language.base)
    implementation(libs.language.json)

    // Intent and Utility Libraries
    implementation(libs.quickie.foss)
    implementation(libs.core)

    // AndroidX Lifecycle and Architecture Components
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.livedata.ktx)
    implementation(libs.lifecycle.runtime.ktx)

    // Background Task Libraries
    implementation(libs.work.runtime.ktx)
    implementation(libs.work.multiprocess)

    // Multidex Support

    // Testing Libraries
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    testImplementation(libs.org.mockito.mockito.inline)
    testImplementation(libs.mockito.kotlin)
    coreLibraryDesugaring(libs.desugar.jdk.libs)
}
