package com.opendroid.ai.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.opendroid.ai.core.llm.ProviderCatalog
import com.opendroid.ai.core.llm.providers.GenieXComputeTarget
import com.opendroid.ai.core.llm.providers.GenieXProvider
import com.opendroid.ai.core.llm.providers.GenieXRuntime
import com.opendroid.ai.core.llm.providers.GenieXTelemetry
import com.opendroid.ai.data.models.LLMConfig
import com.opendroid.ai.data.repository.ModelRepository
import com.opendroid.ai.data.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class ModelsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val genieXProvider: GenieXProvider,
    private val settingsRepository: SettingsRepository,
    val modelRepository: ModelRepository
) : ViewModel() {

    val llmConfig: StateFlow<LLMConfig> = settingsRepository.llmConfig
        .stateIn(viewModelScope, SharingStarted.Eagerly, LLMConfig())
    val telemetry: StateFlow<GenieXTelemetry> = genieXProvider.telemetry

    private val _localModels = MutableStateFlow<List<File>>(emptyList())
    val localModels: StateFlow<List<File>> = _localModels.asStateFlow()

    private val _importStatus = MutableStateFlow<String?>(null)
    val importStatus: StateFlow<String?> = _importStatus.asStateFlow()

    init {
        refreshLocalModels()
    }

    fun refreshLocalModels() {
        viewModelScope.launch(Dispatchers.IO) {
            _localModels.value = genieXProvider.discoverLocalModelFiles()
        }
    }

    fun getSettingsFor(modelId: String) = genieXProvider.getModelSettings(modelId)

    fun setComputeTarget(modelId: String, target: GenieXComputeTarget) {
        val current = genieXProvider.getModelSettings(modelId)
        genieXProvider.updateModelSettings(modelId, current.copy(computeTarget = target))
        refreshLocalModels()
    }

    fun setRuntime(modelId: String, runtime: GenieXRuntime) {
        val current = genieXProvider.getModelSettings(modelId)
        genieXProvider.updateModelSettings(modelId, current.copy(runtime = runtime))
        refreshLocalModels()
    }

    fun setNCtx(modelId: String, nCtx: Int) {
        val current = genieXProvider.getModelSettings(modelId)
        genieXProvider.updateModelSettings(modelId, current.copy(nCtx = nCtx))
        refreshLocalModels()
    }

    fun selectActiveProvider(providerName: String) {
        viewModelScope.launch {
            settingsRepository.updateConfig { current ->
                current.copy(activeProvider = providerName)
            }
        }
    }

    fun selectModelForProvider(providerName: String, modelId: String) {
        viewModelScope.launch {
            settingsRepository.updateConfig { current ->
                current.copy(
                    activeProvider = providerName,
                    selectedModels = (current.selectedModels ?: emptyMap()) + (providerName to modelId)
                )
            }
        }
    }

    fun moveFallback(index: Int, delta: Int) {
        val chain = effectiveFallbackChain(llmConfig.value).toMutableList()
        val target = index + delta
        if (index !in chain.indices || target !in chain.indices) return
        val item = chain.removeAt(index)
        chain.add(target, item)
        viewModelScope.launch {
            settingsRepository.updateConfig { current ->
                current.copy(
                    activeProvider = chain.first(),
                    fallbackProviders = chain.drop(1)
                )
            }
        }
    }

    fun effectiveFallbackChain(config: LLMConfig): List<String> {
        val defaults = listOf(
            ProviderCatalog.GENIEX,
            ProviderCatalog.ON_DEVICE,
            ProviderCatalog.CUSTOM_OPENAI,
            ProviderCatalog.GEMINI
        )
        val raw = (listOf(config.activeProvider) + config.fallbackProviders + defaults)
            .map(ProviderCatalog::canonicalName)
            .filter(ProviderCatalog::isKnown)
            .distinct()
        return raw
    }

    fun importLocalModel(uri: Uri) {
        viewModelScope.launch {
            _importStatus.value = "Importing model…"
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val fileName = resolveFileName(uri) ?: "imported_model.gguf"
                    val lower = fileName.lowercase()
                    if (lower.endsWith(".litertlm") || lower.endsWith(".task")) {
                        // Delegate LiteRT / MediaPipe bundles to ModelRepository if supported
                        val destDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "models/imported").apply { mkdirs() }
                        val dest = File(destDir, fileName)
                        val input = requireNotNull(context.contentResolver.openInputStream(uri)) {
                            "Unable to read selected file"
                        }
                        input.use { stream ->
                            dest.outputStream().use { output -> stream.copyTo(output, bufferSize = 256 * 1024) }
                        }
                        "Imported $fileName (${dest.length() / (1024 * 1024)} MB)"
                    } else {
                        val destDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "models/geniex").apply { mkdirs() }
                        val dest = File(destDir, fileName)
                        val input = requireNotNull(context.contentResolver.openInputStream(uri)) {
                            "Unable to read selected file"
                        }
                        input.use { stream ->
                            dest.outputStream().use { output -> stream.copyTo(output, bufferSize = 256 * 1024) }
                        }
                        selectModelForProvider(ProviderCatalog.GENIEX, fileName)
                        "Imported $fileName to GenieX (${dest.length() / (1024 * 1024)} MB)"
                    }
                }.getOrElse { "Import failed: ${it.message}" }
            }
            _importStatus.value = outcome
            refreshLocalModels()
        }
    }

    private fun resolveFileName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) return cursor.getString(idx)
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
