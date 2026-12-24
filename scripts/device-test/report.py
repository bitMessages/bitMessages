#!/usr/bin/env python3
"""Device-test reports (docs/architecture/14-device-results.md).

    report.py <pulled dir> <tag> <count> <sender a|i>
        Counts and times of one burst from the two pulled databases (dt.sh pull).
    report.py phases <stats file|-> [--from mark|linkdown] [--json | --flag]
        Recovery phases from one phone's stats (Android: `dt.sh stats a`, iOS: diagnostics.txt). One clock only.
    report.py delivered <app.db> <tag> <count>
        Exit 0 when every burst text of <tag> sent from this database is DELIVERED (dt.sh delivered / await).
    report.py logs <logcat file> [--json]
        Counts of the Pixel log lines a run is judged by (forced D6, write give-ups, connection priority) and the
        forced-D6 verdict, link ends decided by the link layer.
    report.py throughput <app.db> <prefix> [--receiver <app.db>] [--per-burst 5] [--json]
        Release bursts of 5 texts `<prefix><N>-<k>` (plan §4 T1-T6) from the sender's database: per burst bytes,
        kB/s = bytes / (last delivered_at - first sent_at) and the send spread; send->ack per message; nearest-rank
        p95 over all messages of the prefix (one direction). --receiver adds duplicates and losses per burst.
    report.py dstats <stats file>
        The delivery stats of one phone (noHopAck..., hopAckTimeoutsInARow..., hopAckLatency...), one line.
    report.py stats-join <id>
        Reads logcat on stdin, joins the chunks `stats[<id>:<k>/<n>] <part>` of one stats request (DebugTools) and
        prints `stats <text>`. Exit 1 while the set is incomplete.

Burst counts:
delivered  = sender rows of the burst with status DELIVERED
duplicated = receiver rows whose text appears more than once (a message shown twice)
lost       = burst texts with no receiver row
Times use the sender's clock only (sent_at and delivered_at are both written by the sender).

Phases: offsets in ms from the start (the last Mark, or the first LinkDown after it with --from linkdown).
Link = first LinkUp, Session = first SessionUp, Resend = first Resend; handshakes = SessionUps after the start
(more than 1, with a SessionDown after the recovery LinkReady, is the duplicate-link close fixed in M3). The recovery link is the first link
whose LinkReady step comes after the start; its steps (`<atMs>:<Phase>/<Central|Peripheral>/L<id>`) give
discovery (LinkDown -> AdvertisementSeen), connect (ConnectStarted -> GattReady) and hello (GattReady ->
LinkReady). An AdvertisementSeen EARLIER than the LinkDown (the peer was already seen, e.g. at a new private
address, before this phone noticed the drop) counts as discovery 0.

Links with a step at or after the drop (or the start), by their steps. ADR-031: a reopen is a link with GattReady at
the neighbor's new HELLO and no ConnectStarted of its own.
connects       = links with a ConnectStarted (connect attempts as central)
helloTimeouts  = of those, GattReady but no LinkReady (connected, the hello never finished)
reopenTimeouts = GattReady with no ConnectStarted and no LinkReady: a reopen that timed out (B1's 5 s), or on a
                 peripheral a fresh session whose hello timed out (the timeline cannot tell those apart). Never
                 counted as a connect attempt. The newest link may still be in Hello when the stats were taken.
reopens        = links with GattReady and no ConnectStarted, by role (central: always a reopen; peripheral: a
                 reopen or a fresh session), and the spacing between their GattReady times per role. REOPEN<2s
                 marks central gaps under ADR-031's 2 s damping window (R5-7: then the window needs a look); the
                 peripheral's gaps are printed but not checked (a central's 1 s backoff reconnect looks the same).
Recovery flag on Session (from the start): SLOW>15s above 15 s (to the radio engineer even when it passes),
OVER30s at 30 s or more (the M2 bar), NO-SESSION when none came.
"""
import json
import math
import re
import sqlite3
import sys

LINK_STEPS = ("AdvertisementSeen", "ConnectStarted", "GattReady", "LinkReady")
TOKEN = re.compile(r"^(\d+):([A-Za-z]+)(?:/(Central|Peripheral)/L(\d+))?$")
CHUNK = re.compile(r"stats\[([A-Za-z0-9_-]+):(\d+)/(\d+)\] (.*)$")


# ---- burst counts -------------------------------------------------------------------------------------------

