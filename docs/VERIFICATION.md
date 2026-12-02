# Feature verification report

Last updated: 2026-12-02. "Tested" means an automated test exercised the real behaviour (real
processes, real PTY, real OpenSSH server, real Android Keystore). Nothing here was tested on a
physical phone yet.

Where tests run:
- **JVM**: `:core:model:test`, `:ssh:test` on the CI runner (and in the dev container), the SSH
  tests against a throwaway OpenSSH server (`scripts/test-sshd.sh`).
- **Emulator**: `app/src/androidTest/.../DeviceTests.kt` on an Android 14 (API 34) x86_64 emulator
  in GitHub Actions (`device-tests` job). Emulator, not hardware.

## Phase 1 — Foundation

| Feature | Status | Evidence / limitation |
|---|---|---|
| Gradle KTS multi-module project, AGP 8.7.3, Kotlin 2.1, JDK 17 | Implemented, builds | CI `build` job |
| Debug APK, release APK (R8), AAB | Built | CI artifacts; release ≈5.0 MB, debug ≈15 MB, arm64-v8a only (checked in CI) |
| Release signing | Implemented, **not exercised** | No signing secrets configured, so release outputs are unsigned |
| Navigation (Home, Terminal, Servers, Files, Settings) | Implemented | Not UI-tested |
| Dark (default) / light / system theme | Implemented | Not UI-tested |
| Room database (9 tables), schema export | Implemented | Encrypted-password round trip tested on emulator |
| DataStore settings | Implemented | Not tested |
| Keystore AES-GCM secret encryption | Implemented, tested | Emulator: round trip, random IV, tamper rejected |
| Lint | Passing | `:app:lintDebug` |

## Phase 2 — Local terminal

| Feature | Status | Evidence / limitation |
|---|---|---|
| Real PTY shell (`/system/bin/sh`) via JNI | Tested on emulator | Commands run, `tty` is `/dev/pts/N`, `stty size` correct, exit code reported |
| Resize (TIOCSWINSZ) | Tested on emulator | `stty size` changes after resize |
| Ctrl+C to foreground process | Tested on emulator | `sleep` interrupted, `$?`=130 |
| ANSI/xterm emulation (Termux engine) | Tested | Termux's own emulator unit tests pass in CI; emulator test checks SGR sequences are interpreted |
| Multiple sessions, tabs, rename, close | Implemented | **Not UI-tested** |
| Keyboard toolbar (ESC TAB CTRL ALT ^C ^D ^Z arrows) | Implemented via TerminalView key handling | **Needs physical-device check** with real soft keyboards |
| Copy/paste, text selection, pinch zoom, font size | Implemented (Termux view) | **Needs device check** |
| Foreground service + notification + "Stop all" | Implemented | **Needs device check** (background kill behaviour differs per vendor) |
| Command history | Shell's own history only | mksh history works in-session; NanoTerm-side history table exists, no UI |
| Search output | **Not implemented** | |
| BusyBox, bash, curl, wget, unzip | **Not implemented** (Phase 5) | Availability today depends on the device's toybox |

## Phase 3 — SSH

| Feature | Status | Evidence / limitation |
|---|---|---|
| Password auth | Tested (JVM + emulator) | Wrong password → "Authentication failed" |
| Key auth: Ed25519, RSA, encrypted keys | Tested (JVM) | Generated and imported keys log in; wrong passphrase reported |
| ECDSA keys | Supported by sshj | **Not covered by a test** |
| Host key: first-use prompt with SHA-256 fingerprint | Tested (JVM) | Fingerprint equals `ssh-keygen -lf` |
| Host key changed → refused, no prompt | Tested (JVM) | Store not modified |
| Interactive remote PTY, resize, Ctrl+C, exit status | Tested (JVM + emulator) | Emulator test drives the app's `SshTerminalTransport` against real sshd |
| tmux attach / start directory | Start directory tested on emulator; tmux path **not tested** (tmux absent on test server) | |
| Keepalive, timeouts, error classification | Refused / unknown host tested; keepalive **not tested** on flaky networks | |
| Multiple simultaneous sessions | Implemented | **Not tested** |
| Reconnect | Implemented (new session, same profile) | **Not UI-tested** |
| SFTP list/upload (atomic)/download/resume/cancel/rename/delete/chmod | Engine tested (JVM) | **No UI yet** (Phase 4) |
| Local port forwarding, ProxyJump | Engine tested (JVM) | **No UI yet** (Phase 7) |
| Remote forwarding, SOCKS proxy, ssh_config import UI | **Not implemented** | Parser exists and is unit-tested |

## Phases 4–8

Not implemented: file manager UI, code editor, Git, PRoot/distros, package manager, snippets UI,
Docker, monitoring, biometric lock, backup/restore. The app does not claim them; the Files tab says so.

## Needs a physical ARM64 device

Soft-keyboard behaviour with Gboard/SwiftKey, the toolbar, text selection, the foreground service
under Doze and vendor battery managers, cold start time, idle memory, rendering smoothness, and
`libtermux.so` on real arm64 hardware (CI emulator runs x86_64).
