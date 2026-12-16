package com.opendroid.ai.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.opendroid.ai.MainActivity
import com.opendroid.ai.core.agent.AgentState
import com.opendroid.ai.core.service.FloatingPillService
import com.opendroid.ai.core.service.OpenDroidService
import com.opendroid.ai.core.voice.SpeechRecognitionEngine
import com.opendroid.ai.ui.components.HairlineDivider
import com.opendroid.ai.ui.screens.CommandScreen
import com.opendroid.ai.ui.screens.MemoryScreen
import com.opendroid.ai.ui.screens.ModelsScreen
import com.opendroid.ai.ui.screens.SystemScreen
import com.opendroid.ai.ui.theme.AppTheme
import com.opendroid.ai.ui.viewmodel.ChatViewModel
import com.opendroid.ai.ui.viewmodel.ModelsViewModel

object OpenDroidRoutes {
    const val MAIN = "main"
}

enum class MainDestination(
    val label: String,
    val icon: ImageVector
) {
    Command("LINK", Icons.Outlined.Terminal),
    Models("SHARD", Icons.Outlined.Memory),
    Memory("ENGRAM", Icons.Outlined.Storage),
    System("RIG", Icons.Outlined.Tune)
}

@Composable
fun OpenDroidNavigation(
    navController: NavHostController = rememberNavController(),
    triggerAction: String? = null,
    onTriggerConsumed: () -> Unit = {}
) {
    NavHost(
        navController = navController,
        startDestination = OpenDroidRoutes.MAIN,
        modifier = Modifier
            .fillMaxSize()
            .background(AppTheme.colors.background)
    ) {
        composable(OpenDroidRoutes.MAIN) {
            MainShell(
                triggerAction = triggerAction,
                onTriggerConsumed = onTriggerConsumed
            )
        }
    }
}

@Composable
private fun MainShell(
    triggerAction: String?,
    onTriggerConsumed: () -> Unit
) {
    val context = LocalContext.current
    val colors = AppTheme.colors
    val chatViewModel: ChatViewModel = hiltViewModel()
    val modelsViewModel: ModelsViewModel = hiltViewModel()

    val agentState by chatViewModel.visibleAgentState.collectAsState()
    val telemetry by modelsViewModel.telemetry.collectAsState()

    var selectedTab by remember { mutableStateOf(MainDestination.Command) }
    var isFloatingPillEnabled by remember { mutableStateOf(FloatingPillService.isRunning) }
    var isVoiceListening by remember { mutableStateOf(false) }

    val speechEngine = remember(context) { SpeechRecognitionEngine(context) }
    DisposableEffect(speechEngine) {
        onDispose { speechEngine.destroy() }
    }

    fun beginVoiceCapture() {
        isVoiceListening = true
        speechEngine.startListening(
            onResult = { spoken ->
                isVoiceListening = false
                if (spoken.isNotBlank()) {
                    chatViewModel.sendMessage(spoken, context)
                }
            },
            onError = { err ->
                isVoiceListening = false
                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
            }
        )
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            OpenDroidService.start(context)
            beginVoiceCapture()
        } else {
            Toast.makeText(context, "Microphone permission is required for voice input", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(triggerAction) {
        when (triggerAction) {
            MainActivity.ACTION_ASK_SCREEN -> {
                selectedTab = MainDestination.Command
                chatViewModel.sendMessage("Read what is currently on my screen and summarize or help with it.", context)
                onTriggerConsumed()
            }
            MainActivity.ACTION_REMEMBER_SCREEN -> {
                selectedTab = MainDestination.Memory
                chatViewModel.sendMessage("Read what is currently on my screen and remember the key facts.", context)
                onTriggerConsumed()
            }
            MainActivity.ACTION_ASSIST_TRIGGER -> {
                selectedTab = MainDestination.Command
                onTriggerConsumed()
            }
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding(),
        containerColor = colors.background,
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.background)
                    .navigationBarsPadding()
            ) {
                HairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    MainDestination.entries.forEach { dest ->
                        val selected = dest == selectedTab
                        val tint = if (selected) colors.textPrimary else colors.textSecondary
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedTab = dest }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = dest.icon,
                                contentDescription = dest.label,
                                tint = tint,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = dest.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = tint
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                MainDestination.Command -> CommandScreen(
                    viewModel = chatViewModel,
                    telemetry = telemetry,
                    isListening = isVoiceListening || agentState is AgentState.Listening,
                    onToggleVoice = {
                        if (isVoiceListening) {
                            isVoiceListening = false
                            speechEngine.stopListening()
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                            == PackageManager.PERMISSION_GRANTED
                        ) {
                            beginVoiceCapture()
                        } else {
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                )
                MainDestination.Models -> ModelsScreen(viewModel = modelsViewModel)
                MainDestination.Memory -> MemoryScreen(
                    onReadAndRememberScreen = {
                        selectedTab = MainDestination.Command
                        chatViewModel.sendMessage("Read what is currently on my screen and remember the key facts.", context)
                    }
                )
                MainDestination.System -> SystemScreen(
                    isFloatingPillEnabled = isFloatingPillEnabled,
                    onToggleFloatingPill = { enable ->
                        isFloatingPillEnabled = enable
                        val intent = Intent(context, FloatingPillService::class.java)
                        if (enable) {
                            context.startService(intent)
                        } else {
                            context.stopService(intent)
                        }
                    }
                )
            }
        }
    }
}
