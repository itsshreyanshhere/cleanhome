#!/usr/bin/env bash
# Prepare the photos in a folder on this Mac and mirror them to CleanHome's backdrop folder on the TV.
#
#   tools/backdrops/sync.sh ~/Pictures/TV            # uses the only connected adb device
#   tools/backdrops/sync.sh ~/Pictures/TV <serial>   # e.g. 192.168.1.40:5555
#
# Add or delete photos in the folder and run it again: new photos are pushed, deleted ones are removed from
# the TV, unchanged ones are skipped. Optional: put a manifest.json in the folder to pin crops or heal spots
# (see tools/backdrops/prepare.py).
set -euo pipefail

SRC="${1:?usage: sync.sh <photo-folder> [adb-serial]}"
SERIAL="${2:-}"
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="$ROOT/backdrops/processed"
REMOTE="/sdcard/Android/data/com.cleanhome.tv/files/backdrops"
ADB="adb"; command -v adb >/dev/null || ADB="$HOME/Library/Android/sdk/platform-tools/adb"
[ -n "$SERIAL" ] && ADB="$ADB -s $SERIAL"

echo "1/3  Preparing photos from $SRC"
python3 "$ROOT/tools/backdrops/prepare.py" "$SRC" "$OUT" --report "$ROOT/backdrops/report.json"

echo "2/3  Syncing to the TV ($REMOTE)"
$ADB shell mkdir -p "$REMOTE"
# name<TAB>size for every photo already on the TV
REMOTE_LIST="$($ADB shell "cd '$REMOTE' 2>/dev/null && for f in *; do [ -f \"\$f\" ] && printf '%s\t%s\n' \"\$f\" \"\$(stat -c %s \"\$f\")\"; done; true" | tr -d '\r' || true)"
pushed=0; skipped=0; removed=0
for f in "$OUT"/*.jpg; do
  [ -e "$f" ] || continue
  name="$(basename "$f")"; size="$(stat -f %z "$f")"
  if printf '%s\n' "$REMOTE_LIST" | grep -qxF "$name	$size"; then skipped=$((skipped+1)); continue; fi
  $ADB push "$f" "$REMOTE/$name" >/dev/null 2>&1 && pushed=$((pushed+1)) && echo "     + $name"
done
while IFS=$'\t' read -r name size; do
  [ -n "$name" ] || continue
  if [ ! -e "$OUT/$name" ]; then $ADB shell rm -f "'$REMOTE/$name'" && removed=$((removed+1)) && echo "     - $name"; fi
done <<< "$REMOTE_LIST"

echo "3/3  Telling CleanHome to pick up the changes"
$ADB shell am broadcast -n com.cleanhome.tv/.backdrop.RescanReceiver --ez next true >/dev/null || \
  echo "     (CleanHome not installed or too old; the new photos appear at the next hourly change)"
echo "Done: $pushed pushed, $removed removed, $skipped unchanged."
