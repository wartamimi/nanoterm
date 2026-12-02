plugins {
    id("com.android.library")
}

// Vendored Termux terminal-emulator (see NOTICE.md), modified for pluggable transports.
android {
    namespace = "com.termux.emulator"
    compileSdk = 35
    ndkVersion = providers.gradleProperty("nanoterm.ndkVersion").getOrElse("27.2.12479018")

    defaultConfig {
        minSdk = 26
        externalNativeBuild {
            ndkBuild {
                cFlags += listOf("-std=c11", "-Wall", "-Wextra", "-Werror", "-Os", "-fno-stack-protector", "-Wl,--gc-sections")
            }
        }
        ndk {
            abiFilters += providers.gradleProperty("nanoterm.abis").getOrElse("arm64-v8a").split(",")
        }
    }

    externalNativeBuild {
        ndkBuild {
            path = file("src/main/jni/Android.mk")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.annotation)
    testImplementation(libs.junit)
}
