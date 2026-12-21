---
name: NSE Insider Tracker
description: >-
  When the user asks to track insider buying or selling, promoter transactions,
  pledge changes, SAST filings, or bulk and block deals in NSE/Indian stocks.
---
# NSE Insider and Bulk/Block Deal Tracker

Monitor public insider-trading disclosures (SEBI PIT Regulation 7(2)), substantial acquisition filings (SEBI SAST), and exchange Bulk & Block Deal reports for watched stocks.

## Core Rules
- **Public disclosures are lagging history, not inside information.** Under SEBI PIT Reg 7(2), promoters, directors, and designated persons disclose trades within 2 trading days of the transaction reaching the threshold. Always report both the transaction date and the exchange dissemination timestamp, plus the lag in days.
- **Quote the primary exchange filing.** Use the official NSE/BSE PIT, SAST, and Bulk/Block deal feeds rather than third-party summaries.
- **Distinguish transaction types.** Clearly separate open-market purchases and sales from ESOP allotments/exercises, off-market inter-se promoter transfers, gifts, pledge creation, pledge invocation, and pledge release.
- **Never treat a disclosure as an automatic buy or sell signal.** A disclosure is historical context only; any trade still requires its own strategy setup, event-risk check, risk sizing, and explicit user approval.

## Steps
1. **Fetch the latest exchange disclosures** for the target symbols or universe:
   - SEBI PIT Reg 7(2) continual disclosures (`corporates-pit`)
   - SEBI SAST disclosures (`corporates-sast`)
   - Daily NSE Bulk Deals and Block Deals
2. **Filter and classify each row** by acquirer/disposer category (`Promoter`, `Promoter Group`, `Director/KMP`, `Employee/Designated Person`, `Institutional`), mode (`Market Purchase`, `Market Sale`, `ESOP`, `PledgeCreated`, `PledgeInvoked`, `PledgeReleased`, `Inter-se Transfer`), security type, quantity, value, trade date, and filing timestamp.
3. **Deduplicate against prior runs** so each filing is alerted once, flagging any open-market promoter/KMP buy or sell, any pledge invocation, or any bulk/block deal in a watched stock.
4. **Report each disclosure with its exact link, trade date, filing date, and reporting delay**, and state plainly that it is a lagging public filing rather than a trade signal.
