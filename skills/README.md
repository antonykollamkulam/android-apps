# 📈 Ask Trading v1.1.0

**Ask Trading** is a set of assistant skills for AI agents. Most of them cover Indian equity (NSE/BSE) and US equity research and trading-desk workflows: reading filings and news, scanning charts, planning entries and exits, sizing positions, running risk checks and reviewing trades. It also includes one astrophotography skill for processing narrowband nebula images from a smart telescope.

A skill is a folder with a `SKILL.md` file. The file tells an AI assistant when the skill applies and which steps and rules to follow. Six skills also include standard-library Python helper scripts. You download the skills, copy them into your assistant's skills folder, and ask for the task in plain words.

**16 skills · 6 helper scripts · one zip · MIT licensed · free**

## ⬇️ Download

**[ask-trading-v1.1.0.zip](https://github.com/antonykollamkulam/android-apps/releases/download/ask-trading-v1.1.0/ask-trading-v1.1.0.zip)** ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/ask-trading-v1.1.0))

The file size and SHA-256 checksum are listed on the [release page](https://github.com/antonykollamkulam/android-apps/releases/tag/ask-trading-v1.1.0).

## 🗂️ Skills included

### 🔎 Research and news

| Skill | What it does |
|---|---|
| [nse-earnings-analyst](https://github.com/antonykollamkulam/android-apps/tree/main/skills/nse-earnings-analyst) | Reads a company's filed quarterly results (revenue, operating margin, profit, EPS) and compares quarters year on year and quarter on quarter. It flags one-off items and checks whether the next results date falls inside a planned trade. |
| [nse-insider-tracker](https://github.com/antonykollamkulam/android-apps/tree/main/skills/nse-insider-tracker) | Tracks public insider and promoter disclosures, pledge changes, SAST filings and bulk or block deals from official NSE/BSE filings, and reports how many days after each trade it was disclosed. |
| [nse-news-monitor](https://github.com/antonykollamkulam/android-apps/tree/main/skills/nse-news-monitor) | Checks exchange announcements, board-meeting notices, corporate actions, ASM/GSM surveillance lists and the F&O ban list for a stock or watchlist. It gives each stock an event-risk verdict: BLACKOUT, CHECK or NONE. |
| [trader-analyst](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-analyst) | Analyses a company's filed quarterly earnings, including revenue and margin trends (year on year, quarter on quarter, trailing twelve months), earnings-call takeaways and upcoming results dates, before trading. |
| [trader-news](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-news) | Checks breaking news, exchange filings, corporate actions and earnings blackout dates for watchlist stocks before taking or holding a trade, and flags stocks moving 3% or more. |
| [trader-pelosi](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-pelosi) | Tracks public stock-trade disclosures by politicians and corporate insiders, parses the filing PDFs into structured rows, and states the disclosure delay for each one. |

### 🧭 Trade planning and risk

| Skill | What it does |
|---|---|
| [trader-scanner](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-scanner) | Scans a watchlist or stock universe for daily setups (20-day breakout, bull flag, 20-day moving-average reclaim, RSI oversold bounce) and intraday 5-minute opening-range breakouts. Supports both US (`ET`) and NSE (`IST`, `.NS`/`.BO`) markets. |
| [trader-entry](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-entry) | Watches a setup bar by bar on 1-minute or 5-minute candles and finds the first completed bar that closes above the opening-range high or a set price level, with optional volume confirmation. Supports US (`ET`) and NSE (`IST`). Read-only and never places an order. |
| [trader-exit](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-exit) | Sets the stop-loss, profit target (as a multiple of the initial risk), risk per share and mandatory flat-by exit time (`exit.py`) before a trade is entered or sized. |
| [trader-timemachine](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-timemachine) | Replays a planned intraday trade 10,000 times using the stock's own recent 5-minute bars, and runs the same rule across past sessions. It reports how often the target or the stop came first, after costs. |
| [trader-budget](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-budget) | Sizes a trade in whole shares from the desk budget, the maximum loss per trade (including brokerage, taxes and slippage), the position cap and a cash buffer. |
| [trader-risk](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-risk) | Runs the pre-trade risk gate (`check.py`) on proposed orders: stop-loss present, position cap, daily, weekly and drawdown loss halts, restricted symbols, event blackouts and capacity caps. Writes fingerprint-matched PASS/REJECT verdicts for `trader-broker`. |
| [trade-risk-and-replay-check](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trade-risk-and-replay-check) | Combines the risk gate, position sizing from the desk ledger and a 10,000-path intraday replay gate into one check to run before paper or live execution. |

### ✅ Execution and review

| Skill | What it does |
|---|---|
| [trader-broker](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-broker) | Shows an order ticket, checks that the risk gate passed and that you approved that one order, records the result or a paper fill, tracks the stop-loss, reconciles the order book and prepares a flatten ticket before the close. Its helper script never calls a broker API. |
| [trader-alerts](https://github.com/antonykollamkulam/android-apps/tree/main/skills/trader-alerts) | Sets and checks price alerts (stop, target, percentage move) and market-clock reminders such as the opening bell and the flat-by-close cutoff for US (`ET`) and NSE (`IST`). Alerts are informational only and never send orders. |

### 🔭 Astrophotography

| Skill | What it does |
|---|---|
| [narrowband-nebula-processing](https://github.com/antonykollamkulam/android-apps/tree/main/skills/narrowband-nebula-processing) | Processes a stacked smart-telescope FITS file (Dwarf 3, Seestar and similar) of an emission or dark nebula shot through a duo-band (Ha + OIII) filter. It uses only the original data and invents no detail. |

## 📦 What's inside the zip

The zip unpacks to one `skills/` folder containing:

- `README.md`: this note
- `LICENSE-day-trader-skill.txt`: Jake Schincariol's MIT licence for the `trader-*` skills
- 16 skill folders, each with a `SKILL.md` (with normalized frontmatter names matching folder names)
- Standard-library Python helper scripts in six of the skill folders:
  - `trader-scanner/scan.py`
  - `trader-entry/entry.py`
  - `trader-exit/exit.py`
  - `trader-risk/check.py`
  - `trader-alerts/alerts.py` and `alerts.example.json`
  - `trader-broker/ticket.py`
- `tests/test_skills.py`: automated regression and end-to-end pipeline tests

## 🛠️ How to install and use

1. Download `ask-trading-v1.1.0.zip` from the link above.
2. Unzip it. You get a `skills/` folder with one subfolder per skill.
3. Copy the skill folders you want into your AI assistant's skills folder. Keep each skill in its own folder, because each one relies on its own `SKILL.md`.
4. Ask for the task in plain words, for example "analyse this company's quarterly results" or "scan my watchlist for 20-day breakouts". The assistant reads the matching `SKILL.md` and follows its steps.
5. To run a helper script, open a terminal in that skill's folder and run, for example, `python3 scan.py --help` to see its commands.

## 📋 Requirements and notes

- **AI assistant:** you need an assistant that can load skills from folders containing a `SKILL.md`. The skills themselves are plain Markdown instructions.
- **Python:** the helper scripts (`scan.py`, `entry.py`, `exit.py`, `check.py`, `alerts.py`, `ticket.py`) need Python 3 and use only the Python standard library.
- **Market data & NSE support:** `scan.py`, `entry.py` and `alerts.py` read free Yahoo Finance chart data (unofficial and can lag) and preserve international exchange suffixes (`.NS`, `.BO`, `M&M.NS`, `BAJAJ-AUTO.NS`). Pass `--market nse` (or let `--market auto` detect `.NS`/`.BO` tickers) for NSE `09:15`–`15:30` IST hours, 2026–2027 NSE holidays, `15:10` IST clean flat-by cutoffs, and `₹` formatting; US stocks use NYSE `09:30`–`16:00` ET hours.
- **Data sources:** the research skills rely on the assistant being able to read official exchange filings and disclosures (NSE/BSE) and cite them with dates and links.
- **Trading desk files:** several trading skills read and write working files in a `trader/` folder, such as the trade plan, watchlist, desk ledger and order log.
- **Astrophotography skill:** it runs in Python and uses packages such as astropy, numpy, photutils, scipy, scikit-image, tifffile and opencv. It also uses command-line tools such as Siril, StarNet++ and GraXpert when they are available.

## ⚠️ Disclaimer

Ask Trading is provided for information and education only. **It is not financial, investment or trading advice**, and it is not a recommendation to buy or sell any security. The skills summarise public information and apply mechanical rules. They cannot predict prices, and past behaviour or replay results do not guarantee future results. A stop-loss is a plan, not a guarantee. Trading and investing involve risk, including the loss of money. **You trade at your own risk** and are responsible for your own decisions. Consider consulting a SEBI-registered investment adviser before acting.

## 📄 Licences

- The skills are released under the [MIT Licence](https://github.com/antonykollamkulam/android-apps/blob/main/LICENSE).
- The `trader-*` skills are adapted from [Jakeschincariol/day-trader-skill](https://github.com/Jakeschincariol/day-trader-skill) and are credited to Jake Schincariol. They keep his MIT licence, included in the zip as `skills/LICENSE-day-trader-skill.txt`.

## 🕘 Version history

Newest first.

### v1.1.0 (28 December 2026)

- **NSE support:** Yahoo NSE/BSE tickers fixed (`.NS`/`.BO` suffixes kept, `M&M.NS` URL-encoded), and a new NSE/IST mode (`--market auto|us|nse`) with 09:15–15:30 IST hours, 2026–2027 NSE holidays, a 15:10 IST flat-by cutoff and `₹` formatting.
- **Order approval fix:** in `ticket.py`, every number in your yes must match the order, so "yes buy 80 shares" no longer confirms an 8-share order. Also fixed a `TypeError` on orders without a limit price, duplicate FIFO lot ids, NaN/infinite values, and declining an order that was already placed.
- **Alerts fixes:** NSE suffixes kept in Yahoo URLs, fallback to Yahoo's query1 host, invalid alert values rejected, reminder times no longer wrap past midnight on early-close days, and unreadable Stooq data gives a clear error.
- **New helper scripts:** `trader-exit/exit.py` and `trader-risk/check.py`, completing scan → entry → exit → risk → ticket → alerts.
- Skill frontmatter names now match their folder names. Added `tests/test_skills.py` (18/18 tests passing).
- Download: [ask-trading-v1.1.0.zip](https://github.com/antonykollamkulam/android-apps/releases/download/ask-trading-v1.1.0/ask-trading-v1.1.0.zip) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/ask-trading-v1.1.0)), 89,500 bytes, SHA-256 `5589d843be1a411c67033301799362f2540a6eb4f7636b2521db78baf2c109be`

### v1.0 (21 December 2026)

- First Ask Trading release on GitHub: assistant skills for trading and NSE research, plus one for astrophotography processing.
- Download: [ask-trading-v1.0.zip](https://github.com/antonykollamkulam/android-apps/releases/download/ask-trading-v1.0/ask-trading-v1.0.zip) ([release page](https://github.com/antonykollamkulam/android-apps/releases/tag/ask-trading-v1.0)), 73,449 bytes, SHA-256 `fbfcb3b1c242b4781cabfba5143e4a423991627ce63535e6b2ad9f7796cda9f2`
