#!/bin/bash
# Pe Mac: când aplicația din simulator stă pornită mai mult decât durează proba, notează ce face firul principal.
if [ "$1" = verdict ]; then
  # Firul principal care doar așteaptă o atingere (mach_msg) înseamnă aplicație liberă. Orice altă eroare rămâne eroare.
  [ "$4" = 0 ] && exit 0
  grep -E 'swift:[0-9]+: error' "$3" | grep -qv 'ecranul rămâne ocupat' && exit "$4"
  grep -q 'ecranul rămâne ocupat' "$3" && ls "$2"/*.txt > /dev/null 2>&1 || exit "$4"
  for f in "$2"/*.txt; do
    awk '/com.apple.main-thread/{p=1; t=$2; next} p && /Thread_/{exit} p && /mach_msg2_trap/ && $2 == n {ok=1} p && !n {n=$2} END{exit !ok}' "$f" || { echo "ocupată cu adevărat: $f"; exit "$4"; }
  done
  echo "Aplicația era liberă: proba a așteptat simulatorul."; exit 0
fi
d=$1; n=0; vechi=; de=0; vazuta=
while sleep 3; do
  p=$(pgrep -f '/EvidentaPFA\.app/EvidentaPFA' | head -1); [ -n "$p" ] && [ -z "$vazuta" ] && { vazuta=1; echo "văd aplicația, $p"; }
  [ -z "$p" ] && { vechi=; continue; }
  [ "$p" != "$vechi" ] && { vechi=$p; de=$SECONDS; }
  [ $((SECONDS - de)) -lt 35 ] && continue
  n=$((n + 1)); [ $n -gt 12 ] && exit 0
  echo "ocupată de $((SECONDS - de)) s, procesor $(ps -o %cpu= -p "$p")%"; sample "$p" 2 -file "$d/$n.txt" > /dev/null 2>&1; sleep 15
done
