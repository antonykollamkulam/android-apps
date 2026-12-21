package com.example

import com.example.data.ContentRepo
import java.io.File

/** Reads bundled assets on the JVM. The GM library is generated at build time from ../content, so fall back to it. */
object TestContent {
    private val gmMap = mapOf("gm/library.json" to "gm_library.json", "gm/library.pgn" to "gm_library.pgn")
    fun read(path: String): String {
        val candidates = listOfNotNull(
            File("src/main/assets/$path"),
            File("build/generated/gmassets/$path"),
            gmMap[path]?.let { File("../../content/$it") },
        )
        return candidates.firstOrNull { it.exists() }?.readText() ?: throw java.io.FileNotFoundException(path)
    }
    val repo by lazy { ContentRepo(::read) }
    const val SF19 = "/opt/tools/sf/stockfish/stockfish-linux-x86-64-universal"
}
