package com.opendroid.ai.core.service

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.opendroid.ai.R
import com.opendroid.ai.CapriOverlayActivity
import com.opendroid.ai.CapriOverlayCard
import com.opendroid.ai.MainActivity
import com.opendroid.ai.core.agent.AgentLoop
import com.opendroid.ai.core.agent.AgentState
import com.opendroid.ai.core.voice.CapriSfx
import com.opendroid.ai.core.voice.CapriSoundEffects
import com.opendroid.ai.core.voice.TextToSpeechEngine
import com.opendroid.ai.data.models.LLMConfig
import com.opendroid.ai.data.repository.ConversationRepository
import com.opendroid.ai.data.repository.SettingsRepository
import com.opendroid.ai.ui.components.CapriEdgeAlertView
import com.opendroid.ai.ui.components.CapriEventStyle
import com.opendroid.ai.ui.components.CapriPixelBlockTransition
import com.opendroid.ai.ui.components.CapriSpriteStrip
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.MonoTelemetryStyle
import com.opendroid.ai.ui.theme.OpenDroidTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * True `TYPE_APPLICATION_OVERLAY` floating HUD service.
 * Keeps the underlying app resumed and focused (`FLAG_NOT_FOCUSABLE` unless typing),
 * so `[SCAN SCREEN]` and `[REMEMBER]` always read the foreground app behind the HUD.
 */
@AndroidEntryPoint
class CapriOverlayService : Service(), LifecycleOwner, SavedStateRegistryOwner {

    @Inject lateinit var agentLoop: AgentLoop
    @Inject lateinit var conversationRepository: ConversationRepository
    @Inject lateinit var settingsRepository: SettingsRepository

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private var windowManager: WindowManager? = null
    private var overlayView: ComposeView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var ttsEngine: TextToSpeechEngine? = null
    private var sfx: CapriSoundEffects? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pendingCloseRunnable: Runnable? = null
    private var hudVisible by mutableStateOf(false)
    private var launchMode by mutableStateOf(CapriOverlayActivity.MODE_HUD)
    private var nudgeText by mutableStateOf<String?>(null)
    private var eventStyle by mutableStateOf(CapriEventStyle.NONE)
    private var alertTriggerKey by mutableIntStateOf(0)
    private var lastInputWasVoice by mutableStateOf(false)
    private var shouldAutoListenAfterSpeech = false
    private var executedActionThisTurn = false
    private var lastSpokenText = ""
    private var pendingAutoListenRunnable: Runnable? = null
    private var hudOpenedAtMs by mutableStateOf(System.currentTimeMillis())
    private var autoListenCounter by mutableIntStateOf(0)

