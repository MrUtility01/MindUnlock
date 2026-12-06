#!/usr/bin/env bash
# Build the tracked source only; never run the legacy source-generating workflow.
set -euo pipefail
cd "$(dirname "$0")/.."
if grep -R -nE '\b(OfflineTts|PersianSpeech|SpeechPlaybackQueue|TTS_SERVICE)\b' app/src/main --include='*.kt' --include='*.xml'; then
  echo "Unexpected TTS reference in tracked candidate." >&2
  exit 1
fi
# The ASR dependency is intentionally retained.
bash ./gradlew testDebugUnitTest assembleDebug --stacktrace
