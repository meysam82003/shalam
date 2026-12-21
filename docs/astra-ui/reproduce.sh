#!/usr/bin/env bash
# Use a disposable, offline Android emulator with no player data.
set -euo pipefail
cd "$(dirname "$0")/../.."
package=com.meysam.divanemtiaz.site.debug
out="app/build/reports/astra-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$out"
unset DIVAN_KEYSTORE_FILE
gradle :app:assembleDirectDebug :app:assembleDirectDebugAndroidTest :app:testDirectDebugUnitTest
adb install -r -t app/build/outputs/apk/direct/debug/app-direct-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/direct/debug/app-direct-debug-androidTest.apk
adb shell wm size
adb shell getprop ro.build.version.sdk
adb shell am instrument -w -e class com.meysam.divanemtiaz.AstraTableTest \
    "$package.test/androidx.test.runner.AndroidJUnitRunner" | tee "$out/device.txt"
grep -Fq 'OK (7 tests)' "$out/device.txt"
for name in shalam100 shalam50 shalam-raises menfi-in-play menfi menfi-partner hokm-select hokm dolo-trump dolo-bid \
    real-hand play-1 play-2 play-3 play-4 four-review scores-4 dolo-12 winner-12 scores-12 \
    discard-start discard-four agreement amend call team-score middle-selected middle-result before-raid raid-selected raid-flight raid-result picker picked judge-before judge-change judge-after seven war
do
    adb exec-out run-as "$package" cat "files/$name.png" > "$out/$name.png"
    test -s "$out/$name.png"
done
printf 'Evidence directory %s\n' "$out"
