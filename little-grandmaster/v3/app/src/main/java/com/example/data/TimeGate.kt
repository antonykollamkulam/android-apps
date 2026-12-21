package com.example.data

/**
 * The one place that decides whether something NEW may start (v3.2).
 *
 * Rules (the owner's, in plain words):
 *  - A game, lesson or puzzle that is already running is never stopped, covered or frozen by the clock.
 *  - When today's minutes are used up (or a games-per-day count is reached) only a NEW game, lesson, puzzle or session waits.
 *  - A grown-up can add or remove time at any moment; the decision reads the live save, so it changes on the next frame.
 *  - Resuming a saved game is always allowed. Time spent after the limit is counted as overtime.
 */
object TimeGate {
    /** What the child is trying to start. */
    enum class Kind { GAME, LESSON }

    /** Why a start is blocked. [message] is one kid-sized sentence for the card; [timeUp] decides which picture and extra choices show. */
    data class Block(val timeUp: Boolean, val gameCount: Boolean, val message: String)

    fun minutesLeft(p: Progress): Int = ((p.dailyLimitSeconds - p.secondsToday).coerceAtLeast(0) + 59) / 60
    fun secondsLeft(p: Progress): Int = (p.dailyLimitSeconds - p.secondsToday).coerceAtLeast(0)
    fun isTimeUp(p: Progress) = p.secondsToday >= p.dailyLimitSeconds

    /** Null when a new [kind] of thing may start now. */
    fun blockFor(p: Progress, kind: Kind, adultPlay: Boolean = false): Block? {
        if (adultPlay) return null
        val armed = p.oneExtraGame == "armed"
        if (kind == Kind.GAME) {
            if (armed) return null
            val left = Allowances.gamesLeft(p)
            if (left != null && left <= 0) return Block(false, true, "That was the last game for today.")
            if (p.playQuotaMinutes > 0 && p.playSecondsToday >= p.playQuotaMinutes * 60) return Block(true, false, "Play time is used up for today.")
        }
        if (isTimeUp(p)) return Block(true, false, "Today's chess time is used up.")
        return null
    }

    /** A saved game may always be resumed (counted as overtime when time is up). */
    fun canResume(@Suppress("UNUSED_PARAMETER") p: Progress) = true

    /** Games may be started while time is left. */
    fun canStartGame(p: Progress, adultPlay: Boolean = false) = blockFor(p, Kind.GAME, adultPlay) == null
    fun canStartLesson(p: Progress, adultPlay: Boolean = false) = blockFor(p, Kind.LESSON, adultPlay) == null

    /** Clamp for the every-day limit, in minutes. */
    const val MIN_DAILY = 5
    const val MAX_DAILY = 240
    fun clampDaily(m: Int) = m.coerceIn(MIN_DAILY, MAX_DAILY)
    /** Today-only extra is signed; it may reduce today down to 0 minutes total but not beyond. */
    fun clampExtra(p: Progress, extra: Int) = extra.coerceIn(-p.baseMinutes, MAX_DAILY)

    /** Today-only change. Returns the sentence a grown-up sees (and the child hears, kid-sized). */
    fun addToday(p: Progress, minutes: Int): String {
        val before = p.extraMinutesToday
        p.extraMinutesToday = clampExtra(p, before + minutes)
        val applied = p.extraMinutesToday - before
        log(p, if (applied >= 0) "Today only: +$applied min" else "Today only: $applied min")
        return when {
            applied > 0 -> "Added $applied minutes for today only. Today's total is ${p.dailyLimitSeconds / 60} minutes."
            applied < 0 -> "Took off ${-applied} minutes for today only. Today's total is ${p.dailyLimitSeconds / 60} minutes. A game in progress is never stopped."
            else -> "Today's total stays at ${p.dailyLimitSeconds / 60} minutes."
        }
    }

