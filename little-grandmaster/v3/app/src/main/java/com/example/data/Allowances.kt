package com.example.data

/** Pure rules for today's minutes and an optional game count. Defaults add nothing. */
object Allowances {
    fun minutesUsed(p: Progress) = p.secondsToday / 60
    fun minutesCap(p: Progress) = p.dailyLimitSeconds / 60
    fun minutesLeft(p: Progress) = (minutesCap(p) - minutesUsed(p)).coerceAtLeast(0)
    fun overDay(p: Progress) = p.secondsToday >= p.dailyLimitSeconds

    fun gamesCap(p: Progress) = if (p.gamesPerDay <= 0) null else p.gamesPerDay + p.bonusGamesToday
    fun gamesUsed(p: Progress) = p.gamesFinishedToday
    fun gamesLeft(p: Progress): Int? = gamesCap(p)?.let { (it - gamesUsed(p)).coerceAtLeast(0) }

    /** One sentence, or null when a new counted game is allowed. */
    fun blockReason(p: Progress): String? {
        val games = gamesLeft(p)
        if (games != null && games <= 0 && p.oneExtraGame != "armed") return "A new game is waiting on the daily game count (${gamesUsed(p)} of ${gamesCap(p)} used)."
        if (p.playQuotaMinutes > 0 && p.playSecondsToday >= p.playQuotaMinutes * 60 && p.oneExtraGame != "armed")
            return "A new game is waiting on playing minutes (0 left)."
        if (overDay(p) && p.oneExtraGame != "armed") return "The day's active minutes are used up (${minutesUsed(p)} of ${minutesCap(p)})."
        return null
    }

    fun canStartNewMatch(p: Progress) = blockReason(p) == null || p.oneExtraGame == "armed"

    /** The same unfinished match may resume. A different match needs a free slot or an armed grant. */
    fun canEnter(p: Progress, matchId: String) =
        Checkpoints.ai(p)?.id == matchId || Checkpoints.twoPlayer(p)?.id == matchId || canStartNewMatch(p)

    /** First legal move of a granted match spends the grant once. */
    fun noteFirstMove(p: Progress, matchId: String) {
        if (p.oneExtraGame == "armed") {
            p.oneExtraGame = "consumed"
            p.oneExtraMatchId = matchId
        }
    }

    /**
     * A game is counted when its first move is played, not when it ends (D-13, N-10): start, Leave, start again can no longer
     * get past the daily game count. A game that is resumed, a game left without a move, and a grown-up game are never counted.
     * The saved number keeps its old name [Progress.gamesFinishedToday] so older builds still read the save; it now means "games begun today".
     */
    fun noteStarted(p: Progress, countGame: Boolean = true) { if (countGame) p.gamesFinishedToday++ }

    /** A game ended. Settles an armed grant; never changes the count (it was counted at its first move). */
    fun noteFinished(p: Progress, matchId: String) {
        if (p.oneExtraMatchId == matchId && p.oneExtraGame == "armed") {
            p.oneExtraGame = "consumed"
            p.oneExtraMatchId = matchId
        }
    }

    fun armGrant(p: Progress) { p.oneExtraGame = "armed"; p.oneExtraMatchId = "" }

    /** Splits [parts] (seconds) into whole minutes that add up to the rounded total (largest remainder). */
    fun minuteParts(parts: List<Int>): List<Int> {
        val total = Math.round(parts.sum() / 60.0).toInt()
        val floors = parts.map { it / 60 }.toMutableList()
        var short = total - floors.sum()
        val order = parts.indices.sortedByDescending { parts[it] % 60 }
        for (i in order) { if (short <= 0) break; floors[i]++; short-- }
        return floors
    }

    fun usageLine(p: Progress): String {
        val used = minutesUsed(p)
        if (!p.usageSplit) return "Today's earlier minutes are one total, not split into class, play, and other. $used of ${minutesCap(p)} active minutes used."
        val parts = listOf(p.classSecondsToday, p.playSecondsToday, p.otherSecondsToday)
        val m = minuteParts(parts)
        val split = parts.sum()
        val earlier = ((p.secondsToday - split).coerceAtLeast(0)) / 60
        val earlierText = if (earlier > 0) " Another $earlier min was counted earlier today, before the split." else ""
        return "Class ${m[0]} min · Play ${m[1]} min · Other ${m[2]} min.$earlierText $used of ${minutesCap(p)} used."
    }
}
