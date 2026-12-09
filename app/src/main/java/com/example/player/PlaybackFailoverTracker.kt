package com.example.player

/**
 * Deterministic source failover state machine that guarantees:
 * - Broken sources are marked failed and never endlessly retried automatically.
 * - Automatic failover selects the next untried authorized source in priority order.
 * - Manual retry or manual source switching explicitly clears the target source's failure mark.
 */
class PlaybackFailoverTracker(
    private val sourceCount: Int,
) {
    private val failedReasonsMap = linkedMapOf<Int, String>()

    var activeIndex: Int = if (sourceCount > 0) 0 else -1
        private set

    val failedIndices: Set<Int>
        get() = failedReasonsMap.keys.toSet()

    val failureReasons: Map<Int, String>
        get() = failedReasonsMap.toMap()

    fun hasUntriedAlternatives(): Boolean {
        if (sourceCount <= 0) return false
        return (0 until sourceCount).any { it !in failedReasonsMap }
    }

    /**
     * Records failure for [failedIndex] and returns the next untried source index,
     * or null if all sources have been exhausted.
     */
    fun recordFailureAndSelectNext(failedIndex: Int, reason: String): Int? {
        if (failedIndex in 0 until sourceCount) {
            failedReasonsMap[failedIndex] = reason
        }
        // Prefer sources after failedIndex first, then wrap to any earlier untried source
        val forwardCandidate = ((failedIndex + 1) until sourceCount).firstOrNull { it !in failedReasonsMap }
        val next = forwardCandidate ?: (0 until failedIndex).firstOrNull { it !in failedReasonsMap }
        if (next != null) {
            activeIndex = next
        }
        return next
    }

    /**
     * Explicitly selects a source (manual user switch or manual retry), clearing its failed mark
     * so the user can retry if desired without re-enabling automatic infinite loops.
     */
    fun selectManually(index: Int): Boolean {
        if (index !in 0 until sourceCount) return false
        failedReasonsMap.remove(index)
        activeIndex = index
        return true
    }

    /**
     * Clears failure mark for the current source when playback renders a video frame or becomes ready.
     */
    fun markActiveHealthy() {
        if (activeIndex in 0 until sourceCount) {
            failedReasonsMap.remove(activeIndex)
        }
    }
}
