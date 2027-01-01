#!/bin/bash
# Pe Mac: când aplicația din simulator stă pornită mai mult decât durează proba, notează ce face firul principal.
d=$1; n=0; vechi=; de=0; vazuta=
while sleep 3; do
  p=$(pgrep -f '/EvidentaPFA\.app/EvidentaPFA' | head -1); [ -n "$p" ] && [ -z "$vazuta" ] && { vazuta=1; echo "văd aplicația, $p"; }
  [ -z "$p" ] && { vechi=; continue; }
  [ "$p" != "$vechi" ] && { vechi=$p; de=$SECONDS; }
  [ $((SECONDS - de)) -lt 35 ] && continue
  n=$((n + 1)); [ $n -gt 12 ] && exit 0
  echo "ocupată de $((SECONDS - de)) s, procesor $(ps -o %cpu= -p "$p")%"; sample "$p" 2 -file "$d/$n.txt" > /dev/null 2>&1; sleep 15
done
