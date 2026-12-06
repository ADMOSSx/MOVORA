package com.admoss.movora.core.player

/** Pure playback rules shared by the library queries and the player controller. */
object PlaybackPolicies {
    /** A position earlier than this is not worth resuming. */
    const val MIN_RESUME_MS: Long = 10_000

    /** Within this much of the end a title counts as finished. */
    const val FINISHED_TAIL_MS: Long = 90_000

    const val AUTO_NEXT_COUNTDOWN_MS: Long = 5_000
    const val SAVE_INTERVAL_MS: Long = 5_000
    const val MIN_SPEED: Float = 0.5f
    const val MAX_SPEED: Float = 2.0f

    /** Where to start playing: the saved position, or the beginning when it is too early or already at the end. */
    fun resumePositionMs(positionMs: Long, durationMs: Long): Long = when {
        positionMs < MIN_RESUME_MS -> 0
        durationMs > 0 && (positionMs >= durationMs || durationMs - positionMs <= FINISHED_TAIL_MS) -> 0
        else -> positionMs
    }

    fun isFinished(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && durationMs - positionMs <= FINISHED_TAIL_MS

    /**
     * The episode to play after [current] as (season, episode), skipping gaps. Specials (season 0) only advance
     * among themselves, and regular episodes never advance into specials. Null after the last one.
     */
    fun nextEpisode(current: Pair<Int, Int>, available: List<Pair<Int, Int>>): Pair<Int, Int>? {
        val specials = current.first == 0
        return available.distinct()
            .filter { (it.first == 0) == specials }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .firstOrNull { it.first > current.first || (it.first == current.first && it.second > current.second) }
    }

    /** The playback speeds the player offers. */
    val SPEED_STEPS: List<Float> = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    /** "1:05" or "1:01:01" for a position in milliseconds. */
    fun clock(ms: Long): String {
        val total = maxOf(0L, ms) / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val sec = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }

    fun clampSpeed(speed: Float): Float = speed.coerceIn(MIN_SPEED, MAX_SPEED)
}
