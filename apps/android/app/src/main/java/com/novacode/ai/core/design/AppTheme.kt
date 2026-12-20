package com.novacode.ai.core.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

@Immutable
internal data class AppColorScheme(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val inversePrimary: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val surfaceTint: Color,
    val inverseSurface: Color,
    val inverseOnSurface: Color,
    val error: Color,
    val onError: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val outline: Color,
    val outlineVariant: Color,
    val scrim: Color,
    val surfaceBright: Color,
    val surfaceDim: Color,
    val surfaceContainerLowest: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
)

@Immutable
internal data class AppTypography(
    val displayLarge: TextStyle,
    val displayMedium: TextStyle,
    val displaySmall: TextStyle,
    val headlineLarge: TextStyle,
    val headlineMedium: TextStyle,
    val headlineSmall: TextStyle,
    val titleLarge: TextStyle,
    val titleMedium: TextStyle,
    val titleSmall: TextStyle,
    val bodyLarge: TextStyle,
    val bodyMedium: TextStyle,
    val bodySmall: TextStyle,
    val labelLarge: TextStyle,
    val labelMedium: TextStyle,
    val labelSmall: TextStyle,
)

private val LocalAppColors = staticCompositionLocalOf<AppColorScheme?> { null }
private val LocalAppTypography = staticCompositionLocalOf<AppTypography?> { null }

internal fun Colors.toAppColorScheme(): AppColorScheme {
    val dark = surface.luminance() < 0.5f
    val containerLowest = if (dark) {
        surface
    } else {
        surfaceContainer
    }
    val containerLow = if (dark) {
        Color(0xFF141414)
    } else {
        Color(0xFFF3F3F5)
    }
    val container = if (dark) {
        Color(0xFF1E1E1E)
    } else {
        Color(0xFFEBEBEF)
    }
    val containerHigh = if (dark) {
        Color(0xFF282828)
    } else {
        Color(0xFFE2E2E8)
    }
    val containerHighest = if (dark) {
        lerp(surfaceContainerHighest, Color.White, 0.04f)
    } else {
        Color(0xFFD8D8DF)
    }
    val secondaryBg = if (dark) {
        Color(0xFF2C2C2E)
    } else {
        Color(0xFFE5E9F2)
    }
    val secondaryFg = if (dark) {
        onSurface
    } else {
        onSurface
    }
    val primaryContainerColor = if (dark) {
        tertiaryContainer
    } else {
        tertiaryContainer
    }
    val onPrimaryContainerColor = if (dark) {
        onTertiaryContainer
    } else {
        onTertiaryContainer
    }
    return AppColorScheme(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainerColor,
        onPrimaryContainer = onPrimaryContainerColor,
        inversePrimary = primaryVariant,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryBg,
        onSecondaryContainer = secondaryFg,
        tertiary = primaryVariant,
        onTertiary = onPrimary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = surface,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = if (onSurfaceVariantSummary.alpha < 1f) {
            lerp(surface, onSurface, if (dark) 0.72f else 0.62f)
        } else {
            onSurfaceVariantSummary
        },
        surfaceTint = primary,
        inverseSurface = onSurface,
        inverseOnSurface = surface,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        outline = outline,
        outlineVariant = dividerLine,
        scrim = windowDimming,
        surfaceBright = if (dark) containerHigh else containerLowest,
        surfaceDim = if (dark) containerLowest else containerHigh,
        surfaceContainerLowest = containerLowest,
        surfaceContainerLow = containerLow,
        surfaceContainer = container,
        surfaceContainerHigh = containerHigh,
        surfaceContainerHighest = containerHighest,
    )
}

internal fun lightAppColorScheme(): AppColorScheme = lightColorScheme().toAppColorScheme()
internal fun darkAppColorScheme(): AppColorScheme = darkColorScheme().toAppColorScheme()

internal fun TextStyles.toAppTypography(): AppTypography = AppTypography(
    displayLarge = title1,
    displayMedium = title1,
    displaySmall = title2,
    headlineLarge = title2,
    headlineMedium = title3,
    headlineSmall = title4,
    titleLarge = headline1,
    titleMedium = headline2,
    titleSmall = subtitle,
    bodyLarge = main,
    bodyMedium = body1,
    bodySmall = footnote1,
    labelLarge = button,
    labelMedium = footnote1,
    labelSmall = footnote2,
)

internal object AppTheme {
    val colorScheme: AppColorScheme
        @Composable get() = LocalAppColors.current ?: MiuixTheme.colorScheme.toAppColorScheme()

    val typography: AppTypography
        @Composable get() = LocalAppTypography.current ?: MiuixTheme.textStyles.toAppTypography()
}

@Composable
internal fun AppTheme(
    colorScheme: AppColorScheme? = null,
    typography: AppTypography = AppTheme.typography,
    content: @Composable () -> Unit,
) {
    val appColors = colorScheme ?: AppTheme.colorScheme
    MiuixTheme(
        colors = colorScheme?.asMiuixColors() ?: MiuixTheme.colorScheme,
        textStyles = TextStyles(
            main = typography.bodyLarge,
            paragraph = typography.bodyLarge,
            body1 = typography.bodyMedium,
            body2 = typography.bodySmall,
            button = typography.labelLarge,
            footnote1 = typography.labelMedium,
            footnote2 = typography.labelSmall,
            headline1 = typography.titleLarge,
            headline2 = typography.titleMedium,
            subtitle = typography.titleSmall,
            title1 = typography.displayLarge,
            title2 = typography.headlineLarge,
            title3 = typography.headlineMedium,
            title4 = typography.headlineSmall,
        ),
    ) {
        CompositionLocalProvider(
            LocalAppColors provides appColors,
            LocalAppTypography provides typography,
            content = content,
        )
    }
}

internal fun AppColorScheme.asMiuixColors(): Colors {
    val dark = surface.luminance() < 0.5f
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryVariant = primary,
        primaryContainer = primary,
        onPrimaryContainer = onPrimary,
        tertiaryContainer = primaryContainer,
        onTertiaryContainer = onPrimaryContainer,
        surface = background,
        onSurface = onSurface,
        surfaceVariant = surfaceContainerLow,
        surfaceContainer = surfaceContainerLow,
        onSurfaceContainer = onSurface,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        onSurfaceVariantSummary = onSurfaceVariant,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        outline = outline,
        dividerLine = outlineVariant,
    )
}
