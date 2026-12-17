package com.opendroid.ai.core.llm.providers

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.util.Log
import com.geniex.sdk.GenieXSdk
import com.geniex.sdk.LlmWrapper
import com.geniex.sdk.ModelManagerWrapper
import com.geniex.sdk.VlmWrapper
import com.geniex.sdk.bean.ChatMessage as GenieChatMessage
import com.geniex.sdk.bean.ComputeUnitValue
import com.geniex.sdk.bean.GenerationConfig
import com.geniex.sdk.bean.LlmCreateInput
import com.geniex.sdk.bean.LlmStreamResult
import com.geniex.sdk.bean.ModelConfig
import com.geniex.sdk.bean.ProfilingData
import com.geniex.sdk.bean.RuntimeIdValue
import com.geniex.sdk.bean.SamplerConfig
import com.geniex.sdk.bean.VlmChatMessage
import com.geniex.sdk.bean.VlmContent
import com.geniex.sdk.bean.VlmCreateInput
import com.opendroid.ai.core.agent.ActionCategory
import com.opendroid.ai.core.agent.ActionSchema
import com.opendroid.ai.core.llm.LLMProvider
import com.opendroid.ai.core.llm.LLMRequest
import com.opendroid.ai.core.llm.LLMResponse
import com.opendroid.ai.core.llm.RequestPurpose
import com.opendroid.ai.core.llm.ResponseFormat
import com.opendroid.ai.core.llm.error.LLMErrorMapper
import com.opendroid.ai.data.models.ChatMessage
import com.opendroid.ai.data.models.selectedModelFor
import com.opendroid.ai.data.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

enum class GenieXComputeTarget(val label: String, val sdkValue: String?) {
    NPU("NPU", null), // compute_unit = null lets GenieX HTP NPU default kick in
    GPU("GPU", ComputeUnitValue.GPU.value),
    CPU("CPU", ComputeUnitValue.CPU.value)
}

enum class GenieXRuntime(val label: String, val sdkValue: String) {
    LLAMA_CPP("llama_cpp", RuntimeIdValue.LLAMA_CPP.value ?: "llama_cpp"),
    QAIRT("qairt", RuntimeIdValue.QAIRT.value ?: "qairt")
}

data class GenieXModelSettings(
    val runtime: GenieXRuntime = GenieXRuntime.LLAMA_CPP,
    val computeTarget: GenieXComputeTarget = GenieXComputeTarget.NPU,
    val nCtx: Int = 4096
)

data class GenieXTelemetry(
    val activeModelId: String? = null,
    val runtime: GenieXRuntime = GenieXRuntime.LLAMA_CPP,
    val computeTarget: GenieXComputeTarget = GenieXComputeTarget.NPU,
    val tokensPerSec: Double = 0.0,
    val ttftMs: Double = 0.0,
    val ramMb: Long = 0L,
    val chipset: String = "Unknown"
)

/**
 * Primary on-device LLM provider backed by Qualcomm GenieX (com.qualcomm.qti:geniex-android:0.12.0).
 *
 * Supports local Q4_0 .gguf models (e.g. Qwen3-4B, MAI-UI-2B) from /sdcard/Download or
 * app-private storage, as well as Qualcomm AI Hub QAIRT bundles.
 *
 * All native JNI / HTP driver errors are caught gracefully so any SoC mismatch fails over
 * cleanly to the next configured provider without crashing the process.
 */
