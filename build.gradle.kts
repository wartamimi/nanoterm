// Plugins are put on the build classpath here (rather than with `plugins { alias(...) apply false }`)
// so that NANOTERM_JVM_ONLY=1 can configure the pure-JVM modules on machines without access to
// Google's Maven repository or the Android SDK. Keep these versions in sync with gradle/libs.versions.toml.
buildscript {
    repositories {
        if (System.getenv("NANOTERM_JVM_ONLY") != "1") google()
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.1.0")
        if (System.getenv("NANOTERM_JVM_ONLY") != "1") {
            classpath("com.android.tools.build:gradle:8.7.3")
            classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.1.0")
            classpath("com.google.devtools.ksp:symbol-processing-gradle-plugin:2.1.0-1.0.29")
        }
    }
}
