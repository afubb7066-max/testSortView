#!/usr/bin/env bash
# ============================================================================
# P0.2 — File-size guard (TODOLIST v2, rule R2)
#
# Red lines enforced here:
#   1) A .kt file that is NOT in config/file-size-baseline.txt must stay
#      <= 400 lines. A brand-new file above the limit fails CI.
#   2) A .kt file that IS in the baseline must NOT grow beyond its recorded
#      line count. Growing fails CI.
#
# When you extract a section of a big file into a new small module, LOWER the
# recorded number for that file in config/file-size-baseline.txt. Adding a
# NEW entry to the baseline is only allowed with an explicit note in the PR.
#
# Usage: bash scripts/check-file-sizes.sh    (from anywhere; cd's to repo root)
# ============================================================================
set -euo pipefail

cd "$(dirname "$0")/.."          # repo root
BASELINE="config/file-size-baseline.txt"
LIMIT=400
fail=0

if [ ! -f "$BASELINE" ]; then
  echo "FAIL: baseline file missing: $BASELINE"
  exit 1
fi

# --- load baseline -----------------------------------------------------------
declare -A BASE
# Track counts explicitly: Bash with `set -u` errors when counting an empty
# associative array, and an empty baseline is now the expected final state.
total_baseline=0
remaining_baseline=0
while IFS='=' read -r path lines; do
  path="${path%$'\r'}"
  lines="${lines%$'\r'}"
  [ -z "$path" ] && continue
  case "$path" in \#*) continue ;; esac
  BASE["$path"]="$lines"
  total_baseline=$((total_baseline + 1))
  remaining_baseline=$((remaining_baseline + 1))
done < "$BASELINE"

# --- check every .kt file in the repo ---------------------------------------
while IFS= read -r -d '' f; do
  p="${f#./}"
  n="$(wc -l < "$f" | tr -d ' ')"
  recorded="${BASE[$p]:-}"
  if [ -n "$recorded" ]; then
    if [ "$n" -gt "$recorded" ]; then
      echo "FAIL: $p grew: $n > $recorded (baseline)."
      echo "      Extract part of it into a new small module, then LOWER its baseline entry."
      fail=1
    elif [ "$n" -lt "$recorded" ]; then
      echo "NOTE: $p shrank: $n < $recorded — please lower its baseline entry to $n."
    fi
    unset "BASE[$p]"
    remaining_baseline=$((remaining_baseline - 1))
  else
    if [ "$n" -gt "$LIMIT" ]; then
      echo "FAIL: $p has $n lines (new-file limit is $LIMIT)."
      echo "      Split it into modules of ~200-300 lines (hard max ~400), rule R1/R2."
      fail=1
    fi
  fi
done < <(find . -name '*.kt' -not -path './.git/*' -not -path '*/build/*' -not -path '*/.gradle/*' -print0)

# --- stale baseline entries (file deleted but still recorded) ----------------
if [ "$remaining_baseline" -gt 0 ]; then
  for p in "${!BASE[@]}"; do
    echo "FAIL: baseline entry not found on disk: $p (file deleted? remove the entry)."
    fail=1
  done
fi

if [ "$fail" -ne 0 ]; then
  echo
  echo "file-size guard FAILED"
  exit 1
fi

echo "file-size guard OK: all .kt files checked ($total_baseline baseline entries verified)."
