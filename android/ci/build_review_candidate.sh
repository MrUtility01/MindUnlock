#!/usr/bin/env bash
# Build the tracked source only; never run the legacy source-generating workflow.
set -euo pipefail
cd "$(dirname "$0")/.."
if grep -R -nE '\b(OfflineTts|PersianSpeech|SpeechPlaybackQueue|TTS_SERVICE|OfflinePersianSpeech|PersianVoiceInputButton|OfflineRecognizer|RECORD_AUDIO|sherpa)\b' app/src/main --include='*.kt' --include='*.xml'; then
  echo "Unexpected TTS reference in tracked candidate." >&2
  exit 1
fi
if grep -qi 'sherpa-onnx' app/build.gradle.kts; then echo 'Audio runtime still present' >&2; exit 1; fi
# Build tracked source only.
python3 -B ci/mobile_inventory.py --check
python3 -B ci/windows_v2_check.py
python3 -B ci/reference_check.py
python3 -B ci/fts_check.py
python3 -B ci/study_benchmark.py --rows 5000 --repeat 2
python3 -B ci/media_benchmark.py --files 1000 --repeat 3
deps=$(mktemp)
trap 'rm -f "$deps"' EXIT
bash ./gradlew -q :app:dependencies --configuration debugRuntimeClasspath > "$deps"
if grep -qE 'FAILED|sherpa-onnx|tensorflow-lite|onnxruntime' "$deps"; then
  echo "Unexpected dependency or unresolved runtime graph" >&2
  exit 1
fi
sha256sum "$deps" | cut -d' ' -f1 | sed 's/^/DEBUG_DEPENDENCY_TREE_SHA256 /'
grep -Eo '[a-zA-Z0-9._-]+:[a-zA-Z0-9._-]+:[a-zA-Z0-9._+-]+( -> [a-zA-Z0-9._+-]+)?' "$deps" | sort -u | sed 's/^/RUNTIME_DEP /'
bash ./gradlew testDebugUnitTest assembleDebug --stacktrace
# Print counts and artifact identity in the read-only run. Fail on missing evidence.
python3 - <<'PY'
from pathlib import Path
from xml.etree import ElementTree as ET
import hashlib, re, zipfile
suites = [ET.parse(p).getroot() for p in Path("app/build/test-results/testDebugUnitTest").glob("TEST-*.xml")]
totals = {name: sum(int(s.get(name, 0)) for s in suites) for name in ("tests", "failures", "errors", "skipped")}
print("UNIT_TOTALS", totals)
assert totals["tests"] and not (totals["failures"] + totals["errors"])
for suite in suites:
    print("SUITE", suite.get("name"), suite.get("tests"), suite.get("skipped"))
    if suite.get("name") == "com.mindunlock.app.LargeBackupTest":
        for line in suite.findtext("system-out", "").splitlines():
            if re.fullmatch(r"BACKUP_STRESS sdk=[0-9]+ rows=[0-9]+ bytes=[0-9]+ max_chunk=[0-9]+", line):
                print(line)
apk, = Path("app/build/outputs/apk/debug").glob("*.apk")
with zipfile.ZipFile(apk) as z:
    assert z.testzip() is None
    assert "classes.dex" in z.namelist()
    assert "assets/mindunlock-roadmap.txt" in z.namelist()
    assert not any("sherpa" in n.lower() or n.endswith((".onnx", ".tflite")) for n in z.namelist())
    for prefix in ("classes", "lib/", "assets/", "res/", "resources.arsc"):
        print("APK_GROUP",prefix,sum(i.compress_size for i in z.infolist() if i.filename.startswith(prefix)))
    print("APK_NATIVE", [n for n in z.namelist() if n.startswith("lib/")])
print("APK_BYTES", apk.stat().st_size, "APK_SHA256", hashlib.sha256(apk.read_bytes()).hexdigest())
PY
tools_dir=$(find "${ANDROID_HOME:?}/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -1)
apk=app/build/outputs/apk/debug/app-debug.apk
"$tools_dir/apksigner" verify --print-certs "$apk"
permissions=$("$tools_dir/aapt" dump permissions "$apk")
echo "$permissions"
if grep -q 'RECORD_AUDIO' <<< "$permissions"; then exit 1; fi
