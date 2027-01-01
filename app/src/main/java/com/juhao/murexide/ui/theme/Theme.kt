package com.juhao.murexide.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.font.FontFamily
import com.juhao.murexide.data.local.FontRepository
import com.juhao.murexide.datastore.MaterialOutline
import com.juhao.murexide.datastore.AdvancedMaterialMode
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.datastore.LoadingIndicatorStyle
import com.juhao.murexide.plugin.PluginThemeOverrides
import com.juhao.murexide.ui.components.LocalLoadingIndicatorStyle
import com.juhao.murexide.utils.BrowserLauncher
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

private const val CUSTOM_PREFIX = "CUSTOM_"

private fun parseCustomColor(value: String): Color? {
    if (!value.startsWith(CUSTOM_PREFIX)) return null
    val argb = value.removePrefix(CUSTOM_PREFIX).toLongOrNull() ?: return null
    return Color(argb.toInt())
}

private fun whiteOledColorScheme(): ColorScheme {
    val baseColors = WhiteDarkColorScheme
    return darkColorScheme(
        primary = baseColors.primary,
        onPrimary = baseColors.onPrimary,
        primaryContainer = baseColors.primaryContainer,
        onPrimaryContainer = baseColors.onPrimaryContainer,
        secondary = baseColors.secondary,
        onSecondary = baseColors.onSecondary,
        secondaryContainer = baseColors.secondaryContainer,
        onSecondaryContainer = baseColors.onSecondaryContainer,
        tertiary = baseColors.tertiary,
        onTertiary = baseColors.onTertiary,
        tertiaryContainer = baseColors.tertiaryContainer,
        onTertiaryContainer = baseColors.onTertiaryContainer,
        error = baseColors.error,
        onError = baseColors.onError,
        errorContainer = baseColors.errorContainer,
        onErrorContainer = baseColors.onErrorContainer,
        background = Color(0xFF000000),
        onBackground = baseColors.onBackground,
        surface = Color(0xFF000000),
        onSurface = baseColors.onSurface,
        surfaceVariant = Color(0xFF1A1A1A),
        onSurfaceVariant = baseColors.onSurfaceVariant,
        outline = baseColors.outline,
        outlineVariant = Color(0xFF2A2A2A),
        surfaceTint = baseColors.surfaceTint,
        inverseSurface = baseColors.inverseSurface,
        inverseOnSurface = baseColors.inverseOnSurface,
        inversePrimary = baseColors.inversePrimary,
        surfaceContainerHighest = baseColors.surfaceContainerHighest,
        surfaceContainerHigh = baseColors.surfaceContainerHigh,
        surfaceContainer = baseColors.surfaceContainer,
        surfaceContainerLow = baseColors.surfaceContainerLow,
        surfaceContainerLowest = baseColors.surfaceContainerLowest,
        primaryFixed = baseColors.primaryFixed,
        primaryFixedDim = baseColors.primaryFixedDim,
        onPrimaryFixed = baseColors.onPrimaryFixed,
        onPrimaryFixedVariant = baseColors.onPrimaryFixedVariant,
        secondaryFixed = baseColors.secondaryFixed,
        secondaryFixedDim = baseColors.secondaryFixedDim,
        onSecondaryFixed = baseColors.onSecondaryFixed,
        onSecondaryFixedVariant = baseColors.onSecondaryFixedVariant,
        tertiaryFixed = baseColors.tertiaryFixed,
        tertiaryFixedDim = baseColors.tertiaryFixedDim,
        onTertiaryFixed = baseColors.onTertiaryFixed,
        onTertiaryFixedVariant = baseColors.onTertiaryFixedVariant,
        scrim = baseColors.scrim
    )
}

