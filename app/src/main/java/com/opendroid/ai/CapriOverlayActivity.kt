package com.opendroid.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.compose.ui.focus.onFocusChanged
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import com.opendroid.ai.actions.MediaSessionHelper
import com.opendroid.ai.actions.NowPlayingInfo
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.opendroid.ai.core.agent.AgentLoop
import com.opendroid.ai.core.agent.AgentState
import com.opendroid.ai.core.service.CapriOverlayService
import com.opendroid.ai.core.voice.CapriSoundEffects
import com.opendroid.ai.core.voice.SpeechRecognitionEngine
import com.opendroid.ai.core.voice.TextToSpeechEngine
import com.opendroid.ai.data.models.ChatMessage
import com.opendroid.ai.data.repository.SettingsRepository
import com.opendroid.ai.ui.components.BadgeTone
import com.opendroid.ai.ui.components.CapriEventStyle
import com.opendroid.ai.ui.components.CapriSpriteState
import com.opendroid.ai.ui.components.CapriSpriteStrip
import com.opendroid.ai.ui.components.CapriSwirlRibbons
import com.opendroid.ai.ui.components.TelemetryBadge
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.MonoTelemetryStyle
import com.opendroid.ai.ui.theme.OpenDroidTheme
import com.opendroid.ai.ui.viewmodel.ChatViewModel
import com.opendroid.ai.ui.viewmodel.ModelsViewModel
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Translucent floating Relic HUD triggered by Moto AI hardware key
 * (`com.opendroid.aiagent.ACTION_CAPRI_HUD`) or Quick Settings tile.
 */
@AndroidEntryPoint
class CapriOverlayActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var agentLoop: AgentLoop

    private var ttsEngine: TextToSpeechEngine? = null
    private var launchMode by mutableStateOf(MODE_HUD)
    private var autoListenCounter by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Settings.canDrawOverlays(this)) {
            launchOverlayServiceAndFinish(intent)
            return
        }
        window.setBackgroundDrawableResource(android.R.color.transparent)
        launchMode = intent?.getStringExtra(EXTRA_MODE) ?: MODE_HUD

        val tts = TextToSpeechEngine(this, settingsRepository).also { ttsEngine = it }
        tts.onCompletionListener = {
            if (agentLoop.agentState.value is AgentState.Speaking) {
                agentLoop.setAgentState(AgentState.Idle)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED
            ) {
                autoListenCounter++
            }
        }
        if (agentLoop.onSpeakCallback == null) {
            agentLoop.onSpeakCallback = { text -> tts.speak(text) }
        }
        if (agentLoop.onStopSpeakingCallback == null) {
            agentLoop.onStopSpeakingCallback = { tts.stop() }
        }
        if (launchMode == MODE_HUD) {
            tts.speak(CapriSoundEffects.timeOfDayGreeting())
        }

        setContent {
            val config by settingsRepository.llmConfig.collectAsState(
                initial = com.opendroid.ai.data.models.LLMConfig()
            )
            OpenDroidTheme(isDarkTheme = config.isDarkMode) {
                CapriOverlayHud(
                    mode = launchMode,
                    autoListenTrigger = autoListenCounter,
                    onDismiss = { finish() },
                    onOpenFullLink = {
                        startActivity(Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        })
                        finish()
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (Settings.canDrawOverlays(this)) {
            launchOverlayServiceAndFinish(intent)
            return
        }
        setIntent(intent)
        launchMode = intent.getStringExtra(EXTRA_MODE) ?: MODE_HUD
    }

    private fun launchOverlayServiceAndFinish(srcIntent: Intent?) {
        val mode = srcIntent?.getStringExtra(EXTRA_MODE) ?: MODE_HUD
        startService(Intent(this, CapriOverlayService::class.java).apply {
            action = CapriOverlayService.ACTION_SHOW
            putExtra(EXTRA_MODE, mode)
        })
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        super.onDestroy()
        ttsEngine?.destroy()
        ttsEngine = null
    }

    companion object {
        const val ACTION_CAPRI_HUD = "com.opendroid.aiagent.ACTION_CAPRI_HUD"
        const val EXTRA_MODE = "mode"
        const val MODE_HUD = "hud"
        const val MODE_VOICE = "voice"
        const val MODE_REMEMBER = "remember"
    }
}

@Composable
private fun CapriOverlayHud(
    mode: String,
    autoListenTrigger: Int = 0,
    onDismiss: () -> Unit,
    onOpenFullLink: () -> Unit,
    chatViewModel: ChatViewModel = hiltViewModel(),
    modelsViewModel: ModelsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val allMessages by chatViewModel.conversationHistory.collectAsState()
    val hudOpenedAtMs = remember(mode) { System.currentTimeMillis() }
    val messages = remember(allMessages, hudOpenedAtMs) {
        allMessages.filter { it.timestamp >= hudOpenedAtMs }
    }
    val agentState by chatViewModel.visibleAgentState.collectAsState()
    val telemetry by modelsViewModel.telemetry.collectAsState()

    val audioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) Toast.makeText(context, "Mic permission required", Toast.LENGTH_SHORT).show()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 28.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        CapriOverlayCard(
            mode = mode,
            messages = messages,
            agentState = agentState,
            tokensPerSec = telemetry.tokensPerSec,
            autoListenTrigger = autoListenTrigger,
            onSend = { query -> chatViewModel.sendMessage(query, context) },
            onDismiss = onDismiss,
            onOpenFullLink = onOpenFullLink,
            onRequestAudioPermission = { audioLauncher.launch(Manifest.permission.RECORD_AUDIO) }
        )
    }
}

