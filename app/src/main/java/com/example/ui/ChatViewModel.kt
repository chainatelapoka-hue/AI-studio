package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GeminiApiException
import com.example.data.GeminiClient
import com.example.data.GeminiTurn
import com.example.data.SettingsRepository
import com.example.data.StoredMessage
import com.example.data.UserSettings
import com.example.model.AiModelSpec
import com.example.model.AiModels
import com.example.ui.theme.AppThemeId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.UUID

private const val TAG = "ChatViewModel"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val modelName: String,
    val imageBitmap: Bitmap? = null,
    val isStreaming: Boolean = false,
    val isError: Boolean = false
)


data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isBusy: Boolean = false,
    val attachedImage: Bitmap? = null,
    val statusNotice: String? = null
)

/** Which model (and thinking level) to call for one text request. */
private data class TextPlan(val modelId: String, val thinking: String?)

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = SettingsRepository(application.applicationContext)

    val settings: StateFlow<UserSettings> = repo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserSettings()
    )

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = repo.historyFlow.first()
            if (saved.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        messages = saved.map { stored ->
                            ChatMessage(
                                isUser = stored.role == "user",
                                text = stored.text,
                                modelName = stored.modelName
                            )
                        }
                    )
                }
            }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is GeminiApiException) {
            return e.httpCode in setOf(429, 500, 502, 503, 504)
        }
        return e is java.net.SocketTimeoutException
    }

    private suspend fun <T> runWithFallback(
        primary: TextPlan,
        fallback: TextPlan?,
        block: suspend (TextPlan) -> T
    ): Pair<T, Boolean> {
        try {
            val result = withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
            return result to false
        } catch (e: TimeoutCancellationException) {
            if (fallback == null) throw e
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (fallback == null || !isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        val fallbackResult = withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
        return fallbackResult to true
    }

    fun selectTheme(themeId: AppThemeId) {
        viewModelScope.launch {
            repo.setTheme(themeId)
        }
    }

    fun cycleTheme() {
        val all = AppThemeId.entries
        val next = all[(all.indexOf(settings.value.themeId) + 1) % all.size]
        selectTheme(next)
    }

    fun selectModel(modelId: String) {
        viewModelScope.launch {
            repo.setModel(modelId)
        }
    }

    fun saveSettings(newSettings: UserSettings) {
        viewModelScope.launch {
            repo.updateSettings(newSettings)
            _uiState.update { it.copy(statusNotice = "সেটিংস সেভ হয়েছে") }
        }
    }

    fun clearStatusNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun attachImageFromUri(uri: Uri) {
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) { decodeScaledBitmap(uri) }
            if (bitmap != null) {
                _uiState.update { it.copy(attachedImage = bitmap) }
            } else {
                _uiState.update { it.copy(statusNotice = "ছবি লোড করা যায়নি") }
            }
        }
    }

    fun clearAttachedImage() {
        _uiState.update { it.copy(attachedImage = null) }
    }

    fun clearChat() {
        viewModelScope.launch {
            repo.clearHistory()
            _uiState.update {
                ChatUiState(statusNotice = "কথোপকথন মুছে গেছে")
            }
        }
    }

    fun clearSavedHistoryOnly() {
        viewModelScope.launch {
            repo.clearHistory()
            _uiState.update { it.copy(statusNotice = "সংরক্ষিত কথোপকথন মুছে গেছে") }
        }
    }

    fun resetSettingsToDefaults() {
        viewModelScope.launch {
            repo.resetDefaults()
            _uiState.update { it.copy(statusNotice = "ডিফল্ট সেটিংস ফিরে এসেছে") }
        }
    }

    fun sendMessage(rawPrompt: String) {
        val promptText = rawPrompt.trim()
        val attached = _uiState.value.attachedImage
        if (_uiState.value.isBusy) return
        if (promptText.isEmpty() && attached == null) return

        val effectivePrompt = promptText.ifEmpty { "এই ছবিটি বিশ্লেষণ করে বাংলায় বলো।" }
        val activeSettings = settings.value
        val modelSpec = AiModels.findById(activeSettings.modelId)

        if (activeSettings.apiKey.isBlank()) {
            _uiState.update {
                it.copy(statusNotice = "আগে সেটিংসে আপনার Gemini API Key বসান")
            }
            return
        }

        val userMsg = ChatMessage(
            isUser = true,
            text = effectivePrompt,
            modelName = "আপনি",
            imageBitmap = attached
        )

        val pendingAiId = UUID.randomUUID().toString()
        val pendingAiMsg = ChatMessage(
            id = pendingAiId,
            isUser = false,
            text = "",
            modelName = modelSpec.displayName,
            isStreaming = true
        )

        val priorMessages = _uiState.value.messages.filter { !it.isError }
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg + pendingAiMsg,
                isBusy = true,
                attachedImage = null
            )
        }

        viewModelScope.launch {
            try {
                if (modelSpec.isImageGeneration) {
                    handleImageGeneration(
                        spec = modelSpec,
                        prompt = effectivePrompt,
                        inputImage = attached,
                        pendingAiId = pendingAiId
                    )
                } else {
                    handleTextOrMultimodalChat(
                        spec = modelSpec,
                        settings = activeSettings,
                        prompt = effectivePrompt,
                        inputImage = attached,
                        priorMessages = priorMessages,
                        pendingAiId = pendingAiId
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI request timed out", e)
                replacePendingWithError(
                    pendingAiId,
                    "সময়সীমা শেষ হয়েছে (Timeout)। অনুগ্রহ করে আবার চেষ্টা করুন বা দ্রুত মডেল (Gemini 3.5 Flash-Lite) বেছে নিন।"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI request failed for ${modelSpec.id}", e)
                replacePendingWithError(pendingAiId, formatUserFriendlyError(e, modelSpec))
            } finally {
                _uiState.update { it.copy(isBusy = false) }
                persistHistoryIfEnabled()
            }
        }
    }

    private suspend fun handleImageGeneration(
        spec: AiModelSpec,
        prompt: String,
        inputImage: Bitmap?,
        pendingAiId: String
    ) {
        val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
            GeminiClient.generateImage(
                apiKey = settings.value.apiKey.trim(),
                modelId = spec.id,
                prompt = prompt,
                inputImage = inputImage
            )
        }

        if (bitmap != null) {
            _uiState.update { state ->
                state.copy(
                    messages = state.messages.map { msg ->
                        if (msg.id == pendingAiId) {
                            msg.copy(
                                text = "তৈরি করা ছবি (${spec.displayName})",
                                imageBitmap = bitmap,
                                isStreaming = false
                            )
                        } else msg
                    }
                )
            }
        } else {
            replacePendingWithError(
                pendingAiId,
                "${spec.displayName} কোনো ছবি তৈরি করতে পারেনি। অন্য প্রম্পট দিয়ে চেষ্টা করুন।"
            )
        }
    }

    private suspend fun handleTextOrMultimodalChat(
        spec: AiModelSpec,
        settings: UserSettings,
        prompt: String,
        inputImage: Bitmap?,
        priorMessages: List<ChatMessage>,
        pendingAiId: String
    ) {
        val apiKey = settings.apiKey.trim()
        val resolvedThinking = AiModels.resolveThinkingLevel(spec, settings.thinkingLevelName)?.apiValue
        val primary = TextPlan(spec.id, resolvedThinking)

        val canFallback = spec.id == "gemini-4-hydrogen" || spec.id == "gemini-3.8-flash"
        val fallback = if (canFallback) TextPlan("gemini-3.5-flash-lite", "minimal") else null

        val history = priorMessages
            .filter { it.text.isNotBlank() && it.imageBitmap == null }
            .takeLast(20)
            .map { msg -> GeminiTurn(if (msg.isUser) "user" else "model", msg.text) }
            .dropWhile { it.role != "user" }
        val turns = history + GeminiTurn("user", prompt, inputImage)

        val (fullReply, usedFallback) = runWithFallback(primary, fallback) { plan ->
            val accumulated = StringBuilder()
            updatePendingStreamingText(pendingAiId, "", spec.displayName)
            GeminiClient.streamChat(
                apiKey = apiKey,
                modelId = plan.modelId,
                turns = turns,
                maxTokens = settings.maxTokens,
                thinkingLevel = plan.thinking
            ) { delta ->
                accumulated.append(delta)
                updatePendingStreamingText(pendingAiId, accumulated.toString(), spec.displayName)
            }
            accumulated.toString()
        }

        if (fullReply.isNotBlank()) {
            val label = if (usedFallback) {
                "${spec.displayName} → Flash-Lite"
            } else {
                spec.displayName
            }
            _uiState.update { state ->
                state.copy(
                    messages = state.messages.map { msg ->
                        if (msg.id == pendingAiId) {
                            msg.copy(
                                text = fullReply,
                                modelName = label,
                                isStreaming = false
                            )
                        } else msg
                    }
                )
            }
        } else {
            replacePendingWithError(
                pendingAiId,
                "মডেল থেকে খালি উত্তর এসেছে। অনুগ্রহ করে প্রশ্নটি আবার লিখে চেষ্টা করুন।"
            )
        }
    }

    private fun updatePendingStreamingText(id: String, text: String, modelName: String) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == id) {
                        msg.copy(text = text, modelName = modelName, isStreaming = true)
                    } else msg
                }
            )
        }
    }

    private fun replacePendingWithError(id: String, message: String) {
        _uiState.update { state ->
            state.copy(
                messages = state.messages.map { msg ->
                    if (msg.id == id) {
                        msg.copy(
                            text = message,
                            isStreaming = false,
                            isError = true
                        )
                    } else msg
                }
            )
        }
    }

    private suspend fun persistHistoryIfEnabled() {
        if (!settings.value.saveHistory) return
        val storable = _uiState.value.messages
            .filter { !it.isError && !it.isStreaming && it.text.isNotBlank() }
            .map { msg ->
                StoredMessage(
                    role = if (msg.isUser) "user" else "model",
                    text = msg.text,
                    modelName = msg.modelName
                )
            }
        repo.saveHistory(storable)
    }

    private fun formatUserFriendlyError(e: Exception, spec: AiModelSpec): String {
        val raw = e.localizedMessage.orEmpty()
        val lower = raw.lowercase()
        if (e is GeminiApiException) {
            return when {
                e.httpCode == 400 && ("api key" in lower || "api_key" in lower) ->
                    "API Key সঠিক নয়। সেটিংসে Google AI Studio থেকে নেওয়া key আবার বসান।"
                e.httpCode == 401 || e.httpCode == 403 ->
                    if (spec.requiresBlazeNote) {
                        "${spec.displayName} ব্যবহারের অনুমতি নেই (${e.httpCode})। এই মডেলের জন্য পেইড (বিলিং-সক্ষম) API key লাগতে পারে। বিস্তারিত: $raw"
                    } else {
                        "API Key-র অনুমতি নেই বা key বাতিল (${e.httpCode}): $raw"
                    }
                e.httpCode == 404 ->
                    "মডেল পাওয়া যায়নি (404): ${spec.id}। সেটিংস থেকে অন্য মডেল বেছে নিন। বিস্তারিত: $raw"
                e.httpCode == 429 ->
                    "কোটা বা রেট লিমিট শেষ হয়েছে (429)। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
                else -> "ত্রুটি (${e.httpCode}): $raw"
            }
        }
        return when {
            e is java.net.UnknownHostException || e is java.net.ConnectException ->
                "ইন্টারনেট সংযোগ নেই বা Gemini সার্ভারে পৌঁছানো যাচ্ছে না।"
            e is java.net.SocketTimeoutException ->
                "সার্ভার সময়মতো উত্তর দেয়নি। আবার চেষ্টা করুন।"
            raw.isNotBlank() -> "ত্রুটি: $raw"
            else -> "AI সার্ভারে সংযোগ করা যায়নি। ইন্টারনেট সংযোগ পরীক্ষা করুন।"
        }
    }

    private fun decodeScaledBitmap(uri: Uri): Bitmap? {
        return try {
            val resolver = getApplication<Application>().contentResolver
            val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(resolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val maxDim = maxOf(info.size.width, info.size.height)
                    if (maxDim > 1280) {
                        val scale = 1280f / maxDim
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.isMutableRequired = false
                }
            } else {
                resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            } ?: return null

            val maxSide = maxOf(decoded.width, decoded.height)
            if (maxSide > 1280) {
                val scale = 1280f / maxSide
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode attached image", e)
            null
        }
    }
}
