---
name: trader-alerts
description: >-
  Use when setting or checking price alerts (stop, target, percent move), market
  clock status, or flat-by-close reminders for open or planned trades.
---
# Price Alerts (`trader-alerts`)

Monitors active trade levels (stop-loss, target, percentage move from prior close) and session clock milestones (opening bell and flat-by-close cutoff), ringing once per rule and writing fresh quotes to `trader/prices.json`. Alerts are informational only and never send orders.

## Helper script

`alerts.py` in this skill's directory manages alert rules and quote snapshots:

```bash
python3 "${SKILL_DIR}/alerts.py" clock
python3 "${SKILL_DIR}/alerts.py" add --from-plan
python3 "${SKILL_DIR}/alerts.py" add --symbol SYMBOL --stop PRICE
python3 "${SKILL_DIR}/alerts.py" add --symbol SYMBOL --target PRICE
python3 "${SKILL_DIR}/alerts.py" add --at HH:MM --label "flat by close" --before-close
python3 "${SKILL_DIR}/alerts.py" check
python3 "${SKILL_DIR}/alerts.py" quote --holdings --write
```

## Steps

1. **Arm alerts from the trade plan.** As soon as `trader/plan.json` is written, create three date-scoped alerts: the stop level (`below`), the target level (`above`), and the session `flat by close` cutoff (`time`, e.g., `15:10` IST on NSE 5-minute data to avoid faulty closing bars, or `15:55` ET on US equities).
2. **Check quotes with provenance.** Fetch the latest quote for each watched symbol, record its source and timestamp in `trader/prices.json`, and reject quotes older than 15 minutes for sizing or risk checks.
3. **Evaluate and notify once.** Trigger each rule at most once (recording state in `trader/state/alerts.json` unless re-armed) and report which level or clock milestone hit so the operator or execution workflow can verify fills or flatten open positions with explicit approval.
