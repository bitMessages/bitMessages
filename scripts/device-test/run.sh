#!/usr/bin/env bash
# One recovery run of the M2 device matrix (docs/architecture/14-device-results.md): a burst, a disruption about
# 3 s into it, the wait until every text is DELIVERED, then counts, stats and phases of both phones.
#
#   ANDROID_SERIAL=... IOS_UDID=... scripts/device-test/run.sh <tag> <D|K|B|F|N> <a|i> [distance]
#
#   D  the Pixel hangs up all its links (debug drop: a polite disconnect, not a range loss)
#   K  the receiver's app is killed (Pixel sends: iPhone killed, relaunched after 8 s; iPhone sends: Pixel killed,
#      relaunched after 5 s)
#   B  the Pixel's Bluetooth is off for 10 s
#   F  forced D6 (ADR-031 item 1), sender i only: the Pixel is made the peripheral (drop a until its last link is
#      Peripheral, at most 3 times, before anything is armed), `stuck` is turned on on the Pixel, the iPhone bursts,
#      the Pixel drops; `stuck` is turned off after the run. The run counts only if the Pixel's log holds at least
#      one "stuck reopen forced" and no "armed, but no mesh frame came first" (report.py logs prints the verdict).
#
# Phases come from one phone's clock only: the sender's timeline (Pixel: from the Mark set just before the
# disruption; iPhone: a Mark before the burst, phases from its LinkDown) and, as a cross-check, the Pixel's
# timeline from its Mark. Mac times (s since the burst command) are in events.txt.
# Output: build/device-test/runs/<tag>/ (databases, stats, report.txt).
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"
DT="$HERE/dt.sh"
RP="$HERE/report.py"
# Texts of burst <tag> the Pixel has received (its database).
pixel_got() {
  local d="$ROOT/build/device-test/poll/got"; mkdir -p "$d"
  "$DT" pull "$d" a >/dev/null 2>&1 || { echo 0; return; }
  python3 - "$d/a/app.db" "$1" <<'EOF2'
import sqlite3, sys
db = sqlite3.connect(f"file:{sys.argv[1]}?mode=ro", uri=True)
print(db.execute("SELECT count(*) FROM private_message WHERE sender IS NOT NULL AND body LIKE ?", (sys.argv[2] + " %",)).fetchone()[0])
EOF2
}
if [ "${1:-}" = __got ]; then pixel_got "$2"; exit 0; fi
TAG="$1" SCN="$2" SND="$3" DIST="${4:-not given}"
# The start of the recovery the pass rule measures on the Pixel (plan §3): its LinkDown for K and B, else its Mark.
case "$SCN" in K|B) FROM=linkdown ;; *) FROM=mark ;; esac
if [ "$SCN" = F ] && [ "$SND" != i ]; then echo "scenario F needs the iPhone as sender (the neighbor's mesh frames)" >&2; exit 2; fi
N="${COUNT:-100}"  # INTERVAL (ms between texts, default 100) also from the environment
OUT="$ROOT/build/device-test/runs/$TAG"
rm -rf "$OUT"; mkdir -p "$OUT"
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}"
PKG="$(grep '^app.basePackage=' "$ROOT/gradle.properties" | cut -d= -f2)"

now() { python3 -c 'import time; print(f"{time.time():.1f}")'; }
T0=""
ev() { local t; t="$(now)"; echo "${T0:++$(python3 -c "print(f'{$t-$T0:.1f}')") s }$(date +%H:%M:%S) $*" | tee -a "$OUT/events.txt"; }

echo "run $TAG: scenario $SCN, sender $SND, distance $DIST, build $(git -C "$ROOT" rev-parse --short HEAD)" | tee "$OUT/events.txt"
# Pixel logcat of the whole run (radio and link tags, the GATT server's connection states, crashes): logcat-a.txt.
"$ADB" logcat -T 1 -v threadtime BleRadio:V LinkManager:V BluetoothGattServer:D AndroidRuntime:E DebugTools:I '*:S' \
  > "$OUT/logcat-a.txt" 2>&1 &
LOGCAT=$!
trap 'kill $LOGCAT 2>/dev/null || true' EXIT
IPID=""
if [ "$SCN" = K ] && [ "$SND" = a ]; then IPID="$("$DT" pid i)"; ev "iPhone pid looked up"; fi

if [ "$SCN" = F ]; then
  # The Pixel's role on its current link: the last LinkReady in its stats (before anything is armed).
  for k in 1 2 3; do
    role="$("$DT" stats a 2>/dev/null | grep -oE '[0-9]+:LinkReady/(Central|Peripheral)' | tail -1 | cut -d/ -f2 || true)"
    ev "F: Pixel's last link role ${role:-none}"
    [ "$role" = Peripheral ] && break
    "$DT" drop a; ev "F: drop a for a new link"; sleep 15
  done
  [ "$role" = Peripheral ] || ev "WARN F: the Pixel is not the peripheral; this run is not a forced D6 with the Pixel as peripheral"
  "$DT" stuck a on; ev "F: stuck a on"
  trap 'kill $LOGCAT 2>/dev/null || true; "$DT" stuck a off >/dev/null 2>&1 || true' EXIT
fi

