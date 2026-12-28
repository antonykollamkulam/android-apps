#!/usr/bin/env python3
"""Comprehensive regression and end-to-end test suite for Ask Trading skills helper scripts."""

import datetime
import importlib.util
import json
import os
import tempfile
import unittest
import urllib.error

SKILLS_DIR = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def load_module(rel_path, mod_name):
    full = os.path.join(SKILLS_DIR, rel_path)
    spec = importlib.util.spec_from_file_location(mod_name, full)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


scan = load_module("trader-scanner/scan.py", "scan")
entry = load_module("trader-entry/entry.py", "entry")
alerts = load_module("trader-alerts/alerts.py", "alerts")
ticket = load_module("trader-broker/ticket.py", "ticket")
exit_mod = load_module("trader-exit/exit.py", "exit_mod")
risk_mod = load_module("trader-risk/check.py", "risk_mod")


class TestScannerFixes(unittest.TestCase):
    def tearDown(self):
        scan.set_market("us")

    def test_to_yahoo_and_from_yahoo_preserve_nse_and_url_encode(self):
        self.assertEqual(scan.to_yahoo("RELIANCE.NS"), "RELIANCE.NS")
        self.assertEqual(scan.to_yahoo("TCS.BO"), "TCS.BO")
        self.assertEqual(scan.to_yahoo("BAJAJ-AUTO.NS"), "BAJAJ-AUTO.NS")
        self.assertEqual(scan.to_yahoo("M&M.NS"), "M&M.NS")
        self.assertEqual(scan.to_yahoo("BRK.B"), "BRK-B")

        self.assertEqual(scan.from_yahoo("BAJAJ-AUTO.NS"), "BAJAJ-AUTO.NS")
        self.assertEqual(scan.from_yahoo("RELIANCE.NS"), "RELIANCE.NS")
        self.assertEqual(scan.from_yahoo("BRK-B"), "BRK.B")

        path = scan.spark_path(["M&M.NS", "BRK.B"], "3mo", "1d")
        self.assertIn("M%26M.NS", path)
        self.assertIn("BRK-B", path)

    def test_find_setups_handles_zero_close_without_crash(self):
        closes = [10.0] * 14 + [0.0] + [10.0] * 14 + [0.0]
        tags, nums = scan.find_setups(closes)
        self.assertIsInstance(tags, list)
        self.assertIsNone(nums["range5_pct"])

    def test_orb_hit_guards_zero_range_high(self):
        t0 = datetime.datetime(2026, 10, 19, 9, 30)
        bars = [
            {"start": t0, "h": 0.0, "l": 0.0, "c": 0.0, "v": 100},
            {"start": t0 + datetime.timedelta(minutes=5), "h": 0.0, "l": 0.0, "c": 0.0, "v": 100},
            {"start": t0 + datetime.timedelta(minutes=10), "h": 0.0, "l": 0.0, "c": 0.0, "v": 100},
            {"start": t0 + datetime.timedelta(minutes=15), "h": 1.0, "l": 0.5, "c": 1.0, "v": 100},
        ]
        self.assertIsNone(scan.orb_hit(bars, 3))

    def test_symbols_from_file_skips_missing_symbol_dicts(self):
        with tempfile.TemporaryDirectory() as td:
            p = os.path.join(td, "wl.json")
            with open(p, "w", encoding="utf-8") as fh:
                json.dump({"hits": [{"symbol": "RELIANCE.NS"}, {"price": 100}, {"ticker": "TCS.NS"}]}, fh)
            self.assertEqual(scan.symbols_from_file(p), ["RELIANCE.NS", "TCS.NS"])

    def test_nse_market_hours_and_holiday(self):
        scan.set_market("nse")
        self.assertEqual(scan.session(datetime.date(2026, 10, 19)), (datetime.time(9, 15), datetime.time(15, 30)))
        ok, reason = scan.trading_day(datetime.date(2026, 10, 2))
        self.assertFalse(ok)
        self.assertIn("Gandhi", reason)


