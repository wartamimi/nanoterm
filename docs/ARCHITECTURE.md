# NanoTerm architecture

Status: covers Phases 1 to 3 (foundation, local terminal, SSH). Later phases are described as plans
and marked as such.

## 1. Requirements summary

Two independent execution environments behind one terminal UI:

| Environment | What actually executes | Phase |
|---|---|---|
| Local | Real processes forked from the app on a real PTY, inside the Android app sandbox, no root | 2 (system shell), 5 (BusyBox, packages, PRoot distros) |
| Remote | A real SSH connection to an OpenSSH-compatible server, PTY allocated on the server | 3 |

Hard rules carried into the design: no simulated output, strict host key checking that cannot be
disabled, no plaintext secrets, small base APK (arm64-v8a only), nothing bundled that can be downloaded later.

## 2. Module layout

```
app/                 Android app: Compose UI, navigation, session manager, foreground service
core/model/          Pure Kotlin (JVM): profile validation, ssh_config parser, command safety, snippets
core/security/       Android Keystore AES-GCM cipher (SecretCipher)
core/database/       Room database, DAOs, SecretStore, repositories, Room-backed known_hosts
ssh/                 Pure Kotlin (JVM): sshj-based SSH engine (connect, auth, host keys, PTY shell,
                     exec, SFTP, local port forwarding, ProxyJump, key generation/import)
terminal/emulator/   Vendored Termux terminal-emulator (VT100/xterm engine + JNI PTY), modified
terminal/view/       Vendored Termux terminal-view (rendering, input, selection)
localruntime/        Local shell environment (HOME, PATH, env, rc file) and PTY transport factory
```

`core:model` and `ssh` have no Android dependency on purpose: they are unit- and integration-tested
on a desktop JVM, including against a real OpenSSH server (`scripts/test-sshd.sh`), and run
unchanged on Android. The spec's larger module tree (sftp/, editor/, git/, docker/, monitoring/,
packages/) is introduced when those phases start, not as empty folders.

Architecture style: MVVM-lite. Screens observe Room/DataStore `Flow`s and the `SessionManager`'s
`StateFlow`s; a small manual `AppContainer` wires dependencies (a DI framework would add weight
without benefit at this size).

## 3. Terminal engine — decision: vendor Termux terminal-emulator + terminal-view

Options evaluated:

| Option | Verdict |
|---|---|
| Termux terminal-emulator/view | **Chosen.** Mature xterm emulation used by millions: 256 colours, true colour, alternate screen, scrollback with reflow on resize, Unicode width tables, mouse reporting, bracketed paste, text selection, IME handling. Tiny JNI piece for PTY. |
| Write our own VT engine | Months of work to reach parity; high bug risk. Rejected. |
| JediTerm, ConnectBot's emulator | JediTerm is Swing-based; ConnectBot's is older and less complete. Rejected. |

Licensing: termux-app is GPLv3, with a note that these libraries derive from Apache-2.0 code. To
remove ambiguity NanoTerm is licensed **GPLv3** (decided 2026-12-02). See NOTICE.md.

Modification: upstream `TerminalSession` owns a local subprocess. NanoTerm introduces
`TerminalTransport` (start / write / resize / terminate) with two implementations:
`LocalPtyTransport` (the original JNI `forkpty`-style code) and `SshTerminalTransport` (an SSH
channel). The emulator, renderer and input path are shared, so SSH sessions get identical
terminal behaviour.

Keyboard toolbar keys go through `TerminalView.handleKeyCode` / `inputCodePoint`, i.e. the same
`KeyHandler` encoding a hardware keyboard uses (arrows respect application-cursor mode for vim,
less, htop). CTRL/ALT are sticky modifiers read through `TerminalViewClient.readControlKey()`.

## 4. SSH engine — decision: sshj (pure Java) + Bouncy Castle