if [ "$SND" = a ]; then
  T0="$(now)"; ev "burst a $N"
  "$DT" burst a "$N" "$TAG" "${INTERVAL:-100}"
  sleep 3
  "$DT" mark a; ev "mark a"
else
  "$DT" mark i; "$DT" mark a
  T0="$(now)"; ev "mark i, mark a; burst i $N"
  "$DT" burst i "$N" "$TAG" "${INTERVAL:-100}"
  ev "burst launch returned"
  "$HERE/wait-for.sh" -q -t 60 -i 1 -- sh -c "[ \$(\"$0\" __got \"$TAG\") -ge 20 ]" || ev "WARN: Pixel did not get 20 texts in 60 s"
  ev "Pixel has $(pixel_got "$TAG") texts"
  "$DT" mark a; ev "mark a"
fi

case "$SCN" in
  D|F) "$DT" drop a; ev "drop a" ;;
  K) if [ "$SND" = a ]; then
       PID="$IPID" "$DT" kill i; ev "kill i"; sleep 8; "$DT" launch i; ev "launch i returned"
     else
       "$DT" kill a; ev "kill a"; sleep 5; "$DT" launch a; ev "launch a"
     fi ;;
  B) "$DT" bt off; ev "bt off"; sleep 10; "$DT" bt on; ev "bt on" ;;
  N) ev "no disruption" ;;
esac

if "$DT" await "${AWAIT:-300}" delivered "$SND" "$TAG" "$N" > "$OUT/await.txt" 2>&1; then
  ev "all $N DELIVERED"
else
  ev "NOT all DELIVERED after ${AWAIT:-300} s: $(tail -1 "$OUT/await.txt")"
fi

"$DT" stats a > "$OUT/stats-a.txt" || ev "WARN: stats a failed"
"$DT" stats i || ev "WARN: stats i failed"
ev "stats requested"
"$DT" pull "$OUT"
cp "$OUT/i/diagnostics.txt" "$OUT/stats-i.txt" 2>/dev/null || ev "WARN: no iPhone diagnostics"
ev "pulled"
if [ "$SCN" = F ]; then "$DT" stuck a off; ev "F: stuck a off"; fi

{
  echo "== counts"; python3 "$RP" "$OUT" "$TAG" "$N" "$SND"
  if [ "$SND" = a ]; then
    echo "== sender (Pixel) phases from its Mark"; python3 "$RP" phases "$OUT/stats-a.txt"
  else
    echo "== sender (iPhone) phases from its LinkDown"; python3 "$RP" phases "$OUT/stats-i.txt" --from linkdown || true
    echo "== Pixel phases from its Mark"; python3 "$RP" phases "$OUT/stats-a.txt" || true
  fi
  # K and B are judged from the Pixel's LinkDown (plan §3 K and B), not from its Mark.
  if [ "$FROM" = linkdown ]; then
    echo "== Pixel phases from its LinkDown (the $SCN pass rule)"; python3 "$RP" phases "$OUT/stats-a.txt" --from linkdown || true
  fi
  for p in a i; do
    echo "== counters $p"
    grep -oE '(acksResentOnLinkDrop|acksNotSent[A-Za-z]+|duplicateMessagesReceived|messagesReceived|requeuedOnLinkDrop|hopAckTimeouts|noHopAck[A-Za-z]+|hopAck(TimeoutsInARow|Latency)[A-Za-z0-9]+|openDeliveries|linkUnexpectedEvents|deliveryUnexpectedEvents|established|handshake[A-Za-z]*)=[0-9]+' "$OUT/stats-$p.txt" | tr '\n' ' '; echo
  done
  # Every debug results row records these for each phone (plan §7, Ruslan's change 3).
  echo "== delivery stats (for the results row)"
  for p in a i; do echo "$p: $(python3 "$RP" dstats "$OUT/stats-$p.txt")"; done
  echo "== Pixel log (logcat-a.txt)"
  for line in "notification lane stuck" "restarting the GATT server" "central setup failed: service missing" \
      "restart in" "planned GATT server restart skipped" "notify unsupported" "notify failed" "write failed" \
      "GATT server restart failed" "FATAL EXCEPTION"; do
    printf '%s: %s\n' "$line" "$(grep -c "$line" "$OUT/logcat-a.txt")"
  done
  python3 "$RP" logs "$OUT/logcat-a.txt"
  echo "== iPhone: first LinkReady and SessionUp after its app start (its clock; meaningful when it was relaunched)"
  grep -oE '[0-9]+:(LinkReady/[A-Za-z]+/L[0-9]+|SessionUp)' "$OUT/stats-i.txt" | head -2 | tr '\n' ' '; echo
} > "$OUT/report.txt" 2>&1
cat "$OUT/report.txt"
# The run summary in events.txt: the Pixel's recovery flag and both phones' delivery stats.
# The start point follows the scenario's pass rule (FROM, set at the top) and is named in the line.
FLAG="$(python3 "$RP" phases "$OUT/stats-a.txt" --from "$FROM" --flag 2>/dev/null || echo "n/a (no Pixel $FROM)")"
ev "summary: Pixel recovery from its $FROM: $FLAG; delivery a: $(python3 "$RP" dstats "$OUT/stats-a.txt"); delivery i: $(python3 "$RP" dstats "$OUT/stats-i.txt")"
