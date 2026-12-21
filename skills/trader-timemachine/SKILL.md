---
name: trader-timemachine
description: >-
  Use when replaying a planned trade 10,000 times from the stock's recent
  5-minute bars (plus replaying every past session the setup fired) to check the
  odds of hitting target first, stop first, or neither before sizing or
  executing.
---
# Trader Time Machine (`trader-timemachine`)

Replay a planned intraday trade 10,000 times from the entry bar to the session flat-by cutoff using the stock's own recent 5-minute bars at the same time of day, and backtest the exact rule across every past full session in the pool before risking capital.

## How the simulation works
1. **Session pool**: keep only full regular sessions strictly before the plan's date (excluding half days, incomplete sessions, and event/earnings blackout days when specified). Convert each 5-minute bar slot `i` into four ratios relative to bar `i-1`'s close: `(open, high, low, close) / prev_close`.
2. **10,000 Monte Carlo replays**: starting at the entry price on bar `k`, walk each remaining 5-minute bar `i` up to the `--until` cutoff (e.g., `15:10 IST` on NSE or `15:55 ET` on US markets) by drawing a past bar from slot `i ± window` (default `window = 2` bars) with a fixed seed (default `seed = 19`). Check the stop-loss before the target inside every bar so a bar touching both counts conservatively as a stop.
3. **Past-session history replay**: run the exact same setup rule (opening range or pullback, stop rule, target R, and flat-by time) across each real session in the pool, computing both raw `R` and net expectancy after full brokerage, statutory taxes, and slippage.
4. **Honest verdict**: compare `target / (target + stop)` against the break-even win rate `1 / (1 + R)` (and net after-cost expectancy) to label the setup (`Close to a coin flip`, `Close to break-even`, `Leans toward the target`, `Leans toward the stop`, `Strongly toward the target`, or `Strongly toward the stop`).

## Steps
1. Read the trade plan (`symbol`, `date`, `entry`, `entry_time`, `stop`, `target`, `flat_by`) from `trader-exit`.
2. Run the 10,000-path replay and the historical session replay with a fixed seed, and log any parameter search try in the multiple-testing counter.
3. Report in order:
   - `target first %`, `stop first %`, `neither %` (still open at `flat_by`), and `green %`,
   - median and 5th–95th percentile price at `flat_by`,
   - average raw `R` and average net P&L per trade after full transaction costs and slippage,
   - the real past-session history record (`triggered`, `target`, `stop`, `neither`, average `R`, net after costs),
   - the one-line verdict and the seed used.
4. State plainly that the replay is built from recent bars, not a prediction, and hand off to `trader-budget` and `trader-risk` only if the user chooses to proceed.

## Guardrails
- Never round a coin flip or negative-after-cost setup into an edge.
- Never use unclosed bars, today's bars, or locked holdout data in the historical pool.
- Never place or size an order in this step.