class TestEntryFixes(unittest.TestCase):
    def tearDown(self):
        entry.set_market("us")

    def test_yahoo_symbol_and_url_encoding(self):
        self.assertEqual(entry.yahoo_symbol("RELIANCE.NS"), "RELIANCE.NS")
        self.assertEqual(entry.yahoo_symbol("M&M.NS"), "M&M.NS")
        self.assertEqual(entry.yahoo_symbol("BRK.B"), "BRK-B")
        self.assertIn("M%26M.NS", entry.chart_path("M&M.NS", "1d", "5m"))

    def test_nse_orb_trigger_in_ist(self):
        entry.set_market("nse")
        # 2026-10-19 is Monday. NSE opens 09:15 IST = 03:45 UTC.
        base_utc = datetime.datetime(2026, 10, 19, 3, 45)
        bars = []
        # 3 opening range bars (09:15, 09:20, 09:25 IST): high = 1310.0, low = 1300.0
        for i in range(3):
            ts = entry.ts_of(base_utc + datetime.timedelta(minutes=5 * i))
            bars.append({"t": ts, "o": 1302.0, "h": 1310.0, "l": 1300.0, "c": 1308.0, "v": 10000})
        # Breakout bar 09:30 IST (closes 09:35 IST) at 1315.50
        ts3 = entry.ts_of(base_utc + datetime.timedelta(minutes=15))
        bars.append({"t": ts3, "o": 1309.0, "h": 1316.0, "l": 1308.0, "c": 1315.50, "v": 25000})
        chart = {"symbol": "RELIANCE.NS", "meta": {}, "bars": bars, "prev_close": 1295.0,
                 "data_time": entry.ts_of(base_utc + datetime.timedelta(minutes=21))}
        now_utc = base_utc + datetime.timedelta(minutes=21)  # 09:36 IST
        res = entry.evaluate(chart, now_utc, setup="orb", or_minutes=15, interval="5m")
        self.assertEqual(res["status"], "triggered")
        self.assertEqual(res["trigger"]["price"], 1315.5)
        self.assertEqual(res["trigger"]["bar_start"], "09:30")

    def test_zero_level_does_not_divide_by_zero(self):
        entry.set_market("us")
        base_utc = datetime.datetime(2026, 10, 19, 13, 30)  # 09:30 EDT
        bars = [{"t": entry.ts_of(base_utc + datetime.timedelta(minutes=5 * i)),
                 "o": 0.0, "h": 0.0, "l": 0.0, "c": 0.0, "v": 10} for i in range(4)]
        chart = {"symbol": "BAD", "meta": {}, "bars": bars, "prev_close": 1.0,
                 "data_time": entry.ts_of(base_utc + datetime.timedelta(minutes=25))}
        res = entry.evaluate(chart, base_utc + datetime.timedelta(minutes=25), setup="orb")
        self.assertEqual(res["status"], "no-data")


