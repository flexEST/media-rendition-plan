#!/bin/sh
set -eu
cd "$(dirname "$0")"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT HUP INT TERM
run() {
  expect=$1; shift
  rc=0
  java MediaRenditionPlan.java "$@" >"$tmp/out" 2>"$tmp/err" || rc=$?
  if [ "$rc" -ne "$expect" ]; then cat "$tmp/err" >&2; echo "expected exit $expect, got $rc" >&2; exit 1; fi
}
rows() { printf '%s\n' "$@" | tr '|' '\t'; }
header='request|asset|mode|width|height|format'

run 1 examples/originals.tsv examples/requests.tsv
rows 'request|asset|status|output|width|height|detail' \
 'article|hero|BUILD|hero/scale-600x400.webp|600|400|resize proportionally' \
 'brand|logo|BUILD|logo/scale-720x180.png|720|180|keep source dimensions; encode requested format' \
 'card|hero|REUSE|hero/scale-600x400.webp|600|400|same output as article' \
 'mobile|hero|BUILD|hero/scale-640x426.webp|640|426|resize proportionally' \
 'social|portrait|SKIP|-|0|0|crop would require upscaling' \
 'tablet|hero|REUSE|hero/scale-640x426.webp|640|426|same output as mobile' \
 'thumb|hero|BUILD|hero/crop-320x320.webp|320|320|center crop and scale' >"$tmp/expected"
diff -u "$tmp/expected" "$tmp/out"

{ head -n 1 examples/requests.tsv; tail -n +2 examples/requests.tsv | sort -r; } >"$tmp/reverse"
run 1 examples/originals.tsv "$tmp/reverse"
diff -u "$tmp/expected" "$tmp/out"

rows "$header" 'a|hero|fit|640|320|jpg' 'b|hero|fit|640|320|webp' 'c|hero|crop|480|320|jpg' 'd|hero|crop|480|321|jpg' >"$tmp/requests"
run 0 examples/originals.tsv "$tmp/requests"
grep -F "$(rows 'a|hero|BUILD|hero/scale-480x320.jpg')" "$tmp/out" >/dev/null
grep -F "$(rows 'b|hero|BUILD|hero/scale-480x320.webp')" "$tmp/out" >/dev/null
grep -F "$(rows 'c|hero|REUSE|hero/scale-480x320.jpg')" "$tmp/out" >/dev/null
grep -F "$(rows 'd|hero|BUILD|hero/crop-480x321.jpg')" "$tmp/out" >/dev/null

rows 'asset|width|height' 'sliver|100000|1' 'wide|100000|100000' >"$tmp/originals"
rows "$header" 'narrow|sliver|fit|2|2|png' 'large|wide|fit|99999|99999|png' >"$tmp/requests"
run 0 "$tmp/originals" "$tmp/requests"
grep -F 'scale-2x1.png' "$tmp/out" >/dev/null
grep -F 'scale-99999x99999.png' "$tmp/out" >/dev/null

rows "$header" 'a|hero|fit|2|2|jpg' 'a|hero|fit|3|3|jpg' >"$tmp/requests"
run 2 examples/originals.tsv "$tmp/requests"
grep -F 'duplicate request: a' "$tmp/err" >/dev/null
test ! -s "$tmp/out"

rows "$header" 'a|unknown|fit|2|2|jpg' >"$tmp/requests"
run 2 examples/originals.tsv "$tmp/requests"
grep -F 'unknown asset: unknown' "$tmp/err" >/dev/null

rows "$header" 'a|hero|fit|0|2|jpg' >"$tmp/requests"
run 2 examples/originals.tsv "$tmp/requests"
grep -F 'dimension must be' "$tmp/err" >/dev/null

rows 'asset|width|height' 'hero|1|3' 'hero|4|7' >"$tmp/originals"
run 2 "$tmp/originals" examples/requests.tsv
grep -F 'duplicate asset: hero' "$tmp/err" >/dev/null

run 0 --help
grep -F 'Usage:' "$tmp/out" >/dev/null
printf '%s\n' '9 CLI scenarios passed'
