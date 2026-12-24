package com.gambit.chess.ui

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * The short buzzes the game gives, behind the Vibration switch in the Settings screen:
 * a tap for a move, a stronger buzz for a capture, a double-buzz for check and a longer
 * pattern when the game ends. With the switch off nothing buzzes; turning it on gives one
 * short buzz so the player can feel it work. A buzz never delays a move.
 */
object Haptics {

    /** Whether a move, a capture, check or the end of the game buzzes the phone. */
    @Volatile
    var enabled: Boolean = true

    /** A check gives two short buzzes [CHECK_GAP_MS] apart. */
    const val CHECK_BUZZES = 2
    const val CHECK_GAP_MS = 90L

    /** The game-end cue is a longer pattern of [END_BUZZES] buzzes [END_GAP_MS] apart. */
    const val END_BUZZES = 3
    const val END_GAP_MS = 150L

    /** The feedback constants used by the check and game-end cues. */
    val CHECK_FEEDBACK: Int = HapticFeedbackConstants.KEYBOARD_TAP
    val END_FEEDBACK: Int = HapticFeedbackConstants.LONG_PRESS

    /** The buzz a move or a capture gives, or null when the Vibration switch is off. */
    fun feedbackFor(capture: Boolean): Int? = when {
        !enabled -> null
        capture -> HapticFeedbackConstants.LONG_PRESS
        else -> HapticFeedbackConstants.KEYBOARD_TAP
    }

    /** The buzz a check gives, or null when the Vibration switch is off. */
    fun checkFeedback(): Int? = if (enabled) CHECK_FEEDBACK else null

    /** The buzz a game-end pattern gives, or null when the Vibration switch is off. */
    fun endFeedback(): Int? = if (enabled) END_FEEDBACK else null

    /** Buzzes the view for a move, or for a capture when [capture] is true. */
    fun play(view: View, capture: Boolean) {
        val constant = feedbackFor(capture) ?: return
        view.performHapticFeedback(constant)
    }

    /** Gives the check cue: two short buzzes a moment apart. */
    fun playCheck(view: View) {
        val constant = checkFeedback() ?: return
        playPattern(view, constant, CHECK_BUZZES, CHECK_GAP_MS)
    }

    /** Gives the game-end cue: a longer pattern of stronger buzzes. */
    fun playEnd(view: View) {
        val constant = endFeedback() ?: return
        playPattern(view, constant, END_BUZZES, END_GAP_MS)
    }

    /** Schedules the buzzes after the first one, so nothing waits on a move or the board. */
    private fun playPattern(view: View, constant: Int, count: Int, gapMs: Long) {
        view.performHapticFeedback(constant)
        for (i in 1 until count) {
            view.postDelayed({
                if (enabled) view.performHapticFeedback(constant)
            }, gapMs * i)
        }
    }

    /** One short buzz: the one the Vibration switch gives when it is turned on. */
    fun buzz(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
}
