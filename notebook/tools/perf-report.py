#!/usr/bin/env python3
"""
Sums up the notebook's timing log: where the time goes, what makes you wait, which
parts of the slow work are slow, dropped frames, and what led up to each "that was
slow" mark.

    perf-report.py --pull              fetch the newest log from the tablet (adb), then report
    perf-report.py --pull --all        fetch every kept session
    perf-report.py perf-*.log          report on logs already here
    perf-report.py --top 20 --chains 12 FILE

Logs are fetched into ./perf-logs/. Only the Python standard library is needed.
"""
import argparse
import os
import shlex
import subprocess
import sys
from collections import defaultdict

APP = "dev.voidfemme.notebook"


def pull(all_sessions):
    def sh(cmd):
        return subprocess.run(["adb", "exec-out", "run-as", APP, "sh", "-c", cmd],
                              capture_output=True, check=True).stdout
    names = sorted(n for n in sh("ls files/perf").decode().split() if n.endswith(".log"))
    if not names:
        sys.exit("No timing logs on the tablet yet (is 'Keep a timing log' on in Settings > App?)")
    os.makedirs("perf-logs", exist_ok=True)
    out = []
    for n in names if all_sessions else names[-1:]:
        path = os.path.join("perf-logs", n)
        with open(path, "wb") as f:
            f.write(sh("cat files/perf/" + n))
        out.append(path)
        print("fetched", path)
    return out


def parse(path):
    events = []
    with open(path, encoding="utf-8", errors="replace") as f:
        for raw in f:
            if raw.startswith("#") or not raw.strip():
                continue
            try:
                parts = shlex.split(raw)
            except ValueError:
                continue
            e = {}
            for p in parts:
                k, _, v = p.partition("=")
                e[k] = v
            for k, v in list(e.items()):
                if k == "t" or k.endswith("_ms") or k in ("ms", "n", "frames"):
                    try:
                        e[k] = float(v)
                    except ValueError:
                        pass
            events.append(e)
    return events


def pct(xs, q):
    if not xs:
        return 0.0
    xs = sorted(xs)
    i = min(len(xs) - 1, max(0, int(round(q * (len(xs) - 1)))))
    return xs[i]


def f(ms):
    if ms >= 10000:
        return f"{ms / 1000:.1f}s"
    if ms >= 100:
        return f"{ms:.0f}"
    return f"{ms:.1f}"


def table(rows, headers):
    widths = [max(len(str(h)), *(len(str(r[i])) for r in rows)) if rows else len(str(h)) for i, h in enumerate(headers)]
    line = "  ".join(str(h).ljust(w) if i == 0 else str(h).rjust(w) for i, (h, w) in enumerate(zip(headers, widths)))
    print(line)
    print("  ".join("-" * w for w in widths))
    for r in rows:
        print("  ".join(str(c).ljust(w) if i == 0 else str(c).rjust(w) for i, (c, w) in enumerate(zip(r, widths))))