def rows(path, tag):
    db = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    q = "SELECT body, status, sender IS NULL, sent_at, delivered_at, received_at FROM private_message WHERE body LIKE ?"
    return db.execute(q, (f"{tag} %",)).fetchall()


def burst(out, tag, count, sender):
    receiver = "i" if sender == "a" else "a"
    sent = [r for r in rows(f"{out}/{sender}/app.db", tag) if r[2] == 1]
    got = [r for r in rows(f"{out}/{receiver}/app.db", tag) if r[2] == 0]
    texts = {f"{tag} {i}/{count}" for i in range(1, count + 1)}
    bodies = [r[0] for r in got]
    delivered = [r for r in sent if r[1] == "DELIVERED"]
    duplicated = sum(1 for b in set(bodies) if bodies.count(b) > 1)
    lost = len(texts - set(bodies))
    print(f"{tag}: sent {len(sent)}/{count}, delivered {len(delivered)}, duplicated {duplicated}, lost {lost}, "
          f"statuses {sorted({r[1] for r in sent})}")
    if delivered:
        first = min(r[3] for r in sent)
        last = max(r[4] for r in delivered)
        lat = sorted(r[4] - r[3] for r in delivered)
        p = lambda q: lat[min(len(lat) - 1, int(q * len(lat)))]
        print(f"  burst {len(delivered)} delivered in {(last - first) / 1000:.1f} s "
              f"({len(delivered) / max(0.001, (last - first) / 1000):.1f} msg/s); "
              f"send→ack latency p50 {p(0.5)} ms, p95 {p(0.95)} ms, max {lat[-1]} ms")


def delivered(db, tag, count):
    """True when all `count` texts of the burst were sent from this database and are DELIVERED."""
    sent = {r[0]: r[1] for r in rows(db, tag) if r[2] == 1}
    texts = {f"{tag} {i}/{count}" for i in range(1, count + 1)}
    done = sum(1 for t in texts if sent.get(t) == "DELIVERED")
    print(f"{tag}: {done}/{count} delivered")
    return done == count


# ---- stats chunks -------------------------------------------------------------------------------------------

def stats_join(lines, want):
    """The text of the stats request `want`, or None while a chunk is missing. Chunks may repeat or interleave."""
    parts, total = {}, None
    for line in lines:
        m = CHUNK.search(line.rstrip("\r\n"))
        if not m or m.group(1) != want:
            continue
        k, n = int(m.group(2)), int(m.group(3))
        total = n
        parts[k] = m.group(4)
    if total is None or any(k not in parts for k in range(1, total + 1)):
        return None
    return "".join(parts[k] for k in range(1, total + 1))


# ---- timeline phases ----------------------------------------------------------------------------------------

def timeline(text):
    """[(atMs, phase, role, link)] in the order written (time order). Unknown tokens are skipped."""
    m = re.search(r"timeline=\[([^\]]*)\]", text)
    if not m:
        raise SystemExit("no timeline=[...] in the stats")
    out = []
    for tok in m.group(1).split(","):
        t = TOKEN.match(tok.strip())
        if t:
            out.append((int(t.group(1)), t.group(2), t.group(3), int(t.group(4)) if t.group(4) else None))
    return out


def phases(entries, start="auto"):
    first = lambda pred: next((e for e in entries if pred(e)), None)
    marks = [e for e in entries if e[1] == "Mark"]
    mark = marks[-1] if marks else None
    after_mark = lambda e: mark is None or e[0] >= mark[0]
    down = first(lambda e: e[1] == "LinkDown" and after_mark(e))
    if start == "mark" or (start == "auto" and mark):
        if not mark:
            raise SystemExit("no Mark in the timeline")
        t0, origin = mark[0], "Mark"
    else:
        if not down:
            raise SystemExit("no LinkDown in the timeline")
        t0, origin = down[0], "LinkDown"
    at = lambda e: None if e is None else e[0] - t0
    since = lambda name: first(lambda e: e[1] == name and e[0] >= t0)
    r = {"from": origin, "t0": t0, "LinkDown": at(down), "Link": at(since("LinkUp")),
         "Session": at(since("SessionUp")), "Resend": at(since("Resend")),
         "handshakes": sum(1 for e in entries if e[1] == "SessionUp" and e[0] >= t0)}

    # The recovery link: the first LinkReady after the drop (or the start), and its steps wherever they sit.
    ref = down[0] if down else t0
    ready = first(lambda e: e[1] == "LinkReady" and e[3] is not None and e[0] >= ref)
    if ready:
        steps = {e[1]: e for e in entries if e[3] == ready[3] and e[1] in LINK_STEPS}
        r["link"] = f"L{ready[3]}"
        r["role"] = ready[2]
        for s in LINK_STEPS:
            r[s] = at(steps.get(s))
        adv, conn, gatt = steps.get("AdvertisementSeen"), steps.get("ConnectStarted"), steps.get("GattReady")
        # Discovery is measured from the drop this phone saw; a sighting before it means no wait at all.
        r["discovery"] = None if adv is None else max(0, adv[0] - ref)
        r["seenBeforeDown"] = adv is not None and down is not None and adv[0] < down[0]
        r["connect"] = None if conn is None or gatt is None else gatt[0] - conn[0]
        r["hello"] = None if gatt is None else ready[0] - gatt[0]
        # Known M2 issue (fixed in M3): the losing duplicate link closed while the winner is only GattReady
        # ends the new session right after LinkReady and costs a second handshake.
        r["sessionDownAfterReady"] = sum(1 for e in entries if e[1] == "SessionDown" and e[0] >= ready[0])
    r.update(link_outcomes(entries, ref))
    return r


