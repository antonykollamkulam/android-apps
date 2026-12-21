---
name: trader-entry
description: >-
  Use when timing an intraday entry bar by bar on 1-minute or 5-minute candles
  for an opening-range breakout (ORB) or price-level breakout with volume
  confirmation.
---
# Entry Timer (`trader-entry`)

Watches a candidate setup bar by bar on 5-minute (or 1-minute) candles and identifies the exact completed bar that confirms an entry above the opening-range high or a specified price level. Read-only: it never places an order.

## Helper script

`entry.py` in this skill's directory evaluates live or offline candle files:

```bash
python3 "${SKILL_DIR}/entry.py" check SYMBOL
python3 "${SKILL_DIR}/entry.py" check SYMBOL --setup level --level PRICE --min-volume-x 1.5 --write
python3 "${SKILL_DIR}/entry.py" watch SYMBOL --until HH:MM
python3 "${SKILL_DIR}/entry.py" watchlist
```

## Steps

1. **Define the level.** For `orb`, compute the high and low of the opening range (default first 15 minutes = first three completed 5-minute bars). For `level`, use the specified breakout price.
2. **Wait for a completed bar close.** Only completed bars on the interval grid count; an intra-bar wick above the level or an unclosed forming bar is not a trigger. On NSE 5-minute data, ignore bars after `15:10` IST (where closing auction artifacts distort volume and price) and respect the no-new-entries cutoff before the close.
3. **Check volume confirmation (optional).** When `--min-volume-x` is set, require the trigger bar's volume to be at least that multiple of the opening-range average bar volume, and reject any bar with null or zero volume.
4. **Record and hand off.** Report `waiting` (with distance to the level), `triggered` (with bar close time, close price, source, and timestamp, written to `trader/entry.json`), `expired`, or `no-data`. Hand off a triggered entry to the exit planner (`trader-exit`) to set stop and target before any sizing or risk check.
