package com.zager.app.util

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Manages looping incoming phone ringtone + vibration and soft outgoing ringback tone
 * so calls always feel like a native phone call and stop immediately on answer/decline/end.
 */
object CallAudioHelper {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var toneGen: ToneGenerator? = null
    private var ringbackRunnable: Runnable? = null
    private var ringing = false
    private var ringbacking = false

    fun startIncomingRing(context: Context) {
        mainHandler.post {
            if (ringing) return@post
            stopAllInternal()
            ringing = true
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val rt = RingtoneManager.getRingtone(context.applicationContext, uri)
                rt?.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    rt?.isLooping = true
                }
                rt?.play()
                ringtone = rt
            }
            runCatching {
                val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                    vm.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                }
                val pattern = longArrayOf(0, 700, 500, 700, 1100)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(pattern, 0)
                }
                vibrator = vib
            }
        }
    }

    fun startOutgoingRingback() {
        mainHandler.post {
            if (ringbacking) return@post
            stopAllInternal()
            ringbacking = true
            runCatching {
                toneGen = ToneGenerator(AudioManager.STREAM_VOICE_CALL, 55)
                val r = object : Runnable {
                    override fun run() {
                        if (!ringbacking) return
                        runCatching { toneGen?.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1000) }
                        mainHandler.postDelayed(this, 3000L)
                    }
                }
                ringbackRunnable = r
                mainHandler.post(r)
            }
        }
    }

    fun stopAll() {
        mainHandler.post { stopAllInternal() }
    }

    private fun stopAllInternal() {
        ringing = false
        ringbacking = false
        ringbackRunnable?.let { mainHandler.removeCallbacks(it) }
        ringbackRunnable = null
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        runCatching { toneGen?.stopTone(); toneGen?.release() }
        toneGen = null
    }
}