private fun presetScheme(themeColor: String, dark: Boolean): ColorScheme = when (themeColor) {
    "BLUE" -> if (dark) BlueDarkColorScheme else BlueLightColorScheme
    "GREEN" -> if (dark) GreenDarkColorScheme else GreenLightColorScheme
    "ORANGE" -> if (dark) OrangeDarkColorScheme else OrangeLightColorScheme
    "RED" -> if (dark) RedDarkColorScheme else RedLightColorScheme
    "TEAL" -> if (dark) TealDarkColorScheme else TealLightColorScheme
    "PINK" -> if (dark) PinkDarkColorScheme else PinkLightColorScheme
    "INDIGO" -> if (dark) IndigoDarkColorScheme else IndigoLightColorScheme
    "BROWN" -> if (dark) BrownDarkColorScheme else BrownLightColorScheme
    "GRAY" -> if (dark) GrayDarkColorScheme else GrayLightColorScheme
    else -> if (dark) PurpleDarkColorScheme else PurpleLightColorScheme
}

internal fun usesDarkTheme(themeMode: String, systemInDarkTheme: Boolean): Boolean = when (themeMode) {
    "system" -> systemInDarkTheme
    "light" -> false
    "dark", "oled" -> true
    else -> false
}

@Composable
@Suppress("DEPRECATION")
fun MurexideTheme(
    windowBackdrop: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val settingsStorage = remember { SettingsStorage(context) }
    val uriHandler = remember(context) {
        object : UriHandler {
            override fun openUri(uri: String) {
                BrowserLauncher.open(context, uri)
            }
        }
    }

    LaunchedEffect(Unit) {
        UiState.themeMode.value = settingsStorage.getThemeMode()
        UiState.themeColor.value = settingsStorage.getThemeColor()
    }

    val themeMode by UiState.themeMode
    val themeColor by UiState.themeColor
    val fontRepository = remember(context.applicationContext) {
        FontRepository(context.applicationContext)
    }
    val customFont by settingsStorage.customFontFlow.collectAsState(initial = "")
    val appFontFamily = remember(customFont, fontRepository) {
        fontRepository.fontFamily(customFont)
    }
    val loadingIndicatorStyle by settingsStorage.loadingIndicatorStyleFlow.collectAsState(
        initial = LoadingIndicatorStyle.CONTAINED
    )
    val advancedMaterialsEnabled by settingsStorage.advancedMaterialsEnabledFlow.collectAsState(
        initial = SettingsStorage.advancedMaterialsEnabledByDefault
    )
    val materialMode by settingsStorage.advancedMaterialModeFlow.collectAsState(
        initial = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AdvancedMaterialMode.LIQUID
        } else {
            AdvancedMaterialMode.FROSTED
        }
    )
    val materialOutline by settingsStorage.materialOutlineFlow.collectAsState(
        initial = if (materialMode == AdvancedMaterialMode.LIQUID) {
            MaterialOutline.LIQUID
        } else {
            MaterialOutline.STROKE
        }
    )
    val liquidGlassEnabled = advancedMaterialsEnabled &&
        materialMode == AdvancedMaterialMode.LIQUID && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val liquidGlassBlur by settingsStorage.liquidGlassBlurFlow.collectAsState(initial = 3f)
    val legacyBlurRegistry = remember { LegacyBlurRegistry() }

    val darkTheme = usesDarkTheme(themeMode, isSystemInDarkTheme())

    val scheme = when {
        themeColor.startsWith(CUSTOM_PREFIX) -> {
            val custom = parseCustomColor(themeColor) ?: Color(0xFF9BD7FF)
            buildCustomColorScheme(
                base = if (darkTheme) neutralBaseForCustom else dayNeutralBaseForCustom,
                customColor = custom,
                isDay = !darkTheme
            )
        }
        themeColor == "WHITE" -> if (darkTheme) WhiteDarkColorScheme else WhiteLightColorScheme
        themeColor == "DYNAMIC" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        themeColor == "DYNAMIC" -> if (darkTheme) PurpleDarkColorScheme else PurpleLightColorScheme
        else -> presetScheme(themeColor, darkTheme)
    }
    val targetColorScheme = when {
        themeMode == "oled" && themeColor == "WHITE" -> whiteOledColorScheme()
        themeMode == "oled" -> toOledColorScheme(scheme)
        else -> scheme
    }
    val pluginColors by PluginThemeOverrides.colors.collectAsState()
    val colorScheme = animateColorScheme(applyPluginThemeColors(targetColorScheme, pluginColors))

    val view = LocalView.current
    if (!view.isInEditMode) {
        val window = (view.context as Activity).window
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val insetsController = WindowCompat.getInsetsController(window, view)
        insetsController.isAppearanceLightStatusBars = !darkTheme
        insetsController.isAppearanceLightNavigationBars = !darkTheme
        window.navigationBarColor = Color.Transparent.toArgb()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        typography = remember(appFontFamily) { murexideTypography(appFontFamily) },
        content = {
            val backdrop = if (liquidGlassEnabled && windowBackdrop) rememberLayerBackdrop() else null
            CompositionLocalProvider(
                LocalLoadingIndicatorStyle provides loadingIndicatorStyle,
                LocalAdvancedMaterialsEnabled provides advancedMaterialsEnabled,
                LocalMaterialOutline provides materialOutline,
                LocalLegacyBlurRegistry provides legacyBlurRegistry,
                LocalLiquidGlassEnabled provides (liquidGlassEnabled && windowBackdrop),
                LocalLiquidGlassBlur provides liquidGlassBlur,
                LocalLiquidGlassBackdrop provides backdrop,
                LocalUriHandler provides uriHandler
            ) {
                if (backdrop != null) {
                    Box(Modifier.fillMaxSize()) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .layerBackdrop(backdrop)
                                .background(colorScheme.background)
                        )
                        Box(
                            Modifier
                                .fillMaxSize()
                        ) {
                            content()
                        }
                    }
                } else {
                    content()
                }
            }
        }
    )
}

