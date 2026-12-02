#!/usr/bin/env bash
# Captures emulator screenshots of the debug app (CI only). Uses debug-only launch extras.
set -euo pipefail
APK=$(ls app/build/outputs/apk/debug/*.apk | head -1)
adb install -r "$APK" >/dev/null
mkdir -p screenshots
PKG=com.nanoterm.app.debug
shot() { # name, extra args
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/com.nanoterm.app.MainActivity "${@:2}" >/dev/null
  sleep 4
  adb exec-out screencap -p > "screenshots/$1.png"
}
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
shot home
shot servers --es route servers
shot settings --es route settings
shot terminal --es route terminal --ez newLocal true
adb shell input text 'ls%s-la%s/system/bin%s|%shead%s-n%s12' && adb shell input keyevent 66 && sleep 2
adb exec-out screencap -p > screenshots/terminal-ls.png
ls -la screenshots
