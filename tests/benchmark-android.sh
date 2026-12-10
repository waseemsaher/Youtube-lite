#!/usr/bin/env bash
set -uo pipefail
status=0
for variant in baseline candidate; do
  adb uninstall com.youtubelite.app.test >/dev/null 2>&1 || true
  adb uninstall com.youtubelite.app >/dev/null 2>&1 || true
  adb logcat -c
  dir=.; [[ "$variant" == baseline ]] && dir=baseline
  echo "=== $variant ===" | tee -a android-benchmark.log
  gradle -p "$dir" --no-daemon :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.youtubelite.app.PerfInstrumentedTest || status=1
  adb logcat -d -s YLBenchmark:I '*:S' | tee -a android-benchmark.log
done
gradle --no-daemon :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.youtubelite.app.PlaybackInstrumentedTest || status=1
exit "$status"