private fun murexideTypography(fontFamily: FontFamily?): Typography {
    val base = Typography()
    if (fontFamily == null) return base
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = fontFamily)
    )
}

@Composable
private fun anim(target: Color, label: String): Color {
    val value by animateColorAsState(target, tween(durationMillis = 280), label)
    return value
}

@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme {
    val primary = anim(target.primary, "themePrimary")
    val onPrimary = anim(target.onPrimary, "themeOnPrimary")
    val primaryContainer = anim(target.primaryContainer, "themePrimaryContainer")
    val onPrimaryContainer = anim(target.onPrimaryContainer, "themeOnPrimaryContainer")
    val inversePrimary = anim(target.inversePrimary, "themeInversePrimary")
    val secondary = anim(target.secondary, "themeSecondary")
    val onSecondary = anim(target.onSecondary, "themeOnSecondary")
    val secondaryContainer = anim(target.secondaryContainer, "themeSecondaryContainer")
    val onSecondaryContainer = anim(target.onSecondaryContainer, "themeOnSecondaryContainer")
    val tertiary = anim(target.tertiary, "themeTertiary")
    val onTertiary = anim(target.onTertiary, "themeOnTertiary")
    val tertiaryContainer = anim(target.tertiaryContainer, "themeTertiaryContainer")
    val onTertiaryContainer = anim(target.onTertiaryContainer, "themeOnTertiaryContainer")
    val background = anim(target.background, "themeBackground")
    val onBackground = anim(target.onBackground, "themeOnBackground")
    val surface = anim(target.surface, "themeSurface")
    val onSurface = anim(target.onSurface, "themeOnSurface")
    val surfaceVariant = anim(target.surfaceVariant, "themeSurfaceVariant")
    val onSurfaceVariant = anim(target.onSurfaceVariant, "themeOnSurfaceVariant")
    val surfaceTint = anim(target.surfaceTint, "themeSurfaceTint")
    val inverseSurface = anim(target.inverseSurface, "themeInverseSurface")
    val inverseOnSurface = anim(target.inverseOnSurface, "themeInverseOnSurface")
    val error = anim(target.error, "themeError")
    val onError = anim(target.onError, "themeOnError")
    val errorContainer = anim(target.errorContainer, "themeErrorContainer")
    val onErrorContainer = anim(target.onErrorContainer, "themeOnErrorContainer")
    val outline = anim(target.outline, "themeOutline")
    val outlineVariant = anim(target.outlineVariant, "themeOutlineVariant")
    val scrim = anim(target.scrim, "themeScrim")
    val surfaceBright = anim(target.surfaceBright, "themeSurfaceBright")
    val surfaceDim = anim(target.surfaceDim, "themeSurfaceDim")
    val surfaceContainer = anim(target.surfaceContainer, "themeSurfaceContainer")
    val surfaceContainerHigh = anim(target.surfaceContainerHigh, "themeSurfaceContainerHigh")
    val surfaceContainerHighest = anim(target.surfaceContainerHighest, "themeSurfaceContainerHighest")
    val surfaceContainerLow = anim(target.surfaceContainerLow, "themeSurfaceContainerLow")
    val surfaceContainerLowest = anim(target.surfaceContainerLowest, "themeSurfaceContainerLowest")
    val primaryFixed = anim(target.primaryFixed, "themePrimaryFixed")
    val primaryFixedDim = anim(target.primaryFixedDim, "themePrimaryFixedDim")
    val onPrimaryFixed = anim(target.onPrimaryFixed, "themeOnPrimaryFixed")
    val onPrimaryFixedVariant = anim(target.onPrimaryFixedVariant, "themeOnPrimaryFixedVariant")
    val secondaryFixed = anim(target.secondaryFixed, "themeSecondaryFixed")
    val secondaryFixedDim = anim(target.secondaryFixedDim, "themeSecondaryFixedDim")
    val onSecondaryFixed = anim(target.onSecondaryFixed, "themeOnSecondaryFixed")
    val onSecondaryFixedVariant = anim(target.onSecondaryFixedVariant, "themeOnSecondaryFixedVariant")
    val tertiaryFixed = anim(target.tertiaryFixed, "themeTertiaryFixed")
    val tertiaryFixedDim = anim(target.tertiaryFixedDim, "themeTertiaryFixedDim")
    val onTertiaryFixed = anim(target.onTertiaryFixed, "themeOnTertiaryFixed")
    val onTertiaryFixedVariant = anim(target.onTertiaryFixedVariant, "themeOnTertiaryFixedVariant")

    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        inversePrimary = inversePrimary,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceTint = surfaceTint,
        inverseSurface = inverseSurface,
        inverseOnSurface = inverseOnSurface,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        outline = outline,
        outlineVariant = outlineVariant,
        scrim = scrim,
        surfaceBright = surfaceBright,
        surfaceDim = surfaceDim,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainerLowest = surfaceContainerLowest,
        primaryFixed = primaryFixed,
        primaryFixedDim = primaryFixedDim,
        onPrimaryFixed = onPrimaryFixed,
        onPrimaryFixedVariant = onPrimaryFixedVariant,
        secondaryFixed = secondaryFixed,
        secondaryFixedDim = secondaryFixedDim,
        onSecondaryFixed = onSecondaryFixed,
        onSecondaryFixedVariant = onSecondaryFixedVariant,
        tertiaryFixed = tertiaryFixed,
        tertiaryFixedDim = tertiaryFixedDim,
        onTertiaryFixed = onTertiaryFixed,
        onTertiaryFixedVariant = onTertiaryFixedVariant
    )
}

