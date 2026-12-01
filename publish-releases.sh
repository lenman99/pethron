#!/usr/bin/env bash
# Legt für jede APK in releases/ ein GitHub-Release an (Notizen aus CHANGELOG.md).
# Benötigt die GitHub-CLI `gh` (angemeldet) und gepushte Commits.
# Aufruf: ./publish-releases.sh            alle Versionen
#         ./publish-releases.sh 0.35.0     nur eine Version
set -euo pipefail
cd "$(dirname "$0")"

notes() { awk -v v="$1" '$0=="## "v{f=1;next} /^## /{f=0} f' CHANGELOG.md; }

for apk in releases/Pethron-*-debug.apk; do
  ver=$(basename "$apk" | sed -E 's/Pethron-(.*)-debug\.apk/\1/')
  [[ $# -gt 0 && "$1" != "$ver" ]] && continue
  if gh release view "v$ver" >/dev/null 2>&1; then echo "v$ver existiert bereits, übersprungen"; continue; fi
  notes "$ver" > /tmp/notes-"$ver".md
  gh release create "v$ver" "$apk" --title "Pethron $ver" --notes-file /tmp/notes-"$ver".md --prerelease
  echo "v$ver angelegt"
done
