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
    @Volatile
    private var isInitialized = false
    @Volatile
    private var pendingSpeech: Triple<String, String, Boolean>? = null
    @Volatile
    private var activeFinalUtteranceId: String? = null
    private var boundEnginePackage: String? = null
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val generation = AtomicLong()

    var onCompletionListener: ((utteranceId: String) -> Unit)? = null
    var onErrorListener: ((utteranceId: String) -> Unit)? = null

    init {
        val preferredEngine = selectPreferredEngine()
        boundEnginePackage = preferredEngine
        tts = if (preferredEngine != null) {
            TextToSpeech(context, this, preferredEngine)
        } else {
            TextToSpeech(context, this)
        }
        tts?.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                Log.d(TAG, "TTS onStart: $utteranceId")
            }
            override fun onDone(utteranceId: String?) {
                Log.d(TAG, "TTS onDone: $utteranceId (final=$activeFinalUtteranceId)")
                if (utteranceId == null || utteranceId == activeFinalUtteranceId) {
                    activeFinalUtteranceId = null
                    mainHandler.post { onCompletionListener?.invoke(utteranceId.orEmpty()) }
                }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                Log.w(TAG, "TTS onError: $utteranceId")
                mainHandler.post { onErrorListener?.invoke(utteranceId.orEmpty()) }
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

    fun isSherpaBound(): Boolean = boundEnginePackage == SHERPA_ONNX_ENGINE

    fun getBoundEngineLabel(): String = when (boundEnginePackage) {
        SHERPA_ONNX_ENGINE -> "Sherpa-ONNX (Kokoro)"
        GOOGLE_TTS_ENGINE -> "Google TTS (Fallback)"
        else -> "System Default TTS"
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            // Keep 1.0f/1.0f for Sherpa-ONNX so Android's resampler never distorts neural vocoder audio.
            val targetPitch = if (isSherpaBound()) 1.0f else FALLBACK_PITCH
            val targetRate = if (isSherpaBound()) 1.0f else FALLBACK_SPEECH_RATE
            val candidates = listOf(Locale.US, Locale.getDefault(), Locale.ENGLISH)
            for (loc in candidates) {
                val result = tts?.setLanguage(loc)
                if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                    if (!isSherpaBound()) {
                        runCatching {
                            val neuralVoice = tts?.voices
                                ?.filter { !it.isNetworkConnectionRequired && it.locale.language == loc.language }
                                ?.maxByOrNull { it.quality }
                            if (neuralVoice != null) {
                                tts?.voice = neuralVoice
                            }
                        }
                    }
                    tts?.setPitch(targetPitch)
                    tts?.setSpeechRate(targetRate)
                    isInitialized = true
                    Log.i(TAG, "TTS initialized: engine=${getBoundEngineLabel()} locale=$loc pitch=$targetPitch rate=$targetRate")
                    flushPendingSpeech()
                    return
                }
            }
            tts?.setPitch(targetPitch)
            tts?.setSpeechRate(targetRate)
            isInitialized = true
            Log.w(TAG, "TTS locale fallback; using engine default (${getBoundEngineLabel()})")
            flushPendingSpeech()
        } else {
            Log.w(TAG, "TTS init failed with status=$status")
        }
    }

    private fun flushPendingSpeech() {
        val pending = pendingSpeech ?: return
        pendingSpeech = null
        dispatchSpeak(pending.first, pending.second, pending.third, generation.get())
    }

    fun speak(
        text: String,
        utteranceId: String = UUID.randomUUID().toString(),
        ignoreMute: Boolean = false,
        flush: Boolean = true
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
        if (!isInitialized) {
            pendingSpeech = Triple(cleanText, utteranceId, flush)
            return utteranceId
        }
        dispatchSpeak(cleanText, utteranceId, flush, generation.get())
        return utteranceId
    }

    private fun dispatchSpeak(
        cleanText: String,
        utteranceId: String,
        flush: Boolean,
        speechGeneration: Long
    ) {
        scope.launch {
            if (isInitialized && generation.get() == speechGeneration) {
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    activeFinalUtteranceId = utteranceId
                    if (isSherpaBound()) {
                        // Sherpa-ONNX Kokoro handles sentence segmentation natively in C++;
                        // sending one continuous utterance avoids inter-utterance word skipping.
                        val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                        tts?.speak(cleanText, mode, null, utteranceId)
                    } else {
                        val sentences = splitIntoSentences(cleanText)
                        sentences.forEachIndexed { idx, chunk ->
                            val queueMode = if (idx == 0 && flush) {
                                TextToSpeech.QUEUE_FLUSH
                            } else {
                                TextToSpeech.QUEUE_ADD
                            }
                            val chunkId = if (idx == sentences.lastIndex) utteranceId else "$utteranceId-$idx"
                            tts?.speak(chunk, queueMode, null, chunkId)
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        pendingSpeech = null
        activeFinalUtteranceId = null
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
        const val FALLBACK_PITCH = 1.0f
        const val FALLBACK_SPEECH_RATE = 1.05f
        const val PREFS_NAME = "opendroid_system_prefs"
        const val KEY_VOICE_MUTED = "voice_muted"

        internal fun sanitizeForSpeech(raw: String): String {
            return raw
                .replace(Regex("""```[\s\S]*?```"""), " ")
                .replace(Regex("""`([^`]*)`"""), "$1")
                .replace(Regex("""\{[\s\S]*?"action"\s*:[\s\S]*?\}"""), " ")
                .replace(Regex("""\[([^\]]+)\]\([^)]+\)"""), "$1")
                .replace(Regex("""https?://\S+"""), " ")
                .replace(Regex("""(\d+)\.(\d+)"""), "$1 point $2")
                .replace("%", " percent")
                .replace("&", " and ")
                .replace("\r\n", ". ")
                .replace("\n", ". ")
                .replace("•", ", ")
                .replace("\"", "")
                .replace("—", ", ")
                .replace("–", ", ")
                .replace("...", ", ")
                .replace("…", ", ")
                .replace(Regex("""[*_#>\[\]]+"""), "")
                .replace(Regex("""\s*,\s*,+"""), ",")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        /**
         * Splits longer replies on sentence boundaries (when segment >= 25 chars)
         * so neural TTS engines stream smoothly via QUEUE_ADD without AudioTrack clipping.
         */
        internal fun splitIntoSentences(text: String): List<String> {
            if (text.length < 60) return listOf(text)
            val result = mutableListOf<String>()
            val sb = StringBuilder()
            for (i in text.indices) {
                val ch = text[i]
                sb.append(ch)
                val isEndPunct = ch == '.' || ch == '!' || ch == '?'
                val nextIsSpaceOrEnd = i == text.lastIndex || text[i + 1].isWhitespace()
                if (isEndPunct && nextIsSpaceOrEnd && sb.length >= 25) {
                    val segment = sb.toString().trim()
                    if (segment.isNotEmpty()) result.add(segment)
                    sb.clear()
                }
            }
            val tail = sb.toString().trim()
            if (tail.isNotEmpty()) {
                if (result.isNotEmpty() && tail.length < 15) {
                    result[result.lastIndex] = "${result.last()} $tail"
                } else {
                    result.add(tail)
                }
            }
            return if (result.isEmpty()) listOf(text) else result
        }
    }
}
