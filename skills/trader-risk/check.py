#!/usr/bin/env python3
"""Pre-Trade Risk Gate for trader-risk: checks every proposed order in trader/orders.json
and writes trader/state/risk.json with matching order fingerprints for trader-broker/ticket.py.
Standard library only. Never places orders.

    python3 check.py
    python3 check.py --orders trader/orders.json --config trader/config.json --out trader/state/risk.json
    python3 check.py --now "2026-10-19 10:15" --json
"""

import argparse
import datetime
import hashlib
import json
import math
import os
import re
import sys

ALPACA_FIELDS = ("symbol", "side", "qty", "notional", "type", "time_in_force", "limit_price",
                 "stop_price", "trail_price", "trail_percent", "extended_hours", "client_order_id",
                 "order_class", "take_profit_limit_price", "stop_loss_stop_price",
                 "stop_loss_limit_price", "advanced_instructions")


class RiskError(Exception):
    pass


def _nth_sunday(year, month, n):
    d = datetime.date(year, month, 1)
    d += datetime.timedelta(days=(6 - d.weekday()) % 7)
    return d + datetime.timedelta(weeks=n - 1)


def eastern_offset(utc):
    y = utc.year
    start = datetime.datetime.combine(_nth_sunday(y, 3, 2), datetime.time(7, 0))
    end = datetime.datetime.combine(_nth_sunday(y, 11, 1), datetime.time(6, 0))
    naive = utc.replace(tzinfo=None)
    return -4 if start <= naive < end else -5


def to_eastern(utc):
    return utc.replace(tzinfo=None) + datetime.timedelta(hours=eastern_offset(utc))


def eastern_to_utc(local):
    for off in (-4, -5):
        utc = local - datetime.timedelta(hours=off)
        if eastern_offset(utc) == off:
            return utc
    return local + datetime.timedelta(hours=5)


def parse_now(text):
    if not text:
        return datetime.datetime.now(datetime.timezone.utc).replace(microsecond=0, tzinfo=None)
    t = text.strip().replace("Z", "+00:00")
    try:
        dt = datetime.datetime.fromisoformat(t)
    except ValueError:
        raise RiskError("--now wants a time like \"2026-10-19 10:15\" or ...Z")
    if dt.tzinfo is None:
        return eastern_to_utc(dt)
    return (dt - dt.utcoffset()).replace(tzinfo=None)


