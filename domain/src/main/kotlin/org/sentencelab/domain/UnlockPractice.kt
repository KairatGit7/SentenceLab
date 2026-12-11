package org.sentencelab.domain

/** One offer per screen-off / unlock cycle, never on simply enabling or restarting the service. */
class UnlockCycle(initiallyLocked: Boolean) {
    private var armed = initiallyLocked

    fun screenOff() { armed = true }

    fun userPresent(interactive: Boolean, locked: Boolean): Boolean {
        if (!armed || !interactive || locked) return false
        armed = false
        return true
    }
}

fun canOfferUnlockPractice(active: SessionDraft?): Boolean = active == null || active.closed || active.options.mode != Mode.EXAM

/** Skip is deliberately not an attempt. A completed overlay never replaces the active session. */
fun unlockPracticeSession(id: String, exerciseId: String, puzzle: Puzzle, startedAt: Long): SessionDraft {
    require(puzzle.graded && puzzle.round == 0 && puzzle.slots.all { it != null } && !puzzle.skipped)
    return SessionDraft(
        id = id, options = PracticeOptions(mode = Mode.UNLOCK, length = 1),
        queue = listOf(QueuedItem(exerciseId, puzzle)), openedAtMillis = startedAt, closed = true,
    )
}
