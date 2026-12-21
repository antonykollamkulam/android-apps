---
name: Trade Risk and Replay Check
description: >-
  Use when sizing a trade ticket from a desk ledger, checking pre-trade risk
  limits and halts, or gating a 10,000-path intraday session replay before paper
  or live execution.
---
# Trade Risk, Sizing & Pre-Trade Replay Check

Run this workflow before approving any paper or live trade ticket, or when evaluating a setup with a 10,000-path session replay.

## 1. Verify Desk Halts and Hard Rules (`/trader-risk`)
Reject the ticket immediately (`REJECT` with the specific reason) if any of the following fail:
1. **Restricted symbols:** The symbol appears on the restricted / do-not-touch list.
2. **Universe check:** The symbol is outside the approved universe for the target book (live vs. paper).
3. **Event and blackout check:** The symbol is in an earnings, board-meeting, corporate-action, or regulatory blackout window covering the planned holding period.
4. **Order type and stop-loss:** The entry is not a limit order, or no explicit stop-loss price is attached. No leverage, margin, derivatives, averaging down, or martingale sizing is allowed.
5. **Session window and capacity caps:** The entry falls outside permitted market hours or inside the pre-close cutoff window, or the ticket would breach the maximum open positions or maximum daily order count.
6. **Realised loss and drawdown halts:** Check the desk ledger before every ticket:
   - Daily realised + mark-to-market loss ≥ daily halt limit → halt new entries for the day.
   - Weekly realised loss ≥ weekly halt limit → halt until review.
   - Peak-to-trough drawdown from the ledger high-water mark ≥ desk-stop limit → halt the desk.

## 2. Size the Position from the Desk Ledger (`/trader-budget`)
Size strictly from the desk ledger ceiling (never from broker account cash or margin):
1. Compute total risk per share including costs and gap risk:
   - **Intraday holds:** `risk_per_share = |entry - stop_limit| + (var_cost_rate * entry)`
   - **Overnight holds:** `risk_per_share = |entry - stop_limit| + (gap_99_pct * entry) + (var_cost_rate * entry)`, where `gap_99_pct` is the 99th-percentile overnight gap-down over the trailing lookback window.
2. Deduct fixed round-trip charges from the per-trade risk budget:
   - `net_risk_budget = risk_budget - fixed_round_trip_cost`
3. Compute quantity and apply the position notional cap:
   - `qty_risk = floor(net_risk_budget / risk_per_share)`
   - `qty_cap = floor(max_position_notional / entry)`
   - `qty = min(qty_risk, qty_cap)`
4. Show the full arithmetic on the ticket. If `qty < 1` or worst-case loss at the stop (including round-trip charges and slippage) exceeds `risk_budget`, return `REJECT`.

## 3. Pre-Trade 10,000-Path Replay Gate (`/trader-timemachine`)
When evaluating a setup or rule change with a bootstrap session replay:
1. **Bootstrap & historical replay:** Replay the remaining session 10,000 times with a fixed random seed by sampling historical intraday candles from matching time-of-day buckets over the trailing lookback window, and score all historical occurrences of the setup on the training/validation split.
2. **Full cost & halt deduction:** Price every simulated path with realistic fill assumptions, full round-trip brokerage, statutory charges, and per-side slippage, and enforce the daily, weekly, and drawdown halts across paths.
3. **Multiple-testing accounting:** Increment the desk-wide trial counter for every entry, exit, or stop variation tested, and compute the family-wise multiple-testing pass bar (`t >= Phi^-1(1 - alpha / total_trials)`). Keep the holdout period locked during search and refinement.
4. **Verdict (`PASS` / `REJECT`):**
   - `REJECT` for live or paper promotion if post-cost expectancy is non-positive, the robust t-statistic is below the multiple-testing bar, or the simulated annual probability of hitting the drawdown desk stop exceeds the risk ceiling (e.g., 5% per year).
   - Every passing rule still completes paper observation before any live ticket is eligible.
