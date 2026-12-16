package com.opendroid.ai.core.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.opendroid.ai.R
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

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
 * Queues plays requested while SoundPool is still decoding (e.g. `OPEN` on cold start).
 */
class CapriSoundEffects(context: Context) {

    private val appContext = context.applicationContext
    private val soundPool: SoundPool
    private val soundIds = mutableMapOf<CapriSfx, Int>()
    private val loadedSampleIds = ConcurrentHashMap.newKeySet<Int>()
    @Volatile
    private var pendingPlay: Pair<CapriSfx, Float>? = null

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(attrs)
            .build()

        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) {
                loadedSampleIds.add(sampleId)
                val pending = pendingPlay
                if (pending != null && soundIds[pending.first] == sampleId) {
                    pendingPlay = null
                    playLoaded(sampleId, pending.second)
                }
            }
        }

        soundIds[CapriSfx.OPEN] = soundPool.load(appContext, R.raw.mf_open, 1)
        soundIds[CapriSfx.CLOSE] = soundPool.load(appContext, R.raw.mf_close, 1)
        soundIds[CapriSfx.PRESS] = soundPool.load(appContext, R.raw.ui_press, 1)
        soundIds[CapriSfx.DENIED] = soundPool.load(appContext, R.raw.sfx_denied, 1)
        soundIds[CapriSfx.SWITCH_ON] = soundPool.load(appContext, R.raw.switch_on, 1)
        soundIds[CapriSfx.SWITCH_OFF] = soundPool.load(appContext, R.raw.switch_off, 1)
    }

    fun play(sfx: CapriSfx, volume: Float = 0.85f) {
        val prefs = appContext.getSharedPreferences(TextToSpeechEngine.PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(TextToSpeechEngine.KEY_VOICE_MUTED, false)) return
        val id = soundIds[sfx] ?: return
        if (loadedSampleIds.contains(id)) {
            playLoaded(id, volume)
        } else {
            pendingPlay = sfx to volume
        }
    }

    private fun playLoaded(sampleId: Int, volume: Float) {
        runCatching {
            soundPool.play(sampleId, volume, volume, 1, 0, 1.0f)
        }
    }

    fun release() {
        pendingPlay = null
        loadedSampleIds.clear()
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
