package com.opendroid.ai.core.agent

import android.content.Context
import android.util.Log
import com.opendroid.ai.accessibility.OpenDroidAccessibilityService
import com.opendroid.ai.actions.ActionDispatcher
import com.opendroid.ai.core.llm.LLMProviderFactory
import com.opendroid.ai.core.llm.LLMRequest
import com.opendroid.ai.core.llm.RequestPurpose
import com.opendroid.ai.core.llm.ResponseFormat
import com.opendroid.ai.data.models.ChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class ReactiveStepDecision(
    val action: String,
    val params: Map<String, String>,
    val reason: String
)

data class ReactiveLoopResult(
    val completed: Boolean,
    val summary: String,
    val stepsExecuted: Int
)

/**
 * Reactive Observe → Act loop backed by live Accessibility node inspection
 * (with screenshot VLM fallback when the UI tree is empty/opaque or stalled).
 *
 * Designed so small on-device models (e.g. Qwen3-4B-Q4_0) only ever pick ONE
 * concrete next action against the live screen state instead of guessing blind
 * multi-step UI plans upfront.
 */
@Singleton
class ReactiveUiLoop @Inject constructor(
    private val llmProviderFactory: LLMProviderFactory,
    private val actionDispatcher: ActionDispatcher
) {
    companion object {
        private const val TAG = "ReactiveUiLoop"
        private const val MAX_STEPS = 8
        private const val POST_LAUNCH_DELAY_MS = 1200L
        private const val POST_ACTION_DELAY_MS = 850L
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun shouldUseReactiveLoop(query: String, isMultiStep: Boolean): Boolean {
        if (OpenDroidAccessibilityService.getInstance() == null) return false
        val lower = query.lowercase()
        val hasUiFollowUp = lower.contains("search") ||
            lower.contains("click") ||
            lower.contains("tap") ||
            lower.contains("type") ||
            lower.contains("scroll") ||
            lower.contains("select") ||
            lower.contains("open ") && (lower.contains(" and ") || lower.contains(" then "))
        return hasUiFollowUp && (isMultiStep || lower.contains(" and ") || lower.contains(" then "))
    }

    suspend fun execute(
        goal: String,
        context: Context,
        onStepProgress: (String) -> Unit,
        maxSteps: Int = MAX_STEPS,
        skipInitialLaunch: Boolean = false,
        stopWhen: (() -> Boolean)? = null
    ): ReactiveLoopResult {
        val history = mutableListOf<String>()
        var stepsExecuted = 0

        // 1. If the goal starts with opening an app, launch it immediately and let UI settle.
        if (!skipInitialLaunch) {
            extractLeadingAppLaunch(goal)?.let { appName ->
                onStepProgress("Opening $appName…")
                val res = actionDispatcher.execute("OPEN_APP", mapOf("appName" to appName), context)
                stepsExecuted++
                history += "Step $stepsExecuted: OPEN_APP(appName=\"$appName\") -> ${if (res.success) res.data ?: "OK" else res.error ?: "FAILED"}"
                delay(POST_LAUNCH_DELAY_MS)
            }
        }

        var previousSignature = ""
        var repeatedSignatureCount = 0

        for (step in 1..maxSteps) {
            if (stopWhen?.invoke() == true) {
                return ReactiveLoopResult(true, "Completed: $goal", stepsExecuted)
            }
            val service = OpenDroidAccessibilityService.getInstance()
                ?: return ReactiveLoopResult(false, "Accessibility Service is not active.", stepsExecuted)

            val nodes = service.dumpInteractiveNodes(maxNodes = 40)
            val signature = nodes.take(15).joinToString("|") { "${it.index}:${it.text}:${it.contentDesc}" }
            if (signature == previousSignature) {
                repeatedSignatureCount++
            } else {
                repeatedSignatureCount = 0
                previousSignature = signature
            }

            // VLM / Vision fallback when Accessibility tree is empty/opaque (<3 nodes) or stalled
            val useVisionFallback = nodes.size < 3 || repeatedSignatureCount >= 2
            val screenshotBase64 = if (useVisionFallback) {
                onStepProgress("Capturing screen for Vision grounding…")
                service.takeScreenshotAndEncode()
            } else {
                null
            }

            onStepProgress("Observing screen (step $step/$MAX_STEPS)…")
            val decision = requestNextAction(
                goal = goal,
                history = history,
                nodes = nodes,
                screenshotBase64 = screenshotBase64
            ) ?: return ReactiveLoopResult(
                false,
                "Could not determine next UI step after $stepsExecuted action(s).",
                stepsExecuted
            )

            Log.d(TAG, "Step $step decision: ${decision.action} ${decision.params} (${decision.reason})")

            if (decision.action.equals("DONE", ignoreCase = true)) {
                val summary = decision.params["summary"]
                    ?: decision.reason.takeIf { it.isNotBlank() }
                    ?: "Completed: $goal"
                return ReactiveLoopResult(true, summary, stepsExecuted)
            }

            // Guardrail: never auto-execute payment/checkout/destructive actions
            if (ActionSchema.isNeverAutoApprove(decision.action)) {
                return ReactiveLoopResult(
                    false,
                    "Stopped before ${decision.action} (${decision.reason}) — confirmation required.",
                    stepsExecuted
                )
            }

            onStepProgress(decision.reason.ifBlank { "${decision.action}…" })
            val result = actionDispatcher.execute(decision.action, decision.params, context)
            stepsExecuted++
            val outcome = if (result.success) result.data ?: "OK" else result.error ?: "FAILED"
            history += "Step $stepsExecuted: ${decision.action}(${decision.params}) -> $outcome"

            val submittedSearch = decision.action.equals("TYPE_INTO_NODE", ignoreCase = true) &&
                result.success &&
                (decision.params["submit"]?.toBooleanStrictOrNull() ?: true)
            val wantsPostSearchAction = Regex(
                """\b(?:click|tap|open|select|play|send|comment|reply|upvote)\b.*\b(?:first|top|result|post|video|link)\b""",
                RegexOption.IGNORE_CASE
            ).containsMatchIn(goal)
            if (submittedSearch && !wantsPostSearchAction) {
                return ReactiveLoopResult(
                    completed = true,
                    summary = decision.reason.takeIf { it.isNotBlank() } ?: "Completed: $goal",
                    stepsExecuted = stepsExecuted
                )
            }

            delay(POST_ACTION_DELAY_MS)
            if (stopWhen?.invoke() == true) {
                return ReactiveLoopResult(true, "Completed: $goal", stepsExecuted)
            }
        }

        return ReactiveLoopResult(
            completed = true,
            summary = "Executed $stepsExecuted step(s) for: $goal",
            stepsExecuted = stepsExecuted
        )
    }

    private suspend fun requestNextAction(
        goal: String,
        history: List<String>,
        nodes: List<OpenDroidAccessibilityService.UiNodeInfo>,
        screenshotBase64: String?
    ): ReactiveStepDecision? {
        val provider = llmProviderFactory.getActiveProvider()
        val nodesText = if (nodes.isEmpty()) {
            "(no accessible UI nodes found; use screenshot or SCROLL/PRESS_ENTER)"
        } else {
            nodes.joinToString("\n") { it.toCompactLine() }
        }
        val historyText = if (history.isEmpty()) "(none)" else history.joinToString("\n")

        val systemPrompt = """
            You are OpenDroid's reactive Android UI controller.
            Pick ONLY ONE next action to advance the user's goal based on the live UI nodes.
            Output ONLY raw JSON (no markdown, no explanation).

            Allowed actions:
            - CLICK_NODE: {"action":"CLICK_NODE","params":{"nodeIndex":"3"},"reason":"Tap Search icon"}
            - CLICK_CONTENT_DESC: {"action":"CLICK_CONTENT_DESC","params":{"desc":"Search"},"reason":"Tap Search"}
            - TYPE_INTO_NODE: {"action":"TYPE_INTO_NODE","params":{"nodeIndex":"2","text":"spider","submit":"true"},"reason":"Type query and submit"}
            - CLICK_COORDINATES: {"action":"CLICK_COORDINATES","params":{"x":"540","y":"220"},"reason":"Tap search bar"}
            - PRESS_ENTER: {"action":"PRESS_ENTER","params":{},"reason":"Submit search"}
            - SCROLL: {"action":"SCROLL","params":{"direction":"forward"},"reason":"Scroll down"}
            - DONE: {"action":"DONE","params":{"summary":"Opened Reddit and searched for spider"},"reason":"Goal reached"}

            Rules:
            - PRIORITY 1: If ANY node in LIVE_UI_NODES starts with [i] EDIT and you have not typed the target text yet, IMMEDIATELY use TYPE_INTO_NODE on that EDIT node's index with submit="true". Do NOT tap Search again when an EDIT box is already on screen!
            - PRIORITY 2: Only if NO EDIT node is visible and a Search icon/button is visible (BTN desc="Search" or text="Search"), tap it with CLICK_CONTENT_DESC or CLICK_NODE.
            - PRIORITY 3: When the target query has already been typed and submitted (search results are visible), emit DONE.
        """.trimIndent()

        val userPrompt = buildString {
            appendLine("GOAL: $goal")
            appendLine("PREVIOUS_STEPS:")
            appendLine(historyText)
            nodes.firstOrNull { it.editable }?.let { edit ->
                appendLine("HINT: Editable input box is [${edit.index}]. Use TYPE_INTO_NODE(nodeIndex=\"${edit.index}\", text=\"...\", submit=\"true\") instead of CLICK_NODE.")
            }
            appendLine("LIVE_UI_NODES:")
            appendLine(nodesText)
        }

        return try {
            val response = provider.complete(
                LLMRequest(
                    systemPrompt = systemPrompt,
                    messages = listOf(
                        ChatMessage(
                            id = UUID.randomUUID().toString(),
                            text = userPrompt,
                            sender = ChatMessage.Sender.USER,
                            imageBase64 = screenshotBase64
                        )
                    ),
                    temperature = 0.0f,
                    maxTokens = 256,
                    responseFormat = ResponseFormat.JSON,
                    purpose = RequestPurpose.GENERAL
                )
            )
            parseDecision(response.content)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.e(TAG, "Reactive step planning failed: ${e.message}", e)
            null
        }
    }

    private fun parseDecision(raw: String): ReactiveStepDecision? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val snippet = raw.substring(start, end + 1)
        val obj = runCatching { json.parseToJsonElement(snippet) as? JsonObject }.getOrNull() ?: return null
        val action = obj["action"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val reason = obj["reason"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val paramsObj = runCatching { obj["params"]?.jsonObject }.getOrNull()
        val params = buildMap<String, String> {
            paramsObj?.forEach { (k, v) ->
                put(k, v.jsonPrimitive.contentOrNull ?: v.toString().trim('"'))
            }
        }
        return ReactiveStepDecision(action = action, params = params, reason = reason)
    }

    private fun extractLeadingAppLaunch(goal: String): String? {
        val cleaned = goal.trim()
            .replace(Regex("""^(?:can you|could you|please)\s+""", RegexOption.IGNORE_CASE), "")
        val match = Regex("""^(?:open|launch|start)\s+([a-zA-Z0-9 ._-]+?)(?:\s+(?:and|then)\s+.+)$""", RegexOption.IGNORE_CASE)
            .find(cleaned)
        return match?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }
    }
}