def link_outcomes(entries, since):
    """Connect attempts and timed-out hellos and reopens among the links with a step at or after `since`."""
    steps = {}
    for e in entries:
        if e[3] is not None and e[1] in LINK_STEPS:
            steps.setdefault(e[3], {})[e[1]] = e[0]
    recent = [v for v in steps.values() if max(v.values()) >= since]
    connects = [v for v in recent if "ConnectStarted" in v]
    # Reopens: a link whose GattReady has no ConnectStarted of its own. On a central that is always a reopen (the
    # neighbor's new HELLO on our connection); on a peripheral it can also be a fresh session (a central's 1 s
    # backoff reconnect), which the Timeline cannot tell apart. So the spacing is per role, and only the central's
    # gaps are checked against the damping window (review 2026-12-10, finding 2). The gap is GattReady to GattReady,
    # an upper bound of ADR-031's window (link end to the next reopen), so a gap under 2 s is surely inside it.
    roles = {}
    for e in entries:
        if e[3] is not None and e[2]:
            roles[e[3]] = e[2]
    no_connect = sorted((v["GattReady"], k) for k, v in steps.items()
                        if "GattReady" in v and "ConnectStarted" not in v and v["GattReady"] >= since)
    gaps = {}
    for role in ("Central", "Peripheral"):
        times = [t for t, k in no_connect if roles.get(k) == role]
        gaps[role] = [b - a for a, b in zip(times, times[1:])]
    return {
        "connects": len(connects),
        "helloTimeouts": sum(1 for v in connects if "GattReady" in v and "LinkReady" not in v),
        "reopenTimeouts": sum(1 for v in recent if "GattReady" in v and "ConnectStarted" not in v and "LinkReady" not in v),
        "reopensCentral": sum(1 for _, k in no_connect if roles.get(k) == "Central"),
        "reopensPeripheral": sum(1 for _, k in no_connect if roles.get(k) == "Peripheral"),
        "reopenGapsCentralMs": gaps["Central"],
        "reopenGapsPeripheralMs": gaps["Peripheral"],
        "reopenGapsUnder2s": sum(1 for g in gaps["Central"] if g < REOPEN_QUIET_MS),
    }


REOPEN_QUIET_MS = 2_000      # ADR-031 item 5: the damping window; real reopens closer than this need a look (R5-7)
SLOW_MS = 15_000             # Ruslan's flag: a recovery above 15 s goes to the radio engineer even when it passes
M2_RECOVERY_MS = 30_000      # 12-milestones M2: kill and Bluetooth runs recover in under 30 s


def recovery_flag(session_ms):
    """The flag of a recovery (t0 -> first SessionUp after it): '' when fast, SLOW>15s, or OVER30s (an M2 fail)."""
    if session_ms is None:
        return "NO-SESSION"
    if session_ms >= M2_RECOVERY_MS:
        return "OVER30s"
    return "SLOW>15s" if session_ms > SLOW_MS else ""


# ---- Pixel log lines ----------------------------------------------------------------------------------------

