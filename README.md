# NanoTerm

**Your Linux. Your VPS. Anywhere.** A lightweight Android terminal with a real local shell and a
real SSH client, built for managing Linux servers from a phone.

> Status: early development (Phases 1–3 of 8). Local terminal and SSH terminal are implemented.
> File manager, editor, Git, Docker, monitoring and the optional Linux userspace are not built yet.
> See [docs/VERIFICATION.md](docs/VERIFICATION.md) for exactly what has been tested.

## What works today

- **Local terminal**: Android's own shell on a real pseudo-terminal, multiple tabs, xterm-256color
  emulation (Termux engine), scrollback, pinch-to-zoom, copy/paste by long-press.
- **SSH terminal**: password or key authentication (Ed25519, ECDSA, RSA; OpenSSH, PEM, PKCS#8,
  PuTTY formats, passphrases), remote PTY with live resize, keepalive, optional tmux attach,
  reconnect, several sessions at once.
- **Host key verification**: SHA-256 fingerprint shown on first connect; changed keys are refused.
- **Server profiles** with credentials encrypted by the Android Keystore.
- **SSH keys**: generate Ed25519 or RSA-4096, import, copy/share public key.
- **Keyboard toolbar**: ESC, TAB, CTRL, ALT, ^C, ^D, ^Z and arrows sent as real key events.

## Using NanoTerm

### Connect to a VPS
1. **Servers → Add server**: name, host, username, port.
2. Choose **Password** (save it, or leave empty to be asked each time) or **SSH key**.
3. **Connect**. The first time, NanoTerm shows the server's host key fingerprint. Check it on the
   server with `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` before trusting it.

If NanoTerm says the host key **changed**, do not connect until you know why (a reinstall, or an
attack). If it is expected, remove the old key in **Settings → Known hosts** and reconnect.

### Use an SSH key
1. **Settings → SSH keys → Generate key** (Ed25519 recommended).
2. **Copy public key** and append it to `~/.ssh/authorized_keys` on the server
   (e.g. connect once with a password and run `echo '<pasted key>' >> ~/.ssh/authorized_keys`).
3. Edit the server, choose **SSH key**, pick the key.

### Keep remote work running
Enable **Attach tmux session** on a server profile (requires `tmux` on the server). If the
connection drops, tap **Reconnect** and you are back in the same tmux session.

## Android limitations (read this)

- **No root, sandboxed.** Local commands run as the app's user. `/system`, other apps' data and
  most of `/proc` are off-limits.
- **The local shell is Android's**, not GNU/Linux: `sh` (mksh) plus toybox. `bash`, `curl`,
  `wget`, package managers and distros arrive in Phase 5 via bundled binaries and PRoot.
- **Background**: a notification-backed service keeps sessions alive, but Android may still kill
  the app. Local processes then end and SSH connections close. Use tmux on servers for long jobs.
- **SSH can't resume a dropped shell** by itself; only tmux/screen on the server can.

## Building

See [docs/BUILDING.md](docs/BUILDING.md). Short version: JDK 17, Android SDK 35, NDK
27.2.12479018, then `./gradlew assembleDebug`.

## License

GPLv3. Includes modified Termux terminal libraries; see [NOTICE.md](NOTICE.md).
