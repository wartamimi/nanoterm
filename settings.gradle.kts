dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "NanoTerm"

// Pure JVM modules: build and test without the Android SDK.
include(":core:model")
include(":ssh")

// Android modules: need the Android SDK (and NDK for :terminal:emulator).
// Set NANOTERM_JVM_ONLY=1 to configure only the JVM modules (used where no SDK is available).
if (System.getenv("NANOTERM_JVM_ONLY") != "1") {
    include(":app")
    include(":core:database")
    include(":core:security")
    include(":terminal:emulator")
    include(":terminal:view")
    include(":localruntime")
}