STUCK_ARMED = "debug: stuck reopen on"            # LinkManager, and DebugTools' "(deep link)" line
STUCK_FORCED = "debug: stuck reopen forced"
STUCK_IDLE = "armed, but no mesh frame came first"
LOG_LINES = (
    ("writeFailedHangUp", "write failed, hanging up"),
    ("writeNotReady", "write not ready after"),
    ("notifyThrew", "notify threw, hung up"),
    # LinkManager, debug level (present in release logcat too): every link end the link layer decides.
    ("closeLink", "close link:"),
    ("disconnectByLink", "disconnect (link state machine)"),
)
# The give-up of a busy notification: "notify busy for <budget> ms, hung up" (10500 since PR #3's review). Matched
# by any number, and the numbers seen are reported, so a changed budget shows instead of counting 0.
NOTIFY_BUSY = re.compile(r"notify busy for (\d+) ms")
# BleRadio, every connection priority request (0b59207). `peer=` is optional: it is being removed (no device
# identifiers in logs), and its value is never kept. call=ok only means Blue Falcon's call returned: 3.8.1 drops
# Android's answer, so it says neither that Android took the request nor that the connection interval changed.
PRIORITY = re.compile(r"priority request (HIGH|BALANCED|LOW)(?: peer=\S+)? call=(ok|threw)(?: error=(\S+))?")


def log_counts(lines):
    c = {k: 0 for k, _ in LOG_LINES}
    c.update(stuckForced=0, stuckIdleBeforeForced=0, stuckIdleAfterForced=0, notifyBusy={}, priorityRequests={},
             priorityErrors={})
    forced_since_armed = False
    for line in lines:
        for k, needle in LOG_LINES:
            if needle in line:
                c[k] += 1
        if STUCK_ARMED in line:
            forced_since_armed = False
        elif STUCK_FORCED in line:
            c["stuckForced"] += 1
            forced_since_armed = True
        elif STUCK_IDLE in line:
            # After a forced loss the neighbor's fresh connection sends its normal LINK_HELLO before any mesh frame,
            # which logs this line too while the toggle is still on: that is the recovery, not an idle arming
            # (review R6, finding 1). Only an idle line before the first forced one of an arming voids the run.
            c["stuckIdleAfterForced" if forced_since_armed else "stuckIdleBeforeForced"] += 1
        m = NOTIFY_BUSY.search(line)
        if m:
            c["notifyBusy"][m.group(1)] = c["notifyBusy"].get(m.group(1), 0) + 1
        m = PRIORITY.search(line)
        if m:
            key = f"{m.group(1)} call={m.group(2)}"
            c["priorityRequests"][key] = c["priorityRequests"].get(key, 0) + 1
            if m.group(3):
                c["priorityErrors"][m.group(3)] = c["priorityErrors"].get(m.group(3), 0) + 1
    # ADR-031 item 1: a forced D6 run counts only when a HELLO was really lost and none passed an idle arming first.
    c["forcedD6Counts"] = c["stuckForced"] > 0 and c["stuckIdleBeforeForced"] == 0
    return c


def fmt_logs(c):
    counts = lambda d: ", ".join(f"{k} {v}" for k, v in sorted(d.items())) or "none"
    if c["stuckForced"] == 0 and c["stuckIdleBeforeForced"] == 0:
        verdict = "not armed, or no HELLO reached it (not a forced D6 run)"
    elif c["forcedD6Counts"]:
        verdict = "COUNTS (a HELLO was lost, none passed an idle arming before it)"
    else:
        verdict = "DOES NOT COUNT (" + ("a HELLO passed an idle arming before any loss" if c["stuckIdleBeforeForced"]
                                        else "no HELLO lost") + ")"
    busy = ", ".join(f"{ms} ms: {n}" for ms, n in sorted(c["notifyBusy"].items())) or "0"
    return "\n".join([
        f"stuck reopen forced: {c['stuckForced']}; armed, but no mesh frame came first: "
        f"{c['stuckIdleBeforeForced']} before the first loss, {c['stuckIdleAfterForced']} after; forced D6: {verdict}",
        f"write failed, hanging up: {c['writeFailedHangUp']}; write not ready after: {c['writeNotReady']}; "
        f"notify busy for: {busy}; notify threw, hung up: {c['notifyThrew']}",
        f"close link: {c['closeLink']}; disconnect (link state machine): {c['disconnectByLink']}",
        f"priority requests: {counts(c['priorityRequests'])}; errors: {counts(c['priorityErrors'])} "
        "(call=ok: Blue Falcon's call returned, not that Android applied it)",
    ])


