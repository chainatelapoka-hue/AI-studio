package com.example

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.firebase.configureAppCheck
import com.example.ui.ChatScreen
import com.example.ui.ChatViewModel
import com.example.ui.SettingsScreen
import com.example.ui.theme.ClaudeChatTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val chatViewModel: ChatViewModel = viewModel()
            val settings by chatViewModel.settings.collectAsStateWithLifecycle()
            val uiState by chatViewModel.uiState.collectAsStateWithLifecycle()
            var showingSettings by rememberSaveable { mutableStateOf(false) }

            LaunchedEffect(uiState.statusNotice) {
                val notice = uiState.statusNotice ?: return@LaunchedEffect
                Toast.makeText(this@MainActivity, notice, Toast.LENGTH_SHORT).show()
                chatViewModel.clearStatusNotice()
            }

            ClaudeChatTheme(
                themeId = settings.themeId,
                panelAlpha = settings.panelAlpha
            ) {
                Crossfade(targetState = showingSettings, label = "screen_crossfade") { inSettings ->
                    if (inSettings) {
                        SettingsScreen(
                            settings = settings,
                            onSaveSettings = chatViewModel::saveSettings,
                            onClearHistory = chatViewModel::clearSavedHistoryOnly,
                            onResetDefaults = chatViewModel::resetSettingsToDefaults,
                            onBack = { showingSettings = false }
                        )
                    } else {
                        ChatScreen(
                            uiState = uiState,
                            settings = settings,
                            onSendMessage = chatViewModel::sendMessage,
                            onAttachImage = chatViewModel::attachImageFromUri,
                            onClearAttachedImage = chatViewModel::clearAttachedImage,
                            onClearChat = chatViewModel::clearChat,
                            onOpenSettings = { showingSettings = true },
                            onSelectTheme = chatViewModel::selectTheme,
                            onSelectModel = chatViewModel::selectModel
                        )
                    }
                }
            }
        }
    }
}
