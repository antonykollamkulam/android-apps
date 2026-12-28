---
name: trader-risk
description: >-
  Use when running the pre-trade risk gate on a proposed order ticket to verify
  stop-loss, position cap, daily/weekly/drawdown halts, restricted symbols, and
  trading window before execution.
---
# Trader Risk Gate (`trader-risk`)

Check every proposed trade ticket against hard risk limits, loss halts, event blackouts, and restricted-symbol rules before any order can be shown for approval.

## Helper script

`check.py` in this skill's directory evaluates every order in `trader/orders.json` and writes fingerprint-matched verdicts to `trader/state/risk.json` (required by `trader-broker/ticket.py`):

```bash
python3 "${SKILL_DIR}/check.py"
python3 "${SKILL_DIR}/check.py" --orders trader/orders.json --config trader/config.json --out trader/state/risk.json
```

## Pre-trade checks
Every entry ticket must pass all checks (`PASS` or `REJECT`/`BLOCK` with explicit arithmetic and reason):
1. **Restricted list & universe**: block any symbol on the do-not-touch list or outside the approved watchlist.
2. **Event blackout**: block any symbol inside an earnings, board-meeting, corporate-action, or regulatory blackout window.
3. **Order type & stop**: require a limit entry order with an explicit stop-loss attached; block market entries, leverage, margin, options/F&O, short selling, averaging down, or martingale sizing.
4. **Per-trade risk & position cap**: verify `qty * (|entry - stop| + costs_and_slippage_per_share) + fixed_cost <= max_loss_per_trade` and `qty * entry <= max_position_value`.
5. **Session window & capacity**: block new entries outside market hours, inside the pre-close entry cutoff, or when open positions (`max_open_positions`) or daily order count (`max_orders_per_day`) would be exceeded.
6. **Loss and drawdown halts**: check the ledger's realised + mark-to-market losses against the daily loss halt, weekly loss halt, and peak-to-trough drawdown stop.

## Exits
An exit order that only closes an existing position is never blocked by daily loss limits, entry windows, or reward:risk checks.

## Steps
1. Evaluate each proposed ticket in order as if prior passed tickets filled.
2. Show the full sizing and risk arithmetic, how much of the daily/weekly budget is used, and the final `PASS` or `REJECT` verdict with a fingerprint of the ticket.
3. Only a `PASS` ticket from today may proceed to `trader-broker`.

## Guardrails
- Never loosen a limit, edit a ticket to make it pass, or treat a `PASS` as user approval to send an order.
