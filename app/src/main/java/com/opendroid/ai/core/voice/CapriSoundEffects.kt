package com.opendroid.ai.core.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.opendroid.ai.R
import java.util.Calendar

enum class CapriSfx {
    OPEN,
    CLOSE,
    PRESS,
    DENIED,
    SWITCH_ON,
    SWITCH_OFF
}

/**
 * Lightweight cybernetic micro-SFX player ported from `lachydotmcg/capri-desktop`.
 */
class CapriSoundEffects(context: Context) {

    private val appContext = context.applicationContext
    private val soundPool: SoundPool
    private val soundIds = mutableMapOf<CapriSfx, Int>()

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attrs)
            .build()

        soundIds[CapriSfx.OPEN] = soundPool.load(appContext, R.raw.mf_open, 1)
        soundIds[CapriSfx.CLOSE] = soundPool.load(appContext, R.raw.mf_close, 1)
        soundIds[CapriSfx.PRESS] = soundPool.load(appContext, R.raw.ui_press, 1)
        soundIds[CapriSfx.DENIED] = soundPool.load(appContext, R.raw.sfx_denied, 1)
        soundIds[CapriSfx.SWITCH_ON] = soundPool.load(appContext, R.raw.switch_on, 1)
        soundIds[CapriSfx.SWITCH_OFF] = soundPool.load(appContext, R.raw.switch_off, 1)
    }

    fun play(sfx: CapriSfx, volume: Float = 0.65f) {
        val prefs = appContext.getSharedPreferences(TextToSpeechEngine.PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(TextToSpeechEngine.KEY_VOICE_MUTED, false)) return
        val id = soundIds[sfx] ?: return
        runCatching {
            soundPool.play(id, volume, volume, 1, 0, 1.0f)
        }
    }

    fun release() {
        runCatching { soundPool.release() }
        soundIds.clear()
    }

    companion object {
        fun timeOfDayGreeting(hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): String {
            return when {
                hour in 5..11 -> "Good morning, runner."
                hour >= 22 || hour < 5 -> "Isn't it late, runner?"
                else -> "Miss me, runner?"
            }
        }
    }
}
