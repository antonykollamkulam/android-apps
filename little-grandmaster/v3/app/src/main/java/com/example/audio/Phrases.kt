package com.example.audio

import com.example.engine.Motif

/**
 * Every fixed sentence the app speaks. tools/make_voice.py pre-records these (plus all lesson, challenge and GM lines)
 * with the Piper voice. A unit test dumps [all] to build/voice_lines.txt for the script.
 */
object Phrases {
    val praise = listOf("Great job!", "Super move!", "You got it!", "Amazing!", "Brilliant!", "Wow, well done!", "That's it!", "Fantastic!", "You're a star!", "Perfect!")
    val oops = listOf("Oops, nice try! Let's look again.", "Almost! Try another move.", "Good try! Have another look.")
    val hintLook = "Here's a clue. Look at the glowing squares."
    val hintArrow = "Follow the arrow!"
    val showMove = "Here's the move. Let's play it together."
    val lessonDone = "Lesson complete! You earned stars!"
    val masteryPass = "You passed the test! A new adventure is open!"
    val masteryFail = "Good effort! Let's practise the tricky ones, then try again."
    val reviewTricky = "Let's practise the tricky ones."
    val restTime = "Great work today! Let's rest our brain. See you tomorrow!"
    val wiggle = "Wiggle break! Stand up, stretch high, and wiggle like a worm!"
    val wiggleDone = "Break over! Ready for more?"
    val newLessonLimit = "That's all the new lessons for today. You can play puzzles or a match!"
    val tapWrong = "Not that one. Keep looking!"
    val tapDone = "You found them all!"
    val starsDone = "You collected every star!"
    val quizWrong = "Hmm, not quite. Try again!"
    val playoutRetry = "Let's try that again. You can do it!"
    val stalemate = "Stalemate. The side to move has no legal move, and the king is not in check. It is a draw."
    val deadPosition = "The pieces that are left cannot deliver checkmate. It is a draw."
    // puzzles
    val puzzleStart = "Find the best move!"
    val puzzleSolved = "Puzzle solved!"
    val puzzleKeepGoing = "Good! Keep going!"
    val dailyDone = "You finished today's puzzles!"
    val reviewEmpty = "Nothing to review right now. Great job!"
    // match
    val matchYourMove = "Your move!"
    val matchWin = "You won! Fantastic game!"
    val matchLose = "Good game! Every game makes you stronger."
    val matchDraw = "It's a draw! Well played."
    val matchTimeUp = "Time's up! Let's look at the game."
    val levelUp = "You're getting stronger! A new bot wants to play."
    val coachThinking = "Coach is looking at your game."
    val coachIntro = "Let's look at this moment!"
    val coachTry = "Can you find a better move? Have a try!"
    val coachNone = "Wow! I couldn't find any big mistakes. Super playing!"
    val coachOutro = "Great job! I added a practice puzzle about this to your review list."
    val coachBetter = "This was the better move."
    val coachYouFoundIt = "Yes! You found the better move!"
    val dangerWarn = "Careful! One of your pieces can be taken."
    // challenges
    val challengeWin = "Challenge complete!"
    val challengeFail = "So close! Want to try again?"
    val botGivesUp = "The bot gives up! You win!"
    // gm
    val gmFind = "Can you find the master's move?"
    val gmAlsoGood = "Wow, that works too! Now watch the move the master played."
    val gmDone = "You finished the game!"
    // nav
    val nav = listOf("Learn", "Puzzles", "Play", "Challenges", "Masters", "Trophy Room", "Grown-ups")
    val newTrophy = "You won a new trophy!"
    val welcome = "Hi! I'm Piper. Let's play chess!"