@Composable
internal fun CapriOverlayCard(
    mode: String,
    messages: List<ChatMessage>,
    agentState: AgentState,
    tokensPerSec: Double = 0.0,
    autoListenTrigger: Int = 0,
    initialStatusText: String? = null,
    eventStyle: CapriEventStyle = CapriEventStyle.NONE,
    swirlTriggerKey: Any = 0,
    onVoiceTurnChanged: (Boolean) -> Unit = {},
    onInterruptSpeech: () -> Unit = {},
    onSend: (String) -> Unit,
    onDismiss: () -> Unit,
    onOpenFullLink: () -> Unit,
    onInputFocusChanged: (Boolean) -> Unit = {},
    onRequestAudioPermission: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val colors = AppTheme.colors

    var input by remember { mutableStateOf("") }
    var isVoiceListening by remember { mutableStateOf(false) }
    var pokeLine by remember { mutableStateOf<String?>(null) }

    val speechEngine = remember(context) { SpeechRecognitionEngine(context) }
    DisposableEffect(speechEngine) {
        onDispose { speechEngine.destroy() }
    }

    fun startVoice() {
        onInterruptSpeech()
        onVoiceTurnChanged(true)
        isVoiceListening = true
        speechEngine.startListening(
            onResult = { spoken ->
                isVoiceListening = false
                if (spoken.isNotBlank()) {
                    onVoiceTurnChanged(true)
                    onSend(spoken)
                }
            },
            onError = { err ->
                isVoiceListening = false
                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
            }
        )
    }

    LaunchedEffect(mode) {
        when (mode) {
            CapriOverlayActivity.MODE_VOICE -> {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED
                ) {
                    startVoice()
                } else {
                    onRequestAudioPermission?.invoke()
                }
            }
            CapriOverlayActivity.MODE_REMEMBER -> {
                onSend("read screen and remember")
            }
        }
    }

    LaunchedEffect(autoListenTrigger) {
        if (autoListenTrigger > 0 && !isVoiceListening &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startVoice()
        }
    }

    val spriteState = when {
        agentState is AgentState.Error || agentState is AgentState.PlanProposed ||
            eventStyle == CapriEventStyle.BATTERY_LOW || eventStyle == CapriEventStyle.THERMAL -> CapriSpriteState.ALERT
        agentState is AgentState.Speaking -> CapriSpriteState.SPEAKING
        isVoiceListening || agentState is AgentState.Thinking || agentState is AgentState.ExecutingPlan ||
            agentState is AgentState.Listening || eventStyle == CapriEventStyle.CHARGING -> CapriSpriteState.THINKING
        else -> CapriSpriteState.IDLE
    }

    val crtCyan = Color(0xFF38D9F5)
    val crtTextCyan = Color(0xFF32B8FF)
    val crtCrimson = Color(0xFFE82246)
    val crtBg = Color(0xF206090D)
    val hudShape = CutCornerShape(10.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer(clip = false)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* consume click so card stays open */ }
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = hudShape,
            color = crtBg,
            border = BorderStroke(1.5.dp, crtCyan),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 64.dp, top = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "CAPRI // LINK",
                        style = MaterialTheme.typography.titleMedium,
                        color = crtCrimson
                    )
                    TelemetryBadge(
                        text = if (tokensPerSec > 0.0) {
                            String.format("NPU %.1f t/s", tokensPerSec)
                        } else {
                            "GenieX · NPU"
                        },
                        tone = if (spriteState == CapriSpriteState.THINKING) BadgeTone.ACTIVE else BadgeTone.NEUTRAL
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(crtCyan.copy(alpha = 0.35f))
                )

                // Live Media / Spotify Relic HUD Banner
                var nowPlaying by remember { mutableStateOf<NowPlayingInfo?>(MediaSessionHelper.getActiveNowPlaying(context)) }
                LaunchedEffect(Unit) {
                    while (true) {
                        nowPlaying = MediaSessionHelper.getActiveNowPlaying(context)
                        kotlinx.coroutines.delay(1000L)
                    }
                }
                nowPlaying?.let { np ->
                    NowPlayingHudBanner(
                        info = np,
                        crtCyan = crtCyan,
                        crtTextCyan = crtTextCyan,
                        crtCrimson = crtCrimson,
                        onPrev = {
                            MediaSessionHelper.skipPrevious(context)
                            nowPlaying = MediaSessionHelper.getActiveNowPlaying(context)
                        },
                        onTogglePlay = {
                            MediaSessionHelper.togglePlayPause(context)
                            nowPlaying = MediaSessionHelper.getActiveNowPlaying(context)
                        },
                        onNext = {
                            MediaSessionHelper.skipNext(context)
                            nowPlaying = MediaSessionHelper.getActiveNowPlaying(context)
                        }
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(crtCyan.copy(alpha = 0.25f))
                    )
                }

                // Live response / status area (scrollable)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val lastAgent = messages.lastOrNull { it.sender == ChatMessage.Sender.AGENT }
                    val statusLine = when (val s = agentState) {
                        is AgentState.Thinking -> "Thinking..."
                        is AgentState.ExecutingPlan -> s.currentStepDesc
                        is AgentState.Listening -> "Listening..."
                        is AgentState.Error -> s.message
                        else -> pokeLine ?: lastAgent?.text ?: initialStatusText ?: "What are we hitting on this screen?"
                    }
                    val scrollState = rememberScrollState()
                    LaunchedEffect(statusLine) {
                        scrollState.animateScrollTo(scrollState.maxValue)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .background(crtCrimson)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 36.dp, max = 168.dp)
                                .verticalScroll(scrollState)
                        ) {
                            Text(
                                text = statusLine,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (agentState is AgentState.Error) crtCrimson else crtTextCyan
                            )
                        }
                    }

                    // Quick action chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HudChip("[SCAN SCREEN]") {
                            onVoiceTurnChanged(false)
                            onSend("read my screen")
                        }
                        HudChip("[REMEMBER]") {
                            onVoiceTurnChanged(false)
                            onSend("read screen and remember")
                        }
                        HudChip("[VOICE]") {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                                == PackageManager.PERMISSION_GRANTED
                            ) {
                                startVoice()
                            } else {
                                onRequestAudioPermission?.invoke()
                            }
                        }
                        HudChip("[FULL LINK]", onClick = onOpenFullLink)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(crtCyan.copy(alpha = 0.35f))
                )

            // Input row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CutCornerShape(topEnd = 6.dp, bottomStart = 6.dp))
                        .background(colors.background)
                        .border(1.dp, colors.borderColor, CutCornerShape(topEnd = 6.dp, bottomStart = 6.dp))
                        .padding(horizontal = 10.dp, vertical = 9.dp)
                ) {
                    if (input.isEmpty()) {
                        Text(
                            text = "Ask Capri or command screen…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { input = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accentMaskGreen),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                val trimmed = input.trim()
                                if (trimmed.isNotEmpty()) {
                                    input = ""
                                    onSend(trimmed)
                                    onInputFocusChanged(false)
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { onInputFocusChanged(it.isFocused) }
                    )
                }

                Surface(
                    onClick = {
                        if (isVoiceListening) {
                            isVoiceListening = false
                            speechEngine.stopListening()
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            startVoice()
                        } else {
                            onRequestAudioPermission?.invoke()
                        }
                    },
                    shape = CutCornerShape(topEnd = 6.dp, bottomStart = 6.dp),
                    color = if (isVoiceListening) colors.accentMaskGreen.copy(alpha = 0.16f) else colors.cardBackground,
                    border = BorderStroke(1.dp, if (isVoiceListening) colors.accentMaskGreen else colors.borderColor),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isVoiceListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                            contentDescription = "Voice",
                            tint = if (isVoiceListening) colors.accentMaskGreen else colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (input.isNotBlank()) {
                    Surface(
                        onClick = {
                            val trimmed = input.trim()
                            if (trimmed.isNotEmpty()) {
                                input = ""
                                onSend(trimmed)
                                onInputFocusChanged(false)
                            }
                        },
                        shape = CutCornerShape(topEnd = 6.dp, bottomStart = 6.dp),
                        color = colors.accentMaskGreen.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, colors.accentMaskGreen.copy(alpha = 0.5f)),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Send,
                                contentDescription = "Send",
                                tint = colors.accentMaskGreen,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close HUD",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Lying-down Capri along the top-right edge of the HUD card + swirl ribbon arrival
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-6).dp, y = (-68).dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    pokeLine = "Systems hot. What's the move?"
                }
        ) {
            CapriSpriteStrip(
                resId = R.drawable.capri_sprite_laydown,
                frameCount = 60,
                frameDelayMs = 36L,
                modifier = Modifier.size(156.dp, 105.dp)
            )
            CapriSwirlRibbons(
                triggerKey = swirlTriggerKey,
                modifier = Modifier.size(120.dp, 108.dp)
            )
        }
    }
}

