#!/bin/bash
# Împarte probele de iPhone în două, ca să meargă pe Mac-uri diferite: „cont” cere serverul de probă, „restul” nu.
# Lista iese din cod, deci o probă nouă sau scoasă nu se mai scrie în workflow: probe-iphone.sh cont|restul [folder]
cd "${2:-$(dirname "$0")/../../UITests}" || exit 1
f=-only-testing; [ "$1" = restul ] && f=-skip-testing
l=$(awk -v f=$f '/class [A-Za-z0-9_]+ *: *XCTestCase/ { c = $0; sub(/.*class +/, "", c); sub(/[ :].*/, "", c) }
  /^ *(private )?func / { n = $0; sub(/.*func +/, "", n); sub(/[(<].*/, "", n); if (n !~ /^test/) n = "" }
  n != "" && /serverul\(\)/ && !(n in v) { v[n] = 1; printf "%s:EvidentaPFAUITests/%s/%s ", f, c, n }' ./*.swift)
[ -n "$l" ] || { echo "nicio probă cu serverul" >&2; exit 1; }
echo "$l"
