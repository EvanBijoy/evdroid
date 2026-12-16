package com.opendroid.ai.core.voice

import android.content.Context
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import android.util.Log
import com.opendroid.ai.data.repository.SettingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Local neural TTS engine tuned for Capri's Kokoro `af_sky` cadence.
 *
 * Prefers Sherpa-ONNX (`com.k2fsa.sherpa.onnx.tts.engine`) if installed,
 * falling back cleanly to Google's local neural English voice or system default.
 */
class TextToSpeechEngine(
    private val context: Context,
    @Suppress("UNUSED_PARAMETER") settingsRepository: SettingsRepository,
    @Suppress("UNUSED_PARAMETER") client: OkHttpClient = OkHttpClient(),
    @Suppress("UNUSED_PARAMETER") elevenLabsBaseUrl: String = "",
    dispatcher: CoroutineDispatcher = Dispatchers.IO
) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val generation = AtomicLong()

    var onCompletionListener: ((utteranceId: String) -> Unit)? = null

    init {
        val preferredEngine = selectPreferredEngine()
        tts = if (preferredEngine != null) {
            TextToSpeech(context, this, preferredEngine)
        } else {
            TextToSpeech(context, this)
        }
        tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                mainHandler.post { onCompletionListener?.invoke(utteranceId.orEmpty()) }
            }
            override fun onError(utteranceId: String?) {
                mainHandler.post { onCompletionListener?.invoke(utteranceId.orEmpty()) }
            }
        })
    }

    private fun selectPreferredEngine(): String? {
        val pm = context.packageManager
        val candidates = listOf(SHERPA_ONNX_ENGINE, GOOGLE_TTS_ENGINE)
        for (pkg in candidates) {
            val installed = runCatching {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            }.isSuccess
            if (installed) {
                Log.i(TAG, "Selected TTS engine: $pkg")
                return pkg
            }
        }
        return null
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val candidates = listOf(Locale.US, Locale.getDefault(), Locale.ENGLISH)
            for (loc in candidates) {
                val result = tts?.setLanguage(loc)
                if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                    // Prefer local neural / non-network English voice when available
                    runCatching {
                        val neuralVoice = tts?.voices
                            ?.filter { !it.isNetworkConnectionRequired && it.locale.language == loc.language }
                            ?.maxByOrNull { it.quality }
                        if (neuralVoice != null) {
                            tts?.voice = neuralVoice
                        }
                    }
                    tts?.setPitch(CAPRI_PITCH)
                    tts?.setSpeechRate(CAPRI_SPEECH_RATE)
                    isInitialized = true
                    Log.i(TAG, "TTS initialized: locale=$loc pitch=$CAPRI_PITCH rate=$CAPRI_SPEECH_RATE")
                    return
                }
            }
            tts?.setPitch(CAPRI_PITCH)
            tts?.setSpeechRate(CAPRI_SPEECH_RATE)
            isInitialized = true
            Log.w(TAG, "TTS locale fallback; using engine default")
        } else {
            Log.w(TAG, "TTS init failed with status=$status")
        }
    }

    fun speak(
        text: String,
        utteranceId: String = UUID.randomUUID().toString(),
        ignoreMute: Boolean = false
    ): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!ignoreMute && prefs.getBoolean(KEY_VOICE_MUTED, false)) {
            mainHandler.post { onCompletionListener?.invoke(utteranceId) }
            return utteranceId
        }
        val cleanText = sanitizeForSpeech(text)
        if (cleanText.isBlank()) {
            mainHandler.post { onCompletionListener?.invoke(utteranceId) }
            return utteranceId
        }
        val speechGeneration = generation.get()
        scope.launch {
            if (isInitialized && generation.get() == speechGeneration) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
                }
            }
        }
        return utteranceId
    }

    fun stop() {
        generation.incrementAndGet()
        scope.coroutineContext.cancelChildren()
        tts?.stop()
    }

    fun destroy() {
        generation.incrementAndGet()
        scope.cancel()
        tts?.shutdown()
        tts = null
    }

    companion object {
        private const val TAG = "TextToSpeechEngine"
        const val SHERPA_ONNX_ENGINE = "com.k2fsa.sherpa.onnx.tts.engine"
        const val GOOGLE_TTS_ENGINE = "com.google.android.tts"
        const val CAPRI_PITCH = 1.06f
        const val CAPRI_SPEECH_RATE = 1.14f
        const val PREFS_NAME = "opendroid_system_prefs"
        const val KEY_VOICE_MUTED = "voice_muted"

        internal fun sanitizeForSpeech(raw: String): String {
            return raw
                .replace(Regex("""```[\s\S]*?```"""), " ")
                .replace(Regex("""`([^`]*)`"""), "$1")
                .replace(Regex("""\{[\s\S]*?"action"\s*:[\s\S]*?\}"""), " ")
                .replace(Regex("""[*_#>\[\]]+"""), "")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }
    }
}
