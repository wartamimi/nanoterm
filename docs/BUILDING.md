# Building NanoTerm

## Requirements

- JDK 17
- Android SDK Platform 35, Build-Tools 35.0.0
- Android NDK 27.2.12479018 (for the PTY JNI library). Override with `-Pnanoterm.ndkVersion=...`.

## Commands

```bash
./gradlew assembleDebug                 # app/build/outputs/apk/debug/app-debug.apk (arm64-v8a)
./gradlew assembleRelease bundleRelease # release APK + AAB (unsigned unless signing env is set)
./gradlew test                          # all unit tests (+ SSH integration tests if configured)
./gradlew :app:lintDebug
```

ABIs: arm64-v8a only by default. For an x86_64 emulator add `-Pnanoterm.abis=arm64-v8a,x86_64`.

### JVM-only build (no Android SDK)

The SSH engine and core logic are plain Kotlin/JVM:

```bash
NANOTERM_JVM_ONLY=1 ./gradlew :core:model:test :ssh:test
```

### SSH integration tests

They run against a real, throwaway OpenSSH server (needs root and `openssh-server`):

```bash
eval "$(sudo scripts/test-sshd.sh)"
NANOTERM_JVM_ONLY=1 ./gradlew :ssh:test
```

Without the `NANOTERM_TEST_SSH_*` variables those tests are skipped, not faked.

## Release signing

Never commit keystores. CI signs only when these repository secrets exist:

| Secret | Value |
|---|---|
| `NANOTERM_KEYSTORE_BASE64` | `base64 -w0 release.jks` |
| `NANOTERM_KEYSTORE_PASSWORD` | keystore password |
| `NANOTERM_KEY_ALIAS` | key alias |
| `NANOTERM_KEY_PASSWORD` | key password |

Locally, export `NANOTERM_KEYSTORE_PATH` plus the three password/alias variables.

Without them, `app-release-unsigned.apk` and an unsigned AAB are produced. An unsigned APK
**cannot be installed**; sign it with `apksigner` first, or install the debug APK (debug-signed,
package `com.nanoterm.app.debug`, installs side by side with release).

## CI

`.github/workflows/android.yml`: JDK 17 → SDK/NDK install → Gradle cache → throwaway sshd →
`test` → `lintDebug` → debug APK, release APK, AAB → ABI check → `build-info.txt` with sizes and
SHA-256 → artifacts.
