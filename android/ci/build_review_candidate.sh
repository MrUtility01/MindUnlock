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
bash ./gradlew testDebugUnitTest assembleDebug --stacktrace