private fun applyPluginThemeColors(scheme: ColorScheme, colors: Map<String, Color>): ColorScheme {
    if (colors.isEmpty()) return scheme
    return scheme.copy(
        primary = colors["primary"] ?: scheme.primary,
        onPrimary = colors["onPrimary"] ?: scheme.onPrimary,
        primaryContainer = colors["primaryContainer"] ?: scheme.primaryContainer,
        onPrimaryContainer = colors["onPrimaryContainer"] ?: scheme.onPrimaryContainer,
        inversePrimary = colors["inversePrimary"] ?: scheme.inversePrimary,
        secondary = colors["secondary"] ?: scheme.secondary,
        onSecondary = colors["onSecondary"] ?: scheme.onSecondary,
        secondaryContainer = colors["secondaryContainer"] ?: scheme.secondaryContainer,
        onSecondaryContainer = colors["onSecondaryContainer"] ?: scheme.onSecondaryContainer,
        tertiary = colors["tertiary"] ?: scheme.tertiary,
        onTertiary = colors["onTertiary"] ?: scheme.onTertiary,
        tertiaryContainer = colors["tertiaryContainer"] ?: scheme.tertiaryContainer,
        onTertiaryContainer = colors["onTertiaryContainer"] ?: scheme.onTertiaryContainer,
        background = colors["background"] ?: scheme.background,
        onBackground = colors["onBackground"] ?: scheme.onBackground,
        surface = colors["surface"] ?: scheme.surface,
        onSurface = colors["onSurface"] ?: scheme.onSurface,
        surfaceVariant = colors["surfaceVariant"] ?: scheme.surfaceVariant,
        onSurfaceVariant = colors["onSurfaceVariant"] ?: scheme.onSurfaceVariant,
        surfaceTint = colors["surfaceTint"] ?: scheme.surfaceTint,
        inverseSurface = colors["inverseSurface"] ?: scheme.inverseSurface,
        inverseOnSurface = colors["inverseOnSurface"] ?: scheme.inverseOnSurface,
        error = colors["error"] ?: scheme.error,
        onError = colors["onError"] ?: scheme.onError,
        errorContainer = colors["errorContainer"] ?: scheme.errorContainer,
        onErrorContainer = colors["onErrorContainer"] ?: scheme.onErrorContainer,
        outline = colors["outline"] ?: scheme.outline,
        outlineVariant = colors["outlineVariant"] ?: scheme.outlineVariant,
        scrim = colors["scrim"] ?: scheme.scrim,
        surfaceBright = colors["surfaceBright"] ?: scheme.surfaceBright,
        surfaceDim = colors["surfaceDim"] ?: scheme.surfaceDim,
        surfaceContainer = colors["surfaceContainer"] ?: scheme.surfaceContainer,
        surfaceContainerHigh = colors["surfaceContainerHigh"] ?: scheme.surfaceContainerHigh,
        surfaceContainerHighest = colors["surfaceContainerHighest"] ?: scheme.surfaceContainerHighest,
        surfaceContainerLow = colors["surfaceContainerLow"] ?: scheme.surfaceContainerLow,
        surfaceContainerLowest = colors["surfaceContainerLowest"] ?: scheme.surfaceContainerLowest,
        primaryFixed = colors["primaryFixed"] ?: scheme.primaryFixed,
        primaryFixedDim = colors["primaryFixedDim"] ?: scheme.primaryFixedDim,
        onPrimaryFixed = colors["onPrimaryFixed"] ?: scheme.onPrimaryFixed,
        onPrimaryFixedVariant = colors["onPrimaryFixedVariant"] ?: scheme.onPrimaryFixedVariant,
        secondaryFixed = colors["secondaryFixed"] ?: scheme.secondaryFixed,
        secondaryFixedDim = colors["secondaryFixedDim"] ?: scheme.secondaryFixedDim,
        onSecondaryFixed = colors["onSecondaryFixed"] ?: scheme.onSecondaryFixed,
        onSecondaryFixedVariant = colors["onSecondaryFixedVariant"] ?: scheme.onSecondaryFixedVariant,
        tertiaryFixed = colors["tertiaryFixed"] ?: scheme.tertiaryFixed,
        tertiaryFixedDim = colors["tertiaryFixedDim"] ?: scheme.tertiaryFixedDim,
        onTertiaryFixed = colors["onTertiaryFixed"] ?: scheme.onTertiaryFixed,
        onTertiaryFixedVariant = colors["onTertiaryFixedVariant"] ?: scheme.onTertiaryFixedVariant
    )
}