| Option | Interactive PTY | SFTP | Keys (Ed25519/ECDSA/RSA, OpenSSH format) | Forwarding | Android cost | Verdict |
|---|---|---|---|---|---|---|
| libssh2 via JNI | yes | yes | Ed25519 needs ≥1.11 + OpenSSL/mbedTLS build | local only, manual | NDK build of libssh2 + crypto lib per ABI, C memory safety, own JNI layer | Rejected: most engineering and attack surface for no functional gain |
| Apache MINA SSHD | yes | yes | yes | yes | Large; designed for servers; needs Android-specific config (user home, NIO2 file system quirks) | Rejected: heavier, more Android friction |
| OpenSSH binaries | yes | yes | yes | yes | Needs native packaging; drive via PTY + parse prompts; host key and password prompts become text scraping | Rejected for the app's SSH client (fragile UX, secrets via stdin); may ship later as a *local* package |
| **sshj** | yes (`allocatePTY`, `changeWindowDimensions`, signals) | yes (`SFTPClient`, pipelined reads/writes) | yes (OpenSSH v1, PEM, PKCS#8, PuTTY; encrypted keys) | local, remote, `newDirectConnection` for ProxyJump | Pure Java; only needs the full BC provider | **Chosen** |

Reasons: every required feature exists as an API (not via screen-scraping), it is maintained, it
is Apache-2.0, its host key hook (`HostKeyVerifier`) lets us implement strict checking ourselves,
and it runs on a desktop JVM so the whole engine is tested against real `sshd` in CI.

Security behaviour (implemented and tested in `SshIntegrationTest`):
- Strict host key checking, equivalent to `StrictHostKeyChecking=ask`: unknown key → user sees the
  SHA-256 fingerprint and must accept; known key → silent; **changed key → hard failure, never a
  prompt**, with both fingerprints shown. Removing a trusted key is a separate, explicit action
  (Settings → Known hosts).
- `findExistingAlgorithms` prefers the key type already trusted, avoiding false "changed" alarms
  on servers with several host keys.
- No insecure fallback: no `none` auth, no auto-accept setting, `StrictHostKeyChecking no` in an
  imported ssh_config is ignored with a notice.
- Passwords and passphrases are `CharArray`s wiped after use; nothing secret is logged.

Persistent remote sessions: SSH cannot keep a remote shell alive across a dropped connection.
Profiles can opt into tmux: NanoTerm runs `tmux new -As <name>` on the remote PTY (as `ssh -t host
tmux new -As name` would), so Reconnect reattaches to the same remote work.

## 5. Local runtime

Phase 2 (implemented): a real PTY running Android's `/system/bin/sh` (mksh) with toybox commands
from `/system/bin`, `HOME=<files>/home`, `TMPDIR=<cache>/tmp`, `TERM=xterm-256color`, and an rc
file. This is real Linux userspace, but Android's, not GNU/Linux. Commands available depend on the
device's toybox build (ls, cp, mv, cat, grep, find, ps, top, df, du, tar, gzip ... are normally
present; bash, curl, wget and unzip often are not).

Android constraint that shapes Phase 5: apps targeting API 29+ cannot `execve()` files in their
writable data directory (W^X, SELinux `execute_no_trans`). Termux avoids this by targeting API 28,
which Google Play no longer accepts. Planned approach (Phase 5, not implemented yet):
1. Ship small static ARM64 binaries (BusyBox, PRoot, optionally bash) **as `lib*.so` in
   `jniLibs`**. The installer extracts them to `nativeLibraryDir`, which is executable
   (`useLegacyPackaging = true` is already set).
2. Run downloaded distributions (Debian/Ubuntu/Alpine rootfs, checksum-verified) through PRoot.
   PRoot loads the rootfs ELF binaries itself, so the kernel only `execve`s the PRoot binary from
   `nativeLibraryDir`.
3. Packages come from each distro's own signed repositories (apt/apk) inside the rootfs. NanoTerm
   does not reuse Termux's repositories (their binaries are built for Termux's prefix).
PRoot is ptrace-based syscall translation: no real root, no kernel modules, slower I/O, and some
syscalls (e.g. some namespaces, mounting) do not work.

## 6. Android permission model

| Permission | Why | When |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | SSH/SFTP, later rootfs downloads | install time |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Keep user-started sessions alive in background; type `specialUse` with a declared subtype because no standard type fits a terminal | install time; service runs only while ≥1 session is open, notification has "Stop all" |
| `POST_NOTIFICATIONS` (13+) | Show that ongoing notification | asked when the first session opens |
| Storage | Not requested in Phases 1–3. Phase 4 uses the Storage Access Framework for user-picked files; `MANAGE_EXTERNAL_STORAGE` only as an opt-in for power users (Play policy restricts it) | Phase 4 |
| Biometric | App lock via `BiometricPrompt` | Phase 8 settings |

No root, no accessibility service, no analytics. `allowBackup=false` and data extraction rules
exclude everything: secrets are Keystore-bound and would be useless elsewhere anyway; a
credential-free configuration export is planned instead.

Background reality: the foreground service makes process death less likely, not impossible. On
process death local shells die and SSH channels close; on next launch the session list is marked
ended. Profiles persist; remote work survives only inside tmux/screen on the server.

## 7. Data model (Room, `core/database`)

| Table | Purpose | Secrets? |
|---|---|---|
| `servers` | Profiles: name, host, port, username, auth method, `password_secret_id`, `key_id`, start dir, timeout, keepalive, tmux, notes, created/last connected | references only |
| `known_hosts` | host, port, key type, public key (base64 wire format), SHA-256 fingerprint, added at; unique (host, port, type) | no |
| `ssh_keys` | name, type, public key line, fingerprint, `private_key_secret_id`, optional `passphrase_secret_id` | references only |
| `secrets` | id → AES-256-GCM ciphertext (IV ‖ ct ‖ tag) under a non-exportable Android Keystore key | encrypted |
| `snippets` | title, command, category, description, favourite | no |
| `command_history` | commands NanoTerm itself ran (snippets/quick actions), environment, server | no |
| `terminal_sessions` | id, name, kind, server, created, last activity, last cwd, ended | no |
| `recent_files` | location (local/remote), server, path, opened at | no |
| `transfers` | SFTP queue/history: direction, local URI, remote path, bytes, status, error | no |

Schema JSON is exported to `core/database/schemas/` for migration review. Lightweight preferences
(theme, font size, scrollback, toolbar, SSH defaults) live in DataStore, never secrets.

## 8. Phase status

See `docs/VERIFICATION.md` for what is implemented, what is tested, and what still needs a
physical device.
