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
import com.example.data.SettingsRepository
import com.example.data.StoredMessage
import com.example.data.UserSettings
import com.example.model.AiModelSpec
import com.example.model.AiModels
import com.example.ui.theme.AppThemeId
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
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

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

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

class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = SettingsRepository(application.applicationContext)

    val settings: StateFlow<UserSettings> = repo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserSettings()
    )

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private val defaultPrimaryModel by lazy {
        createTextModel(
            modelId = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            maxTokens = 2048
        )
    }

    private val defaultFallbackModel by lazy {
        createTextModel(
            modelId = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            maxTokens = 2048
        )
    }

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

    private fun createTextModel(
        modelId: String,
        level: ThinkingLevel?,
        maxTokens: Int
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelId,
        generationConfig = generationConfig {
            maxOutputTokens = maxTokens.coerceIn(64, 8192)
            if (level != null) {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        }
    )

    private fun createImageModel(modelId: String): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelId,
        generationConfig = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
        }
    )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel?,
        block: suspend (GenerativeModel) -> T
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
        val model = createImageModel(spec.id)
        val bitmap = withTimeout(IMAGE_TIMEOUT_MS) {
            val response = if (inputImage != null) {
                model.generateContent(
                    content {
                        image(inputImage)
                        text(prompt)
                    }
                )
            } else {
                model.generateContent(prompt)
            }
            response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()?.image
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
        val resolvedThinking = AiModels.resolveThinkingLevel(spec, settings.thinkingLevelName)?.sdkValue
        val primary = if (
            spec.id == "gemini-4-hydrogen" &&
            resolvedThinking == ThinkingLevel.LOW &&
            settings.maxTokens == 2048
        ) {
            defaultPrimaryModel
        } else {
            createTextModel(spec.id, resolvedThinking, settings.maxTokens)
        }

        val canFallback = spec.id == "gemini-4-hydrogen" || spec.id == "gemini-3.8-flash"
        val fallback = if (canFallback) {
            if (settings.maxTokens == 2048) {
                defaultFallbackModel
            } else {
                createTextModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, settings.maxTokens)
            }
        } else null

        val chatHistory: List<Content> = priorMessages
            .filter { it.text.isNotBlank() && it.imageBitmap == null }
            .takeLast(20)
            .map { msg ->
                content(if (msg.isUser) "user" else "model") {
                    text(msg.text)
                }
            }

        val (fullReply, usedFallback) = runWithFallback(primary, fallback) { activeModel ->
            val accumulated = StringBuilder()
            updatePendingStreamingText(pendingAiId, "", spec.displayName)
            if (inputImage != null) {
                val requestContent = content {
                    image(inputImage)
                    text(prompt)
                }
                activeModel.generateContentStream(requestContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        updatePendingStreamingText(pendingAiId, accumulated.toString(), spec.displayName)
                    }
                }
            } else {
                val chat = activeModel.startChat(history = chatHistory)
                chat.sendMessageStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        updatePendingStreamingText(pendingAiId, accumulated.toString(), spec.displayName)
                    }
                }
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
        return when {
            "403" in raw || "app check" in raw.lowercase() ->
                "App Check যাচাইকরণ ব্যর্থ হয়েছে (HTTP 403): $raw"
            "429" in raw || e is QuotaExceededException ->
                "কোটা বা রেট লিমিট শেষ হয়েছে (429)। কিছুক্ষণ পরে আবার চেষ্টা করুন।"
            spec.requiresBlazeNote && ("billing" in raw.lowercase() || "blaze" in raw.lowercase() || "403" in raw) ->
                "${spec.displayName} ব্যবহার করতে Firebase Blaze বিলিং প্ল্যান প্রয়োজন। ডিফল্ট ফ্রি মডেল (Gemini 4 Hydrogen / 3.5 Flash-Lite) ব্যবহার করে দেখতে পারেন।"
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
