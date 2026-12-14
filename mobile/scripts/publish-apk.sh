#!/usr/bin/env bash
# Builds the release APK and publishes it at https://parichayam-cafe-d80a2.web.app/download
# (the page customers reach by scanning the QR code). Installed apps see the new version and offer to update.
#
# Before each release: raise versionCode (and versionName) in android/app/build.gradle.kts.
# Usage: scripts/publish-apk.sh ["What's new, shown in the update prompt"] [--required]
set -euo pipefail
cd "$(dirname "$0")/.."
NOTES="${1:-}"; REQUIRED=false; [[ "${2:-}" == "--required" ]] && REQUIRED=true
SITE=https://parichayam-cafe-d80a2.web.app

[[ -f android/keystore.properties ]] || { echo "android/keystore.properties is missing: create the release keystore first (see docs/apk-release.md)."; exit 1; }
CODE=$(grep -E '^\s*versionCode\s*=' android/app/build.gradle.kts | head -1 | grep -oE '[0-9]+')
NAME=$(grep -E '^\s*versionName\s*=' android/app/build.gradle.kts | head -1 | sed -E 's/.*"(.*)".*/\1/')
LIVE=$(curl -fsS "$SITE/version.json" 2>/dev/null | python3 -c 'import json,sys; print(json.load(sys.stdin).get("versionCode",0))' 2>/dev/null || echo 0)
if (( CODE <= LIVE )); then echo "versionCode $CODE is not higher than the published $LIVE. Raise it in android/app/build.gradle.kts."; exit 1; fi

(cd android && ./gradlew -q :app:assembleRelease)
APK=android/app/build/outputs/apk/release/app-release.apk
[[ -f "$APK" ]] || { echo "Release APK not found (is the release signing set up?)"; exit 1; }
mkdir -p firebase/release
cp "$APK" firebase/release/parichayam-cafe.apk
SIZE=$(python3 -c "import os; print(round(os.path.getsize('$APK')/1e6))")
python3 - "$CODE" "$NAME" "$SIZE" "$REQUIRED" "$NOTES" > firebase/release/version.json <<'PY'
import json, sys
code, name, size, req, notes = sys.argv[1:]
print(json.dumps({"versionCode": int(code), "versionName": name, "sizeMb": int(size), "required": req == "true", "notes": notes}))
PY
(cd firebase && npx firebase deploy --only hosting --project parichayam-cafe-d80a2 --non-interactive)
echo "Published $NAME ($CODE): $SITE/download"
