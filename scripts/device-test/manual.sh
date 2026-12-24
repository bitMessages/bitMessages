#!/usr/bin/env bash
# The manual part of the M2 device matrix in one sitting, driven by texts the developer types in the iPhone's chat
# (no live channel to the person at the phones). Each step waits until the Pixel has received the trigger text
# ("go1".."go5", case and spaces ignored), then runs its part; the person does the physical step meanwhile.
#
#   ANDROID_SERIAL=... IOS_UDID=... TEAM_ID=... scripts/device-test/manual.sh <distance> [first step, default 1]
#
#   go0  after the A1 crash check (back swipes over open More menus on the Pixel): the Pixel app must still be the
#        same process and logcat must hold no FATAL EXCEPTION
#   go1  iPhone Bluetooth off/on, Pixel sends   (R1: 100 texts, 100 ms apart)
#   go2  iPhone Bluetooth off/on, iPhone sends  (R2: 100 texts, 100 ms apart)
#   go3  range loss: iPhone in a metal box, Pixel sends (R3: 100 texts, 300 ms apart)
#   go4  Pixel reinstalled without granted permissions (dt.sh install a --no-grant); the person grants them in the
#        app's prompt; then a Pixel burst (R4: 20 texts)
#   go5  Pixel restarted (adb reboot) while it is the central (the iPhone peripheral); after boot and unlock the app
#        is launched, then an iPhone burst (R5: 20 texts)
# Output: build/device-test/runs/R<n>/ (as run.sh), build/device-test/runs/manual.log and the Pixel logcat of the
# whole session (radio and link tags, GATT server, crashes) in build/device-test/runs/manual-logcat-a.txt.
set -uo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
DT="$HERE/dt.sh"
RP="$HERE/report.py"
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
PKG="$(grep '^app.basePackage=' "$ROOT/gradle.properties" | cut -d= -f2)"
DIST="$1" FIRST="${2:-0}"
LOG="$ROOT/build/device-test/runs/manual.log"
mkdir -p "$(dirname "$LOG")"

log() { echo "$(date +%H:%M:%S) $*" | tee -a "$LOG"; }

# Exit 0 when the Pixel's database holds a received text equal to $1 (trimmed, any case).
got_text() {
  local d="$ROOT/build/device-test/poll/manual"; mkdir -p "$d"
  "$DT" pull "$d" a >/dev/null 2>&1 || return 1
  python3 - "$d/a/app.db" "$1" <<'EOF'
import sqlite3, sys
db = sqlite3.connect(f"file:{sys.argv[1]}?mode=ro", uri=True)
bodies = [r[0] for r in db.execute("SELECT body FROM private_message WHERE sender IS NOT NULL")]
sys.exit(0 if any(b.strip().lower() == sys.argv[2] for b in bodies) else 1)
EOF
}

wait_go() { log "waiting for '$1' typed on the iPhone"; "$HERE/wait-for.sh" -q -t 3600 -i 3 -- "$0" __got "$1" && log "got '$1'"; }
[ "${1:-}" = __got ] && { got_text "$2"; exit $?; }

# Counts, stats and phases after a step (sender a|i, tag, count).
finish() {
  local snd="$1" tag="$2" n="$3" out="$ROOT/build/device-test/runs/$2"
  if "$DT" await "${AWAIT:-600}" delivered "$snd" "$tag" "$n" > "$out/await.txt" 2>&1; then log "$tag: all $n DELIVERED"
  else log "$tag: NOT all DELIVERED: $(tail -1 "$out/await.txt")"; fi
  "$DT" stats a > "$out/stats-a.txt" 2>/dev/null || log "WARN stats a"
  "$DT" stats i >/dev/null 2>&1 || log "WARN stats i"
  "$DT" pull "$out" >/dev/null 2>&1
  cp "$out/i/diagnostics.txt" "$out/stats-i.txt" 2>/dev/null || log "WARN no iPhone diagnostics"
  {
    echo "== counts"; python3 "$RP" "$out" "$tag" "$n" "$snd"
    echo "== Pixel phases (its clock)"; python3 "$RP" phases "$out/stats-a.txt" || true
    echo "== iPhone phases from its LinkDown (its clock)"; python3 "$RP" phases "$out/stats-i.txt" --from linkdown || true
    for p in a i; do echo "== counters $p"
      grep -oE '(acksResentOnLinkDrop|acksNotSent[A-Za-z]+|duplicateMessagesReceived|messagesReceived|requeuedOnLinkDrop|hopAckTimeouts|noHopAck[A-Za-z]+|hopAck(TimeoutsInARow|Latency)[A-Za-z0-9]+|handshake[A-Za-z]*)=[0-9]+' "$out/stats-$p.txt" | tr '\n' ' '; echo
    done
    echo "== delivery stats (for the results row)"
    for p in a i; do echo "$p: $(python3 "$RP" dstats "$out/stats-$p.txt")"; done
    echo "== Pixel log of the whole session so far (manual-logcat-a.txt)"; python3 "$RP" logs "$LOGCAT_FILE" || true
  } > "$out/report.txt" 2>&1
  cat "$out/report.txt" >> "$LOG"
}

start_dir() { rm -rf "$ROOT/build/device-test/runs/$1"; mkdir -p "$ROOT/build/device-test/runs/$1"; }

