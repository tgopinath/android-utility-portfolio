#!/usr/bin/env bash
# Checks notes-sync.rules.json against the Realtime Database emulator. Nothing touches the live project.
# Start the emulator first, e.g.: java -jar ~/.cache/firebase/emulators/firebase-database-emulator-*.jar --port 9099
set -u
B="${EMULATOR:-http://127.0.0.1:9099}"; NS="ns=gopinath-apps-default-rtdb"
S=$(printf 'a%.0s' {1..64}); fail=0
curl -s -X PUT "$B/.settings/rules.json?$NS" -H "Authorization: Bearer owner" --data-binary @"$(dirname "$0")/notes-sync.rules.json" >/dev/null
check() { # name expect(ok|denied) method path body
  out=$(curl -s -X "$3" ${6:+-H "$6"} "$B$4?$NS" ${5:+-d "$5"})
  if [[ "$2" == denied && "$out" == *"Permission denied"* ]] || [[ "$2" == ok && "$out" != *error* ]]; then echo "pass  $1"; else echo "FAIL  $1: $out"; fail=1; fi
}
check "write a note"            ok     PATCH "/lifeOrganizer/notesSync/$S/notes.json" '{"n1":{"u":1000,"c":"abc"}}'
check "POST + method override"  ok     POST  "/lifeOrganizer/notesSync/$S/notes.json" '{"n2":{"u":1001,"c":"abd"}}' "X-HTTP-Method-Override: PATCH"
check "read own space"          ok     GET   "/lifeOrganizer/notesSync/$S/notes.json"
check "list all spaces"         denied GET   "/lifeOrganizer/notesSync.json"
check "short space id"          denied PATCH "/lifeOrganizer/notesSync/abc/notes.json" '{"n1":{"u":1,"c":"x"}}'
check "extra field"             denied PATCH "/lifeOrganizer/notesSync/$S/notes.json" '{"n3":{"u":1,"c":"x","z":1}}'
check "u not a number"          denied PATCH "/lifeOrganizer/notesSync/$S/notes.json" '{"n3":{"u":"1","c":"x"}}'
check "other key in a space"    denied PUT   "/lifeOrganizer/notesSync/$S/junk.json" '"x"'
check "wipe a whole space"      denied DELETE "/lifeOrganizer/notesSync/$S.json"
check "outside the block"       denied PUT   "/other.json" '1'
exit $fail
