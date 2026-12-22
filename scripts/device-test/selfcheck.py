#!/usr/bin/env python3
"""Self-check of the device-test scripts without phones: `python3 scripts/device-test/selfcheck.py`.

1. `dt.sh stats a` against a fake adb whose logcat holds a ~10 KB stats text in DebugTools chunks
   (`stats[<id>:<k>/<n>] <part>`, 1000 chars each, as `statsLogLines`), interleaved with noise, an older request
   and an incomplete one: the output must be `stats <text>` of this request, whole.
2. `report.py phases` on that text: the recovery link's AdvertisementSeen comes EARLIER than the LinkDown
   (the address rotated), so discovery is 0; and a second timeline where it comes later.
   Links after the drop: a GattReady with no LinkReady is a hello or reopen timeout, never a connect attempt.
   Reopens by role and their spacing (REOPEN<2s), the recovery flags (SLOW>15s, OVER30s).
3. `report.py logs`: the forced-D6 verdict, write give-ups, link ends, connection priority; `dt.sh stuck a on|off`;
   `report.py dstats` (P3 delivery stats); `report.py throughput` on a synthetic pair of databases; the 30 + 2
   throughput texts; `scrub-check.py` on a planted sample and on report.py's own output; `dt.sh install --release`
   refusing without the signing variables.
4. `report.py delivered` on a synthetic database.
5. `wait-for.sh` holds and times out.
Exit 0 when every check passes.
"""
import json
import os
import sqlite3
import subprocess
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import report  # noqa: E402

CHUNK = 1000
failures = []


def check(name, ok, detail=""):
    print(f"{'PASS' if ok else 'FAIL'} {name}{': ' + detail if detail and not ok else ''}")
    if not ok:
        failures.append(name)


def chunks(id_, text):
    """The same lines as DebugTools.statsLogLines."""
    parts = [text[i:i + CHUNK] for i in range(0, len(text), CHUNK)] or [""]
    return [f"stats[{id_}:{k}/{len(parts)}] {p}" for k, p in enumerate(parts, 1)]


def stats_text(rotated):
    """AppGraph.diagnostics() shape: ~290 old link steps, then a Mark, the drop and the recovery, oldest first."""
    steps = ["AdvertisementSeen", "ConnectStarted", "GattReady", "LinkReady"]
    old = [f"{100000 + i * 600}:{steps[i % 4]}/{'Central' if i % 2 else 'Peripheral'}/L{i // 4}" for i in range(288)]
    t = 400000
    adv = t + 1200 if rotated else t + 2400
    tail = sorted([
        (t, "Mark"), (t + 1500, "LinkDown"), (t + 1500, "SessionDown"),
        (adv, "AdvertisementSeen/Central/L76"), (t + 2600, "ConnectStarted/Central/L76"),
        (t + 3100, "GattReady/Central/L76"), (t + 3300, "LinkReady/Central/L76"), (t + 3300, "LinkUp"),
        (t + 3600, "SessionUp"), (t + 3650, "Resend"),
    ], key=lambda e: e[0])
    timeline = ", ".join(old + [f"{a}:{p}" for a, p in tail])
    return ("mode=Running identity=Ready Diagnostics(mesh=MeshCounters(framesSent=1200, framesReceived=1180), "
            "sessions=SessionCounters(established=3), inbox=InboxCounters(acksResentOnLinkDrop=1), "
            f"linkUnexpectedEvents=0, deliveryUnexpectedEvents=0, openDeliveries=0, timeline=[{timeline}])")


def logcat_line(msg):
    return f"12-08 10:00:00.000  4242  4300 I DebugTools: {msg}"


def fake_adb(dir_, text):
    """An adb that records the stats id of `am start` and serves a logcat with that request's chunks."""
    state = os.path.join(dir_, "id")
    older = chunks("dt1", "mode=Running OLD " + "x" * 2500)
    incomplete = chunks("dt2", "y" * 3500)[:-1]
    with open(os.path.join(dir_, "text"), "w") as f:
        f.write(text)
    with open(os.path.join(dir_, "fixed"), "w") as f:
        f.write("\n".join(logcat_line(l) for l in older + incomplete) + "\n")
    script = f"""#!/usr/bin/env python3
import sys, re
sys.path.insert(0, {HERE!r})
args = sys.argv[1:]
if args[:2] == ["shell", "am"]:
    m = re.search(r"id=([A-Za-z0-9_-]+)", " ".join(args))
    open({state!r}, "w").write(m.group(1) if m else "-")
elif args[:2] == ["logcat", "-d"]:
    print(open({os.path.join(dir_, "fixed")!r}).read(), end="")
    import selfcheck
    id_ = open({state!r}).read()
    for i, line in enumerate(selfcheck.chunks(id_, open({os.path.join(dir_, "text")!r}).read())):
        print(selfcheck.logcat_line(line))
        if i % 3 == 0:
            print(selfcheck.logcat_line("burst committed: 100"))
"""
    path = os.path.join(dir_, "adb")
    with open(path, "w") as f:
        f.write(script)
    os.chmod(path, 0o755)
    return path


