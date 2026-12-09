package com.example.ui.theme

import android.app.Activity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class AppThemeId(
    val id: String,
    val titleBn: String,
    val subtitleBn: String,
    val isDark: Boolean,
    val previewBg: Color,
    val previewAccent: Color,
    val previewSecondary: Color
) {
    OBSIDIAN_GLASS(
        id = "obsidian_glass",
        titleBn = "গ্লাস ডার্ক",
        subtitleBn = "স্বচ্ছ কাঁচের মতো ডার্ক অবসিডিয়ান থিম",
        isDark = true,
        previewBg = ObsidianBgMid,
        previewAccent = ObsidianPrimary,
        previewSecondary = ObsidianSecondary
    ),
    MIDNIGHT_AURORA(
        id = "midnight_aurora",
        titleBn = "মিডনাইট অরোরা",
        subtitleBn = "কসমিক এমারেল্ড ও নিয়ন সায়ান থিম",
        isDark = true,
        previewBg = AuroraBgMid,
        previewAccent = AuroraPrimary,
        previewSecondary = AuroraSecondary
    ),
    WARM_PAPER(
        id = "warm_paper",
        titleBn = "ওয়ার্ম পেপার",
        subtitleBn = "চোখের আরামদায়ক ক্রিম ও টেরাকোটা লাইট থিম",
        isDark = false,
        previewBg = PaperBgMid,
        previewAccent = PaperPrimary,
        previewSecondary = PaperSecondary
    );

    companion object {
        fun fromId(id: String?): AppThemeId =
            entries.firstOrNull { it.id == id } ?: OBSIDIAN_GLASS
    }
}

@Immutable
data class AppExtraColors(
    val themeId: AppThemeId,
    val bgGradient: List<Color>,
    val panelSurface: Color,
    val userBubble: Color,
    val onUserBubble: Color,
    val aiBubble: Color,
    val onAiBubble: Color,
    val mutedText: Color,
    val borderSubtle: Color
)

val LocalAppExtraColors = staticCompositionLocalOf {
    AppExtraColors(
        themeId = AppThemeId.OBSIDIAN_GLASS,
        bgGradient = listOf(ObsidianBgTop, ObsidianBgMid, ObsidianBgBottom),
        panelSurface = ObsidianSurface.copy(alpha = 0.72f),
        userBubble = ObsidianUserBubble,
        onUserBubble = Color.White,
        aiBubble = ObsidianAiBubble.copy(alpha = 0.78f),
        onAiBubble = ObsidianOnSurface,
        mutedText = ObsidianOnSurfaceMuted,
        borderSubtle = ObsidianBorder
    )
}

private val ObsidianColorScheme: ColorScheme = darkColorScheme(
    primary = ObsidianPrimary,
    onPrimary = ObsidianOnPrimary,
    secondary = ObsidianSecondary,
    onSecondary = Color.White,
    tertiary = ObsidianTertiary,
    background = ObsidianBgTop,
    onBackground = ObsidianOnSurface,
    surface = ObsidianSurface,
    onSurface = ObsidianOnSurface,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = ObsidianOnSurfaceMuted,
    outline = ObsidianBorder
)

private val AuroraColorScheme: ColorScheme = darkColorScheme(
    primary = AuroraPrimary,
    onPrimary = AuroraOnPrimary,
    secondary = AuroraSecondary,
    onSecondary = Color(0xFF04262B),
    tertiary = AuroraTertiary,
    background = AuroraBgTop,
    onBackground = AuroraOnSurface,
    surface = AuroraSurface,
    onSurface = AuroraOnSurface,
    surfaceVariant = AuroraSurfaceVariant,
    onSurfaceVariant = AuroraOnSurfaceMuted,
    outline = AuroraBorder
)

private val PaperColorScheme: ColorScheme = lightColorScheme(
    primary = PaperPrimary,
    onPrimary = PaperOnPrimary,
    secondary = PaperSecondary,
    onSecondary = Color.White,
    tertiary = PaperTertiary,
    background = PaperBgTop,
    onBackground = PaperOnSurface,
    surface = PaperSurface,
    onSurface = PaperOnSurface,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = PaperOnSurfaceMuted,
    outline = PaperBorder
)

@Composable
fun ClaudeChatTheme(
    themeId: AppThemeId = AppThemeId.OBSIDIAN_GLASS,
    panelAlpha: Int = 185,
    content: @Composable () -> Unit
) {
    val alphaFraction = (panelAlpha.coerceIn(30, 255) / 255f)
    val colorScheme = when (themeId) {
        AppThemeId.OBSIDIAN_GLASS -> ObsidianColorScheme
        AppThemeId.MIDNIGHT_AURORA -> AuroraColorScheme
        AppThemeId.WARM_PAPER -> PaperColorScheme
    }

    val extraColors = when (themeId) {
        AppThemeId.OBSIDIAN_GLASS -> AppExtraColors(
            themeId = themeId,
            bgGradient = listOf(ObsidianBgTop, ObsidianBgMid, ObsidianBgBottom),
            panelSurface = ObsidianSurface.copy(alpha = alphaFraction),
            userBubble = ObsidianUserBubble.copy(alpha = (alphaFraction + 0.14f).coerceAtMost(0.96f)),
            onUserBubble = Color.White,
            aiBubble = ObsidianAiBubble.copy(alpha = alphaFraction),
            onAiBubble = ObsidianOnSurface,
            mutedText = ObsidianOnSurfaceMuted,
            borderSubtle = ObsidianBorder
        )

        AppThemeId.MIDNIGHT_AURORA -> AppExtraColors(
            themeId = themeId,
            bgGradient = listOf(AuroraBgTop, AuroraBgMid, AuroraBgBottom),
            panelSurface = AuroraSurface.copy(alpha = alphaFraction),
            userBubble = AuroraUserBubble.copy(alpha = (alphaFraction + 0.14f).coerceAtMost(0.96f)),
            onUserBubble = Color.White,
            aiBubble = AuroraAiBubble.copy(alpha = alphaFraction),
            onAiBubble = AuroraOnSurface,
            mutedText = AuroraOnSurfaceMuted,
            borderSubtle = AuroraBorder
        )

        AppThemeId.WARM_PAPER -> AppExtraColors(
            themeId = themeId,
            bgGradient = listOf(PaperBgTop, PaperBgMid, PaperBgBottom),
            panelSurface = PaperSurface.copy(alpha = (alphaFraction + 0.18f).coerceAtMost(0.98f)),
            userBubble = PaperUserBubble,
            onUserBubble = Color.White,
            aiBubble = PaperAiBubble.copy(alpha = (alphaFraction + 0.2f).coerceAtMost(0.98f)),
            onAiBubble = PaperOnSurface,
            mutedText = PaperOnSurfaceMuted,
            borderSubtle = PaperBorder
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !themeId.isDark
                    isAppearanceLightNavigationBars = !themeId.isDark
                }
            }
        }
    }

    CompositionLocalProvider(LocalAppExtraColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
