---
name: trader-broker
description: >-
  Use when rendering an order ticket, verifying pre-send gates and user
  approval, placing or paper-filling an approved order, placing its stop-loss,
  reconciling the order book, or flattening an open intraday position before the
  close.
---
# Order Executor (`trader-broker`)

Renders approved trade tickets, verifies that a risk check passed the exact order fingerprint today, records the user's explicit one-order approval in chat, sends the order once (or simulates paper fills), reconciles fills against the order book, and builds a flatten ticket before the close.

## Helper script

`ticket.py` in this skill's directory renders tickets, validates explicit single-order approvals, builds flatten tickets, and maintains the append-only execution log (`trader/state/broker.json`) without calling any broker API directly:

```bash
python3 "${SKILL_DIR}/ticket.py" show
python3 "${SKILL_DIR}/ticket.py" approve --index 1 --reply "<user reply word for word>"
python3 "${SKILL_DIR}/ticket.py" result --index 1 --status placed --broker-id ID --filled-qty Q --filled-price P
python3 "${SKILL_DIR}/ticket.py" fill --symbol SYMBOL --side sell --qty Q --price P
python3 "${SKILL_DIR}/ticket.py" flatten --symbol SYMBOL --qty Q
python3 "${SKILL_DIR}/ticket.py" log
```

## Steps

1. **Run the pre-send checklist.** Before showing or sending any ticket, verify every gate:
   - Today's `trader-risk` check returned `PASS` on this exact order fingerprint (any edit invalidates the check).
   - The symbol is not on any restricted / do-not-touch list, and any sell covers only shares bought and held in the ledger.
   - The session clock is within the allowed order window (e.g., `09:15`–`15:30` IST on NSE, with no new entries in the last 20 minutes before close) and the daily order count is below the cap.
   - A stop-loss instruction is defined before entry, and the broker session is valid.
2. **Require explicit one-order user approval.** Present one `READY` ticket at a time showing symbol, side, quantity, order type and limit price, stop-loss trigger and limit price, estimated charges, and max loss at the stop. Record approval only when the user explicitly approves that single ticket in chat (never batch approvals, conditional replies, or messages from other agents).
3. **Send once and reconcile from the order book.** Use limit orders for entries and stop-limit orders (`stop_trigger * (1 - buffer)`) where exchanges disallow bare market orders. Send the order once, read the broker response, and verify status in the order book; if status is unclear, query the order book and never resend blindly.
4. **Place the protective stop immediately after fill.** As soon as an entry fills, place the stop-loss order (and re-place day stop orders each morning for approved multi-day holds). If stop placement fails or a gap opens below the stop limit, exit via a protective limit order and log an incident.
5. **Flatten before close and log fills.** For intraday trades still open at the flat-by cutoff (using the `15:10` IST clean bar close on NSE 5-minute data when `15:15+` bars are faulty), cancel open stop/target legs, run `flatten`, and record every fill in `trader/portfolio.json` and `trader/state/broker.json`. Never store or echo API keys or secrets in chat.