class TestAlertsFixes(unittest.TestCase):
    def tearDown(self):
        alerts.set_market("us")

    def test_yahoo_url_preserves_nse_and_encodes(self):
        u = alerts.yahoo_url("M&M.NS")
        self.assertIn("/v8/finance/chart/M%26M.NS?", u)
        self.assertNotIn("M&M-NS", u)

    def test_fetch_yahoo_falls_back_to_query1_on_network_error(self):
        calls = []
        orig = alerts._get

        def fake_get(url, timeout=20):
            calls.append(url)
            if "query2" in url:
                raise alerts.AlertError("could not reach query2.finance.yahoo.com: timed out")
            return 200, '{"chart":{"result":[{"meta":{"regularMarketPrice":100.0}}]}}'

        alerts._get = fake_get
        try:
            body = alerts.fetch_yahoo("RELIANCE.NS")
            self.assertIn("100.0", body)
            self.assertEqual(len(calls), 2)
            self.assertIn("query1", calls[1])
        finally:
            alerts._get = orig

    def test_validate_rejects_booleans_and_non_positive_values(self):
        with self.assertRaises(alerts.AlertError):
            alerts.validate({"id": "b1", "type": "stop", "symbol": "TSLA", "price": True})
        with self.assertRaises(alerts.AlertError):
            alerts.validate({"id": "b2", "type": "stop", "symbol": "TSLA", "price": -10})
        with self.assertRaises(alerts.AlertError):
            alerts.validate({"id": "b3", "type": "pct_move", "symbol": "TSLA", "pct": 0})
        with self.assertRaises(alerts.AlertError):
            alerts.validate({"id": "b4", "type": "above", "symbol": "TSLA", "price": float("nan")})

    def test_ring_time_does_not_wrap_midnight_on_early_close(self):
        st = {"early_close": "Christmas Eve"}
        self.assertEqual(alerts.ring_time({"type": "time", "at": "15:55", "before_close": True}, st),
                         datetime.time(12, 55))
        self.assertEqual(alerts.ring_time({"type": "time", "at": "01:30", "before_close": True}, st),
                         datetime.time(1, 30))

    def test_parse_stooq_raises_alert_error_on_garbage(self):
        with self.assertRaises(alerts.AlertError):
            alerts.parse_stooq("Symbol,Date,Time,Open,High,Low,Close,Volume\nTSLA,2026-10-19,10:00,1,2,1,NOTNUM,10", "TSLA")