def report(path, top, chains_n):
    ev = parse(path)
    print(f"\n=== {os.path.basename(path)}: {len(ev)} events over {f(1000 * (ev[-1]['t'] if ev else 0))} ===")
    inputs = {e["id"]: e for e in ev if e.get("ev") == "input"}
    spans = [e for e in ev if e.get("ev") in ("span", "burst")]
    for s in spans:
        s.setdefault("n", 1.0)

    # ---------------------------------------------------------------- where the time goes
    by = defaultdict(list)
    for s in spans:
        by[s.get("name", "?")].append(s)
    rows = []
    for name, ss in by.items():
        each = [s["ms"] / s["n"] for s in ss for _ in range(int(s["n"]))] if any(s["n"] > 1 for s in ss) else [s["ms"] for s in ss]
        total = sum(s["ms"] for s in ss)
        q = [s["queue_ms"] for s in ss if "queue_ms" in s]
        a = [s["apply_ms"] for s in ss if "apply_ms" in s]
        rows.append((name, ss[0].get("thread", ""), int(sum(s["n"] for s in ss)), f(total), f(sum(each) / len(each)),
                     f(pct(each, .5)), f(pct(each, .95)), f(max(s.get("max_ms", s["ms"]) for s in ss)),
                     f(sum(q) / len(q)) if q else "", f(sum(a) / len(a)) if a else "", total))
    rows.sort(key=lambda r: -r[-1])
    print("\nWHERE THE TIME GOES (ms; queue = waiting for the worker, apply = putting the result on screen)")
    table([r[:-1] for r in rows[:top]], ["span", "thread", "count", "total", "mean", "p50", "p95", "max", "queue", "apply"])

    # ---------------------------------------------------------------- inside the slow ones
    print("\nINSIDE THE SLOW ONES (named parts; % of that span's running time)")
    for name, *_ in rows[:min(top, 8)]:
        ss = by[name]
        run = sum(s["ms"] for s in ss) or 1.0
        parts = defaultdict(float)
        counts = defaultdict(float)
        for s in ss:
            for k, v in s.items():
                if k.endswith("_ms") and k not in ("queue_ms", "apply_ms", "latency_ms", "max_ms", "mean_ms", "over_ms", "dur_ms") and isinstance(v, float):
                    parts[k[:-3]] += v
            for k, v in s.items():
                if k.endswith("_n"):
                    try:
                        counts[k[:-2]] += float(v)
                    except ValueError:
                        pass
        if not parts:
            continue
        print(f"  {name}")
        for k, v in sorted(parts.items(), key=lambda kv: -kv[1])[:8]:
            c = f"  x{int(counts[k])}" if counts.get(k) else ""
            print(f"    {k:<22} {f(v):>8}  {100 * v / run:5.1f}%{c}")

    # ---------------------------------------------------------------- what makes you wait
    waits = defaultdict(list)       # input kind -> [(latency, input, last span)]
    per_input = defaultdict(list)
    for s in spans:
        c = s.get("cause")
        if c in inputs:
            per_input[c].append(s)
    for iid, ss in per_input.items():
        lat = [s for s in ss if "latency_ms" in s]
        if not lat:
            continue
        last = max(lat, key=lambda s: s["latency_ms"])
        waits[inputs[iid].get("what", "?")].append((last["latency_ms"], iid, last.get("name")))
    print("\nWHAT MAKES YOU WAIT (from an input until the last work it set off is on screen, ms)")
    rows = []
    for what, ws in waits.items():
        ls = [w[0] for w in ws]
        slowest = max(ws)
        names = defaultdict(int)
        for w in ws:
            names[w[2]] += 1
        usual = max(names.items(), key=lambda kv: kv[1])[0]
        rows.append((what, len(ws), f(pct(ls, .5)), f(pct(ls, .95)), f(slowest[0]), usual, slowest[0]))
    rows.sort(key=lambda r: -r[-1])
    table([r[:-1] for r in rows], ["input", "count", "p50", "p95", "worst", "usually last"])

    # ---------------------------------------------------------------- slowest chains
    print(f"\nSLOWEST {chains_n} CHAINS (input, then everything it set off; +t from the input)")
    worst = sorted(((max(s.get("latency_ms", 0) for s in ss), iid) for iid, ss in per_input.items()), reverse=True)[:chains_n]
    for lat, iid in worst:
        i = inputs[iid]
        extra = " ".join(f"{k}={v}" for k, v in i.items() if k not in ("t", "ev", "id", "what"))
        print(f"  {iid} {i.get('what')} {extra}   waited {f(lat)} ms")
        for s in sorted(per_input[iid], key=lambda s: s["t"]):
            run = s["ms"]
            bits = [f"run {f(run)}"]
            if "queue_ms" in s:
                bits.insert(0, f"queued {f(s['queue_ms'])}")
            if "apply_ms" in s:
                bits.append(f"apply {f(s['apply_ms'])}")
            if s["n"] > 1:
                bits.append(f"x{int(s['n'])}")
            results = " ".join(f"{k}={v}" for k, v in s.items()
                               if k not in ("t", "ev", "id", "name", "cause", "parent", "thread", "ms", "n") and not k.endswith("_ms") and not k.endswith("_n"))
            print(f"      +{f(1000 * (s['t'] - i['t'])):>7}  {s.get('name'):<20} {', '.join(bits)}  {results}")

    # ---------------------------------------------------------------- dropped frames
    jank = [e for e in ev if e.get("ev") == "jank"]
    print(f"\nDROPPED FRAMES: {len(jank)} stalls, {f(sum(j['ms'] for j in jank))} ms frozen in all")
    if jank:
        d = defaultdict(list)
        for j in jank:
            d[j.get("during", "?")].append(j["ms"])
        table(sorted(((k, len(v), f(sum(v)), f(max(v))) for k, v in d.items()), key=lambda r: -float(r[2].rstrip("s"))),
              ["while", "stalls", "total", "worst"])

    # ---------------------------------------------------------------- marks
    marks = [e for e in ev if e.get("ev") == "mark"]
    for m in marks:
        print(f"\nMARK at {m['t']:.1f}s ({m.get('note', '')}): the 5 s before it")
        for e in sorted(ev, key=lambda e: e["t"]):
            if m["t"] - 5 <= e["t"] < m["t"] and e.get("ev") != "mark":
                what = e.get("what") or e.get("name") or e.get("during") or ""
                ms = f" {f(e['ms'])} ms" if "ms" in e else ""
                lat = f" (waited {f(e['latency_ms'])})" if "latency_ms" in e else ""
                print(f"  -{m['t'] - e['t']:4.1f}s  {e.get('ev'):<6} {what}{ms}{lat}")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("files", nargs="*")
    ap.add_argument("--pull", action="store_true", help="fetch from the tablet over adb first")
    ap.add_argument("--all", action="store_true", help="with --pull: every kept session, not just the newest")
    ap.add_argument("--top", type=int, default=15)
    ap.add_argument("--chains", type=int, default=8)
    a = ap.parse_args()
    files = a.files + (pull(a.all) if a.pull else [])
    if not files:
        ap.print_help()
        return
    for p in files:
        report(p, a.top, a.chains)


if __name__ == "__main__":
    main()
