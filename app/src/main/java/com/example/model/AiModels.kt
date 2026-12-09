package com.example.model

import com.google.firebase.ai.type.ThinkingLevel

enum class ModelCategory(val titleBn: String) {
    GEMINI_CHAT("Gemini চ্যাট মডেল"),
    GEMINI_REASONING("Gemini ডিপ রিজনিং"),
    STUDIO_IMAGE("AI Studio ইমেজ মডেল"),
    STUDIO_AUDIO("AI Studio অডিও / TTS")
}

enum class AppThinkingLevel(val label: String, val sdkValue: ThinkingLevel) {
    MINIMAL("MINIMAL", ThinkingLevel.MINIMAL),
    LOW("LOW", ThinkingLevel.LOW),
    MEDIUM("MEDIUM", ThinkingLevel.MEDIUM),
    HIGH("HIGH", ThinkingLevel.HIGH)
}

data class AiModelSpec(
    val id: String,
    val displayName: String,
    val category: ModelCategory,
    val subtitleBn: String,
    val badge: String,
    val supportedThinkingLevels: List<AppThinkingLevel> = emptyList(),
    val defaultThinkingLevel: AppThinkingLevel? = null,
    val isImageGeneration: Boolean = false,
    val isAudioStudio: Boolean = false,
    val supportsImageInput: Boolean = true,
    val requiresBlazeNote: Boolean = false
)

object AiModels {
    val ALL: List<AiModelSpec> = listOf(
        AiModelSpec(
            id = "gemini-4-hydrogen",
            displayName = "Gemini 4 Hydrogen",
            category = ModelCategory.GEMINI_CHAT,
            subtitleBn = "দ্রুত ও বুদ্ধিমান ফ্ল্যাগশিপ চ্যাট, কোডিং এবং মাল্টিমোডাল",
            badge = "ডিফল্ট",
            supportedThinkingLevels = listOf(
                AppThinkingLevel.LOW,
                AppThinkingLevel.MEDIUM,
                AppThinkingLevel.HIGH
            ),
            defaultThinkingLevel = AppThinkingLevel.LOW,
            supportsImageInput = true
        ),
        AiModelSpec(
            id = "gemini-3.8-flash",
            displayName = "Gemini 3.8 Flash",
            category = ModelCategory.GEMINI_CHAT,
            subtitleBn = "সুষম গতি ও দক্ষতা, দৈনন্দিন চ্যাট ও বিশ্লেষণের জন্য",
            badge = "Flash 3.8",
            supportedThinkingLevels = listOf(
                AppThinkingLevel.LOW,
                AppThinkingLevel.MEDIUM,
                AppThinkingLevel.HIGH
            ),
            defaultThinkingLevel = AppThinkingLevel.LOW,
            supportsImageInput = true
        ),
        AiModelSpec(
            id = "gemini-3.5-flash-lite",
            displayName = "Gemini 3.5 Flash-Lite",
            category = ModelCategory.GEMINI_CHAT,
            subtitleBn = "সর্বোচ্চ গতি ও হালকা কাজের জন্য আল্ট্রা-ফাস্ট মডেল",
            badge = "Ultra Fast",
            supportedThinkingLevels = listOf(
                AppThinkingLevel.MINIMAL,
                AppThinkingLevel.LOW,
                AppThinkingLevel.MEDIUM,
                AppThinkingLevel.HIGH
            ),
            defaultThinkingLevel = AppThinkingLevel.MINIMAL,
            supportsImageInput = true
        ),
        AiModelSpec(
            id = "gemini-4-argon",
            displayName = "Gemini 4 Argon",
            category = ModelCategory.GEMINI_REASONING,
            subtitleBn = "জটিল গণিত, কোডিং ও গভীর যুক্তির শক্তিশালী মডেল (Blaze প্ল্যান)",
            badge = "Pro Reasoning",
            supportedThinkingLevels = listOf(
                AppThinkingLevel.LOW,
                AppThinkingLevel.MEDIUM,
                AppThinkingLevel.HIGH
            ),
            defaultThinkingLevel = AppThinkingLevel.LOW,
            supportsImageInput = true,
            requiresBlazeNote = true
        ),
        AiModelSpec(
            id = "gemini-nano-banana-2.1",
            displayName = "Nano Banana 2.1",
            category = ModelCategory.STUDIO_IMAGE,
            subtitleBn = "দ্রুত হাই-কোয়ালিটি AI ছবি তৈরি ও এডিট (Blaze প্ল্যান)",
            badge = "Studio Image",
            supportedThinkingLevels = emptyList(),
            defaultThinkingLevel = null,
            isImageGeneration = true,
            supportsImageInput = true,
            requiresBlazeNote = true
        ),
        AiModelSpec(
            id = "gemini-3-pro-image",
            displayName = "Gemini 3 Pro Image",
            category = ModelCategory.STUDIO_IMAGE,
            subtitleBn = "স্টুডিও মানের সূক্ষ্ম ছবি ও টেক্সট রেন্ডারিং (Blaze প্ল্যান)",
            badge = "Nano Banana Pro",
            supportedThinkingLevels = emptyList(),
            defaultThinkingLevel = null,
            isImageGeneration = true,
            supportsImageInput = true,
            requiresBlazeNote = true
        ),
        AiModelSpec(
            id = "gemini-3.1-flash-lite-image",
            displayName = "Gemini 3.1 Flash-Lite Image",
            category = ModelCategory.STUDIO_IMAGE,
            subtitleBn = "কম ল্যাটেন্সিতে দ্রুত ইমেজ জেনারেশন ও এডিটিং (Blaze প্ল্যান)",
            badge = "Image Lite",
            supportedThinkingLevels = emptyList(),
            defaultThinkingLevel = null,
            isImageGeneration = true,
            supportsImageInput = true,
            requiresBlazeNote = true
        ),
        AiModelSpec(
            id = "gemini-3.1-flash-tts-preview",
            displayName = "Gemini 3.1 Flash TTS",
            category = ModelCategory.STUDIO_AUDIO,
            subtitleBn = "লো-ল্যাটেন্সি স্পিচ ও অডিও স্ক্রিপ্ট স্টুডিও মডেল",
            badge = "TTS Preview",
            supportedThinkingLevels = emptyList(),
            defaultThinkingLevel = null,
            isAudioStudio = true,
            supportsImageInput = false
        )
    )

    val DEFAULT: AiModelSpec = ALL.first()

    fun findById(id: String?): AiModelSpec =
        ALL.firstOrNull { it.id == id } ?: DEFAULT

    fun resolveThinkingLevel(model: AiModelSpec, preferredName: String?): AppThinkingLevel? {
        if (model.supportedThinkingLevels.isEmpty()) return null
        val matched = model.supportedThinkingLevels.firstOrNull { it.name == preferredName }
        return matched ?: model.defaultThinkingLevel ?: model.supportedThinkingLevels.first()
    }
}
