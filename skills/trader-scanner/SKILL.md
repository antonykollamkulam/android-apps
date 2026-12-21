---
name: trader-scanner
description: >-
  Use when scanning stock charts or a watchlist for daily setups (20-day
  breakout, bull flag, 20-DMA reclaim, RSI oversold bounce) or intraday 5-minute
  opening-range breakouts (ORB).
---
# Chart Scanner (`trader-scanner`)

Scans a stock universe or watchlist for daily closing-price setups and intraday opening-range breakouts (ORB) on 5-minute bars, writing candidate hits to `trader/watchlist.json`. A scan lists charts that match a mechanical rule; a setup is a hypothesis, never a signal or an order.

## Helper script

`scan.py` in this skill's directory runs standard-library Python checks on live or saved chart data:

```bash
python3 "${SKILL_DIR}/scan.py" universe
python3 "${SKILL_DIR}/scan.py" daily --symbols SYM1,SYM2
python3 "${SKILL_DIR}/scan.py" orb --at HH:MM --or-minutes 15
```

## Steps

1. **Select universe and session window.** Load the target symbol list (or build `trader/universe.txt`). On NSE cash equities, query by exact NSE symbol (`09:15`–`15:10` IST clean 5-minute window, 72 bars/day) and cross-check the latest close and cumulative volume against a live quote source so instrument mismatches and missing bars are flagged as `MISSING` and skipped.
2. **Run pre-market / post-close daily scan (`daily`).** Check completed daily closes only (never an incomplete intraday daily bar) for:
   - `breakout_20d`: last close above every close of the prior 20 sessions.
   - `bull_flag`: >10% rise over the 10 sessions before the last 5, followed by 5 closes within a 5% range.
   - `reclaim_ma20`: prior close below the 20-day SMA and latest close above it.
   - `oversold` / `oversold_bounce`: 14-period Wilder RSI < 30 (or < 30 yesterday and higher close today).
3. **Run intraday opening-range breakout scan (`orb`).** Define the opening range over the first `N` minutes of the session (default 15 minutes: the first three completed 5-minute bars). Flag a hit only when a subsequent **completed** 5-minute bar closes strictly above the opening-range high, and verify every 5-minute bar from the open to the cutoff is present.
4. **Write and report.** Save hits to `trader/watchlist.json` with source and timestamp, and pass candidates to news/event checks and entry timing before any trade plan is created. Never place orders from this skill.
