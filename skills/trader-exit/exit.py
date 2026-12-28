#!/usr/bin/env python3
"""Exit Planner for trader-exit: computes stop-loss, R-multiple target, risk per share,
and mandatory flat-by time before entering or sizing a trade. Standard library only.

    python3 exit.py plan --from trader/entry.json --stop-rule or-mid --target-r 1.5 --write
    python3 exit.py plan --symbol RELIANCE.NS --entry 1320.50 --stop-rule pct:1.5 --target-r 2 --flat-by 15:10 --write
    python3 exit.py plan --symbol TSLA --entry 364.20 --stop-rule price:358.32 --target-r 1 --write
"""

import argparse
import datetime
import json
import math
import os
import re
import sys

HHMM = re.compile(r"^\s*([01]?\d|2[0-3]):([0-5]\d)\s*$")
MIN_RISK_PCT = 0.0005  # 0.05% of entry price


class ExitError(Exception):
    pass


def _hhmm(text):
    m = HHMM.match(str(text or ""))
    if not m:
        return None
    return datetime.time(int(m.group(1)), int(m.group(2)))


def _f(x):
    if isinstance(x, bool):
        return None
    try:
        v = float(x)
        return v if math.isfinite(v) else None
    except (TypeError, ValueError):
        return None


def _floor2(x):
    """Round down to the nearest cent/paisa (away from entry for long stops)."""
    return math.floor(x * 100.0 + 1e-9) / 100.0


def _read_json(path, required=True):
    if not path or not os.path.exists(path):
        if required:
            raise ExitError("no file at %s" % path)
        return None
    try:
        with open(path, encoding="utf-8") as fh:
            return json.load(fh)
    except ValueError as e:
        raise ExitError("%s is not valid JSON: %s" % (path, e))