def fmt(r):
    ms = lambda v: "n/a" if v is None else f"{v / 1000:+.1f} s"
    dur = lambda v: "n/a" if v is None else f"{v / 1000:.1f} s"
    flag = recovery_flag(r["Session"])
    out = [f"from {r['from']} (t0 {r['t0']} ms): LinkDown {ms(r['LinkDown'])}, Link {ms(r['Link'])}, "
           f"Session {ms(r['Session'])}{' ' + flag if flag else ''}, Resend {ms(r['Resend'])}"]
    if "link" in r:
        steps = ", ".join(f"{s} {ms(r[s])}" for s in LINK_STEPS)
        note = " (seen before LinkDown: 0)" if r["seenBeforeDown"] else ""
        out.append(f"  link {r['link']} ({r['role']}): {steps}")
        out.append(f"  discovery {dur(r['discovery'])}{note}, connect {dur(r['connect'])}, hello {dur(r['hello'])}")
        out.append(f"  handshakes {r['handshakes']}, SessionDown after LinkReady {r['sessionDownAfterReady']}")
    else:
        out.append("  no link steps after the start (build without link steps, or the timeline was cut)")
    out.append(f"  links since the drop: connects {r['connects']}, hello timeouts {r['helloTimeouts']}, "
               f"reopen timeouts {r['reopenTimeouts']}")
    gaps = lambda v: ", ".join(f"{g / 1000:.1f} s" for g in v) or "none"
    warn = f" REOPEN<2s x{r['reopenGapsUnder2s']}" if r["reopenGapsUnder2s"] else ""
    out.append(f"  reopens as central {r['reopensCentral']}, spacing {gaps(r['reopenGapsCentralMs'])}{warn}; "
               f"as peripheral (a reopen or a fresh session, not checked) {r['reopensPeripheral']}, "
               f"spacing {gaps(r['reopenGapsPeripheralMs'])}")
    return "\n".join(out)


# ---- throughput (release block, plan §4 T1-T6) ------------------------------------------------------------------

def p95(values):
    """Nearest rank: the smallest value with at least 95 % of the values at or below it (15 values: the largest)."""
    s = sorted(values)
    return s[max(0, math.ceil(0.95 * len(s)) - 1)] if s else None


def throughput(db, prefix, per_burst=5, receiver=None):
    """Bursts of `per_burst` texts tagged `<prefix><burst>-<k>` sent from `db`, one clock (the sender's)."""
    tag_re = re.compile(rf"^({re.escape(prefix)}\d+)-(\d+)$")
    con = sqlite3.connect(f"file:{db}?mode=ro", uri=True)
    q = "SELECT body, status, sent_at, delivered_at FROM private_message WHERE sender IS NULL AND body LIKE ?"
    bursts = {}
    for body, status, sent, done in con.execute(q, (f"{prefix}%",)):
        m = tag_re.match(body.split(" ", 1)[0])
        if m:
            bursts.setdefault(m.group(1), []).append(
                {"tag": m.group(0), "bytes": len(body.encode()), "status": status, "sent": sent,
                 "acked": done if status == "DELIVERED" else None})
    got = None
    if receiver:
        rc = sqlite3.connect(f"file:{receiver}?mode=ro", uri=True)
        got = [b.split(" ", 1)[0] for (b,) in rc.execute(
            "SELECT body FROM private_message WHERE sender IS NOT NULL AND body LIKE ?", (f"{prefix}%",))]
    out, all_acks, expected = [], [], 0
    for name in sorted(bursts):
        expected += max(per_burst, len(bursts[name]))
        msgs = sorted(bursts[name], key=lambda x: x["tag"])
        acks = [x["acked"] - x["sent"] for x in msgs if x["acked"] is not None]
        all_acks += acks
        first_sent = min(x["sent"] for x in msgs)
        last_sent = max(x["sent"] for x in msgs)
        complete = len(msgs) == per_burst and all(x["acked"] is not None for x in msgs)
        last_acked = max(x["acked"] for x in msgs) if complete else None
        size = sum(x["bytes"] for x in msgs)
        b = {"burst": name, "sent": len(msgs), "delivered": len(acks), "bytes": size,
             "spreadMs": last_sent - first_sent,
             "spanMs": None if last_acked is None else last_acked - first_sent,
             "kBps": None if last_acked is None else round(size / max(1, last_acked - first_sent), 2),
             "sendToAckMs": acks}
        if got is not None:
            tags = {x["tag"] for x in msgs} | {f"{name}-{k}" for k in range(1, per_burst + 1)}
            b["duplicated"] = sum(1 for t in tags if got.count(t) > 1)
            b["lost"] = sum(1 for t in tags if t not in got)
        out.append(b)
    # The p95 is over every message of the direction: with one undelivered it would look better than it is
    # (review 2026-12-10, finding 3), so then there is none.
    complete = expected > 0 and len(all_acks) == expected
    return {"prefix": prefix, "bursts": out, "messages": expected, "delivered": len(all_acks),
            "p95SendToAckMs": p95(all_acks) if complete else None,
            "maxSendToAckMs": max(all_acks) if complete else None}


