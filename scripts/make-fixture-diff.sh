#!/usr/bin/env bash
# Builds sample-data/prs/<name>/diff.patch by comparing the files in
# prs/<name>/head/ with the same files in sample-repo/ (the base branch).
# A file listed in prs/<name>/deleted.txt is treated as deleted.
# Usage: scripts/make-fixture-diff.sh <fixture-name>
set -euo pipefail
cd "$(dirname "$0")/../backend/src/main/resources/sample-data"
NAME="$1"; BASE="sample-repo"; HEAD="prs/$NAME/head"; OUT="prs/$NAME/diff.patch"
: > "$OUT"
files=$( { [ -d "$HEAD" ] && (cd "$HEAD" && find . -type f | sed 's#^\./##'); if [ -f "prs/$NAME/deleted.txt" ]; then cat "prs/$NAME/deleted.txt"; fi; } | sort -u)
for f in $files; do
  a="$BASE/$f"; b="$HEAD/$f"
  [ -f "$a" ] || a=/dev/null
  [ -f "$b" ] || b=/dev/null
  git diff --no-index --no-color "$a" "$b" \
    | sed -e "s#a/$BASE/#a/#g; s#b/$HEAD/#b/#g; s#a/$HEAD/#a/#g; s#b/$BASE/#b/#g" \
          -e "/^index /d" >> "$OUT" || true
done
echo "wrote $OUT ($(grep -c '^diff --git' "$OUT") files)"
