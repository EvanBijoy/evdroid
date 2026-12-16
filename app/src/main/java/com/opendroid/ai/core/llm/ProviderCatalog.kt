package com.opendroid.ai.core.llm

/**
 * Stable provider identity and defaults used by Settings, request resolution,
 * connection tests, and providers.
 *
 * Scoped strictly to:
 * 1. Local NPU / On-Device: Qualcomm GenieX + LiteRT/AICore fallback
 * 2. Custom OpenAI-Compatible Endpoint (localhost / Tailscale)
 * 3. Emergency Cloud Fallback: OpenRouter / Google Gemini
 */
object ProviderCatalog {
    data class ProviderSpec(
        val displayName: String,
        val defaultModel: String,
        val canonicalName: String = displayName
    )

    const val GENIEX = "GenieX (On-device)"
    const val ON_DEVICE = "On-Device AI"
    const val LEGACY_ON_DEVICE = "Gemma 4 (On-device)"
    const val LITERT = "LiteRT-LM (On-device)"
    const val CUSTOM_OPENAI = "Custom OpenAI Compatible"
    const val OPENROUTER = "OpenRouter"
    const val GEMINI = "Google Gemini"

    val providers: List<ProviderSpec> = listOf(
        ProviderSpec(GENIEX, "Qwen3-4B-Q4_0.gguf"),
        ProviderSpec(ON_DEVICE, "gemma-4-on-device"),
        ProviderSpec(LITERT, "qwen-2.5-0.5b-it-litert"),
        ProviderSpec(CUSTOM_OPENAI, "custom-model"),
        ProviderSpec(OPENROUTER, "openrouter/auto"),
        ProviderSpec(GEMINI, "gemini-2.5-flash"),
        ProviderSpec(LEGACY_ON_DEVICE, "gemma-4-on-device", ON_DEVICE)
    )

    private val byExternalName = providers.associateBy { it.displayName }
    private val byCanonicalName = providers.associateBy { it.canonicalName }

    fun canonicalName(providerName: String): String =
        byExternalName[providerName.trim()]?.canonicalName ?: providerName.trim()

    fun isKnown(providerName: String): Boolean {
        val normalized = canonicalName(providerName)
        return byCanonicalName.containsKey(normalized)
    }

    fun defaultModel(providerName: String): String {
        val normalized = canonicalName(providerName)
        return requireNotNull(byCanonicalName[normalized]) {
            "Unknown LLM provider: $providerName"
        }.defaultModel
    }

    fun requiresApiKey(providerName: String): Boolean = when (canonicalName(providerName)) {
        GEMINI,
        OPENROUTER,
        CUSTOM_OPENAI -> true
        else -> false
    }

    fun isOnDevice(providerName: String): Boolean = when (canonicalName(providerName)) {
        GENIEX, ON_DEVICE, LITERT -> true
        else -> false
    }
}
