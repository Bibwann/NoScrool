package app.noscrool.core

import kotlin.math.abs

/**
 * L'écran de blocage laisse des bandes libres : stories, recherche. Si le fil défile dessous alors que
 * c'est fermé, c'est qu'un doigt y a trouvé une prise : on les couvre aussi, un moment.
 */
class Seal {
    private var shutAt = Long.MAX_VALUE
    private var lastMoveAt = Long.MIN_VALUE / 2
    private var until = Long.MIN_VALUE

    /** Le blocage vient de se poser. */
    fun onShut(now: Long) {
        shutAt = now
        lastMoveAt = now
    }

    fun onOpen() {
        shutAt = Long.MAX_VALUE
        until = Long.MIN_VALUE
    }

    /** @return true si une bande libre laisse passer le doigt */
    fun onMove(now: Long, dx: Int, dy: Int): Boolean {
        val calm = now - lastMoveAt > CALM_MS
        // L'élan d'avant le blocage continue tout seul : il faut un silence, puis un nouveau départ.
        val upright = abs(dy) >= MIN_PX && abs(dy) > abs(dx)
        if (upright) lastMoveAt = now
        if (shutAt == Long.MAX_VALUE || !upright || !calm && !isOn(now)) return false
        until = now + SEAL_MS
        return true
    }

    fun isOn(now: Long): Boolean = now < until

    companion object {
        const val SEAL_MS = 4_000L
        const val CALM_MS = 350L
        private const val MIN_PX = 4
    }
}
