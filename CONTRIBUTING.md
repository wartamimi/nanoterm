# Contributing

- Build and test as in `docs/BUILDING.md`. Run `./gradlew test` before opening a PR.
- A feature is "done" only when its behaviour is tested, not when its screen exists. Never add
  buttons that do nothing or output that is simulated.
- Never weaken SSH host key verification, log secrets, or store credentials unencrypted.
- Keep the base APK small: no new heavy dependencies without discussion; optional runtimes are
  downloaded, not bundled.
- Code in `terminal/` is vendored from Termux: keep changes minimal and marked, and keep NOTICE.md
  current.
- By contributing you agree your contribution is licensed under GPLv3.
