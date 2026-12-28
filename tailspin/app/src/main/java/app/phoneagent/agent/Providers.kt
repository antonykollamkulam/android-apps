package app.phoneagent.agent

/** The four planners. The person brings their own key. Phone Agent does not sign them up. */
enum class Provider(val id: String, val label: String, val wiredModel: String) {
    GEMINI("gemini", "Gemini", "gemini-2.5-flash"),
    GROK("grok", "Grok", "grok-3"),
    OPENAI("openai", "OpenAI", "gpt-4o-mini"),
    CLAUDE("claude", "Claude", "claude-3-5-haiku-latest"),
    ;

    companion object {
        fun fromId(id: String?): Provider = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}
