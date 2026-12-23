package com.gambit.chess.audio

import kotlin.math.PI
import kotlin.math.sin

/** One note: a pitch and how long it rings. */
class Note(val frequency: Double, val milliseconds: Int)

/**
 * The tones the app plays, generated as 16 bit PCM samples on the device so nothing is
 * bundled as an audio file. Only the shape of a sound lives here, so it can be tested.
 */
object Tone {

    const val SAMPLE_RATE = 22050
    const val AMPLITUDE = 0.32

    /** A sine tone with a short attack and a decay to silence: raw 16 bit samples. */
    fun note(
        frequency: Double,
        milliseconds: Int,
        amplitude: Double = AMPLITUDE,
        sampleRate: Int = SAMPLE_RATE
    ): ShortArray {
        val count = (sampleRate.toLong() * milliseconds / 1000L).toInt()
        val out = ShortArray(if (count > 0) count else 0)
        if (count <= 0) return out

        val attack = (sampleRate * 0.006).toInt().coerceAtLeast(1).coerceAtMost(count)
        val release = count - attack
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val envelope = when {
                i < attack -> i.toDouble() / attack
                release > 0 -> 1.0 - (i - attack).toDouble() / release
                else -> 1.0
            }
            val value = sin(2.0 * PI * frequency * t) * amplitude * envelope
            out[i] = (value * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }

    /** Several notes one after another, in one buffer. */
    fun phrase(notes: List<Note>, amplitude: Double = AMPLITUDE, sampleRate: Int = SAMPLE_RATE): ShortArray {
        var total = 0
        for (n in notes) total += (sampleRate.toLong() * n.milliseconds / 1000L).toInt()
        val out = ShortArray(if (total > 0) total else 0)

        var at = 0
        for (n in notes) {
            val part = note(n.frequency, n.milliseconds, amplitude, sampleRate)
            System.arraycopy(part, 0, out, at, part.size)
            at += part.size
        }
        return out
    }
}
