package com.opendroid.ai.core.agent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.Base64
import android.util.Log
import com.opendroid.ai.accessibility.OpenDroidAccessibilityService
import com.opendroid.ai.actions.ActionDispatcher
import com.opendroid.ai.core.llm.LLMProviderFactory
import com.opendroid.ai.core.llm.LLMRequest
import com.opendroid.ai.core.llm.ProviderCatalog
import com.opendroid.ai.core.llm.ResponseFormat
import com.opendroid.ai.core.llm.providers.GenieXProvider
import com.opendroid.ai.data.models.ChatMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class VisualStepDecision(
    val action: String,
    val params: Map<String, String>,
    val reason: String
)

data class VisualLoopResult(
    val completed: Boolean,
    val summary: String,
    val stepsExecuted: Int
)

/**
 * Generalized Vision-First Set-of-Mark (SoM) GUI grounding loop backed by
 * AccessibilityService hardware screenshots + gestures and unified VLM
 * (GenieX Qwen3-VL-4B VlmWrapper or OpenRouter VLM, with text-SoM fallback).
 */
@Singleton
class VisualAgentLoop @Inject constructor(
    private val llmProviderFactory: LLMProviderFactory,
    private val genieXProvider: GenieXProvider,
    private val actionDispatcher: ActionDispatcher
) {
    companion object {
        private const val TAG = "VisualAgentLoop"
        private const val MAX_STEPS = 10
        private const val MAX_IMAGE_DIM = 960
        private const val POST_LAUNCH_DELAY_MS = 1200L
        private const val POST_ACTION_DELAY_MS = 1200L
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun shouldUseVisualLoop(query: String, isMultiStep: Boolean): Boolean {
        if (OpenDroidAccessibilityService.getInstance() == null) return false
        val lower = query.lowercase()
        val hasUiFollowUp = lower.contains("search") ||
            lower.contains("click") ||
            lower.contains("tap") ||
            lower.contains("type") ||
            lower.contains("scroll") ||
            lower.contains("swipe") ||
            lower.contains("select") ||
            (lower.contains("open ") && (lower.contains(" and ") || lower.contains(" then ")))
        return hasUiFollowUp && (isMultiStep || lower.contains(" and ") || lower.contains(" then "))
    }

    suspend fun execute(
        goal: String,
        context: Context,
        onStepProgress: (String) -> Unit,
        maxSteps: Int = MAX_STEPS,
        skipInitialLaunch: Boolean = false,
        stopWhen: (() -> Boolean)? = null
    ): VisualLoopResult {
        val history = mutableListOf<String>()
        var stepsExecuted = 0

        if (!skipInitialLaunch) {
            extractLeadingAppLaunch(goal)?.let { appName ->
                onStepProgress("Opening $appName…")
                val res = actionDispatcher.execute("OPEN_APP", mapOf("appName" to appName), context)
                stepsExecuted++
                history += "Step $stepsExecuted: OPEN_APP(appName=\"$appName\") -> ${if (res.success) res.data ?: "OK" else res.error ?: "FAILED"}"
                delay(POST_LAUNCH_DELAY_MS)
            }
        }

        var lastActionKey = ""
        var repeatedActionCount = 0
        var loopHint = ""

        for (step in 1..maxSteps) {
            if (stopWhen?.invoke() == true) {
                return VisualLoopResult(true, "Completed: $goal", stepsExecuted)
            }

            val service = OpenDroidAccessibilityService.getInstance()
                ?: return VisualLoopResult(false, "Accessibility Service is not active.", stepsExecuted)

            val nodes = service.dumpInteractiveNodes(maxNodes = 40)
            val markMap = nodes.mapIndexed { idx, node -> (idx + 1) to node }.toMap()

            onStepProgress("Observing screen (step $step/$maxSteps)…")
            val somBase64 = captureAndAnnotateSom(context, service, markMap)

            val decision = requestNextAction(
                goal = goal,
                history = history,
                markMap = markMap,
                somImageBase64 = somBase64,
                extraHint = loopHint
            ) ?: return VisualLoopResult(
                false,
                "Could not determine next visual step after $stepsExecuted action(s).",
                stepsExecuted
            )

            Log.d(TAG, "Step $step decision: ${decision.action} ${decision.params} (${decision.reason})")

            val actionName = decision.action.uppercase()
            if (actionName == "DONE") {
                val summary = decision.params["summary"]
                    ?: decision.reason.takeIf { it.isNotBlank() }
                    ?: "Completed: $goal"
                return VisualLoopResult(true, summary, stepsExecuted)
            }

            if (actionName == "ASK_USER") {
                val question = decision.params["question"]
                    ?: decision.reason.takeIf { it.isNotBlank() }
                    ?: "Need your input before continuing."
                return VisualLoopResult(false, question, stepsExecuted)
            }

            if (ActionSchema.isNeverAutoApprove(actionName)) {
                return VisualLoopResult(
                    false,
                    "Stopped before $actionName (${decision.reason}) — confirmation required.",
                    stepsExecuted
                )
            }

            val actionKey = "$actionName:${decision.params.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }}"
            if (actionKey == lastActionKey) {
                repeatedActionCount++
                if (repeatedActionCount >= 2) {
                    return VisualLoopResult(
                        false,
                        "Stopped because $actionName repeated without screen progress.",
                        stepsExecuted
                    )
                }
                loopHint = "Previous action ($actionName) did not change the screen; try a different element or swipe."
            } else {
                lastActionKey = actionKey
                repeatedActionCount = 0
                loopHint = ""
            }

            onStepProgress(decision.reason.ifBlank { "Executing $actionName…" })
            val execResult = executeDecision(actionName, decision.params, markMap, context, service)
            stepsExecuted++
            history += "Step $stepsExecuted: $actionName(${decision.params}) -> $execResult"

            delay(POST_ACTION_DELAY_MS)
            if (stopWhen?.invoke() == true) {
                return VisualLoopResult(true, "Completed: $goal", stepsExecuted)
            }
        }

        return VisualLoopResult(
            completed = true,
            summary = "Executed $stepsExecuted visual step(s) for: $goal",
            stepsExecuted = stepsExecuted
        )
    }

    private suspend fun captureAndAnnotateSom(
        context: Context,
        service: OpenDroidAccessibilityService,
        markMap: Map<Int, OpenDroidAccessibilityService.UiNodeInfo>
    ): String? {
        val raw = service.takeScreenshotBitmap() ?: return null
        return try {
            val maxDim = maxOf(raw.width, raw.height).coerceAtLeast(1)
            val scale = if (maxDim > MAX_IMAGE_DIM) MAX_IMAGE_DIM.toFloat() / maxDim else 1f
            val targetW = (raw.width * scale).toInt().coerceAtLeast(1)
            val targetH = (raw.height * scale).toInt().coerceAtLeast(1)
            val annotated = if (scale < 1f) {
                Bitmap.createScaledBitmap(raw, targetW, targetH, true)
            } else {
                raw.copy(Bitmap.Config.ARGB_8888, true)
            }

            val canvas = Canvas(annotated)
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = Color.parseColor("#FF1744")
            }
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.parseColor("#CC08090C")
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#10E84B")
                textSize = 22f
                isFakeBoldText = true
            }

            markMap.forEach { (id, node) ->
                val left = (node.centerX - 36) * scale
                val top = (node.centerY - 22) * scale
                val right = (node.centerX + 36) * scale
                val bottom = (node.centerY + 22) * scale
                canvas.drawRect(left, top, right, bottom, boxPaint)
                val label = "[$id]"
                val labelW = textPaint.measureText(label) + 10f
                val pill = RectF(left, (top - 24f).coerceAtLeast(0f), left + labelW, (top + 2f).coerceAtLeast(24f))
                canvas.drawRect(pill, bgPaint)
                canvas.drawText(label, pill.left + 5f, pill.bottom - 5f, textPaint)
            }

            val cacheDir = context.externalCacheDir ?: context.cacheDir
            val debugFile = File(cacheDir, "last_som.png")
            debugFile.outputStream().use { out ->
                annotated.compress(Bitmap.CompressFormat.PNG, 90, out)
            }

            val jpgStream = ByteArrayOutputStream()
            annotated.compress(Bitmap.CompressFormat.JPEG, 78, jpgStream)
            if (annotated !== raw) annotated.recycle()
            Base64.encodeToString(jpgStream.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.w(TAG, "SoM annotation failed: ${e.message}")
            null
        } finally {
            raw.recycle()
        }
    }

    private suspend fun requestNextAction(
        goal: String,
        history: List<String>,
        markMap: Map<Int, OpenDroidAccessibilityService.UiNodeInfo>,
        somImageBase64: String?,
        extraHint: String
    ): VisualStepDecision? {
        val activeProvider = llmProviderFactory.getActiveProvider()
        val canUseVision = when {
            activeProvider.name.contains("GenieX", ignoreCase = true) -> genieXProvider.isVlmReady()
            activeProvider.name.contains("OpenRouter", ignoreCase = true) ||
                activeProvider.name.contains("Gemini", ignoreCase = true) -> true
            else -> false
        }
        val imagePayload = if (canUseVision) somImageBase64 else null

        val screenH = OpenDroidAccessibilityService.getInstance()?.resources?.displayMetrics?.heightPixels?.coerceAtLeast(1) ?: 2400
        val marksText = if (markMap.isEmpty()) {
            "(no accessible marks; use CLICK_XY or SWIPE)"
        } else {
            markMap.entries.joinToString("\n") { (id, node) ->
                val rawLabel = when {
                    node.text.isNotBlank() && node.contentDesc.isNotBlank() && !node.text.equals(node.contentDesc, ignoreCase = true) ->
                        "${node.text} | ${node.contentDesc}"
                    else -> node.text.ifBlank { node.contentDesc }
                }.replace("\n", " ").take(90)
                val normY = ((node.centerY * 1000) / screenH).coerceIn(0, 1000)
                "[$id] ${if (node.editable) "INPUT" else "BTN"} y=$normY \"$rawLabel\""
            }
        }
        val historyText = if (history.isEmpty()) "(none)" else history.takeLast(6).joinToString("\n")
        val hintLine = if (extraHint.isNotBlank()) "\nWARNING: $extraHint" else ""

        val prompt = """
GOAL: $goal
HISTORY:
$historyText$hintLine

SET-OF-MARK ELEMENTS:
$marksText

Emit ONLY ONE flat JSON action for the next step:
- {"action":"CLICK_MARK","id":7,"reason":"..."}
- {"action":"CLICK_XY","x":500,"y":300,"reason":"..."} (normalized 0..1000)
- {"action":"TYPE_TEXT","markId":4,"text":"spider","submit":true,"reason":"..."}
- {"action":"SWIPE","direction":"up|down|left|right","reason":"..."}
- {"action":"BACK","reason":"..."}
- {"action":"WAIT","ms":1500,"reason":"..."}
- {"action":"DONE","summary":"...","reason":"..."}
- {"action":"ASK_USER","question":"...","reason":"..."}
""".trimIndent()

        return try {
            val response = activeProvider.complete(
                LLMRequest(
                    systemPrompt = "You are CAPRI's Android visual UI agent. Output ONLY valid raw JSON for one next action.",
                    messages = listOf(
                        ChatMessage(
                            id = UUID.randomUUID().toString(),
                            text = prompt,
                            sender = ChatMessage.Sender.USER,
                            imageBase64 = imagePayload
                        )
                    ),
                    temperature = 0.0f,
                    maxTokens = 160,
                    responseFormat = ResponseFormat.JSON
                )
            )
            parseDecision(response.content)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            Log.e(TAG, "Visual grounding request failed: ${e.message}")
            null
        }
    }

    private fun executeDecision(
        action: String,
        params: Map<String, String>,
        markMap: Map<Int, OpenDroidAccessibilityService.UiNodeInfo>,
        context: Context,
        service: OpenDroidAccessibilityService
    ): String {
        val metrics = context.resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()
        return when (action) {
            "CLICK_MARK" -> {
                val id = params["id"]?.toIntOrNull() ?: return "INVALID_MARK_ID"
                val node = markMap[id] ?: return "MARK_NOT_FOUND($id)"
                if (service.clickNode(node.index)) "OK" else "CLICK_FAILED($id)"
            }
            "CLICK_XY" -> {
                val nx = (params["x"]?.toFloatOrNull() ?: 500f).coerceIn(0f, 1000f) / 1000f
                val ny = (params["y"]?.toFloatOrNull() ?: 500f).coerceIn(0f, 1000f) / 1000f
                if (service.clickCoordinates(nx * w, ny * h)) "OK" else "TAP_FAILED"
            }
            "TYPE_TEXT" -> {
                val text = params["text"].orEmpty()
                val submit = params["submit"]?.toBooleanStrictOrNull() ?: true
                val markId = params["markId"]?.toIntOrNull() ?: params["id"]?.toIntOrNull()
                val ok = if (markId != null && markMap[markId] != null) {
                    service.typeIntoNode(markMap.getValue(markId).index, text, submit)
                } else {
                    val nx = (params["x"]?.toFloatOrNull() ?: 500f).coerceIn(0f, 1000f) / 1000f
                    val ny = (params["y"]?.toFloatOrNull() ?: 250f).coerceIn(0f, 1000f) / 1000f
                    service.typeIntoXY(nx * w, ny * h, text, submit)
                }
                if (ok) "OK" else "TYPE_FAILED"
            }
            "SWIPE" -> {
                val dir = params["direction"] ?: "up"
                if (service.swipeDirection(dir)) "OK" else "SWIPE_FAILED"
            }
            "BACK" -> if (service.performBack()) "OK" else "BACK_FAILED"
            "WAIT" -> {
                val ms = (params["ms"]?.toLongOrNull() ?: 1200L).coerceIn(300L, 3000L)
                Thread.sleep(ms)
                "OK"
            }
            else -> "UNSUPPORTED($action)"
        }
    }

    private fun parseDecision(raw: String): VisualStepDecision? {
        val cleaned = raw
            .replace(Regex("(?s)<think>.*?</think>"), "")
            .replace("```json", "")
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val jsonSlice = cleaned.substring(start, end + 1)
        return try {
            val obj = json.parseToJsonElement(jsonSlice).jsonObject
            val action = obj["action"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (action.isBlank()) return null
            val reason = obj["reason"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val paramsObj: JsonObject = obj["params"]?.let {
                runCatching { it.jsonObject }.getOrNull()
            } ?: obj
            val params = paramsObj.entries
                .filter { (k, _) -> k !in setOf("action", "reason", "params") }
                .mapNotNull { (k, v) -> v.jsonPrimitive.contentOrNull?.let { k to it } }
                .toMap()
            VisualStepDecision(action, params, reason)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse visual step JSON: $jsonSlice (${e.message})")
            null
        }
    }

    private fun extractLeadingAppLaunch(goal: String): String? {
        val match = Regex(
            """^\s*(?:please\s+)?(?:can\s+you\s+)?open\s+([a-zA-Z0-9 ._-]+?)(?:\s+(?:and|then)\b|$)""",
            RegexOption.IGNORE_CASE
        ).find(goal) ?: return null
        return match.groupValues[1].trim().takeIf { it.isNotBlank() }
    }
}
