---
name: trader-pelosi
description: >-
  Use when tracking public politician or corporate insider stock-trade
  disclosures (Congressional STOCK Act PTR filings or exchange insider PIT/SAST
  filings) and parsing filing PDFs into structured rows.
---
# Trader Disclosure & Pelosi Tracker (`trader-pelosi`)

Track public stock-trade disclosures by lawmakers and corporate insiders (US House Clerk Periodic Transaction Reports under the STOCK Act, Senate eFD reports, or exchange insider/promoter PIT & SAST disclosures) and parse each filing into structured rows.

## Steps
1. Fetch the official public disclosure index (House Clerk `FD.zip` PTR index or exchange PIT/SAST/bulk-deal feed) and filter by member/insider name, ticker, or filing date.
2. Alert once per newly posted filing and extract each transaction directly from the primary filing PDF/notice: filer, owner (member, spouse, dependent, promoter/director), asset type (common shares vs. options with strike and expiry), buy/sell/exercise, transaction date, filing date, reported amount or share count, and disclosure delay in days.
3. Flag any disclosed transaction that touches a symbol currently held or on the active watchlist.
4. State the disclosure lag plainly on every report (up to 45 days for US Congressional PTRs; 2 trading days for SEBI PIT disclosures): public disclosures record past trades, not inside information or a trade signal.

## Guardrails
- Quote the primary filing and exact amount ranges, never third-party tracker estimates.
- Never copy options trades or place an order from a disclosure; any trade idea must still pass the scanner, entry, exit, Time Machine, budget, risk, and explicit user approval gates.