    private fun cancelPendingAutoListen() {
        pendingAutoListenRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingAutoListenRunnable = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        sfx = CapriSoundEffects(this)
        val tts = TextToSpeechEngine(this, settingsRepository).also { ttsEngine = it }
        tts.onCompletionListener = {
            val currentState = agentLoop.agentState.value
            val isBusy = currentState is AgentState.Thinking || currentState is AgentState.ExecutingPlan
            if (currentState is AgentState.Speaking) {
                agentLoop.setAgentState(AgentState.Idle)
            }
            val askedQuestion = lastSpokenText.trimEnd().endsWith("?")
            val allowListen = shouldAutoListenAfterSpeech ||
                (lastInputWasVoice && (!executedActionThisTurn || askedQuestion))
            shouldAutoListenAfterSpeech = false

            if (!isBusy &&
                allowListen &&
                overlayView != null &&
                hudVisible &&
                eventStyle == CapriEventStyle.NONE &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            ) {
                cancelPendingAutoListen()
                val runnable = Runnable {
                    val stillIdle = agentLoop.agentState.value is AgentState.Idle
                    if (stillIdle && overlayView != null && hudVisible && eventStyle == CapriEventStyle.NONE) {
                        lastInputWasVoice = false
                        autoListenCounter++
                    }
                }
                pendingAutoListenRunnable = runnable
                mainHandler.postDelayed(runnable, 240L)
            }
        }
        tts.onErrorListener = {
            shouldAutoListenAfterSpeech = false
            if (agentLoop.agentState.value is AgentState.Speaking) {
                agentLoop.setAgentState(AgentState.Idle)
            }
        }
        agentLoop.onSpeakCallback = { text ->
            lastSpokenText = text
            tts.speak(text)
        }
        agentLoop.onStopSpeakingCallback = {
            cancelPendingAutoListen()
            shouldAutoListenAfterSpeech = false
            tts.stop()
        }
        serviceScope.launch {
            agentLoop.agentState.collect { state ->
                if (state is AgentState.ExecutingPlan) {
                    executedActionThisTurn = true
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_HIDE -> {
                cancelPendingAutoListen()
                shouldAutoListenAfterSpeech = false
                dismissWithAnimation()
            }
            ACTION_FOCUS_NUDGE -> {
                cancelPendingAutoListen()
                shouldAutoListenAfterSpeech = false
                pendingCloseRunnable?.let { mainHandler.removeCallbacks(it) }
                pendingCloseRunnable = null
                launchMode = CapriOverlayActivity.MODE_HUD
                eventStyle = CapriEventStyle.FOCUS
                alertTriggerKey++
                val nudge = intent.getStringExtra(EXTRA_NUDGE_TEXT)
                    ?: "Fifteen minutes straight? Snap out of it."
                nudgeText = nudge
                if (overlayView == null) {
                    hudOpenedAtMs = System.currentTimeMillis()
                    showOverlay()
                    sfx?.play(CapriSfx.OPEN)
                } else {
                    hudVisible = true
                }
                ttsEngine?.speak(nudge)
                scheduleAlertAutoDismiss()
            }
            ACTION_SYSTEM_EVENT -> {
                cancelPendingAutoListen()
                shouldAutoListenAfterSpeech = false
                pendingCloseRunnable?.let { mainHandler.removeCallbacks(it) }
                pendingCloseRunnable = null
                launchMode = CapriOverlayActivity.MODE_HUD
                val styleName = intent.getStringExtra(EXTRA_EVENT_STYLE) ?: CapriEventStyle.NONE.name
                eventStyle = runCatching { CapriEventStyle.valueOf(styleName) }.getOrDefault(CapriEventStyle.NONE)
                alertTriggerKey++
                val msg = intent.getStringExtra(EXTRA_NUDGE_TEXT) ?: "Heads up."
                nudgeText = msg
                if (overlayView == null) {
                    hudOpenedAtMs = System.currentTimeMillis()
                    showOverlay()
                } else {
                    hudVisible = true
                }
                val cue = when (eventStyle) {
                    CapriEventStyle.CHARGING -> CapriSfx.SWITCH_ON
                    CapriEventStyle.BATTERY_LOW, CapriEventStyle.THERMAL -> CapriSfx.DENIED
                    else -> CapriSfx.OPEN
                }
                sfx?.play(cue)
                ttsEngine?.speak(msg)
                scheduleAlertAutoDismiss()
            }
            else -> {
                pendingCloseRunnable?.let { mainHandler.removeCallbacks(it) }
                pendingCloseRunnable = null
                nudgeText = null
                eventStyle = CapriEventStyle.NONE
                alertTriggerKey++
                launchMode = intent?.getStringExtra(CapriOverlayActivity.EXTRA_MODE)
                    ?: CapriOverlayActivity.MODE_HUD
                if (overlayView == null) {
                    hudOpenedAtMs = System.currentTimeMillis()
                    showOverlay()
                    sfx?.play(CapriSfx.OPEN)
                    if (launchMode == CapriOverlayActivity.MODE_HUD) {
                        executedActionThisTurn = false
                        lastInputWasVoice = false
                        shouldAutoListenAfterSpeech = true
                        val greeting = CapriSoundEffects.timeOfDayGreeting()
                        lastSpokenText = greeting
                        ttsEngine?.speak(greeting)
                    } else {
                        shouldAutoListenAfterSpeech = false
                    }
                } else {
                    hudVisible = true
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        cancelPendingAutoListen()
        serviceScope.cancel()
        pendingCloseRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingCloseRunnable = null
        removeOverlay()
        ttsEngine?.destroy()
        ttsEngine = null
        sfx?.release()
        sfx = null
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        super.onDestroy()
    }

    private fun showOverlay() {
        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val density = resources.displayMetrics.density
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (20 * density).toInt()
        }
        layoutParams = params

        val composeView = ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@CapriOverlayService)
            setViewTreeSavedStateRegistryOwner(this@CapriOverlayService)
            setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    setOverlayFocusable(false)
                }
                false
            }
            setContent {
                val config by settingsRepository.llmConfig.collectAsState(initial = LLMConfig())
                val allMessages by conversationRepository.conversations.collectAsState(initial = emptyList())
                val messages = allMessages.filter { it.timestamp >= hudOpenedAtMs }
                val agentState by agentLoop.agentState.collectAsState()

                LaunchedEffect(Unit) {
                    hudVisible = true
                }

                val isExecuting = agentState is AgentState.ExecutingPlan
                val isEdgeAlert = !isExecuting && eventStyle != CapriEventStyle.NONE
                LaunchedEffect(isExecuting, eventStyle) {
                    val view = overlayView ?: return@LaunchedEffect
                    val lp = this@CapriOverlayService.layoutParams ?: return@LaunchedEffect
                    when {
                        isExecuting -> {
                            lp.width = WindowManager.LayoutParams.WRAP_CONTENT
                            lp.height = WindowManager.LayoutParams.WRAP_CONTENT
                            lp.gravity = Gravity.END or Gravity.CENTER_VERTICAL
                            lp.x = (6 * density).toInt()
                            lp.y = 0
                            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        }
                        isEdgeAlert -> {
                            lp.width = WindowManager.LayoutParams.WRAP_CONTENT
                            lp.height = WindowManager.LayoutParams.WRAP_CONTENT
                            lp.x = (4 * density).toInt()
                            lp.y = (28 * density).toInt()
                            lp.gravity = when (eventStyle) {
                                CapriEventStyle.CHARGING -> Gravity.BOTTOM or Gravity.START
                                CapriEventStyle.BATTERY_LOW -> Gravity.BOTTOM or Gravity.END
                                CapriEventStyle.THERMAL -> Gravity.TOP or Gravity.END
                                CapriEventStyle.FOCUS -> Gravity.CENTER_VERTICAL or Gravity.START
                                CapriEventStyle.NONE -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                            }
                            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        }
                        else -> {
                            lp.width = WindowManager.LayoutParams.MATCH_PARENT
                            lp.height = WindowManager.LayoutParams.WRAP_CONTENT
                            lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                            lp.x = 0
                            lp.y = (20 * density).toInt()
                            lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        }
                    }
                    runCatching { windowManager?.updateViewLayout(view, lp) }
                }

                OpenDroidTheme(isDarkTheme = config.isDarkMode) {
                    AnimatedVisibility(
                        visible = hudVisible && isExecuting,
                        enter = slideInHorizontally(
                            animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMediumLow)
                        ) { it } + fadeIn(tween(180)),
                        exit = slideOutHorizontally(tween(180)) { it } + fadeOut(tween(150))
                    ) {
                        val colors = AppTheme.colors
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .padding(4.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    sfx?.play(CapriSfx.DENIED)
                                    agentLoop.cancelCurrentTask()
                                    ttsEngine?.speak("Aborted!")
                                }
                        ) {
                            CapriSpriteStrip(
                                resId = R.drawable.capri_sprite_glitch,
                                frameCount = 10,
                                frameDelayMs = 85L,
                                mirror = true,
                                modifier = Modifier.size(92.dp, 148.dp)
                            )
                            Surface(
                                shape = CutCornerShape(topEnd = 5.dp, bottomStart = 5.dp),
                                color = colors.glassPanel,
                                border = BorderStroke(1.dp, colors.accentCrimson)
                            ) {
                                Text(
                                    text = "STOP",
                                    style = MonoTelemetryStyle,
                                    color = colors.accentCrimson,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    if (isEdgeAlert && hudVisible) {
                        CapriEdgeAlertView(
                            style = eventStyle,
                            message = nudgeText ?: "Heads up.",
                            triggerKey = alertTriggerKey,
                            onDismiss = { dismissWithAnimation() }
                        )
                    } else if (!isExecuting) {
                        CapriPixelBlockTransition(visible = hudVisible) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 86.dp)
                            ) {
                                CapriOverlayCard(
                                    mode = launchMode,
                                    messages = messages,
                                    agentState = agentState,
                                    autoListenTrigger = autoListenCounter,
                                    initialStatusText = nudgeText,
                                    eventStyle = eventStyle,
                                    swirlTriggerKey = alertTriggerKey,
                                    onVoiceTurnChanged = { lastInputWasVoice = it },
                                    onInterruptSpeech = {
                                        cancelPendingAutoListen()
                                        shouldAutoListenAfterSpeech = false
                                        ttsEngine?.stop()
                                        agentLoop.onStopSpeakingCallback?.invoke()
                                    },
                                    onSend = { query ->
                                        cancelPendingAutoListen()
                                        executedActionThisTurn = false
                                        sfx?.play(CapriSfx.PRESS)
                                        setOverlayFocusable(false)
                                        agentLoop.processQuery(query, this@CapriOverlayService, null)
                                    },
                                    onDismiss = {
                                        cancelPendingAutoListen()
                                        shouldAutoListenAfterSpeech = false
                                        dismissWithAnimation()
                                    },
                                    onOpenFullLink = {
                                        cancelPendingAutoListen()
                                        shouldAutoListenAfterSpeech = false
                                        sfx?.play(CapriSfx.PRESS)
                                        startActivity(Intent(this@CapriOverlayService, MainActivity::class.java).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                        })
                                        removeOverlay()
                                        stopSelf()
                                    },
                                    onInputFocusChanged = { focused ->
                                        if (focused) {
                                            cancelPendingAutoListen()
                                            shouldAutoListenAfterSpeech = false
                                        }
                                        setOverlayFocusable(focused)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        overlayView = composeView
        windowManager?.addView(composeView, params)
    }

    private fun setOverlayFocusable(focusable: Boolean) {
        val view = overlayView ?: return
        val params = layoutParams ?: return
        val hadNotFocusable = (params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0
        if (focusable && hadNotFocusable) {
            params.flags = params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
            params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            runCatching { windowManager?.updateViewLayout(view, params) }
        } else if (!focusable && !hadNotFocusable) {
            params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            runCatching { windowManager?.updateViewLayout(view, params) }
        }
    }

    private fun scheduleAlertAutoDismiss() {
        val autoClose = Runnable {
            pendingCloseRunnable = null
            dismissWithAnimation()
        }
        pendingCloseRunnable = autoClose
        mainHandler.postDelayed(autoClose, 6500L)
    }

    private fun dismissWithAnimation() {
        if (pendingCloseRunnable != null) return
        sfx?.play(CapriSfx.CLOSE)
        hudVisible = false
        val closeTask = Runnable {
            pendingCloseRunnable = null
            removeOverlay()
            stopSelf()
        }
        pendingCloseRunnable = closeTask
        // Wait 450ms so both the 210ms exit animation and mf_close.wav finish cleanly.
        mainHandler.postDelayed(closeTask, 450L)
    }

    private fun removeOverlay() {
        overlayView?.let { runCatching { windowManager?.removeView(it) } }
        overlayView = null
        layoutParams = null
    }

    companion object {
        const val ACTION_SHOW = "com.opendroid.aiagent.ACTION_CAPRI_OVERLAY_SHOW"
        const val ACTION_HIDE = "com.opendroid.aiagent.ACTION_CAPRI_OVERLAY_HIDE"
        const val ACTION_FOCUS_NUDGE = "com.opendroid.aiagent.ACTION_CAPRI_FOCUS_NUDGE"
        const val ACTION_SYSTEM_EVENT = "com.opendroid.aiagent.ACTION_CAPRI_SYSTEM_EVENT"
        const val EXTRA_EVENT_STYLE = "extra_event_style"
        const val EXTRA_NUDGE_TEXT = "extra_nudge_text"
    }
}
