package app.phoneagent.agent

/** Shrink a crop only when doing so is faster than encoding the crop as it is. */
object ShrinkChoice {
    fun shrink(shrinkMs: Long, plainMs: Long): Boolean = shrinkMs >= 0 && shrinkMs < plainMs
}
