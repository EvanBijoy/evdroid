package com.opendroid.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.opendroid.ai.core.agent.AgentLoop
import com.opendroid.ai.core.agent.AgentState
import com.opendroid.ai.core.service.OpenDroidService
import com.opendroid.ai.core.voice.TextToSpeechEngine
import com.opendroid.ai.data.repository.SettingsRepository
import com.opendroid.ai.ui.OpenDroidNavigation
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.theme.OpenDroidTheme
import com.opendroid.ai.ui.theme.enableOpenDroidEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var agentLoop: AgentLoop

    private var ttsEngine: TextToSpeechEngine? = null
    private var pendingTriggerAction by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableOpenDroidEdgeToEdge(isDarkTheme = true)
        super.onCreate(savedInstanceState)

        handleTriggerIntent(intent)

        // Wire local offline TTS unconditionally so spoken replies work even without RECORD_AUDIO.
        val tts = TextToSpeechEngine(this, settingsRepository).also { ttsEngine = it }
        tts.onCompletionListener = {
            if (agentLoop.agentState.value is AgentState.Speaking) {
                agentLoop.setAgentState(AgentState.Idle)
            }
        }
        if (agentLoop.onSpeakCallback == null) {
            agentLoop.onSpeakCallback = { text -> tts.speak(text) }
        }
        if (agentLoop.onStopSpeakingCallback == null) {
            agentLoop.onStopSpeakingCallback = { tts.stop() }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            OpenDroidService.start(this)
        }

        setContent {
            val config by settingsRepository.llmConfig.collectAsState(
                initial = com.opendroid.ai.data.models.LLMConfig()
            )

            OpenDroidTheme(isDarkTheme = config.isDarkMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = AppTheme.colors.background
                ) {
                    OpenDroidNavigation(
                        triggerAction = pendingTriggerAction,
                        onTriggerConsumed = { pendingTriggerAction = null }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ttsEngine?.destroy()
        ttsEngine = null
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleTriggerIntent(intent)
    }

    private fun handleTriggerIntent(intent: Intent?) {
        val action = intent?.getStringExtra(EXTRA_TRIGGER_ACTION)
        if (!action.isNullOrBlank()) {
            pendingTriggerAction = action
            return
        }
        if (intent?.action == Intent.ACTION_ASSIST) {
            pendingTriggerAction = ACTION_ASSIST_TRIGGER
        }
    }

    companion object {
        const val EXTRA_TRIGGER_ACTION = "extra_trigger_action"
        const val ACTION_ASK_SCREEN = "ask_screen"
        const val ACTION_REMEMBER_SCREEN = "remember_screen"
        const val ACTION_ASSIST_TRIGGER = "assist_trigger"
    }
}
