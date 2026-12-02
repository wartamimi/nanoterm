# Changelog

## 0.1.0 (unreleased)

- Phase 1: Gradle Kotlin DSL multi-module project, Compose Material 3 UI with dark (default),
  light and system themes, five-destination navigation, Room database (9 tables), DataStore
  settings, Android Keystore secret encryption.
- Phase 2: local terminal on a real PTY with the Android system shell, multiple sessions,
  keyboard toolbar, font sizing, copy/paste, foreground service while sessions are open.
- Phase 3: SSH engine on sshj with strict host key verification, password and key auth, remote
  PTY with resize, keepalive, tmux attach, reconnect; SSH key generation and import; known hosts
  management. SFTP, port forwarding and ProxyJump implemented and tested in the engine (no UI yet).