def fmt_throughput(t):
    lines = [f"{t['prefix']}: {len(t['bursts'])} bursts (sender's clock; kB/s = bytes / (last delivered_at - first "
             "sent_at), the end-to-end message rate incl. Noise, fragments, the acks and the send spread)"]
    for b in t["bursts"]:
        rate = "n/a (not all delivered)" if b["kBps"] is None else f"{b['kBps']:.2f} kB/s over {b['spanMs'] / 1000:.2f} s"
        rx = f", receiver: dup {b['duplicated']}, lost {b['lost']}" if "lost" in b else ""
        lines.append(f"  {b['burst']}: sent {b['sent']}, delivered {b['delivered']}, {b['bytes']} B, {rate}, "
                     f"send spread {b['spreadMs'] / 1000:.2f} s, send->ack ms {b['sendToAckMs']}{rx}")
    if t["p95SendToAckMs"] is None:
        p = f"n/a ({t['delivered']} of {t['messages']} delivered)"
    else:
        p = f"{t['p95SendToAckMs']} ms"
    lines.append(f"  send->ack p95 over {t['messages']} messages: {p} (nearest rank; with 15 it is the largest)")
    if any("lost" in b for b in t["bursts"]):
        lines.append("  receiver dup: the receiver drops a repeated message id before storing it, so dup is expected "
                     "0; a repeat shows in duplicateMessagesReceived of its stats, not here")
    return "\n".join(lines)


# ---- delivery stats (P3, every debug results row) ---------------------------------------------------------------

DSTATS = re.compile(r"\b(noHopAck[A-Za-z]+|hopAck(?:TimeoutsInARow|Latency)[A-Za-z0-9]+)=(\d+)")


def delivery_stats(text):
    """The P3 fields in the order the stats print them (ADR-031 item 3)."""
    out = {}
    for k, v in DSTATS.findall(text):
        out.setdefault(k, int(v))
    return out


def fmt_dstats(d):
    return " ".join(f"{k}={v}" for k, v in d.items()) or "no delivery stats (no stats, or a build before P3)"


def read(path):
    return sys.stdin.read() if path == "-" else open(path, encoding="utf-8").read()


def main(argv):
    if argv and argv[0] == "phases":
        args = argv[1:]
        start = "auto"
        if "--from" in args:
            start = args[args.index("--from") + 1].lower()
        r = phases(timeline(read(args[0])), start)
        if "--flag" in args:
            print(recovery_flag(r["Session"]) or "ok")
        else:
            print(json.dumps(r) if "--json" in args else fmt(r))
    elif argv and argv[0] == "delivered":
        sys.exit(0 if delivered(argv[1], argv[2], int(argv[3])) else 1)
    elif argv and argv[0] == "logs":
        with open(argv[1], encoding="utf-8", errors="replace") as f:
            c = log_counts(f)
        print(json.dumps(c) if "--json" in argv else fmt_logs(c))
    elif argv and argv[0] == "throughput":
        args = argv[1:]
        rx = args[args.index("--receiver") + 1] if "--receiver" in args else None
        n = int(args[args.index("--per-burst") + 1]) if "--per-burst" in args else 5
        t = throughput(args[0], args[1], n, rx)
        print(json.dumps(t) if "--json" in args else fmt_throughput(t))
    elif argv and argv[0] == "dstats":
        try:
            text = read(argv[1])
        except OSError:
            text = ""
        print(fmt_dstats(delivery_stats(text)))
    elif argv and argv[0] == "stats-join":
        text = stats_join(sys.stdin, argv[1])
        if text is None:
            sys.exit(1)
        print(f"stats {text}")
    elif len(argv) == 4:
        burst(argv[0], argv[1], int(argv[2]), argv[3])
    else:
        print(__doc__)
        sys.exit(2)


if __name__ == "__main__":
    main(sys.argv[1:])
