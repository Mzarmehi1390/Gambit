package com.gambit.chess.audio

import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack

/** The four moments in a game that make a sound. */
enum class SoundEvent { MOVE, CAPTURE, CHECK, END }

/**
 * Plays the tones with AudioTrack: a short one for a move, a lower one for a capture, a
 * bright one for check and a two-note phrase when the game ends. Every sound is written on
 * its own thread, so playing one never delays a move.
 */
object Sounds {

    @Volatile
    var enabled: Boolean = true

    private val moveTone = Tone.note(660.0, 70)
    private val captureTone = Tone.note(330.0, 95)
    private val checkTone = Tone.note(1320.0, 110)
    private val endTone = Tone.phrase(listOf(Note(660.0, 140), Note(880.0, 190)))

    fun play(event: SoundEvent) {
        if (!enabled) return
        val pcm = when (event) {
            SoundEvent.MOVE -> moveTone
            SoundEvent.CAPTURE -> captureTone
            SoundEvent.CHECK -> checkTone
            SoundEvent.END -> endTone
        }
        Thread { emit(pcm) }.start()
    }

    private fun emit(pcm: ShortArray) {
        var track: AudioTrack? = null
        try {
            val min = AudioTrack.getMinBufferSize(
                Tone.SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val buffer = maxOf(min, pcm.size * 2)
            track = AudioTrack(
                AudioManager.STREAM_MUSIC,
                Tone.SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                buffer,
                AudioTrack.MODE_STATIC
            )
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep(pcm.size * 1000L / Tone.SAMPLE_RATE + 40L)
            track.stop()
        } catch (t: Throwable) {
            // A device without an audio output simply stays quiet.
        } finally {
            try {
                track?.release()
            } catch (t: Throwable) {
                // Nothing left to do if the track is already gone.
            }
        }
    }
}
