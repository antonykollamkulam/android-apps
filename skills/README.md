# Skills

Assistant skills, one folder per skill. Each folder has a `SKILL.md` that describes when to use the skill and the steps to follow. Some also include helper scripts.

## Download

All skills in one zip: **[robo-skills-20261221.zip](https://github.com/antonykollamkulam/android-apps/releases/download/skills-v1.0/robo-skills-20261221.zip)** ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/skills-v1.0)).

## How to use

Copy a skill folder into your assistant's skills directory, then ask for the task in plain words (for example, "analyse this company's quarterly results"). The skill's description says when it applies.

## Astrophotography

| Skill | What it does |
|---|---|
| [narrowband-nebula-processing](narrowband-nebula-processing/) | Processes a stacked smart-telescope FITS (Dwarf 3, Seestar) of a nebula shot through a duo-band (Ha + OIII) filter, without inventing detail. |

## Trading and NSE research

These skills help an assistant research and check trades. They are informational tools, not financial advice.

| Skill | What it does |
|---|---|
| [nse-earnings-analyst](nse-earnings-analyst/) | Analyses a company's quarterly earnings, revenue, margins, EPS growth and results dates on NSE. |
| [nse-insider-tracker](nse-insider-tracker/) | Tracks insider buying or selling, promoter transactions, pledge changes, SAST filings and bulk/block deals. |
| [nse-news-monitor](nse-news-monitor/) | Checks breaking news, exchange filings, corporate actions and surveillance status for NSE stocks. |
| [trade-risk-and-replay-check](trade-risk-and-replay-check/) | Sizes a trade ticket from a desk ledger, checks pre-trade risk limits and halts, and gates a 10,000-path intraday replay. |
| [trader-scanner](trader-scanner/) | Scans charts or a watchlist for daily and intraday setups. |
| [trader-news](trader-news/) | Checks news, filings, corporate actions and earnings blackouts for a watchlist. |
| [trader-entry](trader-entry/) | Times an intraday entry bar by bar. |
| [trader-exit](trader-exit/) | Sets stop-loss, profit target and flat-by exit time. |
| [trader-budget](trader-budget/) | Sizes a trade into whole shares from budget and max loss. |
| [trader-risk](trader-risk/) | Runs the pre-trade risk gate. |
| [trader-broker](trader-broker/) | Renders an order ticket, checks approval gates and records results. |
| [trader-alerts](trader-alerts/) | Sets and checks price alerts and market clock reminders. |
| [trader-analyst](trader-analyst/) | Analyses quarterly earnings before trading. |
| [trader-pelosi](trader-pelosi/) | Tracks public politician and corporate insider trade disclosures. |
| [trader-timemachine](trader-timemachine/) | Replays a planned trade 10,000 times from recent intraday bars. |

## Attribution

The `trader-*` skills are adapted from [Jakeschincariol/day-trader-skill](https://github.com/Jakeschincariol/day-trader-skill), which is MIT licensed. Its license is kept in [LICENSE-day-trader-skill.txt](LICENSE-day-trader-skill.txt).