    // research-driven additions
    val botQueened = "Oh no, the bot made a queen first! Let's try again."
    val thinkFirst = "Hands off! Think first. Look for checks, captures and threats."
    val thinkCandidates = "Tap a piece, then a square, to show the moves you are thinking about."
    val thinkEnterLine = "Now show your plan. Make your move, then guess the reply."
    val thinkGuessReply = "Good! Now move a black piece. What will Black play?"
    val thinkGoodGuess = "You guessed Black's reply. Great thinking!"
    val thinkOtherReply = "Black played something else. Let's keep going!"
    val pageStart = "A new page! Twelve puzzles. Take your time and think first."
    val pageMastered = "Page mastered! A new page is open!"
    val pageGoodDay = "Super page! Do it this well again on another day to master it."
    val pageTryAgain = "Good practice! Try this page again tomorrow."
    val checklist = "Before you move: Check? Capture? Threat?"
    val blunderCheck = "Blunder check! Can one of your pieces be taken after this move?"
    val reviewMark = "Where do you think you made a mistake? Tap the move, or say none."
    val reviewYouSpotted = "Yes! You spotted your mistake. Great self-checking!"
    val reviewCoachSees = "Good try! The coach thinks the biggest mistake was here."
    val reviewSolve = "Now solve it like a puzzle. Find the better move!"
    val sessionStart = "Let's start today's session!"
    val sessionWarmup = "Warm-up! Let's review some puzzles."
    val sessionLesson = "Lesson time!"
    val sessionPage = "Puzzle page time!"
    val sessionGame = "Game time!"
    val sessionDone = "Session complete! Look at all your stars!"
    val squareColour = "Is this square light or dark? No peeking at the board!"
    val knightRoute = "Get the knight to the star in as few hops as you can."
    val woodpecker = "Woodpecker time! Solve these again, faster than last time."
    val gmPieceHint = "Look at your piece with the glowing square."
    val gmSegmentEnd = "Let's stop here and finish this game next time!"
    val gmResume = "Welcome back to this game! Here is where we stopped."
    val extra = listOf(botQueened, thinkFirst, thinkCandidates, thinkEnterLine, thinkGuessReply, thinkGoodGuess, thinkOtherReply, pageStart, pageMastered, pageGoodDay,
        pageTryAgain, checklist, blunderCheck, reviewMark, reviewYouSpotted, reviewCoachSees, reviewSolve, sessionStart, sessionWarmup, sessionLesson, sessionPage,
        sessionGame, sessionDone, squareColour, knightRoute, woodpecker, gmPieceHint, gmSegmentEnd, gmResume)

    // v3.0: Home, two-player pass-and-play, kid help and kid tour
    val homeToday = "Here's today's chess! Tap Start when you're ready."
    val homeAllDone = "You finished every lesson! Try puzzles, a match, or a master game."
    val whiteTurn = "White's turn!"
    val blackTurn = "Black's turn!"
    val twoPlayerStart = "Two players! White goes first. Take turns on the board."
    val sayCheck = "Check!"
    val whiteWins = "Checkmate! White wins! Great game, both of you."
    val blackWins = "Checkmate! Black wins! Great game, both of you."
    val whiteResigned = "White gives up. Black wins! Shake hands."
    val blackResigned = "Black gives up. White wins! Shake hands."
    val drawAgreed = "It's a draw! Shake hands. Well played, both of you."
    val drawGame = "It's a draw! Well played, both of you."
    val kidHelpOpen = "How can I help? Tap a picture to hear about it."
    val kidHelp = listOf(
        "Home" to "Tap Start for today's chess. It picks the lesson for you.",
        "Learn" to "Your map of lessons. Finish one to open the next.",
        "Puzzles" to "Find the best move. Daily puzzles come every day.",
        "Play the computer" to "A whole game against a friendly bot.",
        "Play a person" to "In Play, pick vs a person. Take turns on one screen.",
        "Challenges" to "Win a special position to earn stars.",
        "Masters" to "Watch famous games. Guess the master's move!",
        "Stuck?" to "Tap Hint. Piper the owl gives a clue.",
        "Hear it again" to "Tap the speaker to hear Piper again.",
        "Trophies" to "Stars and trophies you have won.")
    fun kidHelpSpoken(i: Int) = "${kidHelp[i].first}. ${kidHelp[i].second}"
    val kidTour = listOf(
        "Hi! I'm Piper." to "I'm your chess coach. Tap Start on Home and I'll pick today's lesson.",
        "Your map" to "Learn has all your lessons. Each one opens the next.",
        "Puzzles" to "Puzzles are quick brain games. Find the best move!",
        "Need help?" to "Tap the round question mark any time.")
    fun kidTourSpoken(i: Int) = "${kidTour[i].first} ${kidTour[i].second}"
    val mastersHowTo = listOf(
        "Watch a famous game" to "The game plays by itself, move by move.",
        "Guess the master's move" to "The game stops. Can you find the move the master played?",
        "Win stars" to "Every move you find wins a star!")
    fun mastersHowToSpoken(i: Int) = "${mastersHowTo[i].first}. ${mastersHowTo[i].second}"
    val mastersLocked = "This game opens on a later island. Keep going on your map!"
    val brainSquares = "Light or dark? No board! Say if a square is light or dark."
    val brainKnight = "Knight trips! Hop to the star in the fewest moves."
    val v3 = listOf(mastersLocked, brainSquares, brainKnight, homeToday, homeAllDone, whiteTurn, blackTurn, twoPlayerStart, sayCheck, whiteWins, blackWins, whiteResigned, blackResigned, drawAgreed, drawGame,
        kidHelpOpen) + kidHelp.indices.map { kidHelpSpoken(it) } + kidTour.indices.map { kidTourSpoken(it) } + mastersHowTo.indices.map { mastersHowToSpoken(it) }