@Singleton
class GenieXProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settingsRepository: SettingsRepository
) : LLMProvider {

    companion object {
        private const val TAG = "GenieXProvider"
        const val DEFAULT_N_CTX = 8192
    }

    override val name: String = "GenieX (On-device)"
    override val availableModels: List<String>
        get() = discoverLocalModelFiles().map { it.name }.ifEmpty {
            listOf("Qwen3-VL-4B-Instruct-Q4_0.gguf", "Qwen3-4B-Q4_0.gguf")
        }

    private sealed interface LoadedGenieModel {
        data class Text(val wrapper: LlmWrapper) : LoadedGenieModel
        data class Vision(val wrapper: VlmWrapper, val mmprojPath: String) : LoadedGenieModel
    }

    private val mutex = Mutex()
    private val sdkInitialized = AtomicBoolean(false)
    private var loadedModel: LoadedGenieModel? = null
    private var loadedKey: String? = null

    private val perModelSettings = mutableMapOf<String, GenieXModelSettings>()

    private val _telemetry = MutableStateFlow(GenieXTelemetry())
    val telemetry: StateFlow<GenieXTelemetry> = _telemetry.asStateFlow()

    fun getModelSettings(modelId: String): GenieXModelSettings =
        perModelSettings[modelId] ?: defaultSettingsFor(modelId)

    fun updateModelSettings(modelId: String, settings: GenieXModelSettings) {
        perModelSettings[modelId] = settings.copy(nCtx = settings.nCtx.coerceIn(512, 32768))
    }

    private fun defaultSettingsFor(modelId: String): GenieXModelSettings {
        val isQairt = modelId.endsWith(".qairt", ignoreCase = true) ||
            File(resolveModelPath(modelId) ?: "").isDirectory
        return GenieXModelSettings(
            runtime = if (isQairt) GenieXRuntime.QAIRT else GenieXRuntime.LLAMA_CPP,
            computeTarget = GenieXComputeTarget.NPU,
            nCtx = DEFAULT_N_CTX
        )
    }

    fun discoverLocalModelFiles(): List<File> {
        val candidates = mutableListOf<File>()
        val dirs = listOfNotNull(
            File(context.getExternalFilesDir(null), "models/geniex"),
            File(context.filesDir, "models/geniex"),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        )
        for (dir in dirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            dir.listFiles()?.forEach { file ->
                val lower = file.name.lowercase()
                if (file.isFile && lower.endsWith(".gguf") && !lower.startsWith("mmproj")) {
                    candidates += file
                } else if (file.isDirectory && (lower.contains("qairt") || File(file, "genie_config.json").exists())) {
                    candidates += file
                }
            }
        }
        return candidates.distinctBy { it.absolutePath }.sortedBy { it.name }
    }

    fun resolveMmprojPath(modelPath: String): String? {
        if (modelPath.isBlank()) return null
        val modelFile = File(modelPath)
        val searchDirs = listOfNotNull(
            modelFile.parentFile,
            File(context.getExternalFilesDir(null) ?: context.filesDir, "models/geniex"),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        ).distinctBy { it.absolutePath }
        val mmprojCandidates = searchDirs.flatMap { dir ->
            dir.listFiles()?.filter { f ->
                f.isFile && f.name.lowercase().let { it.startsWith("mmproj") && it.endsWith(".gguf") }
            }.orEmpty()
        }
        if (mmprojCandidates.isEmpty()) return null
        val isVl = modelFile.name.contains("vl", ignoreCase = true)
        return if (isVl) {
            mmprojCandidates.firstOrNull { it.name.contains("qwen", ignoreCase = true) || it.name.contains("vl", ignoreCase = true) }
                ?.absolutePath ?: mmprojCandidates.first().absolutePath
        } else {
            null
        }
    }

    fun isVlmReady(modelId: String? = null): Boolean {
        val targetId = modelId ?: availableModels.firstOrNull() ?: return false
        val path = resolveModelPath(targetId)
        return resolveMmprojPath(path) != null
    }

    private fun resolveModelPath(modelId: String): String {
        val direct = File(modelId)
        if (direct.exists()) return direct.absolutePath
        return discoverLocalModelFiles()
            .firstOrNull { it.name.equals(modelId, ignoreCase = true) || it.nameWithoutExtension.equals(modelId, ignoreCase = true) }
            ?.absolutePath
            ?: ""
    }

    override suspend fun isAvailable(): Boolean = withContext(Dispatchers.IO) {
        try {
            if (discoverLocalModelFiles().isEmpty()) return@withContext false
            ensureSdkInitialized()
        } catch (t: Throwable) {
            Log.w(TAG, "GenieX unavailable on this device: ${t.message}")
            false
        }
    }

    private suspend fun ensureSdkInitialized(): Boolean = withContext(Dispatchers.IO) {
        if (sdkInitialized.get()) return@withContext true
        try {
            val storageRoot = File(context.getExternalFilesDir(null) ?: context.filesDir, "models/geniex").apply { mkdirs() }
            val instance = GenieXSdk.getInstance()
            val initOk = suspendCancellableCoroutine { cont ->
                instance.init(context.applicationContext, object : GenieXSdk.InitCallback {
                    override fun onSuccess() {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onFailure(error: String) {
                        Log.w(TAG, "GenieXSdk init failed: $error")
                        if (cont.isActive) cont.resume(false)
                    }
                })
            }
            if (!initOk) {
                Log.w(TAG, "GenieXSdk init returned failure; attempting manual plugin registration")
                runCatching { instance.registerPlugin(GenieXSdk.PLUGIN_ID_LLAMA_CPP) }
                runCatching { instance.registerPlugin(GenieXSdk.PLUGIN_ID_QAIRT) }
            }
            val mmResult = ModelManagerWrapper.init(storageRoot.absolutePath)
            if (mmResult.isFailure) {
                Log.w(TAG, "ModelManagerWrapper.init failed: ${mmResult.exceptionOrNull()?.message}")
            }
            val chipset = runCatching { ModelManagerWrapper.detectChipset(false) }.getOrNull() ?: "Unknown"
            _telemetry.value = _telemetry.value.copy(chipset = chipset)
            sdkInitialized.set(true)
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Native GenieX SDK initialization failed (HTP/JNI mismatch?)", t)
            false
        }
    }

    private suspend fun getOrLoadModel(modelId: String): LoadedGenieModel = mutex.withLock {
        val modelPath = resolveModelPath(modelId).takeIf { it.isNotBlank() }
            ?: throw LLMErrorMapper.fromThrowable(name, modelId, IllegalStateException("Local model not found: $modelId"))
        val mmprojPath = resolveMmprojPath(modelPath)
        val settings = getModelSettings(modelId)
        val key = "$modelPath|${mmprojPath.orEmpty()}|${settings.runtime.sdkValue}|${settings.computeTarget.sdkValue}|${settings.nCtx}"

        loadedModel?.let { existing ->
            if (loadedKey == key) return@withLock existing
            when (existing) {
                is LoadedGenieModel.Text -> runCatching { existing.wrapper.close() }
                is LoadedGenieModel.Vision -> runCatching { existing.wrapper.close() }
            }
            loadedModel = null
            loadedKey = null
        }

        if (!ensureSdkInitialized()) {
            throw LLMErrorMapper.fromThrowable(name, modelId, IllegalStateException("GenieX native runtime failed to initialize on this SoC"))
        }

        val modelConfig = ModelConfig().apply {
            nCtx = settings.nCtx
        }

        val loaded: LoadedGenieModel = if (mmprojPath != null) {
            val vlmInput = VlmCreateInput(
                model_path = modelPath,
                mmproj_path = mmprojPath,
                config = modelConfig,
                runtime_id = settings.runtime.sdkValue,
                compute_unit = settings.computeTarget.sdkValue,
                vit_device_id = null
            )
            val buildResult = try {
                VlmWrapper.builder()
                    .vlmCreateInput(vlmInput)
                    .dispatcher(Dispatchers.IO)
                    .build()
            } catch (t: Throwable) {
                throw LLMErrorMapper.fromThrowable(name, modelId, t)
            }
            val vlmWrapper = buildResult.getOrElse { err ->
                throw LLMErrorMapper.fromThrowable(name, modelId, err)
            }
            LoadedGenieModel.Vision(vlmWrapper, mmprojPath)
        } else {
            val createInput = LlmCreateInput(
                model_path = modelPath,
                tokenizer_path = null,
                config = modelConfig,
                runtime_id = settings.runtime.sdkValue,
                compute_unit = settings.computeTarget.sdkValue
            )
            val buildResult = try {
                LlmWrapper.builder()
                    .llmCreateInput(createInput)
                    .dispatcher(Dispatchers.IO)
                    .build()
            } catch (t: Throwable) {
                throw LLMErrorMapper.fromThrowable(name, modelId, t)
            }
            val wrapper = buildResult.getOrElse { err ->
                throw LLMErrorMapper.fromThrowable(name, modelId, err)
            }
            LoadedGenieModel.Text(wrapper)
        }

        loadedModel = loaded
        loadedKey = key
        _telemetry.value = _telemetry.value.copy(
            activeModelId = modelId,
            runtime = settings.runtime,
            computeTarget = settings.computeTarget,
            ramMb = readProcessRamMb()
        )
        loaded
    }

    override suspend fun complete(request: LLMRequest): LLMResponse = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        var lastProfile: ProfilingData? = null
        streamInternal(request) { profile -> lastProfile = profile }
            .collect { sb.append(it) }

        val content = sb.toString().let { raw ->
            if (request.responseFormat == com.opendroid.ai.core.llm.ResponseFormat.JSON) {
                raw.trim()
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
            } else {
                raw
            }
        }
        if (content.isBlank()) {
            throw LLMErrorMapper.malformed(name, request.model.orEmpty(), transient = true)
        }
        Log.d(TAG, "complete(format=${request.responseFormat}) -> ${content.take(200)}")
        val profile = lastProfile
        val latencyMs = (profile?.ttftMs ?: 0.0).toLong() + (profile?.decodeTimeMs ?: 0.0).toLong()
        appendTraceJsonl(
            purpose = request.purpose.name,
            userPrompt = request.messages.lastOrNull()?.text.orEmpty(),
            output = content,
            latencyMs = latencyMs
        )
        LLMResponse(
            content = content,
            tokensUsed = ((profile?.totalPromptTokens ?: 0L) + (profile?.generatedTokens ?: 0L)).toInt(),
            model = request.model ?: "GenieX",
            provider = name,
            latencyMs = latencyMs
        )
    }

    override fun streamComplete(request: LLMRequest): Flow<String> = streamInternal(request, null)

    private fun streamInternal(
        request: LLMRequest,
        onProfile: ((ProfilingData) -> Unit)?
    ): Flow<String> = flow {
        val config = settingsRepository.llmConfig.first()
        val modelId = request.model ?: config.selectedModelFor(name).ifBlank {
            availableModels.first()
        }

        val loaded = try {
            getOrLoadModel(modelId)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            throw LLMErrorMapper.fromThrowable(name, modelId, t)
        }

        val isQwen3 = modelId.contains("qwen3", ignoreCase = true)
        val userQuery = request.messages.lastOrNull()?.text.orEmpty()
        val systemText = buildString {
            if (request.purpose == RequestPurpose.PLANNING) {
                append(buildCompactOnDevicePlanningPrompt(userQuery, request.memoryContext))
            } else {
                append(request.systemPrompt)
                if (request.responseFormat == ResponseFormat.JSON) {
                    if (isNotEmpty()) append("\n")
                    append("Respond with ONLY valid raw JSON. Do not include markdown fences or conversational text.")
                }
            }
            if (isQwen3 && !this.contains("/no_think")) {
                if (isNotEmpty()) append("\n")
                append("/no_think")
            }
        }

        val genConfig = GenerationConfig().apply {
            maxTokens = request.maxTokens.coerceAtLeast(512)
            stopWords = arrayOf("<|im_end|>", "<|endoftext|>")
            stopCount = 2
            samplerConfig = SamplerConfig().apply {
                if (request.responseFormat == ResponseFormat.JSON) {
                    temperature = 0.0f
                    topK = 1
                    seed = 42
                } else {
                    temperature = request.temperature
                }
            }
        }
        val thinkFilter = ThinkTagStreamFilter()
        val tempImageFiles = mutableListOf<File>()
        try {
            val streamFlow = when (loaded) {
                is LoadedGenieModel.Text -> {
                    val genieMessages = buildList {
                        if (systemText.isNotBlank()) {
                            add(GenieChatMessage("system", systemText, emptyList(), null, null, null))
                        }
                        request.messages.forEach { msg ->
                            val role = if (msg.sender == ChatMessage.Sender.USER) "user" else "assistant"
                            add(GenieChatMessage(role, msg.text, emptyList(), null, null, null))
                        }
                    }.toTypedArray()
                    val formattedPrompt = try {
                        val tpl = loaded.wrapper.applyChatTemplate(genieMessages, null, true, false, false)
                        tpl.getOrNull()?.formattedText ?: buildFallbackPrompt(request)
                    } catch (t: Throwable) {
                        Log.w(TAG, "applyChatTemplate failed, using fallback prompt: ${t.message}")
                        buildFallbackPrompt(request)
                    }
                    runCatching { loaded.wrapper.reset() }
                    loaded.wrapper.generateStreamFlow(formattedPrompt, null, null, 0, genConfig)
                }
                is LoadedGenieModel.Vision -> {
                    val vlmMessages = buildList {
                        if (systemText.isNotBlank()) {
                            add(
                                VlmChatMessage(
                                    role = "system",
                                    contents = listOf(VlmContent("text", systemText)),
                                    toolCalls = emptyList(),
                                    toolCallId = null,
                                    toolName = null,
                                    reasoningContent = null
                                )
                            )
                        }
                        request.messages.forEach { msg ->
                            val role = if (msg.sender == ChatMessage.Sender.USER) "user" else "assistant"
                            val contents = buildList {
                                msg.imageBase64?.takeIf { it.isNotBlank() }?.let { imgData ->
                                    val imgPath = if (imgData.startsWith("file://")) {
                                        imgData.removePrefix("file://")
                                    } else {
                                        val bytes = android.util.Base64.decode(imgData, android.util.Base64.DEFAULT)
                                        val tmp = File(context.cacheDir, "vlm_${System.nanoTime()}.jpg").apply {
                                            writeBytes(bytes)
                                        }
                                        tempImageFiles += tmp
                                        tmp.absolutePath
                                    }
                                    add(VlmContent("image", imgPath))
                                }
                                add(VlmContent("text", msg.text))
                            }
                            add(
                                VlmChatMessage(
                                    role = role,
                                    contents = contents,
                                    toolCalls = emptyList(),
                                    toolCallId = null,
                                    toolName = null,
                                    reasoningContent = null
                                )
                            )
                        }
                    }.toTypedArray()
                    val formattedPrompt = try {
                        val tpl = loaded.wrapper.applyChatTemplate(vlmMessages, null, true, false)
                        tpl.getOrNull()?.formattedText ?: buildFallbackPrompt(request)
                    } catch (t: Throwable) {
                        Log.w(TAG, "VLM applyChatTemplate failed, using fallback prompt: ${t.message}")
                        buildFallbackPrompt(request)
                    }
                    val injectedConfig = loaded.wrapper.injectMediaPathsToConfig(vlmMessages, genConfig)
                    runCatching { loaded.wrapper.reset() }
                    loaded.wrapper.generateStreamFlow(formattedPrompt, injectedConfig)
                }
            }

            streamFlow.collect { event ->
                when (event) {
                    is LlmStreamResult.Token -> {
                        val cleaned = thinkFilter.push(event.text)
                        if (cleaned.isNotEmpty()) emit(cleaned)
                    }
                    is LlmStreamResult.Completed -> {
                        val tail = thinkFilter.flush()
                        if (tail.isNotEmpty()) emit(tail)
                        val p = event.profile
                        onProfile?.invoke(p)
                        _telemetry.value = _telemetry.value.copy(
                            activeModelId = modelId,
                            tokensPerSec = p.decodingSpeed,
                            ttftMs = p.ttftMs,
                            ramMb = readProcessRamMb()
                        )
                    }
                    is LlmStreamResult.Error -> {
                        throw LLMErrorMapper.fromThrowable(name, modelId, event.throwable)
                    }
                }
            }
        } catch (c: CancellationException) {
            when (loaded) {
                is LoadedGenieModel.Text -> runCatching { loaded.wrapper.stopStream() }
                is LoadedGenieModel.Vision -> runCatching { loaded.wrapper.stopStream() }
            }
            throw c
        } catch (t: Throwable) {
            throw LLMErrorMapper.fromThrowable(name, modelId, t)
        } finally {
            tempImageFiles.forEach { runCatching { it.delete() } }
        }
    }.flowOn(Dispatchers.IO)

    private fun buildCompactOnDevicePlanningPrompt(userQuery: String, memoryContext: String): String {
        val coreActionNames = setOf(
            "OPEN_APP", "CLOSE_APP", "ASK_USER", "ANALYZE_SCREENSHOT",
            "READ_AND_REMEMBER_SCREEN", "RECALL_MEMORY",
            "CREATE_CALENDAR_EVENT", "LIST_CALENDAR_TODAY", "LIST_CALENDAR_WEEK", "LIST_CALENDAR_MONTH",
            "SET_ALARM", "SET_TIMER", "SET_REMINDER",
            "SEND_WHATSAPP", "SEND_SMS", "MAKE_CALL",
            "PLAY_MUSIC", "PLAY_YOUTUBE", "WEB_SEARCH", "GET_SYSTEM_INFO",
            "CLICK_TEXT", "TYPE_TEXT", "PRESS_ENTER"
        )
        val combined = "$userQuery ${memoryContext.take(400)}".lowercase()
        val enabledCategories = buildSet {
            if (Regex("""uber|ola|ride|cab|taxi|direction|map|route|traffic|flight|deliver|track|navigate""").containsMatchIn(combined)) add(ActionCategory.TRANSPORT)
            if (Regex("""pay|upi|balance|bank|money|split|bill|rupee|inr""").containsMatchIn(combined)) add(ActionCategory.FINANCE)
            if (Regex("""buy|order|food|grocery|amazon|flipkart|cart|swiggy|zomato""").containsMatchIn(combined)) add(ActionCategory.SHOPPING)
            if (Regex("""light|thermostat|temp|lock|door|smart|lamp""").containsMatchIn(combined)) add(ActionCategory.SMART_HOME)
            if (Regex("""macro|routine|briefing|morning""").containsMatchIn(combined)) add(ActionCategory.MACRO)
            if (Regex("""file|folder|zip|unzip|directory|storage|download""").containsMatchIn(combined)) add(ActionCategory.ADVANCED)
            if (Regex("""notif|reply|unread|alert""").containsMatchIn(combined)) add(ActionCategory.NOTIFICATION)
            if (Regex("""weather|news|calc|math|translate|define|convert|currency|stock|summarize|fact""").containsMatchIn(combined)) add(ActionCategory.INFORMATION)
            if (Regex("""call|text|sms|ping|message|whatsapp|telegram|email|mail|contact|number|video""").containsMatchIn(combined)) add(ActionCategory.COMMUNICATION)
            if (Regex("""calendar|event|schedule|meeting|deadline|task|note|remind|alarm|timer|reschedule|update|delete|cancel""").containsMatchIn(combined)) add(ActionCategory.PRODUCTIVITY)
            if (Regex("""play|song|music|spotify|youtube|video|photo|camera|pause|next|prev|seek|volume""").containsMatchIn(combined)) add(ActionCategory.MEDIA)
            if (Regex("""wifi|bluetooth|flashlight|torch|brightness|volume|dnd|hotspot|data|setting|clipboard|browser|url|screen|battery""").containsMatchIn(combined)) add(ActionCategory.SYSTEM)
        }

        val allEligible = ActionSchema.ALL_ACTIONS.filter { it.category != ActionCategory.SOCIAL }
        val selectedActions = allEligible.filter { def ->
            def.name in coreActionNames || def.category in enabledCategories
        }
        val compactActions = selectedActions.joinToString("\n") { def ->
            val params = def.params.joinToString(", ") { it.name }
            "${def.name}($params)"
        }
        val prompt = buildString {
            appendLine("You are CAPRI, an Android action planner. Output ONLY valid raw JSON (no markdown, no prose).")
            appendLine("Allowed actions:")
            appendLine(compactActions)
            appendLine()
            appendLine("Rule: If the user asks to open an app AND search/type/message inside it, output ALL steps (never stop at just OPEN_APP).")
            appendLine("Output format (every step MUST have stepId, order, description, action, params):")
            appendLine("""{"goal":"short goal","estimatedDuration":"5s","estimatedSteps":2,"steps":[{"stepId":"s1","order":1,"description":"step desc","action":"ACTION_NAME","params":{"key":"val"}}]}""")
            appendLine("Examples:")
            appendLine("""User: open reddit and search open droid -> {"goal":"Open Reddit and search open droid","estimatedDuration":"6s","estimatedSteps":4,"steps":[{"stepId":"s1","order":1,"description":"Open Reddit","action":"OPEN_APP","params":{"appName":"Reddit"}},{"stepId":"s2","order":2,"description":"Tap search","action":"CLICK_TEXT","params":{"text":"Search"}},{"stepId":"s3","order":3,"description":"Type search query","action":"TYPE_TEXT","params":{"searchText":"Search","content":"open droid"}},{"stepId":"s4","order":4,"description":"Submit search","action":"PRESS_ENTER","params":{}}]}""")
            appendLine("""User: send hi to mom on whatsapp -> {"goal":"Send WhatsApp message to mom","estimatedDuration":"3s","estimatedSteps":1,"steps":[{"stepId":"s1","order":1,"description":"Send WhatsApp to mom","action":"SEND_WHATSAPP","params":{"contact":"mom","message":"hi"}}]}""")
            if (memoryContext.isNotBlank()) {
                appendLine()
                appendLine("Context:")
                appendLine(memoryContext.take(1200))
            }
        }
        Log.d(TAG, "Category-expanded actions: ${selectedActions.size}/${allEligible.size} (${prompt.length} chars, cats=${enabledCategories.joinToString(",")})")
        return prompt
    }

    private fun appendTraceJsonl(purpose: String, userPrompt: String, output: String, latencyMs: Long) {
        try {
            val dir = context.externalCacheDir ?: context.cacheDir
            val file = File(dir, "capri_traces.jsonl")
            if (file.exists() && file.length() > 2 * 1024 * 1024) {
                file.delete()
            }
            val safeUser = userPrompt.take(1000)
                .replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            val safeOut = output.take(1500)
                .replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
            val line = """{"ts":${System.currentTimeMillis()},"purpose":"$purpose","latencyMs":$latencyMs,"user":"$safeUser","assistant":"$safeOut"}"""
            file.appendText(line + "\n")
        } catch (_: Exception) {
        }
    }

    private fun buildFallbackPrompt(request: LLMRequest): String = buildString {
        if (request.systemPrompt.isNotBlank()) {
            append("<|im_start|>system\n").append(request.systemPrompt).append("<|im_end|>\n")
        }
        request.messages.forEach { msg ->
            val role = if (msg.sender == ChatMessage.Sender.USER) "user" else "assistant"
            append("<|im_start|>").append(role).append("\n")
            append(msg.text).append("<|im_end|>\n")
        }
        append("<|im_start|>assistant\n")
    }

    private fun readProcessRamMb(): Long {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        val info = am.getProcessMemoryInfo(intArrayOf(android.os.Process.myPid())).firstOrNull() ?: return 0L
        return info.totalPss / 1024L
    }

    fun release() {
        when (val current = loadedModel) {
            is LoadedGenieModel.Text -> runCatching { current.wrapper.close() }
            is LoadedGenieModel.Vision -> runCatching { current.wrapper.close() }
            null -> {}
        }
        loadedModel = null
        loadedKey = null
    }
}

