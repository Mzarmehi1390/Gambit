package com.gambit.chess.game

import java.util.Locale

/** A time control: a base time per side and the increment added after each move. */
data class TimeControl(
    val key: String,
    val label: String,
    val blurb: String,
    val baseSeconds: Int,
    val incrementSeconds: Int
) {
    val timed: Boolean get() = baseSeconds > 0

    companion object {
        val BULLET = TimeControl("bullet", "Bullet", "1 + 0", 60, 0)
        val BLITZ = TimeControl("blitz", "Blitz", "3 + 2", 180, 2)
        val RAPID = TimeControl("rapid", "Rapid", "10 + 0", 600, 0)
        val CASUAL = TimeControl("casual", "No clock", "Take your time", 0, 0)

        val ALL = listOf(BULLET, BLITZ, RAPID, CASUAL)

        fun byKey(key: String?): TimeControl = ALL.firstOrNull { it.key == key } ?: CASUAL
    }
}

/**
 * Two countdown clocks driven by the frame's wall clock: only the side to move is charged,
 * the increment is added to the side that just moved, and a side that reaches zero flags.
 * A clock restored from a saved game begins with the times that were stored for each side
 * instead of the control's full base; a negative saved time means nothing was stored.
 */
class GameClock(
    val control: TimeControl,
    startSide: Int,
    whiteMs: Long = -1L,
    blackMs: Long = -1L
) {

    private val ms = LongArray(2) { index ->
        if (!control.timed) {
            0L
        } else {
            val saved = if (index == 0) whiteMs else blackMs
            if (saved >= 0L) saved else control.baseSeconds * 1000L
        }
    }
    private var activeIndex = if (startSide == WHITE) 0 else 1
    private var running = false
    private var last = 0L

    val timed: Boolean get() = control.timed

    /** The colour whose clock is running. */
    val active: Int get() = if (activeIndex == 0) WHITE else BLACK

    fun remaining(color: Int): Long = ms[if (color == WHITE) 0 else 1]

    fun start(now: Long) {
        last = now
        running = timed
    }

    fun pause(now: Long) {
        if (!running) return
        advance(now)
        running = false
    }

    fun resume(now: Long) {
        if (!timed || running) return
        last = now
        running = true
    }

    /** Hands the clock to [next] after [mover] moved: charge, increment, switch. */
    fun press(mover: Int, next: Int, now: Long) {
        if (timed) {
            if (running) advance(now)
            val moverIndex = if (mover == WHITE) 0 else 1
            ms[moverIndex] += control.incrementSeconds * 1000L
            last = now
            running = true
        }
        activeIndex = if (next == WHITE) 0 else 1
    }

    /** Called on every tick of the game loop. */
    fun tick(now: Long) {
        if (running) advance(now)
    }

    /** The colour that ran out of time, or -1 when both still have time. */
    fun flagged(): Int {
        if (!timed) return -1
        val white = ms[0]
        val black = ms[1]
        if (white > 0L && black > 0L) return -1
        if (white <= 0L && black <= 0L) return active
        return if (white <= 0L) WHITE else BLACK
    }

    private fun advance(now: Long) {
        val dt = now - last
        if (dt <= 0L) return
        ms[activeIndex] -= dt
        last = now
    }
}

/** Formats remaining milliseconds the way the clocks show them: tenths under twenty seconds. */
fun formatClockMs(ms: Long): String {
    val value = ms.coerceAtLeast(0L)
    if (value < 20_000) {
        val tenths = value / 100
        return String.format(Locale.US, "0:%02d.%d", tenths / 10, tenths % 10)
    }
    val total = (value + 999) / 1000
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
