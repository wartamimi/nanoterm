import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

// Pure JVM: the SSH engine is tested on a desktop JVM against a real OpenSSH server
// (see scripts/test-sshd.sh) and runs unchanged on Android.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    api(project(":core:model"))
    api(libs.sshj)
    implementation(libs.bcprov)
    implementation(libs.bcpkix)
    testImplementation(libs.junit)
}

tasks.test {
    // Integration tests read NANOTERM_TEST_SSH_* from the environment and are skipped when absent.
    environment(System.getenv().filterKeys { it.startsWith("NANOTERM_TEST_SSH_") })
    testLogging { events("passed", "skipped", "failed"); showStandardStreams = false; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
