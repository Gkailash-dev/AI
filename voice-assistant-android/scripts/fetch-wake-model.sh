#!/usr/bin/env bash
# Downloads the offline Vosk wake-word model into the app's assets so it ships inside the APK.
# Not committed to Git (68 MB). If it is absent, the app downloads the model on the phone instead.
set -euo pipefail
cd "$(dirname "$0")/.."
NAME=vosk-model-small-en-us-0.15
DEST=app/src/main/assets/models
mkdir -p "$DEST"
tmp=$(mktemp -d)
curl -fSL -o "$tmp/m.zip" "https://alphacephei.com/vosk/models/$NAME.zip"
rm -rf "$DEST/$NAME"
unzip -q "$tmp/m.zip" -d "$DEST"
rm -rf "$tmp"
echo "Model installed at $DEST/$NAME"
