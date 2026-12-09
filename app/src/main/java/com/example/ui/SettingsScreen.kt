package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.UserSettings
import com.example.model.AiModels
import com.example.model.ModelCategory
import com.example.ui.theme.AppThemeId
import com.example.ui.theme.LocalAppExtraColors
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    onSaveSettings: (UserSettings) -> Unit,
    onClearHistory: () -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val extraColors = LocalAppExtraColors.current

    var selectedTheme by remember(settings.themeId) { mutableStateOf(settings.themeId) }
    var selectedModelId by remember(settings.modelId) { mutableStateOf(settings.modelId) }
    var selectedThinking by remember(settings.thinkingLevelName) { mutableStateOf(settings.thinkingLevelName) }
    var maxTokensText by remember(settings.maxTokens) { mutableStateOf(settings.maxTokens.toString()) }
    var fontSizeSp by remember(settings.fontSizeSp) { mutableFloatStateOf(settings.fontSizeSp) }
    var panelAlpha by remember(settings.panelAlpha) { mutableIntStateOf(settings.panelAlpha) }
    var saveHistory by remember(settings.saveHistory) { mutableStateOf(settings.saveHistory) }
    var tokenError by remember { mutableStateOf<String?>(null) }
    var apiKeyText by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var showApiKey by remember { mutableStateOf(false) }

    val activeModel = remember(selectedModelId) { AiModels.findById(selectedModelId) }
    val groupedModels = remember { AiModels.ALL.groupBy { it.category } }

    LaunchedEffect(selectedModelId) {
        val resolved = AiModels.resolveThinkingLevel(activeModel, selectedThinking)
        if (resolved != null) {
            selectedThinking = resolved.name
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(extraColors.bgGradient))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .widthIn(max = 760.dp)
                .align(Alignment.Center)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = extraColors.panelSurface,
                border = BorderStroke(1.dp, extraColors.borderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "সেটিংস",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            val parsed = maxTokensText.toIntOrNull()
                            if (parsed == null || parsed !in 64..8192) {
                                tokenError = "টোকেন সংখ্যা 64 থেকে 8192 এর মধ্যে দিন"
                                return@Button
                            }
                            tokenError = null
                            onSaveSettings(
                                UserSettings(
                                    themeId = selectedTheme,
                                    modelId = selectedModelId,
                                    thinkingLevelName = selectedThinking,
                                    maxTokens = parsed,
                                    fontSizeSp = fontSizeSp,
                                    panelAlpha = panelAlpha,
                                    saveHistory = saveHistory,
                                    apiKey = apiKeyText.trim()
                                )
                            )
                            onBack()
                        },
                        modifier = Modifier.testTag("save_settings_button")
                    ) {
                        Text("সেভ করুন")
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Gemini API key
                item {
                    SettingsSectionCard(title = "Gemini API Key") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (apiKeyText.isBlank()) Icons.Rounded.RestartAlt else Icons.Rounded.CloudDone,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = if (apiKeyText.isBlank()) {
                                        "চ্যাট চালু করতে নিচে আপনার API Key বসান"
                                    } else {
                                        "API Key বসানো আছে—উপরে \"সেভ করুন\" চাপলে কার্যকর হবে"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            OutlinedTextField(
                                value = apiKeyText,
                                onValueChange = { apiKeyText = it.filter { ch -> !ch.isWhitespace() } },
                                label = { Text("Gemini API Key") },
                                placeholder = { Text("AIza...") },
                                singleLine = true,
                                visualTransformation = if (showApiKey) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingIcon = {
                                    IconButton(onClick = { showApiKey = !showApiKey }) {
                                        Icon(
                                            imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = null
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("api_key_input")
                            )
                            Text(
                                text = "key পাবেন aistudio.google.com/apikey থেকে। এটি শুধু এই ফোনে সংরক্ষিত থাকে এবং সরাসরি Google-এর Gemini সার্ভারে পাঠানো হয়।",
                                style = MaterialTheme.typography.bodySmall,
                                color = extraColors.mutedText
                            )
                        }
                    }
                }

                // 3 Themes Selector
                item {
                    SettingsSectionCard(title = "অ্যাপ থিম (৩টি থিম)") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AppThemeId.entries.forEach { theme ->
                                val isSelected = theme == selectedTheme
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = theme.previewBg,
                                    border = BorderStroke(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) theme.previewAccent else extraColors.borderSubtle
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            selectedTheme = theme
                                            onSaveSettings(
                                                settings.copy(
                                                    themeId = theme,
                                                    modelId = selectedModelId,
                                                    thinkingLevelName = selectedThinking,
                                                    fontSizeSp = fontSizeSp,
                                                    panelAlpha = panelAlpha,
                                                    saveHistory = saveHistory
                                                )
                                            )
                                        }
                                        .testTag("settings_theme_${theme.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(theme.previewAccent)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(theme.previewSecondary)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = theme.titleBn,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = if (theme.isDark) Color.White else Color(0xFF1C1917)
                                            )
                                            Text(
                                                text = theme.subtitleBn,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (theme.isDark) Color(0xFFCBD5E1) else Color(0xFF57534E)
                                            )
                                        }
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = theme.previewAccent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // All Gemini & AI Studio Models
                item {
                    SettingsSectionCard(title = "মডেল (Gemini ও AI Studio)") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ModelCategory.entries.forEach { category ->
                                val models = groupedModels[category].orEmpty()
                                if (models.isNotEmpty()) {
                                    Text(
                                        text = category.titleBn,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    models.forEach { spec ->
                                        val isSelected = spec.id == selectedModelId
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                            },
                                            border = BorderStroke(
                                                width = if (isSelected) 1.5.dp else 1.dp,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    extraColors.borderSubtle
                                                }
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { selectedModelId = spec.id }
                                                .testTag("settings_model_${spec.id}")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(
                                                            text = spec.displayName,
                                                            style = MaterialTheme.typography.titleMedium,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Surface(
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)
                                                        ) {
                                                            Text(
                                                                text = spec.badge,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.secondary,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = spec.id,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = spec.subtitleBn,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = extraColors.mutedText
                                                    )
                                                }
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Thinking Level (if supported by selected model)
                if (activeModel.supportedThinkingLevels.isNotEmpty()) {
                    item {
                        SettingsSectionCard(title = "থিংকিং লেভেল (${activeModel.displayName})") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                activeModel.supportedThinkingLevels.forEach { level ->
                                    val selected = level.name == selectedThinking
                                    FilterChip(
                                        selected = selected,
                                        onClick = { selectedThinking = level.name },
                                        label = { Text(level.name) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                            selectedLabelColor = MaterialTheme.colorScheme.primary
                                        ),
                                        modifier = Modifier.testTag("thinking_chip_${level.name.lowercase()}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Display & Tokens Controls
                item {
                    SettingsSectionCard(title = "ডিসপ্লে ও উত্তর নিয়ন্ত্রণ") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = maxTokensText,
                                onValueChange = {
                                    maxTokensText = it.filter { ch -> ch.isDigit() }
                                    tokenError = null
                                },
                                label = { Text("সর্বোচ্চ উত্তর দৈর্ঘ্য (টোকেন, 64–8192)") },
                                isError = tokenError != null,
                                supportingText = tokenError?.let { msg -> { Text(msg) } },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("max_tokens_input")
                            )

                            Column {
                                Text(
                                    text = "ফন্ট সাইজ: ${fontSizeSp.roundToInt()} sp",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Slider(
                                    value = fontSizeSp,
                                    onValueChange = { fontSizeSp = it },
                                    valueRange = 12f..24f,
                                    steps = 11,
                                    modifier = Modifier.testTag("font_size_slider")
                                )
                                Text(
                                    text = "নমুনা লেখা: দ্রুত ও পরিষ্কার বাংলা চ্যাট",
                                    fontSize = fontSizeSp.sp,
                                    color = extraColors.mutedText
                                )
                            }

                            Column {
                                val pct = (panelAlpha * 100 / 255)
                                Text(
                                    text = "প্যানেলের স্বচ্ছতা: $pct%",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Slider(
                                    value = panelAlpha.toFloat(),
                                    onValueChange = { panelAlpha = it.roundToInt() },
                                    valueRange = 30f..255f,
                                    modifier = Modifier.testTag("panel_alpha_slider")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "কথোপকথন মনে রাখুন (অ্যাপ বন্ধ করলেও)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = saveHistory,
                                    onCheckedChange = { saveHistory = it },
                                    modifier = Modifier.testTag("save_history_switch")
                                )
                            }
                        }
                    }
                }

                // Actions
                item {
                    SettingsSectionCard(title = "ডেটা ও রিসেট") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onClearHistory,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("clear_saved_history_button")
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("সংরক্ষিত কথোপকথন মুছুন")
                            }
                            OutlinedButton(
                                onClick = onResetDefaults,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("reset_defaults_button")
                            ) {
                                Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("ডিফল্টে ফিরুন")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val extraColors = LocalAppExtraColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = extraColors.panelSurface,
        border = BorderStroke(1.dp, extraColors.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}
