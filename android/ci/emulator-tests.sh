#!/usr/bin/env bash
# Runs on a booted emulator (GitHub Actions, reactivecircus/android-emulator-runner).
# Installs the prebuilt APKs, runs the instrumented tests, launches the release
# APK, and collects evidence into $EVIDENCE. Fails if any check fails.
set -u
EVIDENCE="${EVIDENCE:-$PWD/evidence}"
APKS="${APKS:-$PWD/apks}"
mkdir -p "$EVIDENCE"
fail=0

adb wait-for-device
adb shell 'while [ "$(getprop sys.boot_completed)" != "1" ]; do sleep 1; done'
{
  echo "release=$(adb shell getprop ro.build.version.release | tr -d '\r')"
  echo "sdk=$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
  echo "model=$(adb shell getprop ro.product.model | tr -d '\r')"
  echo "abi=$(adb shell getprop ro.product.cpu.abi | tr -d '\r')"
  echo "size=$(adb shell wm size | tr -d '\r' | tail -1)"
  echo "density=$(adb shell wm density | tr -d '\r' | tail -1)"
  echo "emulator=yes"
} | tee "$EVIDENCE/device.txt"

# Android shows a one-time "viewing full screen" notice the first time an app
# hides the system bars; it takes window focus. Mark it as already seen, as it
# is on a device where the user has dismissed it once.
adb shell settings put secure immersive_mode_confirmations confirmed
# Slow CI emulators sometimes show "<system app> isn't responding" dialogs
# over everything; they are about the emulator, not this app. Hide them and
# let the emulator settle before the tests.
adb shell settings put global hide_error_dialogs 1 || true
sleep 20
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null || true
adb logcat -c || true
adb install -r -g "$APKS/app-debug.apk" | tee "$EVIDENCE/install-debug.txt"
adb install -r -g "$APKS/app-debug-androidTest.apk" | tee -a "$EVIDENCE/install-debug.txt"

adb shell am instrument -w -r io.github.jalam1001.vlp.debug.test/androidx.test.runner.AndroidJUnitRunner > "$EVIDENCE/instrumented-raw.txt" 2>&1
grep -E "INSTRUMENTATION_STATUS: (class|test)=|INSTRUMENTATION_STATUS_CODE|INSTRUMENTATION_CODE|OK \(|FAILURES|Tests run" "$EVIDENCE/instrumented-raw.txt" > "$EVIDENCE/instrumented-summary.txt" || true
tail -5 "$EVIDENCE/instrumented-raw.txt"
if ! grep -q "^OK (" "$EVIDENCE/instrumented-raw.txt"; then
  echo "Instrumented tests FAILED"
  fail=1
fi

# Screenshots the tests saved in the debug app's private files.
adb exec-out run-as io.github.jalam1001.vlp.debug tar cf - files/screens > "$EVIDENCE/screens.tar" 2>/dev/null || true
(cd "$EVIDENCE" && tar xf screens.tar 2>/dev/null && mv files/screens screens && rm -rf files screens.tar) || true
adb logcat -d > "$EVIDENCE/logcat-instrumented.txt" || true

# Upgrade from the previous release (v0.3.0): install the published v0.3.0 APK, run it once, then
# install this build over it (same signing key, no uninstall).
V020_APK="${V020_APK:-}"
if [ -n "$V020_APK" ] && [ -f "$V020_APK" ]; then
  adb uninstall io.github.jalam1001.vlp >/dev/null 2>&1 || true
  if adb install "$V020_APK" | tee "$EVIDENCE/upgrade.txt" | grep -q Success; then
    adb shell am start -W -n io.github.jalam1001.vlp/.ui.MainActivity >> "$EVIDENCE/upgrade.txt"
    sleep 6
    adb shell am force-stop io.github.jalam1001.vlp
    before=$(adb shell dumpsys package io.github.jalam1001.vlp | grep -E "firstInstallTime" | head -1 | tr -d '\r ')
    v_before=$(adb shell dumpsys package io.github.jalam1001.vlp | grep -E "versionName" | head -1 | tr -d '\r ')
    echo "v0.3.0 installed: $v_before $before" | tee -a "$EVIDENCE/upgrade.txt"
    UPGRADE_BEFORE="$before"
  else
    echo "v0.3.0 APK did not install" | tee -a "$EVIDENCE/upgrade.txt"; fail=1
  fi
else
  echo "upgrade test NOT RUN: no v0.3.0 APK" | tee "$EVIDENCE/upgrade.txt"
fi

# Release APK: install (over v0.3.0 when present), launch, and confirm it keeps running.
adb logcat -c || true
if adb install -r "$APKS/app-release.apk" | tee "$EVIDENCE/install-release.txt" | grep -q Success; then
  adb shell am start -W -n io.github.jalam1001.vlp/.ui.MainActivity | tee "$EVIDENCE/release-launch.txt"
  sleep 6
  pid=$(adb shell pidof io.github.jalam1001.vlp | tr -d '\r')
  adb exec-out screencap -p > "$EVIDENCE/release-launch.png"
  adb logcat -d > "$EVIDENCE/logcat-release.txt"
  if [ -z "$pid" ] || grep -q "FATAL EXCEPTION" "$EVIDENCE/logcat-release.txt"; then
    echo "Release APK did not stay running"; fail=1
  else
    echo "release app running, pid $pid" | tee -a "$EVIDENCE/release-launch.txt"
  fi
  adb shell dumpsys package io.github.jalam1001.vlp | grep -E "versionName|versionCode|minSdk|targetSdk" | head -4 | tee -a "$EVIDENCE/release-launch.txt"
  if [ -n "${UPGRADE_BEFORE:-}" ]; then
    after=$(adb shell dumpsys package io.github.jalam1001.vlp | grep -E "firstInstallTime" | head -1 | tr -d '\r ')
    v_after=$(adb shell dumpsys package io.github.jalam1001.vlp | grep -E "versionName" | head -1 | tr -d '\r ')
    echo "after upgrade: $v_after $after" | tee -a "$EVIDENCE/upgrade.txt"
    expected_v="versionName=$(grep -oE 'val vlpVersion = "[^"]+"' android/app/build.gradle.kts | head -1 | cut -d'"' -f2)"
    if [ "$after" = "$UPGRADE_BEFORE" ] && [ "$v_after" = "$expected_v" ]; then
      echo "upgrade=PASS (installed over v0.3.0 without uninstalling; same first install time, so app data was kept)" | tee -a "$EVIDENCE/upgrade.txt"
    else
      echo "upgrade=FAIL" | tee -a "$EVIDENCE/upgrade.txt"; fail=1
    fi
  fi
else
  echo "Release APK did not install"; fail=1
fi
echo "result=$([ $fail = 0 ] && echo PASS || echo FAIL)" | tee "$EVIDENCE/result.txt"
exit $fail