class TestTicketRiskExitPipeline(unittest.TestCase):
    def test_parse_yes_rejects_mismatched_quantity_even_if_price_matches(self):
        order = {"symbol": "TSLA", "side": "buy", "qty": 8, "type": "limit", "limit_price": 364.20}
        ok, _ = ticket.parse_yes("yes buy 80 shares at 364.20", order)
        self.assertFalse(ok)
        ok2, _ = ticket.parse_yes("yes buy 8 shares at 364.20", order)
        self.assertTrue(ok2)

    def test_plain_parts_handles_missing_limit_price_safely(self):
        order = {"symbol": "RELIANCE.NS", "side": "buy", "qty": 5, "type": "limit"}
        parts = ticket.plain_parts(order)
        self.assertIn("unspecified", parts[0])
        priced = dict(order, limit_price=1320.50)
        self.assertIn("₹1,320.50", ticket.plain_parts(priced)[0])

    def test_all_skill_frontmatter_names_match_folders(self):
        found = 0
        for d in sorted(os.listdir(SKILLS_DIR)):
            skill_md = os.path.join(SKILLS_DIR, d, "SKILL.md")
            if os.path.isfile(skill_md):
                found += 1
                with open(skill_md, encoding="utf-8") as fh:
                    lines = fh.read().splitlines()
                name_line = next((ln for ln in lines[:10] if ln.startswith("name:")), "")
                self.assertEqual(name_line.split(":", 1)[1].strip(), d)
        self.assertEqual(found, 16)

    def test_apply_fill_unique_lot_ids_and_symbol_key(self):
        with tempfile.TemporaryDirectory() as td:
            pf_path = os.path.join(td, "portfolio.json")
            with open(pf_path, "w", encoding="utf-8") as fh:
                json.dump({"cash": 100000.0, "positions": [
                    {"symbol": "RELIANCE.NS", "shares": 10.0, "lots": [
                        {"id": "RELIANCE.NS-1", "date": "2026-10-18", "shares": 5.0, "cost": 6500.0},
                        {"id": "RELIANCE.NS-2", "date": "2026-10-19", "shares": 5.0, "cost": 6550.0},
                    ]}
                ]}, fh)
            # Sell 5 shares (removes lot 1, leaving lot 2)
            ticket.apply_fill(pf_path, {}, "RELIANCE.NS", "sell", 5, 1320.0, "2026-10-19")
            # Buy 5 shares -> must get lot ID RELIANCE.NS-3, NOT duplicate RELIANCE.NS-2
            pf = ticket.apply_fill(pf_path, {}, "RELIANCE.NS", "buy", 5, 1325.0, "2026-10-19")
            lot_ids = [l["id"] for l in pf["positions"][0]["lots"]]
            self.assertEqual(lot_ids, ["RELIANCE.NS-2", "RELIANCE.NS-3"])

    def test_end_to_end_exit_risk_ticket_alerts_pipeline(self):
        with tempfile.TemporaryDirectory() as td:
            entry_path = os.path.join(td, "entry.json")
            plan_path = os.path.join(td, "plan.json")
            orders_path = os.path.join(td, "orders.json")
            cfg_path = os.path.join(td, "config.json")
            risk_path = os.path.join(td, "risk.json")
            broker_state = os.path.join(td, "broker.json")
            rules_path = os.path.join(td, "alerts.json")
            alerts_state = os.path.join(td, "alerts_state.json")

            with open(entry_path, "w", encoding="utf-8") as fh:
                json.dump({
                    "symbol": "RELIANCE.NS", "market": "nse", "status": "triggered",
                    "date": "2026-10-19", "price": 1315.50, "bar_start": "09:30",
                    "opening_range": {"high": 1310.0, "low": 1300.0, "minutes": 15}
                }, fh)

            # 1. Exit plan
            rc = exit_mod.main(["plan", "--from", entry_path, "--stop-rule", "or-mid",
                                "--target-r", "1.5", "--write", plan_path, "--json"])
            self.assertEqual(rc, 0)
            with open(plan_path, encoding="utf-8") as fh:
                plan = json.load(fh)
            self.assertEqual(plan["stop"], 1305.0)
            self.assertEqual(plan["flat_by"], "15:10")

            # 2. Alerts from plan
            rc = alerts.main(["add", "--from-plan", "--plan", plan_path,
                              "--rules", rules_path, "--state", alerts_state])
            self.assertEqual(rc, 0)

            # 3. Proposed order + Risk gate
            with open(cfg_path, "w", encoding="utf-8") as fh:
                json.dump({"currency": "INR", "budget": 100000, "max_loss_per_trade": 500,
                           "max_position_value": 25000, "require_limit_entry": True}, fh)
            with open(orders_path, "w", encoding="utf-8") as fh:
                json.dump({"orders": [{
                    "symbol": "RELIANCE.NS", "side": "buy", "qty": "10", "type": "limit",
                    "limit_price": "1315.50", "time_in_force": "day", "order_class": "bracket",
                    "stop_loss_stop_price": "1305.00", "take_profit_limit_price": "1331.25",
                    "plan": plan
                }]}, fh)

            rc = risk_mod.main(["--orders", orders_path, "--config", cfg_path,
                                "--out", risk_path, "--today", "2026-10-19", "--json"])
            self.assertEqual(rc, 0)

            # 4. Ticket show & approve
            rc = ticket.main(["show", "--orders", orders_path, "--config", cfg_path,
                              "--risk", risk_path, "--state", broker_state, "--today", "2026-10-19"])
            self.assertEqual(rc, 0)
            rc = ticket.main(["approve", "--index", "1", "--reply", "yes",
                              "--orders", orders_path, "--config", cfg_path,
                              "--risk", risk_path, "--state", broker_state, "--today", "2026-10-19"])
            self.assertEqual(rc, 0)
            rc = ticket.main(["result", "--index", "1", "--status", "placed", "--broker-id", "ORD123",
                              "--orders", orders_path, "--config", cfg_path,
                              "--risk", risk_path, "--state", broker_state, "--today", "2026-10-19"])
            self.assertEqual(rc, 0)
            # Declining an already placed order must fail
            rc = ticket.main(["decline", "--index", "1", "--orders", orders_path, "--config", cfg_path,
                              "--risk", risk_path, "--state", broker_state, "--today", "2026-10-19"])
            self.assertEqual(rc, 1)


if __name__ == "__main__":
    unittest.main()
