package de.briefsortierung.app.scan

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * The haptic and audible cues.
 *
 * The vibration is the point of the whole scanning screen: the user is looking at the envelope
 * in their hands, not at the phone, and the buzz is what tells them to glance up. Two distinct
 * patterns carry two different meanings — a single short pulse for "I found someone", a
 * double pulse for "I read the name but nobody fits" — so the user can tell without looking
 * whether the next tap will be one button or three.
 */
class Feedback(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var toneGenerator: ToneGenerator? = null

    fun matchFound(vibrate: Boolean, sound: Boolean) {
        if (vibrate) vibrateOneShot(45)
        if (sound) beep(ToneGenerator.TONE_PROP_BEEP, 120)
    }

    fun noMatch(vibrate: Boolean, sound: Boolean) {
        if (vibrate) vibratePattern(longArrayOf(0, 35, 90, 35))
        if (sound) beep(ToneGenerator.TONE_PROP_NACK, 200)
    }

    /** A light tick when a letter is committed, so the user knows the tap registered. */
    fun confirmed(vibrate: Boolean) {
        if (vibrate) vibrateOneShot(18)
    }

    private fun vibrateOneShot(milliseconds: Long) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        v.vibrate(VibrationEffect.createOneShot(milliseconds, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun vibratePattern(pattern: LongArray) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        v.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private fun beep(tone: Int, durationMs: Int) {
        runCatching {
            val generator = toneGenerator
                ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 70).also { toneGenerator = it }
            generator.startTone(tone, durationMs)
        }
    }

    fun release() {
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }
}
