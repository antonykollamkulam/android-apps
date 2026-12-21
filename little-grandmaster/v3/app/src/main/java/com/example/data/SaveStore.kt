package com.example.data

/**
 * Safe loading of the saved game (v3.2, N-02 / N-01).
 *  - A save that cannot be read as JSON is never thrown away: it is kept under [UNREADABLE] and the last good copy is used.
 *  - Before the first run of v3.2 the save is copied once to [SNAP] (a snapshot the family can keep).
 *  - Every launch refreshes [BAK] with the readable save, so there is always a last good copy.
 * Nothing here deletes anything. Keys live in the same preferences file but outside the progress JSON.
 */
object SaveStore {
    const val KEY = "progress"
    const val BAK = "progress_bak"
    const val SNAP = "progress_pre_v320"
    const val UNREADABLE = "progress_unreadable"
    const val BEFORE_RESET = "progress_before_reset"
    const val BEFORE_RESTORE = "progress_before_restore"

    fun load(kv: KeyValue): Progress {
        val raw = kv.get(KEY)
        val bak = kv.get(BAK)
        val chosen: String? = when {
            Progress.isReadable(raw) -> raw
            !raw.isNullOrBlank() -> { runCatching { kv.put(UNREADABLE, raw) }; if (Progress.isReadable(bak)) bak else null }
            Progress.isReadable(bak) -> bak
            else -> null
        }
        if (chosen != null) {
            runCatching {
                if (kv.get(SNAP).isNullOrBlank() && chosen === raw) kv.put(SNAP, chosen)
                kv.put(BAK, chosen)
            }
        }
        return Progress.fromJson(chosen)
    }

    /** A safety copy kept under [key] before anything destructive (Reset, Restore). */
    fun keepCopy(kv: KeyValue, key: String, p: Progress) { runCatching { kv.put(key, p.toJson()) } }
}
