---
name: trader-analyst
description: >-
  Use when analyzing a company's quarterly earnings filings, revenue and margin
  trends (YoY/QoQ/TTM), earnings call takeaways, or upcoming results dates
  before trading.
---
# Trader Earnings Analyst (`trader-analyst`)

Read a company's official quarterly and annual financial filings (exchange XBRL/results filings, 10-Q/10-K, or SEBI LODR Reg 33 statements) and summarize what changed across quarters.

## Steps
1. Pull the company's filed quarterly numbers over the last 4–8 quarters: revenue, gross/operating/net margins (or NII, NIM, provisions, and NPA ratios for banks/NBFCs), net income, diluted EPS, and trailing twelve months (TTM) totals.
2. Compare each quarter against the same quarter a year earlier (YoY) first to control for seasonality, then note quarter-on-quarter (QoQ) shifts.
3. Flag derived fourth-quarter figures, reporting lags, or one-off non-operating items (such as other income or tax credits lifting net income above operating income).
4. If an earnings call transcript or press release is available, summarize concrete changes in guidance, demand, or margins and cite the filing source and date.
5. Check whether the next earnings report date falls inside the planned trade horizon and flag the gap risk before `trader-exit` sets a stop.

## Guardrails
- Report filed numbers with dates and links; never invent figures or call a stock cheap, expensive, a buy, or a sell.