def main():
    text = stats_text(rotated=True)
    check("synthetic stats are about 10 KB", 9000 < len(text) < 12000, str(len(text)))
    check("one logcat line would be cut at 4 KB", len(f"stats {text}".encode()) > 4068)

    with tempfile.TemporaryDirectory() as d:
        adb = fake_adb(d, text)
        env = dict(os.environ, ADB=adb, STATS_TIMEOUT="5")
        r = subprocess.run([os.path.join(HERE, "dt.sh"), "stats", "a"], env=env, capture_output=True, text=True)
        check("dt.sh stats a exits 0", r.returncode == 0, r.stderr)
        out = r.stdout.strip()
        check("dt.sh stats a prints the whole text of its own request", out == f"stats {text}",
              f"got {len(out)} chars, head {out[:60]!r}")
        stats_file = os.path.join(d, "stats-a.txt")
        with open(stats_file, "w") as f:
            f.write(r.stdout)

        r = subprocess.run([sys.executable, os.path.join(HERE, "report.py"), "phases", stats_file],
                           capture_output=True, text=True)
        check("report.py phases runs on the joined text", r.returncode == 0, r.stderr)
        print("    " + r.stdout.strip().replace("\n", "\n    "))

    # Missing chunk: no output, exit 1 (dt.sh keeps waiting, then times out).
    lines = chunks("z", text)
    check("stats-join waits for a missing chunk", report.stats_join(lines[:2] + lines[3:], "z") is None)
    check("stats-join takes chunks in any order", report.stats_join(list(reversed(lines)), "z") == text)

    p = report.phases(report.timeline(text))
    check("rotated: start is the Mark", p["from"] == "Mark" and p["LinkDown"] == 1500, str(p))
    check("rotated: AdvertisementSeen before LinkDown", p["AdvertisementSeen"] == 1200 and p["seenBeforeDown"])
    check("rotated: discovery counts as 0", p["discovery"] == 0, str(p["discovery"]))
    check("rotated: link L76 and its steps", p["link"] == "L76" and p["ConnectStarted"] == 2600
          and p["GattReady"] == 3100 and p["LinkReady"] == 3300 and p["connect"] == 500 and p["hello"] == 200, str(p))
    check("rotated: Link, Session, Resend", (p["Link"], p["Session"], p["Resend"]) == (3300, 3600, 3650), str(p))
    check("rotated: one handshake, no SessionDown after LinkReady",
          p["handshakes"] == 1 and p["sessionDownAfterReady"] == 0, str(p))
    twice = text.replace("])", ", 403400:SessionDown, 408000:SessionUp])")
    t2 = report.phases(report.timeline(twice))
    check("second handshake after a SessionDown is counted", t2["handshakes"] == 2 and t2["sessionDownAfterReady"] == 1
          and t2["Session"] == 3600, str(t2))

    q = report.phases(report.timeline(stats_text(rotated=False)))
    check("not rotated: discovery from LinkDown", q["discovery"] == 900 and not q["seenBeforeDown"], str(q))
    q = report.phases(report.timeline(stats_text(rotated=False)), "linkdown")
    check("--from linkdown: offsets from the LinkDown", q["from"] == "LinkDown" and q["Link"] == 1800, str(q))

    old = report.phases(report.timeline("Diagnostics(timeline=[10:Mark, 20:LinkDown, 30:LinkUp, 40:SessionUp, 45:Resend])"))
    check("old format without link steps still parses", (old["Link"], old["Session"], old["Resend"]) == (20, 30, 35)
          and "link" not in old, str(old))

    # ADR-031: a GattReady with no LinkReady is a timed-out hello (with a ConnectStarted) or a timed-out reopen
    # (without one), never a connect attempt. L77: reopen timed out; L78: central hello timed out; L79: reopen up.
    outcomes = text.replace("])", ", 403400:Mark, 403500:LinkDown, 404000:GattReady/Peripheral/L77, "
                                  "409000:ConnectStarted/Central/L78, 409400:GattReady/Central/L78, "
                                  "415000:GattReady/Central/L79, 415200:LinkReady/Central/L79])")
    o = report.phases(report.timeline(outcomes))
    check("reopen timeout is not a connect attempt", (o["connects"], o["helloTimeouts"], o["reopenTimeouts"]) == (1, 1, 1)
          and o["link"] == "L79" and o["connect"] is None and o["hello"] == 200, str(o))
    check("the earlier recovery has no timeouts", (p["connects"], p["helloTimeouts"], p["reopenTimeouts"]) == (1, 0, 0), str(p))
    check("outcomes are printed without a recovery link",
          "reopen timeouts 1" in report.fmt(report.phases(report.timeline(
              "Diagnostics(timeline=[10:Mark, 20:LinkDown, 30:GattReady/Peripheral/L1])"))))


    # Pixel log lines: forced D6 verdict, write give-ups, connection priority.
    lm = lambda m: f"12-09 10:00:00.000  4242  4300 W LinkManager: {m}"
    br = lambda m, p="W": f"12-09 10:00:00.000  4242  4300 {p} BleRadio: {m}"
    on = lm("debug: stuck reopen on")
    f1 = lm("debug: stuck reopen forced, the neighbor's LINK_HELLO is ignored (1 since armed)")
    f2 = lm("debug: stuck reopen forced, the neighbor's LINK_HELLO is ignored (2 since armed)")
    idle_line = lm("debug: stuck reopen armed, but no mesh frame came first: this LINK_HELLO is taken, nothing forced")

    # Review R6 finding 1: the exact sequence of the fake forced-D6 test (recovered in 6.45 s) must count.
    fake = report.log_counts([on, f1, idle_line])
    check("logs: the fake test's forced D6 sequence counts", fake["forcedD6Counts"]
          and (fake["stuckForced"], fake["stuckIdleBeforeForced"], fake["stuckIdleAfterForced"]) == (1, 0, 1)
          and "COUNTS (" in report.fmt_logs(fake), report.fmt_logs(fake))
    # The radio engineer stops the idle line after a loss: the same run without it counts too.
    quiet = report.log_counts([on, f1, f2])
    check("logs: forced D6 without the later idle line counts", quiet["forcedD6Counts"] and quiet["stuckForced"] == 2,
          str(quiet))
    early = report.log_counts([on, idle_line, f1])
    check("logs: an idle arming before any forced loss voids the run", not early["forcedD6Counts"]
          and "DOES NOT COUNT (a HELLO passed an idle arming" in report.fmt_logs(early), report.fmt_logs(early))
    rearmed = report.log_counts([on, f1, lm("debug: stuck reopen off"), on, idle_line])
    check("logs: a new arming starts over (idle before its first loss voids)", not rearmed["forcedD6Counts"]
          and rearmed["stuckIdleBeforeForced"] == 1, str(rearmed))
    none = report.log_counts([on])
    check("logs: armed with nothing lost is not a forced run", not none["forcedD6Counts"]
          and "not a forced D6 run" in report.fmt_logs(none), report.fmt_logs(none))

    mac = "42:2C:2E:34:23:6A"
    lines = [br("write failed, hanging up: backpressured"), br("write not ready after 8000 ms, link given up"),
             br("notify busy for 10500 ms, hung up"), br("notify threw, hung up: IllegalStateException"),
             br(f"priority request HIGH peer={mac} call=ok", "I"), br("priority request HIGH call=ok", "I"),
             br("priority request BALANCED call=ok", "I"),
             br(f"priority request BALANCED peer={mac} call=threw error=IllegalStateException"),
             br("connection priority High refused: SecurityException")]  # the old line: no longer counted
    c = report.log_counts(lines)
    check("logs: give-ups", (c["writeFailedHangUp"], c["writeNotReady"], c["notifyThrew"]) == (1, 1, 1)
          and c["notifyBusy"] == {"10500": 1}, str(c))
    check("logs: priority by level and call, with and without peer",
          c["priorityRequests"] == {"HIGH call=ok": 2, "BALANCED call=ok": 1, "BALANCED call=threw": 1}
          and c["priorityErrors"] == {"IllegalStateException": 1}, str(c))
    text = report.fmt_logs(c) + json.dumps(c)
    check("logs: the peer address is never printed or kept", mac not in text and "peer" not in text, text)
    check("logs: call=ok is labelled as not applied", "not that Android applied it" in report.fmt_logs(c))
    ends = report.log_counts([lm("close link: Duplicate"), lm("close link: Silent"),
                              f"12-10 10:00:00.000  4242  4300 D LinkManager: disconnect (link state machine)"])
    check("logs: link ends by the link layer", (ends["closeLink"], ends["disconnectByLink"]) == (2, 1)
          and "close link: 2; disconnect (link state machine): 1" in report.fmt_logs(ends), report.fmt_logs(ends))

    # Reopens and their spacing; the recovery flags (plan §3, Ruslan's change 2).
    check("reopens by role, spacing per role (none across roles)", (o["reopensCentral"], o["reopensPeripheral"],
          o["reopenGapsCentralMs"], o["reopenGapsPeripheralMs"], o["reopenGapsUnder2s"]) == (1, 1, [], [], 0)
          and "spacing none" in report.fmt(o), report.fmt(o))
    fresh = report.phases(report.timeline("Diagnostics(timeline=[10:Mark, 20:LinkDown, 1000:GattReady/Peripheral/L5, "
                                          "2500:GattReady/Peripheral/L6, 2700:LinkReady/Peripheral/L6, 2900:SessionUp])"))
    check("peripheral fresh sessions 1.5 s apart are not REOPEN<2s (review finding 2)",
          fresh["reopenGapsPeripheralMs"] == [1500] and fresh["reopenGapsUnder2s"] == 0
          and "REOPEN<2s" not in report.fmt(fresh), report.fmt(fresh))
    close = report.phases(report.timeline("Diagnostics(timeline=[10:Mark, 20:LinkDown, 1000:GattReady/Central/L5, "
                                          "2500:GattReady/Central/L6, 2700:LinkReady/Central/L6, 2900:SessionUp])"))
    check("central reopens under 2 s apart are flagged", close["reopenGapsCentralMs"] == [1500] and close["reopenGapsUnder2s"] == 1
          and "REOPEN<2s x1" in report.fmt(close), report.fmt(close))
    check("recovery flags", [report.recovery_flag(v) for v in (2900, 15000, 15001, 29999, 30000, None)]
          == ["", "", "SLOW>15s", "SLOW>15s", "OVER30s", "NO-SESSION"])
    slow = report.phases(report.timeline("Diagnostics(timeline=[10:Mark, 20:LinkDown, 16010:SessionUp])"))
    check("a slow recovery is flagged in the phases line", "Session +16.0 s SLOW>15s" in report.fmt(slow), report.fmt(slow))
    # Review finding 4: K and B are judged from the Pixel's LinkDown. Mark at 0, LinkDown at 5 s, SessionUp at 21 s:
    # from the Mark 21 s (SLOW), from the LinkDown 16 s (also SLOW); LinkDown at 7 s gives 14 s (fast).
    kb = "Diagnostics(timeline=[0:Mark, 7000:LinkDown, 21000:SessionUp])"
    flags = [subprocess.run([sys.executable, os.path.join(HERE, "report.py"), "phases", "-", "--from", f, "--flag"],
                            input=kb, capture_output=True, text=True).stdout.strip() for f in ("mark", "linkdown")]
    check("phases --flag follows the start point", flags == ["SLOW>15s", "ok"], str(flags))
    run_sh = open(os.path.join(HERE, "run.sh"), encoding="utf-8").read()
    check("run.sh: K and B flag from the LinkDown, the rest from the Mark, named in the summary",
          "case \"$SCN\" in K|B) FROM=linkdown ;; *) FROM=mark ;; esac" in run_sh
          and "--from \"$FROM\" --flag" in run_sh and "recovery from its $FROM" in run_sh)

    # Delivery stats for every debug row (Ruslan's change 3), in the order the stats print them.
    ds = report.delivery_stats("Diagnostics(hopAckTimeouts=3, noHopAckTimeoutsOpen=0, noHopAckTimeoutsMax=2, "
                               "noHopAckLinksEnded=1, hopAckTimeoutsInARowOpen=0, hopAckTimeoutsInARowMax=4, "
                               "hopAckLatencyMaxMs=5300, hopAckLatencyUnder1s=90, hopAckLatency1to5s=8, "
                               "hopAckLatency5to10s=2, hopAckLatencyOver10s=0, hopAckLatencyUnmeasured=0, openDeliveries=0)")
    check("delivery stats: the P3 fields only, in order", list(ds) == [
        "noHopAckTimeoutsOpen", "noHopAckTimeoutsMax", "noHopAckLinksEnded", "hopAckTimeoutsInARowOpen",
        "hopAckTimeoutsInARowMax", "hopAckLatencyMaxMs", "hopAckLatencyUnder1s", "hopAckLatency1to5s",
        "hopAckLatency5to10s", "hopAckLatencyOver10s", "hopAckLatencyUnmeasured"] and ds["hopAckLatencyMaxMs"] == 5300, str(ds))
    check("delivery stats: absent says so", "no delivery stats" in report.fmt_dstats(report.delivery_stats("mode=Running")))

    # Throughput on a synthetic database: TPa1 complete, TPa2 with one text not delivered, TPa3 complete.
    with tempfile.TemporaryDirectory() as d:
        snd, rcv = os.path.join(d, "a.db"), os.path.join(d, "i.db")
        schema = "CREATE TABLE private_message (body TEXT, status TEXT, sender BLOB, sent_at INT, delivered_at INT, received_at INT)"
        body = lambda tag: (tag + " " + "x" * 4096)[:4096]
        s, r = sqlite3.connect(snd), sqlite3.connect(rcv)
        s.execute(schema)
        r.execute(schema)
        rows = []
        for b, t0 in ((1, 1_000), (2, 60_000), (3, 120_000)):
            for k in range(1, 6):
                sent = t0 + (k - 1) * 100                      # spread 400 ms
                acked = t0 + 2_000 + (k - 1) * 50              # last delivered 2 200 ms after the first send
                if b == 3:
                    acked = t0 + 4_000 + (k - 1) * 50
                undelivered = b == 2 and k == 5
                rows.append((body(f"TPa{b}-{k}"), "SENT" if undelivered else "DELIVERED", sent,
                             None if undelivered else acked))
        s.executemany("INSERT INTO private_message VALUES (?, ?, NULL, ?, ?, NULL)", rows)
        s.execute("INSERT INTO private_message VALUES (?, 'DELIVERED', NULL, 1, 2, NULL)", (body("R1 1/100"),))  # not a TP text
        got = [body(f"TPa{b}-{k}") for b in (1, 2, 3) for k in range(1, 6) if (b, k) != (2, 5)] + [body("TPa1-3")]
        r.executemany("INSERT INTO private_message VALUES (?, 'RECEIVED', x'01', NULL, NULL, 5)", [(g,) for g in got])
        s.commit()
        r.commit()
        s.close()
        r.close()
        t = report.throughput(snd, "TPa", 5, rcv)
        b1, b2, b3 = t["bursts"]
        check("throughput: burst kB/s = 5 x 4096 / (last delivered - first sent)",
              (b1["bytes"], b1["spanMs"], b1["kBps"], b1["spreadMs"]) == (20480, 2200, 9.31, 400), str(b1))
        check("throughput: a burst with an undelivered text has no rate", b2["delivered"] == 4 and b2["kBps"] is None
              and b2["lost"] == 1 and b2["duplicated"] == 0, str(b2))
        check("throughput: receiver duplicates per burst", b1["duplicated"] == 1 and b1["lost"] == 0 and b3["lost"] == 0, str(b1))
        acks = sorted(b1["sendToAckMs"] + b2["sendToAckMs"] + b3["sendToAckMs"])
        check("throughput: an undelivered message voids the p95 (review finding 3)", (t["messages"], t["delivered"],
              t["p95SendToAckMs"]) == (15, 14, None) and "p95 over 15 messages: n/a (14 of 15 delivered)"
              in report.fmt_throughput(t), report.fmt_throughput(t))
        check("throughput: the receiver's dedup is explained", "dup is expected 0" in report.fmt_throughput(t))
        out = subprocess.run([sys.executable, os.path.join(HERE, "report.py"), "throughput", snd, "TPa", "--receiver", rcv],
                             capture_output=True, text=True)
        check("throughput: the command runs", out.returncode == 0 and "TPa1: sent 5, delivered 5, 20480 B, 9.31 kB/s"
              in out.stdout, out.stdout + out.stderr)
        print("    " + out.stdout.strip().replace("\n", "\n    "))
        s = sqlite3.connect(snd)
        s.execute("UPDATE private_message SET status = 'DELIVERED', delivered_at = 62200 WHERE body LIKE 'TPa2-5 %'")
        s.commit()
        s.close()
        full = report.throughput(snd, "TPa", 5)
        acks = sorted(a for b in full["bursts"] for a in b["sendToAckMs"])
        check("throughput: p95 is the nearest rank over all 15 messages", len(acks) == 15
              and full["p95SendToAckMs"] == acks[14] == 4000 and report.p95(list(range(1, 21))) == 19
              and "dup is expected" not in report.fmt_throughput(full), f"{full['p95SendToAckMs']} {acks}")

    # The throughput texts: 30 + 2, each exactly as the chat takes it.
    import importlib.util
    spec = importlib.util.spec_from_file_location("tt", os.path.join(HERE, "throughput-texts.py"))
    tt = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(tt)
    with tempfile.TemporaryDirectory() as d:
        files = tt.write_all(d)
        texts = {os.path.basename(f)[:-4]: open(f, "rb").read() for f in files}
        burst_tags = [k for k in texts if k not in ("TPa0", "TPover")]
        check("throughput texts: 30 burst texts, TPa1-1..TPa3-5 and TPi1-1..TPi3-5", len(burst_tags) == 30
              and {"TPa1-1", "TPa3-5", "TPi1-1", "TPi3-5"} <= set(burst_tags))
        check("throughput texts: each exactly 4 096 bytes, ASCII, trimmed, tag first",
              all(len(v) == 4096 and v.isascii() and v == v.strip() and v.decode().split(" ", 1)[0] == k
                  and b"\n" not in v and b"  " not in v for k, v in texts.items() if k != "TPover"))
        check("throughput texts: the refusal case is 4 097 bytes", len(texts["TPover"]) == 4097)

    # scrub-check on a planted sample: every kind found, nothing echoed in full, clean text passes.
    spec = importlib.util.spec_from_file_location("sc", os.path.join(HERE, "scrub-check.py"))
    sc = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(sc)
    planted = "\n".join([
        "| D1 | Pixel | 3 m | ok |",                                          # clean
        "BluetoothGattServer: onConnectionState() - device=4A:1B:2C:3D:4E:5F connected",   # mac
        "adapter 00-1A-2B-3C-4D-5E",                                          # mac with dashes
        "session 1f0e2d3c-4b5a-6978-8796-a5b4c3d2e1f0",                       # uuid
        "service 9c3e1a70-4b2f-4f6e-9d1a-3b7e5c2a0001 (our GATT profile: allowed)",
        "devicectl --device 00008140-001A2B3C0E12801E",                       # udid
        "BleRadio: priority request HIGH peer=4A:1B:2C:3D:4E:5F call=ok",     # peer (and mac)
        "Alex's iPhone and Pixel 6a and iPhone 16 Pro",                       # name (model names fine)
        "build 4989366, commit 4989366f0e2d3c4b5a69788796a5b4c3d2e1f00a",      # hashes are fine
        "serial PLANTEDSERIAL42 in a log",                                    # env
        # Review 2026-12-10, finding 1: the four probe lines, one hit each.
        "BluetoothGattServer: device:42:2C:2E:34:23:6A connected",            # mac right after ':'
        "link id=uuid-8F1C2A3B-1234-4ABC-9DEF-0123456789AB",                  # uuid right after '-'
        "ruslan's iPhone joined",                                             # name, lowercase
        "onClientConnectionState device=XX:XX:XX:XX:23:6A",                   # partly masked MAC
        "masked XX:XX:XX:XX:XX:XX at 12-10 10:00:00.000, 7 octets 0A:1B:2C:3D:4E:5F:60",  # clean, then a long run
    ])
    hits = sc.scan(planted, extra=["PLANTEDSERIAL42"])
    kinds = [(n, k) for n, k, _ in hits]
    check("scrub: each planted identifier is found, and nothing else", kinds == [
        (2, "mac"), (3, "mac"), (4, "uuid"), (6, "udid"), (7, "mac"), (7, "peer"), (8, "name"), (10, "env"),
        (11, "mac"), (12, "uuid"), (13, "name"), (14, "maskedmac"), (15, "mac")], str(kinds))
    probe = {11: "42:2C:2E:34:23:6A", 12: "8F1C2A3B-1234-4ABC-9DEF-0123456789AB", 13: "ruslan's iPhone",
             14: "XX:XX:XX:XX:23:6A"}
    check("scrub: each probe line gives exactly its identifier", all(
        [m for n, _, m in hits if n == line] == [want] for line, want in probe.items()), str(hits[-5:]))
    with tempfile.TemporaryDirectory() as d:
        sample = os.path.join(d, "planted.md")
        with open(sample, "w") as f:
            f.write(planted)
        r = subprocess.run([sys.executable, os.path.join(HERE, "scrub-check.py"), sample], capture_output=True, text=True,
                           env=dict(os.environ, SCRUB_EXTRA="PLANTEDSERIAL42", IOS_UDID="", ANDROID_SERIAL=""))
        check("scrub: exit 1 and 13 hits on the planted sample", r.returncode == 1 and len(r.stdout.splitlines()) == 13,
              r.stdout + r.stderr)
        leaked = [s for s in ("4A:1B:2C:3D:4E:5F", "42:2C:2E:34:23:6A", "8F1C2A3B-1234", "ruslan's iPhone", "XX:XX:XX:XX:23:6A", "00008140-001A2B3C0E12801E", "1f0e2d3c-4b5a", "PLANTEDSERIAL42",
                              "Alex's iPhone") if s in r.stdout]
        check("scrub: the report masks every match", not leaked, str(leaked))
        print("    " + r.stdout.strip().replace("\n", "\n    "))
        clean = os.path.join(d, "clean.md")
        with open(clean, "w") as f:
            f.write(report.fmt_logs(c) + "\n" + report.fmt(o) + "\n" + report.fmt_throughput(t) + "\n")
        r = subprocess.run([sys.executable, os.path.join(HERE, "scrub-check.py"), clean], capture_output=True, text=True,
                           env=dict(os.environ, SCRUB_EXTRA="", IOS_UDID="", ANDROID_SERIAL=""))
        check("scrub: report.py output (logs, phases, throughput) is clean", r.returncode == 0, r.stdout)

    # dt.sh install --release refuses before any build when a signing variable is missing.
    env = {k: v for k, v in os.environ.items() if not k.startswith("KEY")}
    r = subprocess.run([os.path.join(HERE, "dt.sh"), "install", "a", "--release"], env=env, capture_output=True, text=True)
    check("install --release: refused without the signing variables", r.returncode == 2
          and "KEYSTORE_PATH KEYSTORE_PASSWORD KEY_ALIAS KEY_PASSWORD" in r.stderr, r.stderr)
    env.update(KEYSTORE_PATH="/nonexistent/x.keystore", KEYSTORE_PASSWORD="p", KEY_ALIAS="a", KEY_PASSWORD="p")
    r = subprocess.run([os.path.join(HERE, "dt.sh"), "install", "a", "--release"], env=env, capture_output=True, text=True)
    check("install --release: refused when the keystore is not a file, values not printed", r.returncode == 2
          and "not a file" in r.stderr and "/nonexistent" not in r.stderr, r.stderr)

    # r7watch.py: Ruslan's R7 watch rules (V-RUN2), on planted run directories.
    import importlib.util as _ilu
    spec = _ilu.spec_from_file_location("r7", os.path.join(HERE, "r7watch.py"))
    r7 = _ilu.module_from_spec(spec)
    spec.loader.exec_module(r7)
    mac = "4A:1B:2C:3D:4E:5F"
    gs = lambda t, up, pid=100: (f"12-10 10:00:{t}  {pid}  101 D BluetoothGattServer: onConnectionState(): status=0, "
                                 f"connected={'true' if up else 'false'}, device={mac}")
    lm7 = lambda t, tag, msg: f"12-10 10:00:{t}  4242  4300 {'W' if tag == 'BleRadio' else 'D'} {tag}: {msg}"

    def r7run(timeline, logcat, events="+0.0 s 10:00:00 drop a\n"):
        d = tempfile.mkdtemp()
        with open(os.path.join(d, "stats-a.txt"), "w") as f:
            f.write(f"stats Diagnostics(timeline=[{timeline}])\n")
        with open(os.path.join(d, "logcat-a.txt"), "w") as f:
            f.write("\n".join(logcat) + "\n")
        with open(os.path.join(d, "events.txt"), "w") as f:
            f.write(events)
        r = r7.watch(d)
        return r, r7.fmt(r)

    clean_tl = ("0:Mark, 30:LinkDown, 2000:GattReady/Peripheral/L4, 2100:LinkReady/Peripheral/L4, "
                "2200:LinkUp, 2600:SessionUp")
    r, out = r7run(clean_tl, [gs("01.000", True), gs("09.000", False)])
    check("r7: a clean hang-up has no flags, next Ready from the hang-up",
          r["readyAfterHangUpMs"] == 2100 and r["hangUps"] == 1 and "flags: none" in out, out)
    r, out = r7run("0:Mark, 30:LinkDown, 40:GattReady/Peripheral/L4, 90:LinkDown, 2000:GattReady/Peripheral/L5, "
                   "2100:LinkReady/Peripheral/L5", [gs("01.000", True), gs("01.060", False)])
    check("r7: a short link (Timeline and GATT server) is flagged",
          [s["link"] for s in r["shortLinks"]] == ["L4"] and r["shortGatt"] == 1 and "SHORT-LINK" in out, out)
    r, out = r7run("0:Mark, 30:LinkDown, 30:GattReady/Central/L4, 2100:LinkReady/Central/L4",
                   [lm7("01.000", "LinkManager", "close link: Reopened")])
    check("r7: a reopen in the same ms is not a short link", r["shortLinks"] == [] and "SHORT-LINK" not in out, out)
    r, out = r7run(clean_tl, [lm7(f"0{k}.000", "BleRadio", "hang-up not confirmed: AndroidGattHeld") for k in (1, 2, 3)])
    check("r7: more than 2 not-confirmed lines per hang-up", "NOT-CONFIRMED>2/hang-up" in out
          and "NOT-CONFIRMED+STALL" not in out, out)
    r, out = r7run(clean_tl, [lm7("01.000", "BleRadio", "hang-up not confirmed: AndroidGattHeld"),
                              lm7("02.000", "BleRadio", "write not ready after 8000 ms, link given up")])
    check("r7: a not-confirmed line with a stall", "NOT-CONFIRMED+STALL" in out
          and "NOT-CONFIRMED>2/hang-up" not in out, out)
    r, out = r7run(clean_tl[:-len(", 2200:LinkUp, 2600:SessionUp")] + ", 5200:LinkDown, 7000:LinkReady/Peripheral/L4", [])
    check("r7: a LinkDown about 5 s after the hang-up is DROP~5s", r["downs4to7s"] == [5200] and "DROP~5s" in out, out)
    # V3K8: the radio's own hang-ups (a stuck lane) log only the system's cancelConnection(); the lane is a stall.
    cc = lambda t: f"12-10 10:00:{t}  4242  4301 D BluetoothGattServer: cancelConnection(): device={mac}"
    r, out = r7run(clean_tl, [lm7("01.000", "BleRadio", "notification lane stuck"), cc("01.001"), cc("01.002"),
                              lm7("06.000", "BleRadio", "hang-up not confirmed: PeripheralDisconnectTimeoutException"),
                              lm7("06.000", "BleRadio", "hang-up not confirmed: PeripheralDisconnectTimeoutException")],
                   events="")
    check("r7: radio hang-ups counted from cancelConnection, a stuck lane is a stall",
          (r["hangUps"], r["stalls"]) == (2, 1) and "NOT-CONFIRMED+STALL" in out
          and "NOT-CONFIRMED>2/hang-up" not in out and mac not in out, out)
    r, out = r7run(clean_tl, [gs("01.000", True), gs("01.050", False),
                              lm7("01.000", "BleRadio", f"hang-up not confirmed: X peer={mac}")])
    check("r7: no address in the output", mac not in out and mac not in json.dumps(r) and "XX:" not in out
          and sc.scan(out + json.dumps(r), extra=[]) == [], out)

    with tempfile.TemporaryDirectory() as d:
        calls = os.path.join(d, "calls")
        adb = os.path.join(d, "adb")
        with open(adb, "w") as f:
            f.write(f'#!/bin/sh\necho "$@" >> {calls!r}\n')
        os.chmod(adb, 0o755)
        env = dict(os.environ, ADB=adb)
        r1 = subprocess.run([os.path.join(HERE, "dt.sh"), "stuck", "a", "on"], env=env, capture_output=True, text=True)
        r0 = subprocess.run([os.path.join(HERE, "dt.sh"), "stuck", "a", "off"], env=env, capture_output=True, text=True)
        rx = subprocess.run([os.path.join(HERE, "dt.sh"), "stuck", "a", "maybe"], env=env, capture_output=True, text=True)
        sent = open(calls).read() if os.path.exists(calls) else ""
        check("dt.sh stuck a on/off sends the deep links", r1.returncode == 0 and r0.returncode == 0
              and "'bitmessage://debug/stuck?on=1'" in sent and "'bitmessage://debug/stuck?on=0'" in sent, sent)
        check("dt.sh stuck refuses anything but on/off", rx.returncode == 2 and sent.count("stuck") == 2, sent)

    with tempfile.TemporaryDirectory() as d:
        db = os.path.join(d, "app.db")
        c = sqlite3.connect(db)
        c.execute("CREATE TABLE private_message (body TEXT, status TEXT, sender BLOB, sent_at INT, delivered_at INT, received_at INT)")
        c.executemany("INSERT INTO private_message VALUES (?, ?, NULL, 0, 1, NULL)",
                      [(f"T {i}/3", "DELIVERED" if i < 3 else "SENT") for i in range(1, 4)])
        c.commit()
        check("delivered: 2 of 3 is not done", not report.delivered(db, "T", 3))
        c.execute("UPDATE private_message SET status = 'DELIVERED'")
        c.commit()
        check("delivered: 3 of 3 is done", report.delivered(db, "T", 3))
        c.close()

    w = os.path.join(HERE, "wait-for.sh")
    r = subprocess.run([w, "-t", "5", "-i", "1", "--", "true"], capture_output=True, text=True)
    check("wait-for holds at once", r.returncode == 0)
    r = subprocess.run([w, "-t", "2", "-i", "1", "--", "false"], capture_output=True, text=True)
    check("wait-for times out with exit 1", r.returncode == 1 and "timeout" in r.stderr)

    print(f"{len(failures)} failed" if failures else "all checks passed")
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    main()
