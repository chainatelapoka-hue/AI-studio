package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AiModels
import com.example.ui.theme.AppThemeId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "claude_chat_prefs")

data class UserSettings(
    val themeId: AppThemeId = AppThemeId.OBSIDIAN_GLASS,
    val modelId: String = AiModels.DEFAULT.id,
    val thinkingLevelName: String = "LOW",
    val maxTokens: Int = 2048,
    val fontSizeSp: Float = 16f,
    val panelAlpha: Int = 185,
    val saveHistory: Boolean = true,
    val apiKey: String = ""
)

data class StoredMessage(
    val role: String,
    val text: String,
    val modelName: String
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_ID = stringPreferencesKey("theme_id")
        val MODEL_ID = stringPreferencesKey("model_id")
        val THINKING_LEVEL = stringPreferencesKey("thinking_level")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        val FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val PANEL_ALPHA = intPreferencesKey("panel_alpha")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val HISTORY_JSON = stringPreferencesKey("history_json")
        val API_KEY = stringPreferencesKey("gemini_api_key")
    }

    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        UserSettings(
            themeId = AppThemeId.fromId(prefs[Keys.THEME_ID]),
            modelId = prefs[Keys.MODEL_ID]?.takeIf { id -> AiModels.ALL.any { it.id == id } }
                ?: AiModels.DEFAULT.id,
            thinkingLevelName = prefs[Keys.THINKING_LEVEL] ?: "LOW",
            maxTokens = (prefs[Keys.MAX_TOKENS] ?: 2048).coerceIn(64, 8192),
            fontSizeSp = (prefs[Keys.FONT_SIZE_SP] ?: 16f).coerceIn(12f, 24f),
            panelAlpha = (prefs[Keys.PANEL_ALPHA] ?: 185).coerceIn(30, 255),
            saveHistory = prefs[Keys.SAVE_HISTORY] ?: true,
            apiKey = prefs[Keys.API_KEY].orEmpty()
        )
    }

    val historyFlow: Flow<List<StoredMessage>> = context.settingsDataStore.data.map { prefs ->
        val enabled = prefs[Keys.SAVE_HISTORY] ?: true
        if (!enabled) return@map emptyList()
        val raw = prefs[Keys.HISTORY_JSON].orEmpty()
        if (raw.isBlank()) return@map emptyList()
        parseHistory(raw)
    }

    suspend fun setTheme(themeId: AppThemeId) {
        context.settingsDataStore.edit { it[Keys.THEME_ID] = themeId.id }
    }

    suspend fun setModel(modelId: String) {
        val spec = AiModels.findById(modelId)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.MODEL_ID] = spec.id
            val resolved = AiModels.resolveThinkingLevel(spec, prefs[Keys.THINKING_LEVEL])
            if (resolved != null) {
                prefs[Keys.THINKING_LEVEL] = resolved.name
            }
        }
    }

    suspend fun updateSettings(settings: UserSettings) {
        val spec = AiModels.findById(settings.modelId)
        val resolvedThinking = AiModels.resolveThinkingLevel(spec, settings.thinkingLevelName)
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.THEME_ID] = settings.themeId.id
            prefs[Keys.MODEL_ID] = spec.id
            if (resolvedThinking != null) {
                prefs[Keys.THINKING_LEVEL] = resolvedThinking.name
            }
            prefs[Keys.MAX_TOKENS] = settings.maxTokens.coerceIn(64, 8192)
            prefs[Keys.FONT_SIZE_SP] = settings.fontSizeSp.coerceIn(12f, 24f)
            prefs[Keys.PANEL_ALPHA] = settings.panelAlpha.coerceIn(30, 255)
            prefs[Keys.SAVE_HISTORY] = settings.saveHistory
            val key = settings.apiKey.trim()
            if (key.isEmpty()) prefs.remove(Keys.API_KEY) else prefs[Keys.API_KEY] = key
            if (!settings.saveHistory) {
                prefs.remove(Keys.HISTORY_JSON)
            }
        }
    }

    suspend fun saveHistory(messages: List<StoredMessage>) {
        val array = JSONArray()
        messages.forEach { msg ->
            array.put(
                JSONObject()
                    .put("role", msg.role)
                    .put("text", msg.text)
                    .put("modelName", msg.modelName)
            )
        }
        context.settingsDataStore.edit { prefs ->
            if (prefs[Keys.SAVE_HISTORY] != false) {
                prefs[Keys.HISTORY_JSON] = array.toString()
            }
        }
    }

    suspend fun clearHistory() {
        context.settingsDataStore.edit { it.remove(Keys.HISTORY_JSON) }
    }

    suspend fun resetDefaults() {
        context.settingsDataStore.edit { prefs ->
            val keepHistory = prefs[Keys.HISTORY_JSON]
            val keepApiKey = prefs[Keys.API_KEY]
            prefs.clear()
            if (keepHistory != null) {
                prefs[Keys.HISTORY_JSON] = keepHistory
            }
            if (keepApiKey != null) {
                prefs[Keys.API_KEY] = keepApiKey
            }
        }
    }

    private fun parseHistory(raw: String): List<StoredMessage> {
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val role = obj.optString("role")
                    val text = obj.optString("text")
                    val modelName = obj.optString("modelName", AiModels.DEFAULT.displayName)
                    if (role.isNotBlank() && text.isNotBlank()) {
                        add(StoredMessage(role = role, text = text, modelName = modelName))
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
