---
name: trader-exit
description: >-
  Use when setting a trade's stop-loss, R-multiple profit target, risk per
  share, and mandatory flat-by exit time before entering or sizing a position.
---
# Trader Exit Planner (`trader-exit`)

Define the exact stop-loss, profit target, risk per share, and forced flat-by time before entering any trade.

## Helper script

`exit.py` in this skill's directory computes stop, target, risk per share, reward:risk, and mandatory flat-by cutoff and writes `trader/plan.json` (read by `trader-alerts/alerts.py add --from-plan`):

```bash
python3 "${SKILL_DIR}/exit.py" plan --from trader/entry.json --stop-rule or-mid --target-r 1.5 --write
python3 "${SKILL_DIR}/exit.py" plan --symbol RELIANCE.NS --entry 1320.50 --stop-rule pct:1.5 --target-r 2 --flat-by 15:10 --write
```

## Stop and target rules
1. **Stop-loss options** (chosen before entry, never widened after entry):
   - `or-mid`: midpoint of the opening range, rounded down away from entry.
   - `or-low`: low of the opening range, rounded down away from entry.
   - `atr:K`: `K` times the 14-bar ATR below entry on completed bars up to the entry bar.
   - `pct:X` or `price:X`: fixed percentage or explicit technical structure level below entry.
2. **Target options**:
   - Multiple of initial price risk `R = entry - stop` (e.g., `1R`, `1.5R`, `2R`), or an explicit target price above entry.
3. **Forced intraday flat-by time**:
   - Every intraday plan carries a mandatory flat-by clock time before the close (using the last clean bar before close if closing bars have feed faults), with no overnight hold unless the strategy is an approved multi-day book.

## Steps
1. Read the triggered (or planned) entry price, bar time, and opening range from `trader-entry`.
2. Compute `stop`, `risk_per_share = entry - stop`, `target`, `reward_risk = (target - entry) / (entry - stop)`, and `flat_by`.
3. Refuse the plan with a plain reason if:
   - `stop >= entry` or `target <= entry`,
   - `risk_per_share` is less than `0.05%` of entry (too tight to survive normal spread/noise),
   - the entry time is at or after `flat_by`.
4. Output the complete exit plan and hand off to `trader-timemachine` to simulate the trade's odds before sizing.

## Guardrails
- A stop-loss is a plan, not a guarantee; gaps or fast markets can fill past the stop price (use a stop-limit buffer where required).
- Never widen a stop to make a trade look acceptable.
