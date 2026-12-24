package com.gambit.chess.ui

import android.content.Context
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator

/**
 * The app's one motion language.
 *
 * A screen slides and fades its content in with a stagger ([enter]); every button, pill
 * and tile answers a press with a spring and a soft haptic ([press], [dip], [release]);
 * a control that changes state gives a small spring pop ([pulse]). All of it reads the
 * system's animator duration scale: with animations turned off, everything snaps straight
 * to its end state. None of it blocks input: a view can be tapped the moment it appears.
 */
object Motion {

    /** The system's animator duration scale: 0 when animations are turned off. */
    fun scale(context: Context): Float = try {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
    } catch (t: Throwable) {
        1f
    }

    /** Whether animations are on in the system settings. */
    fun enabled(context: Context): Boolean = scale(context) > 0f

    // ---------------------------------------------------------------- presses

    /** Dips a control under the finger. */
    fun dip(view: View) {
        if (!enabled(view.context)) return
        view.animate().cancel()
        view.animate()
            .scaleX(0.94f)
            .scaleY(0.94f)
            .setDuration(80L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    /** Lets the control spring back up after a press. */
    fun release(view: View) {
        if (!enabled(view.context)) {
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        view.animate().cancel()
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(300L)
            .setInterpolator(OvershootInterpolator(3f))
            .start()
    }

    /** The soft haptic a press gives, behind the Vibration switch. */
    fun tap(view: View) {
        if (!Haptics.enabled) return
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /**
     * Gives a button, pill or tile its spring press and soft haptic. The listener returns
     * false, so the view keeps handling the click itself and nothing waits for the spring.
     */
    fun press(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (v.isClickable && v.isEnabled) dip(v)
                MotionEvent.ACTION_UP -> {
                    if (v.isClickable && v.isEnabled) {
                        release(v)
                        tap(v)
                    } else {
                        release(v)
                    }
                }
                MotionEvent.ACTION_CANCEL -> release(v)
            }
            false
        }
    }

    /** A quick dip and bounce for a control whose state just changed. */
    fun pulse(view: View) {
        if (!enabled(view.context)) {
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        view.animate().cancel()
        view.animate()
            .scaleX(0.88f)
            .scaleY(0.88f)
            .setDuration(70L)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction {
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(300L)
                    .setInterpolator(OvershootInterpolator(2.5f))
                    .start()
            }
            .start()
    }

    // ---------------------------------------------------------------- entrance

    /**
     * Shows the content: every view fades in while sliding into place from the right, one
     * after the other. Hidden views are left alone and the stagger is capped, so even a
     * long screen finishes arriving quickly.
     */
    fun enter(context: Context, vararg views: View) {
        enter(context, 40L, 55L, 16f, *views)
    }

    fun enter(
        context: Context,
        startDelay: Long,
        step: Long,
        slideDp: Float,
        vararg views: View
    ) {
        if (!enabled(context)) {
            for (v in views) {
                v.animate().cancel()
                v.alpha = 1f
                v.translationX = 0f
            }
            return
        }
        val density = context.resources.displayMetrics.density
        var delay = startDelay
        for (v in views) {
            if (v.visibility != View.VISIBLE) continue
            v.animate().cancel()
            v.alpha = 0f
            v.translationX = slideDp * density
            v.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(400L)
                .setStartDelay(delay.coerceAtMost(MAX_STAGGER))
                .setInterpolator(DecelerateInterpolator())
                .start()
            delay += step
        }
    }

    /**
     * How long the transient board glows (the last move and the check pulse) stay bright
     * before fading, and how long the fade itself takes. Both fade to nothing on their own.
     */
    const val GLOW_HOLD_MS = 1500L
    const val GLOW_FADE_MS = 1100L

    /**
     * The strength of a transient board glow at [elapsedMs] after it started: full while it
     * blooms, then eased smoothly down to zero, and zero once it has finished.
     */
    fun glowEnvelope(elapsedMs: Long): Float {
        if (elapsedMs <= 0L) return 1f
        if (elapsedMs < GLOW_HOLD_MS) return 1f
        val t = ((elapsedMs - GLOW_HOLD_MS).toFloat() / GLOW_FADE_MS).coerceIn(0f, 1f)
        return 1f - t * t * (3f - 2f * t)
    }

    /** A scale pop for a piece of art that should arrive with a bounce. */
    fun pop(view: View, delay: Long = 0L) {
        if (!enabled(view.context)) {
            view.animate().cancel()
            view.alpha = 1f
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        view.animate().cancel()
        view.alpha = 0f
        view.scaleX = 0.84f
        view.scaleY = 0.84f
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(560L)
            .setStartDelay(delay)
            .setInterpolator(OvershootInterpolator(1.3f))
            .start()
    }

    /**
     * Fades a view to [toAlpha] and runs [onEnd] when it lands, snapping straight there
     * when the system animations are turned off. Used to cross-fade the 2D and 3D boards.
     */
    fun fade(view: View, toAlpha: Float, durationMs: Long = 240L, onEnd: () -> Unit = {}) {
        view.animate().cancel()
        if (!enabled(view.context)) {
            view.alpha = toAlpha
            onEnd()
            return
        }
        view.animate()
            .alpha(toAlpha)
            .setDuration(durationMs)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction(onEnd)
            .start()
    }

    private const val MAX_STAGGER = 480L
}
