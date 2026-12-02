plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val abis = providers.gradleProperty("nanoterm.abis").getOrElse("arm64-v8a").split(",")

android {
    namespace = "com.nanoterm.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.nanoterm.app"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.gradleProperty("nanoterm.versionCode").getOrElse("1").toInt()
        versionName = providers.gradleProperty("nanoterm.versionName").getOrElse("0.1.0")
        ndk { abiFilters += abis }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Release signing only when CI secrets (or a local keystore.properties-free env) provide them.
    // Without them the release build is produced unsigned; see docs/BUILDING.md.
    val keystorePath = System.getenv("NANOTERM_KEYSTORE_PATH")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("NANOTERM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("NANOTERM_KEY_ALIAS")
                keyPassword = System.getenv("NANOTERM_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // Extract native libraries to nativeLibraryDir: binaries placed there (Phase 5) are executable.
        jniLibs.useLegacyPackaging = true
        resources.excludes += listOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            "META-INF/DEPENDENCIES",
            "META-INF/INDEX.LIST",
        )
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Vendored Termux sources carry their own lint debt; fail only on errors in our code.
        abortOnError = true
        checkReleaseBuilds = true
        disable += listOf("MissingTranslation")
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:database"))
    implementation(project(":core:security"))
    implementation(project(":ssh"))
    implementation(project(":terminal:view"))
    implementation(project(":localruntime"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