def fingerprint(order):
    """Exact same fingerprint algorithm as trader-broker/ticket.py."""
    core = {k: order[k] for k in ALPACA_FIELDS if k in order and order[k] is not None}
    blob = json.dumps(core, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(blob.encode("utf-8")).hexdigest()[:16]


def _f(x):
    if isinstance(x, bool):
        return None
    try:
        v = float(x)
        return v if math.isfinite(v) else None
    except (TypeError, ValueError):
        return None


def _read_json(path, what, required=True):
    if not path or not os.path.exists(path):
        if required:
            raise RiskError("no %s at %s" % (what, path))
        return None
    try:
        with open(path, encoding="utf-8") as fh:
            return json.load(fh)
    except ValueError as e:
        raise RiskError("%s is not valid JSON: %s" % (path, e))


def _write_json(path, doc):
    d = os.path.dirname(path)
    if d:
        os.makedirs(d, exist_ok=True)
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as fh:
        json.dump(doc, fh, indent=2)
        fh.write("\n")
    os.replace(tmp, path)


def _held_shares(portfolio, symbol):
    total = 0.0
    for p in (portfolio or {}).get("positions", []):
        if str(p.get("ticker") or p.get("symbol") or "").upper() == symbol:
            total += _f(p.get("shares", p.get("qty"))) or 0.0
    return total


def evaluate_orders(orders, cfg, portfolio, broker_state, today):
    """Evaluate orders sequentially as if prior passed orders filled."""
    restricted = {str(s).upper() for s in (cfg.get("restricted_symbols") or [])}
    blackouts = {str(s).upper() for s in (cfg.get("blackout_symbols") or [])}
    watchlist = {str(s).upper() for s in (cfg.get("approved_symbols") or [])}

    max_loss_trade = _f(cfg.get("max_loss_per_trade"))
    max_pos_val = _f(cfg.get("max_position_value"))
    if max_pos_val is None and _f(cfg.get("budget")) and _f(cfg.get("max_position_pct")):
        max_pos_val = float(cfg["budget"]) * float(cfg["max_position_pct"])
    max_open_pos = cfg.get("max_open_positions")
    max_orders_day = cfg.get("max_orders_per_day")
    require_limit = bool(cfg.get("require_limit_entry", False))

    daily_loss = _f(cfg.get("daily_realized_loss")) or 0.0
    daily_halt = _f(cfg.get("daily_loss_halt"))
    weekly_loss = _f(cfg.get("weekly_realized_loss")) or 0.0
    weekly_halt = _f(cfg.get("weekly_loss_halt"))
    drawdown = _f(cfg.get("current_drawdown")) or 0.0
    drawdown_halt = _f(cfg.get("drawdown_halt"))

    open_positions = len([p for p in (portfolio or {}).get("positions", []) if (_f(p.get("shares", p.get("qty"))) or 0) > 1e-9])
    orders_today = sum(
        1 for r in (broker_state or {}).get("orders", [])
        if str(r.get("date") or str(r.get("at", ""))[:10]) == today and r.get("status") in ("placed", "filled")
    )

    results = []
    for idx, order in enumerate(orders, 1):
        fp = fingerprint(order)
        sym = str(order.get("symbol") or "").strip().upper()
        side = str(order.get("side") or "").strip().lower()
        qty = _f(order.get("qty"))
        notional = _f(order.get("notional"))
        held = _held_shares(portfolio, sym)
        is_exit = (side == "sell" and qty is not None and held + 1e-9 >= qty)
        kind = "exit" if is_exit else "entry"

        reasons = []
        warnings = []

        if not sym:
            reasons.append("missing symbol")
        if side not in ("buy", "sell"):
            reasons.append("side must be buy or sell")
        if (qty is None or qty <= 0) and (notional is None or notional <= 0):
            reasons.append("order needs a positive qty or notional")

        if is_exit:
            # Exits that close held shares are never blocked by daily loss limits or entry windows
            if sym in restricted:
                warnings.append("%s is on restricted_symbols (allowed because this closes an open position)" % sym)
        else:
            if side == "sell":
                reasons.append("short selling is blocked (portfolio holds %s shares of %s)" % (held, sym))
            if sym in restricted:
                reasons.append("%s is on restricted_symbols" % sym)
            if watchlist and sym not in watchlist:
                reasons.append("%s is outside approved_symbols" % sym)
            if sym in blackouts:
                reasons.append("%s is in an event/earnings blackout window" % sym)

            typ = str(order.get("type") or "market").lower()
            if require_limit and typ != "limit":
                reasons.append("entry must be a limit order (got %s)" % typ)

            plan = order.get("plan") or {}
            stop = _f(order.get("stop_loss_stop_price")) or _f(plan.get("stop"))
            if stop is None or stop <= 0:
                reasons.append("missing stop-loss (stop_loss_stop_price or plan.stop required)")

            entry_px = _f(order.get("limit_price")) or _f(plan.get("entry"))
            if stop is not None and entry_px is not None and side == "buy" and stop >= entry_px:
                reasons.append("stop %.2f must be below entry %.2f" % (stop, entry_px))

            if max_loss_trade is not None and qty is not None and entry_px is not None and stop is not None and stop < entry_px:
                fixed_cost = _f(cfg.get("fixed_round_trip_cost")) or 0.0
                var_cost = _f(cfg.get("variable_cost_per_share")) or 0.0
                est_loss = qty * ((entry_px - stop) + var_cost) + fixed_cost
                if est_loss > max_loss_trade + 1e-6:
                    reasons.append("estimated max loss %.2f exceeds max_loss_per_trade %.2f" % (est_loss, max_loss_trade))

            if max_pos_val is not None:
                pos_val = notional if notional is not None else ((qty * entry_px) if (qty and entry_px) else None)
                if pos_val is not None and pos_val > max_pos_val + 1e-6:
                    reasons.append("position value %.2f exceeds max_position_value %.2f" % (pos_val, max_pos_val))

            if daily_halt is not None and daily_loss >= daily_halt:
                reasons.append("daily loss halt reached (%.2f >= %.2f)" % (daily_loss, daily_halt))
            if weekly_halt is not None and weekly_loss >= weekly_halt:
                reasons.append("weekly loss halt reached (%.2f >= %.2f)" % (weekly_loss, weekly_halt))
            if drawdown_halt is not None and drawdown >= drawdown_halt:
                reasons.append("drawdown desk halt reached (%.2f >= %.2f)" % (drawdown, drawdown_halt))
            if max_open_pos is not None and open_positions >= int(max_open_pos):
                reasons.append("max_open_positions (%d) reached" % int(max_open_pos))
            if max_orders_day is not None and orders_today >= int(max_orders_day):
                reasons.append("max_orders_per_day (%d) reached" % int(max_orders_day))

        verdict = "PASS" if not reasons else "REJECT"
        if verdict == "PASS":
            orders_today += 1
            if kind == "entry":
                open_positions += 1
        results.append({
            "index": idx,
            "symbol": sym,
            "side": side,
            "kind": kind,
            "fingerprint": fp,
            "verdict": verdict,
            "reasons": reasons,
            "warnings": warnings,
        })
    return results


def main(argv=None):
    ap = argparse.ArgumentParser(description="Pre-trade risk gate (trader-risk). Writes trader/state/risk.json.")
    ap.add_argument("--orders", default="trader/orders.json")
    ap.add_argument("--config", default="trader/config.json")
    ap.add_argument("--portfolio", default="trader/portfolio.json")
    ap.add_argument("--broker-state", default="trader/state/broker.json")
    ap.add_argument("--out", default="trader/state/risk.json")
    ap.add_argument("--now", help='pretend it is this time, e.g. "2026-10-19 10:15"')
    ap.add_argument("--today", help="YYYY-MM-DD (default: today)")
    ap.add_argument("--no-write", action="store_true")
    ap.add_argument("--json", action="store_true")
    a = ap.parse_args(argv)
    try:
        doc = _read_json(a.orders, "orders file")
        orders = doc.get("orders", doc) if isinstance(doc, dict) else doc
        if not isinstance(orders, list) or not orders:
            raise RiskError("no orders in %s" % a.orders)
        cfg = _read_json(a.config, "config", required=False) or {}
        portfolio = _read_json(a.portfolio, "portfolio", required=False) or {"positions": []}
        broker_state = _read_json(a.broker_state, "broker state", required=False) or {"orders": []}
        now = parse_now(a.now)
        today = a.today or to_eastern(now).date().isoformat()
        if not re.match(r"^\d{4}-\d{2}-\d{2}$", today):
            raise RiskError("--today wants YYYY-MM-DD")

        results = evaluate_orders(orders, cfg, portfolio, broker_state, today)
        out = {
            "created_by": "trader-risk",
            "checked_at": now.strftime("%Y-%m-%dT%H:%M:%SZ"),
            "date": today,
            "results": results,
        }
        if not a.no_write:
            _write_json(a.out, out)
        if a.json:
            print(json.dumps(out, indent=2))
        else:
            for r in results:
                extra = (": " + "; ".join(r["reasons"])) if r["reasons"] else ""
                print("#%d  %-12s %-5s %-6s [%s]  %s%s" % (
                    r["index"], r["symbol"], r["side"].upper(), r["kind"], r["fingerprint"], r["verdict"], extra))
                for w in r["warnings"]:
                    print("    note: " + w)
            passed = sum(1 for r in results if r["verdict"] == "PASS")
            print("%d of %d passed. Next: ticket.py show (and explicit user approval)." % (passed, len(results)))
        return 0 if all(r["verdict"] == "PASS" for r in results) else 1
    except RiskError as e:
        print("check.py: %s" % e, file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