    // v3.2 lines (read by the device voice; no recorded clip). Kept out of all() on purpose.
    val timeUpNew = "Chess time is up for today. You can finish this one. To start something new, ask a grown-up."
    val gameCountDone = "That was the last game for today. Ask a grown-up if you want one more."
    val twoMinutesLeft = "Two minutes left. Finish what you are doing."
    val wiggleBanner = "Wiggle break! Stand up and stretch. You can keep playing too."

    fun pieceHint(piece: String) = "Look at your $piece!"

    /** Spoken coach explanations use piece names only (no squares) so they can all be pre-recorded. */
    fun coach(motif: Motif, piece: String, target: String): String = when (motif) {
        Motif.MISSED_MATE -> "You could have checkmated right here with your $piece!"
        Motif.ALLOWED_MATE -> "Uh-oh, that move let the other side checkmate. Always ask: what does my opponent want?"
        Motif.HUNG_PIECE -> "Your $target had no friends guarding it, so it could be taken. Let's keep our pieces safe!"
        Motif.MISSED_CAPTURE -> "The $target was free to take! Free pieces are like free candy."
        Motif.MISSED_FORK -> "Your $piece could attack two things at once. That's a fork!"
        Motif.MISSED_PROMOTION -> "Your pawn could march to the end and become a queen!"
        Motif.GENERIC -> "This move was even stronger. Can you see what it attacks?"
    }

    val pieces = listOf("pawn", "knight", "bishop", "rook", "queen", "king", "piece")

    fun all(): List<String> {
        val out = ArrayList<String>()
        out += praise; out += oops
        out += listOf(hintLook, hintArrow, showMove, lessonDone, masteryPass, masteryFail, reviewTricky, restTime, wiggle, wiggleDone, newLessonLimit, tapWrong, tapDone,
            starsDone, quizWrong, playoutRetry, stalemate, puzzleStart, puzzleSolved, puzzleKeepGoing, dailyDone, reviewEmpty, matchYourMove, matchWin, matchLose, matchDraw,
            matchTimeUp, levelUp, coachThinking, coachIntro, coachTry, coachNone, coachOutro, coachBetter, coachYouFoundIt, dangerWarn, challengeWin, challengeFail, botGivesUp,
            gmFind, gmAlsoGood, gmDone, newTrophy, welcome)
        out += nav; out += extra; out += v3
        pieces.forEach { out += pieceHint(it) }
        for (m in Motif.values()) for (a in pieces) for (b in pieces) out += coach(m, a, b)
        return out.distinct()
    }
}