/**
 * Strips `<think>...</think>` blocks (including unmatched `</think>` when the chat template
 * opens `<think>` in the prompt) and special chat tokens (`<|im_start|>`, `<|im_end|>`,
 * `<|endoftext|>`) from streaming token output.
 */
private class ThinkTagStreamFilter {
    private val buffer = StringBuilder()
    private var insideThink = false
    private var trimLeadingWhitespace = true
    private var seenVisibleOutput = false

    fun push(chunk: String): String {
        if (chunk.isEmpty()) return ""
        val sanitized = chunk
            .replace("<|im_end|>", "")
            .replace("<|endoftext|>", "")
        if (sanitized.isEmpty()) return ""

        // If the model starts generating the next turn (<|im_start|>user...), ignore it.
        if (seenVisibleOutput && sanitized.contains("<|im_start|>")) {
            val before = sanitized.substringBefore("<|im_start|>")
            return emitVisible(before)
        }

        buffer.append(sanitized.replace("<|im_start|>", ""))
        val out = StringBuilder()

        while (buffer.isNotEmpty()) {
            if (insideThink) {
                val closeIdx = buffer.indexOf("</think>")
                if (closeIdx >= 0) {
                    buffer.delete(0, closeIdx + "</think>".length)
                    insideThink = false
                    trimLeadingWhitespace = true
                } else {
                    if (buffer.length > 7) {
                        buffer.delete(0, buffer.length - 7)
                    }
                    break
                }
            } else {
                val closeIdx = buffer.indexOf("</think>")
                val openIdx = buffer.indexOf("<think>")
                if (closeIdx >= 0 && (openIdx < 0 || closeIdx < openIdx)) {
                    // Template opened <think> in prompt: drop everything up to and including </think>
                    buffer.delete(0, closeIdx + "</think>".length)
                    trimLeadingWhitespace = true
                    continue
                }
                if (openIdx >= 0) {
                    if (openIdx > 0) {
                        out.append(emitVisible(buffer.substring(0, openIdx)))
                    }
                    buffer.delete(0, openIdx + "<think>".length)
                    insideThink = true
                } else {
                    // Hold up to 8 chars if buffer ends with a partial "<think>" or "</think>" prefix
                    val partialLen = maxOf(
                        partialPrefixLen(buffer, "<think>"),
                        partialPrefixLen(buffer, "</think>")
                    )
                    // Also hold a short initial window (<= 16 chars) before first visible emit
                    // so "\n\n</think>\n\n" at stream start is stripped before rendering.
                    if (!seenVisibleOutput && buffer.length < 16) {
                        break
                    }
                    val safeLen = buffer.length - partialLen
                    if (safeLen > 0) {
                        out.append(emitVisible(buffer.substring(0, safeLen)))
                        buffer.delete(0, safeLen)
                    }
                    break
                }
            }
        }
        return out.toString()
    }

    fun flush(): String {
        if (insideThink) {
            buffer.clear()
            return ""
        }
        val closeIdx = buffer.indexOf("</think>")
        if (closeIdx >= 0) {
            buffer.delete(0, closeIdx + "</think>".length)
            trimLeadingWhitespace = true
        }
        val rem = emitVisible(buffer.toString())
        buffer.clear()
        return rem
    }

    private fun emitVisible(text: String): String {
        val result = if (trimLeadingWhitespace) text.trimStart() else text
        if (result.isNotEmpty()) {
            trimLeadingWhitespace = false
            seenVisibleOutput = true
        }
        return result
    }

    private fun partialPrefixLen(sb: CharSequence, tag: String): Int {
        val maxCheck = minOf(sb.length, tag.length - 1)
        for (len in maxCheck downTo 1) {
            var match = true
            for (i in 0 until len) {
                if (sb[sb.length - len + i] != tag[i]) {
                    match = false
                    break
                }
            }
            if (match) return len
        }
        return 0
    }
}