@Composable
private fun NowPlayingHudBanner(
    info: NowPlayingInfo,
    crtCyan: Color,
    crtTextCyan: Color,
    crtCrimson: Color,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit
) {
    val progress = if (info.durationMs > 0L) {
        (info.positionMs.toFloat() / info.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0A1017))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.size(38.dp),
                shape = CutCornerShape(6.dp),
                color = Color(0xFF111620),
                border = BorderStroke(1.dp, crtCyan.copy(alpha = 0.6f))
            ) {
                val bmp = info.albumArt
                if (bmp != null) {
                    androidx.compose.foundation.Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = info.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = null,
                            tint = crtCrimson,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${info.appLabel} // ${if (info.isPlaying) "LIVE" else "PAUSED"}",
                    style = MonoTelemetryStyle,
                    color = if (info.isPlaying) Color(0xFF10E84B) else crtCrimson,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = info.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = crtTextCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (info.artist.isNotBlank()) {
                    Text(
                        text = info.artist,
                        style = MonoTelemetryStyle,
                        color = Color(0xFF8B9BB4),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrev, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.SkipPrevious,
                        contentDescription = "Previous",
                        tint = crtCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onTogglePlay, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = if (info.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (info.isPlaying) "Pause" else "Play",
                        tint = crtCrimson,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.SkipNext,
                        contentDescription = "Next",
                        tint = crtCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        if (info.durationMs > 0L) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(crtCyan.copy(alpha = 0.2f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(crtCrimson)
                )
            }
        }
    }
}

@Composable
private fun HudChip(
    label: String,
    onClick: () -> Unit
) {
    val shape = CutCornerShape(6.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = Color(0xFF0A1017),
        border = BorderStroke(1.dp, Color(0xFF38D9F5).copy(alpha = 0.65f))
    ) {
        Text(
            text = label,
            style = MonoTelemetryStyle,
            color = Color(0xFF32B8FF),
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
        )
    }
}
