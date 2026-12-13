package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ai.configureAppCheck
import com.example.ui.chat.ChatViewModel
import com.example.ui.chat.SagarChatScreen
import com.example.ui.theme.SagarAiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val chatViewModel: ChatViewModel = viewModel()
            val darkOverride by chatViewModel.isDarkThemeOverride.collectAsStateWithLifecycle()
            val isDark = darkOverride ?: isSystemInDarkTheme()

            SagarAiTheme(darkTheme = isDark) {
                SagarChatScreen(
                    viewModel = chatViewModel,
                    isDarkTheme = isDark
                )
            }
        }
    }
}