    /** Every-day change: the base limit for all coming days (and today). */
    fun changeDaily(p: Progress, minutes: Int): String {
        val before = p.baseMinutes
        p.dailyLimitMinutes = clampDaily(before + minutes)
        val applied = p.dailyLimitMinutes - before
        log(p, "Every day: " + (if (applied >= 0) "+" else "") + "$applied min (now ${p.dailyLimitMinutes})")
        return when {
            applied > 0 -> "Every day is now ${p.dailyLimitMinutes} minutes (up ${applied}). This starts today."
            applied < 0 -> "Every day is now ${p.dailyLimitMinutes} minutes (down ${-applied}). This starts today. A game in progress is never stopped."
            else -> "Every day stays at ${p.dailyLimitMinutes} minutes."
        }
    }

    /** Games allowed today only. May go below zero of the cap: the game in progress still finishes, only new ones wait. */
    fun addGamesToday(p: Progress, n: Int): String {
        if (p.gamesPerDay <= 0) return "Games are not limited, so there is nothing to " + (if (n > 0) "add" else "take off") + ". Use \"Limit to 3 games every day\" first."
        p.bonusGamesToday = (p.bonusGamesToday + n).coerceIn(-p.gamesPerDay, 20)
        log(p, "Today only: " + (if (n > 0) "+$n" else "$n") + " game")
        val cap = Allowances.gamesCap(p) ?: 0
        return "Games today: $cap allowed, ${p.gamesFinishedToday} used. A game in progress is never stopped."
    }

    /** Allows exactly one more NEW game today, however far over the count the day already is. */
    fun addOneGame(p: Progress): String {
        if (p.gamesPerDay > 0) p.bonusGamesToday = maxOf(p.bonusGamesToday + 1, p.gamesFinishedToday + 1 - p.gamesPerDay)
        log(p, "Today only: one more game")
        return "One more game added for today."
    }

    /** A pace tile picks the every-day minutes again (D-09): an earlier every-day change no longer hides it. */
    fun setPace(p: Progress, pace: Pace): String {
        p.pace = pace
        p.dailyLimitMinutes = -1
        log(p, "Pace: ${pace.label} (${pace.minutes} min every day)")
        return "Pace is ${pace.label}. Every day is now ${pace.minutes} minutes."
    }

    /** Every-day game count. 0 = not limited. */
    fun setGamesPerDay(p: Progress, n: Int): String {
        p.gamesPerDay = n.coerceIn(0, 20)
        p.bonusGamesToday = 0
        log(p, if (p.gamesPerDay == 0) "Every day: no game limit" else "Every day: ${p.gamesPerDay} games")
        return if (p.gamesPerDay == 0) "Games are not limited any more, every day." else "Every day allows ${p.gamesPerDay} games. A game in progress is never stopped."
    }

    fun log(p: Progress, text: String) {
        p.parentLog.add("${p.today}|$text")
        while (p.parentLog.size > 30) p.parentLog.removeAt(0)
    }

    /** Words for the Grown-ups screen: "Every day 25 min · Today +10 → 35 min · Used 18 · Left 17". */
    /** Q-22: the same numbers in plain sentences for the add-time sheet (one line each). */
    fun summaryPlain(p: Progress): String {
        val today = p.dailyLimitSeconds / 60
        val extra = when { p.extraMinutesToday > 0 -> " (${p.extraMinutesToday} extra added today)"; p.extraMinutesToday < 0 -> " (${-p.extraMinutesToday} taken off today)"; else -> "" }
        val over = p.overtimeSeconds / 60
        return "Daily limit: ${p.baseMinutes} minutes\nToday's limit: $today minutes$extra\nUsed today: ${p.secondsToday / 60} minutes\n" + if (over > 0) "Over by $over minutes" else "Left today: ${minutesLeft(p)} minutes"
    }
    fun summary(p: Progress): String {
        val extra = if (p.extraMinutesToday == 0) "no change today" else (if (p.extraMinutesToday > 0) "today +" else "today ") + p.extraMinutesToday
        val used = p.secondsToday / 60
        val left = minutesLeft(p)
        val over = p.overtimeSeconds / 60
        return "Every day ${p.baseMinutes} min · $extra → ${p.dailyLimitSeconds / 60} min today · used $used · " + if (over > 0) "over by $over" else "left $left"
    }
}