LOGCAT_FILE="$ROOT/build/device-test/runs/manual-logcat-a.txt"
start_logcat() {
  "$ADB" logcat -T 1 -v threadtime BleRadio:V LinkManager:V BluetoothGattServer:D AndroidRuntime:E DebugTools:I '*:S' \
    >> "$LOGCAT_FILE" 2>&1 &
  LOGCAT=$!
}
[ "$FIRST" -gt 0 ] 2>/dev/null || FIRST=0
start_logcat
trap 'kill $LOGCAT 2>/dev/null || true' EXIT
log "manual session, build $(git -C "$ROOT" rev-parse --short HEAD), distance $DIST, first step $FIRST"

if [ "$FIRST" -le 0 ]; then
  pid0="$("$ADB" shell pidof "$PKG" | tr -d '\r')"; log "A1 crash check: app pid before $pid0"
  wait_go go0
  pid1="$("$ADB" shell pidof "$PKG" | tr -d '\r')"
  log "A1 crash check: app pid after $pid1; FATAL EXCEPTION lines in the session log: $(grep -c 'FATAL EXCEPTION' "$LOGCAT_FILE")"
  [ "$pid0" = "$pid1" ] && log "A1: same process, no restart" || log "A1: PROCESS CHANGED (crash or restart)"
fi

if [ "$FIRST" -le 1 ]; then
  wait_go go1; start_dir R1
  "$DT" mark a; "$DT" mark i; log "R1: marks set; burst a 100"
  "$DT" burst a 100 R1 100 >/dev/null; log "R1: burst started (person: iPhone Bluetooth off ~3 s after the first R1 text, on after 10 s)"
  finish a R1 100
fi

if [ "$FIRST" -le 2 ]; then
  wait_go go2; start_dir R2
  "$DT" mark a; "$DT" mark i; log "R2: marks set; burst i 100"
  "$DT" burst i 100 R2 100; log "R2: burst launched (person: iPhone Bluetooth off ~3 s after the first R2 bubble, on after 10 s)"
  finish i R2 100
fi

if [ "$FIRST" -le 3 ]; then
  wait_go go3; start_dir R3
  "$DT" mark a; "$DT" mark i; log "R3: marks set; burst a 100 at 300 ms"
  "$DT" burst a 100 R3 300 >/dev/null; log "R3: burst started (person: iPhone into the metal box ~3 s after the first R3 text, out after 20 s)"
  finish a R3 100
fi

if [ "$FIRST" -le 4 ]; then
  wait_go go4; start_dir R4
  log "R4: install a --no-grant"
  "$DT" install a --no-grant 2>&1 | grep -E 'BLUETOOTH_|FAIL|error' | tee -a "$LOG"
  "$ADB" shell dumpsys package "$PKG" | grep -E 'BLUETOOTH_(SCAN|CONNECT|ADVERTISE): granted=' > "$ROOT/build/device-test/runs/R4/perms-before.txt"
  log "R4: permissions before launch: $(tr -s ' \n' ' ' < "$ROOT/build/device-test/runs/R4/perms-before.txt")"
  "$DT" launch a; log "R4: app launched (person: grant Nearby devices in the app's prompt)"
  "$HERE/wait-for.sh" -q -t 900 -i 2 -- sh -c \
    '[ "$("$1" shell dumpsys package "$2" | grep -cE "BLUETOOTH_(SCAN|CONNECT|ADVERTISE): granted=true")" -ge 3 ]' _ "$ADB" "$PKG" \
    && log "R4: all three granted" || log "R4: NOT granted after 15 min"
  "$ADB" shell dumpsys package "$PKG" | grep -E 'BLUETOOTH_(SCAN|CONNECT|ADVERTISE): granted=' > "$ROOT/build/device-test/runs/R4/perms-after.txt"
  "$DT" mark a; "$DT" burst a 20 R4 100 >/dev/null; log "R4: burst a 20 (waits up to 60 s for the peer)"
  finish a R4 20
fi

if [ "$FIRST" -le 5 ]; then
  wait_go go5; start_dir R5
  # The Pixel must be the central of the link (the iPhone peripheral): its last LinkReady role.
  for k in 1 2 3; do
    role="$("$DT" stats a 2>/dev/null | grep -oE '[0-9]+:LinkReady/(Central|Peripheral)' | tail -1 | cut -d/ -f2)"
    log "R5: Pixel's last link role: ${role:-none}"
    [ "$role" = Central ] && break
    "$DT" drop a; log "R5: drop a to get a new link"; sleep 15
  done
  "$DT" stats a > "$ROOT/build/device-test/runs/R5/stats-a-before.txt" 2>/dev/null
  "$DT" mark i; log "R5: mark i; adb reboot"
  "$ADB" reboot; log "R5: reboot sent (person: unlock the Pixel with the PIN when it is up)"
  "$HERE/wait-for.sh" -q -t 600 -i 5 -- sh -c '[ "$("$1" shell getprop sys.boot_completed 2>/dev/null | tr -d "\r")" = 1 ]' _ "$ADB" \
    && log "R5: boot completed" || log "R5: adb did not come back in 10 min"
  kill $LOGCAT 2>/dev/null; start_logcat
  # Locked: the app cannot be the resumed activity. Launch it until it is (the person unlocks with the PIN).
  "$HERE/wait-for.sh" -q -t 900 -i 5 -- sh -c \
    '"$1" launch a >/dev/null 2>&1; "$2" shell dumpsys activity activities | grep topResumedActivity | grep -q "$3"' \
    _ "$DT" "$ADB" "$PKG" \
    && log "R5: unlocked, app resumed" || log "R5: app not resumed after 15 min"
  "$DT" burst i 20 R5 100; log "R5: burst i 20 launched"
  finish i R5 20
fi
log "manual session done"
