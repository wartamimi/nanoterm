# Third-party notices

NanoTerm is free software licensed under the GNU General Public License v3.0 (see LICENSE).
It includes or depends on the following components.

## Termux terminal-emulator and terminal-view (vendored, modified)

- Source: https://github.com/termux/termux-app (directories `terminal-emulator`, `terminal-view`),
  commit 8629e632fcb95da272221be327db653fb24befe9.
- Location in this repository: `terminal/emulator`, `terminal/view`.
- License: the termux-app repository is GPLv3; these two libraries derive from
  Jack Palevich's Android Terminal Emulator, released under the Apache License 2.0.
  NanoTerm is GPLv3, which is compatible with both readings.
- Modifications by NanoTerm (2026): `TerminalSession` no longer owns a local subprocess; a
  `TerminalTransport` interface was introduced with `LocalPtyTransport` (local PTY, extracted from
  the original code) so remote SSH channels can drive the same emulator. Build files were
  converted to Gradle Kotlin DSL.

## sshj

- https://github.com/hierynomus/sshj — Apache License 2.0. SSH, SFTP and port forwarding.

## Bouncy Castle

- https://www.bouncycastle.org — MIT-style Bouncy Castle License. Cryptography provider and key encoding.

## Other libraries (Apache License 2.0)

- AndroidX (Core, Activity, Lifecycle, Navigation, Room, DataStore), Jetpack Compose and Material 3,
  Kotlin standard library and kotlinx.coroutines, SLF4J API (MIT), net.i2p.crypto eddsa (CC0),
  com.hierynomus asn-one (Apache 2.0).
- Material Design icon paths inlined in `NtIcons` — Apache License 2.0, Google.