def _write_json(path, doc):
    d = os.path.dirname(path)
    if d:
        os.makedirs(d, exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(doc, fh, indent=2)
        fh.write("\n")
    os.replace(tmp, path)


def compute_stop(entry, rule, opening_range=None):
    """Return (stop_price, stop_label) for a long trade."""
    rule = (rule or "or-mid").strip().lower()
    if rule == "or-mid":
        if not opening_range or _f(opening_range.get("high")) is None or _f(opening_range.get("low")) is None:
            raise ExitError("--stop-rule or-mid requires opening_range high and low (from trader/entry.json)")
        mid = (float(opening_range["high"]) + float(opening_range["low"])) / 2.0
        return _floor2(mid), "opening-range midpoint"
    if rule == "or-low":
        if not opening_range or _f(opening_range.get("low")) is None:
            raise ExitError("--stop-rule or-low requires opening_range low (from trader/entry.json)")
        return _floor2(float(opening_range["low"])), "opening-range low"
    if rule.startswith("pct:"):
        pct = _f(rule.split(":", 1)[1])
        if pct is None or pct <= 0 or pct >= 100:
            raise ExitError("pct:X stop rule needs 0 < X < 100, got %r" % rule)
        return _floor2(entry * (1.0 - pct / 100.0)), "%.2f%% below entry" % pct
    if rule.startswith("price:"):
        px = _f(rule.split(":", 1)[1])
        if px is None or px <= 0:
            raise ExitError("price:X stop rule needs a positive price, got %r" % rule)
        return round(px, 2), "explicit stop price"
    raise ExitError("unknown --stop-rule %r (use or-mid, or-low, pct:X, or price:X)" % rule)


def build_plan(symbol, entry, stop_rule="or-mid", target_r=1.5, target_price=None,
               flat_by=None, opening_range=None, date=None, entry_time=None, market=None):
    sym = (symbol or "").strip().upper()
    if not sym:
        raise ExitError("a symbol is required")
    entry_f = _f(entry)
    if entry_f is None or entry_f <= 0:
        raise ExitError("entry price must be a positive finite number")

    is_nse = (market == "nse") or sym.endswith((".NS", ".BO"))
    flat = flat_by or ("15:10" if is_nse else "15:55")
    flat_t = _hhmm(flat)
    if flat_t is None:
        raise ExitError("--flat-by wants HH:MM like 15:55 or 15:10, got %r" % flat)

    if entry_time:
        et = _hhmm(entry_time)
        if et is not None and et >= flat_t:
            raise ExitError("entry time %s is at or after flat_by %s: refuse late intraday entry" % (entry_time, flat))

    stop, stop_label = compute_stop(entry_f, stop_rule, opening_range)
    if stop >= entry_f:
        raise ExitError("stop %.2f must be strictly below entry %.2f for a long trade" % (stop, entry_f))

    risk_per_share = round(entry_f - stop, 4)
    if risk_per_share < entry_f * MIN_RISK_PCT:
        raise ExitError("risk per share %.4f is under 0.05%% of entry %.2f (too tight for normal spread/noise)" % (
            risk_per_share, entry_f))

    if target_price is not None:
        target = _f(target_price)
        if target is None or target <= entry_f:
            raise ExitError("target %.2f must be strictly above entry %.2f" % (target or 0.0, entry_f))
        target = round(target, 2)
        rr = round((target - entry_f) / risk_per_share, 2)
        target_label = "explicit target (%.2fR)" % rr
    else:
        tr = _f(target_r)
        if tr is None or tr <= 0:
            raise ExitError("--target-r must be positive")
        target = round(entry_f + tr * risk_per_share, 2)
        rr = round((target - entry_f) / risk_per_share, 2)
        target_label = "%gR (%.2fx initial risk)" % (tr, rr)

    return {
        "created_by": "trader-exit",
        "symbol": sym,
        "market": "nse" if is_nse else "us",
        "side": "buy",
        "date": date or datetime.date.today().isoformat(),
        "entry": round(entry_f, 2),
        "entry_time": entry_time,
        "stop": round(stop, 2),
        "stop_label": stop_label,
        "target": target,
        "target_label": target_label,
        "risk_per_share": round(risk_per_share, 2),
        "reward_risk": rr,
        "flat_by": "%02d:%02d" % (flat_t.hour, flat_t.minute),
        "opening_range": opening_range,
        "note": "A stop-loss is a plan, not a guarantee; fast markets or gaps can fill worse.",
    }


def cmd_plan(a):
    entry_doc = _read_json(a.from_entry) if a.from_entry else None
    cfg = _read_json(a.config, required=False) or {}
    if entry_doc is not None:
        if entry_doc.get("status") not in (None, "triggered") and a.entry is None:
            raise ExitError("%s status is %r (not triggered); pass --entry PRICE to plan manually" % (
                a.from_entry, entry_doc.get("status")))
    symbol = a.symbol or (entry_doc or {}).get("symbol")
    entry_px = a.entry if a.entry is not None else (entry_doc or {}).get("price")
    opening_range = (entry_doc or {}).get("opening_range")
    date = a.date or (entry_doc or {}).get("date")
    entry_time = a.entry_time or (entry_doc or {}).get("bar_start")
    market = (entry_doc or {}).get("market")
    flat_by = a.flat_by or cfg.get("flat_by")

    stop_rule = a.stop_rule
    if stop_rule is None:
        stop_rule = "or-mid" if opening_range else "pct:1.5"

    plan = build_plan(
        symbol=symbol, entry=entry_px, stop_rule=stop_rule,
        target_r=a.target_r, target_price=a.target_price,
        flat_by=flat_by, opening_range=opening_range,
        date=date, entry_time=entry_time, market=market,
    )
    if a.write:
        _write_json(a.write, plan)
    if a.json:
        print(json.dumps(plan, indent=2))
    else:
        cs = "₹" if plan["market"] == "nse" else "$"
        print("%s  LONG EXIT PLAN (%s)" % (plan["symbol"], plan["date"]))
        print("  Entry:  %s%.2f" % (cs, plan["entry"]))
        print("  Stop:   %s%.2f (%s)" % (cs, plan["stop"], plan["stop_label"]))
        print("  Target: %s%.2f (%s)" % (cs, plan["target"], plan["target_label"]))
        print("  Risk:   %s%.2f/share  |  Reward:Risk %.2f:1  |  Flat by %s" % (
            cs, plan["risk_per_share"], plan["reward_risk"], plan["flat_by"]))
        if a.write:
            print("Wrote %s." % a.write)
        print("Next: simulate odds (/trader-timemachine), size shares (/trader-budget), then run trader-risk/check.py.")
    return 0


def main(argv=None):
    ap = argparse.ArgumentParser(description="Exit Planner (trader-exit): stop-loss, target, and flat-by plan.")
    sub = ap.add_subparsers(dest="cmd")
    p = sub.add_parser("plan", help="compute stop, target, risk/share, and flat-by cutoff")
    p.add_argument("--from", dest="from_entry", metavar="PATH", help="read triggered entry from trader/entry.json")
    p.add_argument("--symbol")
    p.add_argument("--entry", type=float)
    p.add_argument("--stop-rule", help="or-mid, or-low, pct:X, or price:X (default or-mid if range present else pct:1.5)")
    p.add_argument("--target-r", type=float, default=1.5, help="profit target as R multiple (default 1.5)")
    p.add_argument("--target-price", type=float, help="explicit target price above entry")
    p.add_argument("--flat-by", help="mandatory flat-by time HH:MM (default 15:10 IST / 15:55 ET)")
    p.add_argument("--entry-time", help="entry bar time HH:MM (refused if >= flat-by)")
    p.add_argument("--date", help="YYYY-MM-DD")
    p.add_argument("--config", default="trader/config.json")
    p.add_argument("--write", nargs="?", const="trader/plan.json", metavar="PATH",
                   help="write plan JSON (default trader/plan.json)")
    p.add_argument("--json", action="store_true")
    a = ap.parse_args(argv)
    if not a.cmd:
        ap.print_help()
        return 1
    try:
        return cmd_plan(a)
    except ExitError as e:
        print("exit.py: %s" % e, file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
