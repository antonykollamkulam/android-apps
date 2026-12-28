package app.phoneagent.agent

data class Step(
    val op: String,
    val app: String? = null,
    val text: String? = null,
    val direction: String? = null,
    val ms: Long? = null,
    val feature: String? = null,
)

data class ParseResult(val steps: List<Step>?, val error: String?)

/**
 * Short commands run on the phone with no model. A request this grammar does not know needs
 * the model the person picked, and that model's own key.
 */
object CommandParser {
    const val HELP =
        "Tailspin understands short commands: open <app>, tap <text>, type <text>, scroll up, scroll down, go back, go home, and read the screen. " +
            "Guide without tapping: where is dark mode, circle dark mode, note check the total, clear. " +
            "Phone features you turned on: volume up, brightness down, open the camera, recents. " +
            "Join steps with the word then. Say stop to halt. Say book train ticket and Tailspin asks where. " +
            "Anything else needs the model you picked in Model, and your own key."

    private val splitter = Regex("""\s+then\s+|\n+""", RegexOption.IGNORE_CASE)
    private val openRe = Regex("""^(?:please\s+)?(?:open|launch|start)\s+(?:the\s+)?(.+?)(?:\s+app)?$""", RegexOption.IGNORE_CASE)
    private val tapRe = Regex("""^(?:please\s+)?(?:tap|press|click)\s+(?:on\s+)?(?:the\s+)?(.+?)(?:\s+button)?$""", RegexOption.IGNORE_CASE)
    private val typeRe = Regex("""^(?:please\s+)?type\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val writeRe = Regex("""^(?:please\s+)?(?:write|label|annotate)\s+(.+)$""", RegexOption.IGNORE_CASE)
    private val swipeRe = Regex("""^(?:please\s+)?swipe\s+(left|right|up|down)$""", RegexOption.IGNORE_CASE)
    private val undoRe = Regex("""^(?:please\s+)?(?:undo(?:\s+that)?|that was wrong)$""", RegexOption.IGNORE_CASE)
    private val enlargeRe = Regex(
        """^(?:please\s+)?(?:enlarge(?:\s+(?:it|the\s+note|the\s+mark))?|make\s+(?:it|the\s+note|the\s+mark)\s+bigger|bigger)$""",
        RegexOption.IGNORE_CASE,
    )
    private val colourRe = Regex(
        """^(?:please\s+)?(?:recolour|recolor|colour|color|make\s+(?:it|the\s+mark|the\s+note))\s+(red|green|blue|yellow|black|white|ink)$""",
        RegexOption.IGNORE_CASE,
    )
    private val eraseRe = Regex("""^(?:please\s+)?erase(?:\s+(?:it|that|the\s+mark|the\s+note))?$""", RegexOption.IGNORE_CASE)
    private val playRe = Regex("""^(?:please\s+)?play(?:\s+the\s+video)?$""", RegexOption.IGNORE_CASE)
    private val pauseMediaRe = Regex("""^(?:please\s+)?pause(?:\s+the\s+video)?$""", RegexOption.IGNORE_CASE)
    private val seekRe = Regex(
        """^(?:please\s+)?(?:(?:seek|skip)\s+(forward|back|backward)|rewind)(?:\s+the\s+video)?$""",
        RegexOption.IGNORE_CASE,
    )
    private val scrollRe = Regex("""^(?:please\s+)?scroll\s+(up|down)$""", RegexOption.IGNORE_CASE)
    private val backRe = Regex("""^(?:please\s+)?(?:go\s+back|back)$""", RegexOption.IGNORE_CASE)
    private val homeRe = Regex("""^(?:please\s+)?(?:go\s+home|home)$""", RegexOption.IGNORE_CASE)
    private val readRe = Regex(
        """^(?:please\s+)?(?:read(?:\s+the)?\s+screen|describe(?:\s+the)?\s+screen|what(?:'s| is)\s+on\s+(?:the\s+)?screen)$""",
        RegexOption.IGNORE_CASE,
    )
    private val shotRe = Regex("""^(?:please\s+)?(?:screenshot|take\s+a\s+screenshot)$""", RegexOption.IGNORE_CASE)
    private val followRe = Regex(
        """^(?:please\s+)?(?:can\s+you\s+)?(?:turn\s+(?:it|that)\s+on|turn\s+(?:it|that)\s+off|do\s+(?:it|that))(?:\s+for\s+me)?\??$""",
        RegexOption.IGNORE_CASE,
    )
    private val turnRe = Regex(
        """^(?:please\s+)?(?:can\s+you\s+)?(?:turn\s+on|enable|turn\s+off|disable)\s+(?:the\s+)?(.+?)(?:\s+for\s+me)?\??$""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(command: String): ParseResult {
        val chunks = command.replace("\r\n", "\n")
            .split(splitter)
            .map { it.trim().trimEnd('.') }
            .filter { it.isNotEmpty() }
        if (chunks.isEmpty()) return ParseResult(null, HELP)
        val steps = ArrayList<Step>()
        for (chunk in chunks) {
            val step = one(chunk) ?: return ParseResult(null, "I don't understand \"$chunk\".\n\n$HELP")
            steps.add(step)
        }
        return ParseResult(steps, null)
    }

    private val stopRe = Regex("""^(?:please\s+)?stop$""", RegexOption.IGNORE_CASE)

    fun one(chunk: String): Step? {
        val text = chunk.trim()
        if (stopRe.matches(text)) return Step("stop")
        TrainBooking.parse(text)?.let { return Step("train", text = it.destination) }
        GuideIntent.parse(text)?.let { return it }
        if (eraseRe.matches(text)) return Step("erase")
        if (enlargeRe.matches(text)) return Step("mark", direction = "enlarge")
        colourRe.matchEntire(text)?.let { return Step("mark", text = it.groupValues[1].lowercase(), direction = "color") }
        writeRe.matchEntire(text)?.let { return Step("guide", text = it.groupValues[1].trim(), direction = "note") }
        PhoneFeatures.parse(text)?.let { return it }
        if (followRe.matches(text)) return Step("tap", text = "@last")
        turnRe.matchEntire(text)?.let {
            return Step("tap", text = it.groupValues[1].trim().trimEnd('?'))
        }
        openRe.matchEntire(text)?.let { return Step("open", app = it.groupValues[1].trim()) }
        tapRe.matchEntire(text)?.let { return Step("tap", text = it.groupValues[1].trim()) }
        typeRe.matchEntire(text)?.let { return Step("type", text = it.groupValues[1]) }
        swipeRe.matchEntire(text)?.let { return Step("swipe", direction = it.groupValues[1].lowercase()) }
        if (undoRe.matches(text)) return Step("undo")
        if (playRe.matches(text)) return Step("media", direction = "play")
        if (pauseMediaRe.matches(text)) return Step("media", direction = "pause")
        seekRe.matchEntire(text)?.let {
            val which = it.groupValues[1].lowercase()
            val direction = if (which == "forward") "seek_forward" else "seek_back"
            return Step("media", direction = direction)
        }
        scrollRe.matchEntire(text)?.let { return Step("scroll", direction = it.groupValues[1].lowercase()) }
        if (backRe.matches(text)) return Step("back")
        if (homeRe.matches(text)) return Step("home")
        if (readRe.matches(text)) return Step("describe")
        if (shotRe.matches(text)) return Step("screenshot")
        return null
    }
}
