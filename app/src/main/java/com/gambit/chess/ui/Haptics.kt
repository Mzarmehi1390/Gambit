package com.gambit.chess.ui

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * The short buzzes a move and a capture give in the game, behind the Vibration switch
 * in the Settings screen. With the switch off nothing buzzes; turning it on gives one short
 * buzz so the player can feel it work. A buzz never delays a move.
 */
object Haptics {

    /** Whether a move or a capture buzzes the phone. */
    @Volatile
    var enabled: Boolean = true

    /** The buzz a move or a capture gives, or null when the Vibration switch is off. */
    fun feedbackFor(capture: Boolean): Int? = when {
        !enabled -> null
        capture -> HapticFeedbackConstants.LONG_PRESS
        else -> HapticFeedbackConstants.KEYBOARD_TAP
    }

    /** Buzzes the view for a move, or for a capture when [capture] is true. */
    fun play(view: View, capture: Boolean) {
        val constant = feedbackFor(capture) ?: return
        view.performHapticFeedback(constant)
    }

    /** One short buzz: the one the Vibration switch gives when it is turned on. */
    fun buzz(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }
}
