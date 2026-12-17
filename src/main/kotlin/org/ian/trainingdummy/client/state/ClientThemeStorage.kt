package org.ian.trainingdummy.client.state

import com.google.gson.GsonBuilder
import net.minecraft.client.Minecraft
import org.ian.trainingdummy.core.config.SidePanelAnchor
import org.ian.trainingdummy.core.config.SidePanelConfig
import org.ian.trainingdummy.core.config.SidePanelMetric
import org.ian.trainingdummy.core.config.SidePanelVisualStyle
import org.ian.trainingdummy.core.ui.CssColorMode
import org.ian.trainingdummy.core.ui.CssFillMode
import org.ian.trainingdummy.core.ui.CssOutlineStyle
import org.ian.trainingdummy.core.ui.FloatingDamageAnimation
import org.ian.trainingdummy.core.ui.FloatingDamageStyle
import org.ian.trainingdummy.core.ui.OutputDisplayMode
import org.ian.trainingdummy.core.ui.UiBorderStyle
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.TrainingDummyMod
import java.nio.file.Files
import java.nio.file.Path

/**
 * Local JSON persistence for the player's UiThemeProfile and SidePanelConfig.
 */
object ClientThemeStorage {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    data class ClientVisualPrefs(
        val theme: UiThemeProfile,
        val sidePanel: SidePanelConfig,
        val overrideDummyThemes: Boolean,
        val recentMimicryIds: List<String> = emptyList()
    )

    private data class ClientPrefsDto(
        val theme: ThemeDto? = ThemeDto(),
        val sidePanel: SidePanelDto? = SidePanelDto(),
        val overrideDummyThemes: Boolean? = false,
        val recentMimicryIds: List<String>? = emptyList()
    )

    private data class ThemeDto(
        val themeId: String? = "dark_glass",
        val overlayBackground: Int? = UiThemeProfile.DEFAULT_OVERLAY_BG,
        val panelBackground: Int? = UiThemeProfile.DEFAULT_PANEL_BG,
        val cardBackground: Int? = UiThemeProfile.DEFAULT_CARD_BG,
        val cardHoverBackground: Int? = UiThemeProfile.DEFAULT_CARD_HOVER_BG,
        val subtleBorder: Int? = UiThemeProfile.DEFAULT_SUBTLE_BORDER,
        val accentPrimary: Int? = UiThemeProfile.DEFAULT_ACCENT_PRIMARY,
        val accentSecondary: Int? = UiThemeProfile.DEFAULT_ACCENT_SECONDARY,
        val globalOpacity: Float? = 1.0f,
        val fontId: String? = "minecraft:default",
        val fontScale: Float? = 1.0f,
        val fontShadow: Boolean? = true,
        val fontUppercaseHeaders: Boolean? = false,
        val borderStyle: String? = UiBorderStyle.SOLID.name,
        val borderSecondaryColor: Int? = UiThemeProfile.DEFAULT_ACCENT_SECONDARY,
        val borderWidth: Float? = 1.0f,
        val borderAnimationSpeed: Float? = 1.0f,
        val borderFadeAlpha: Float? = 0.22f,
        val frameThemeId: String? = null,
        val outputDisplayMode: String? = OutputDisplayMode.HUD.name,
        val worldPanelScale: Float? = 0.65f,
        val worldPanelBillboard: Boolean? = true,
        val worldPanelPlacement: String? = null,
        val worldPanelBaseTiltDeg: Float? = UiThemeProfile.DEFAULT_BASE_TILT_DEG,
        val worldPanelTimeoutSeconds: Float? = 10.0f,
        val worldPanelAlwaysVisible: Boolean? = false,
        val floatingStyle: String? = FloatingDamageStyle.SOLID_OUTLINE.name,
        val floatingPrimaryColor: Int? = UiThemeProfile.DEFAULT_ACCENT_PRIMARY,
        val floatingSecondaryColor: Int? = UiThemeProfile.DEFAULT_ACCENT_SECONDARY,
        val floatingOutlineColor: Int? = 0xFF0A0F1A.toInt(),
        val floatingScale: Float? = 1.0f,
        val floatingUseDamageTypeColor: Boolean? = true,
        val floatingOutlineStyle: String? = CssOutlineStyle.SOLID_8WAY.name,
        val floatingOutlineWidth: Float? = 1.0f,
        val floatingOutlineMode: String? = CssColorMode.SOLID.name,
        val floatingTextFillMode: String? = CssColorMode.SOLID.name,
        val floatingAnimation: String? = FloatingDamageAnimation.ELASTIC_POP.name,
        val floatingBadgeEnabled: Boolean? = false,
        val floatingBadgeRadius: Float? = 5.0f,
        val floatingBadgeBorderWidth: Float? = 1.0f,
        val floatingBadgePadding: Float? = 4.0f,
        val floatingBadgeBorderStyle: String? = UiBorderStyle.SOLID.name,
        val floatingBadgeBgColor: Int? = UiThemeProfile.DEFAULT_BADGE_BG,
        val panelFillMode: String? = CssFillMode.SOLID.name,
        val panelFillSecondaryColor: Int? = UiThemeProfile.DEFAULT_PANEL_FILL_SECONDARY,
        val panelGradientAngleDeg: Float? = 135f,
        val enablePanelScanlines: Boolean? = false,
        val enableDropShadows: Boolean? = true,
        val enableHoverScale: Boolean? = true,
        val enableBorderPulse: Boolean? = true,
        val enableAmbientParticles: Boolean? = true
    )

    private data class SidePanelDto(
        val enabled: Boolean? = true,
        val anchor: String? = SidePanelAnchor.TOP_RIGHT.name,
        val offsetX: Float? = 16f,
        val offsetY: Float? = 16f,
        val scale: Float? = 1.0f,
        val opacity: Float? = 0.90f,
        val displayTimeoutSeconds: Float? = 10.0f,
        val customAccentColor: Int? = null,
        val customBackgroundColor: Int? = null,
        val visualStyle: String? = SidePanelVisualStyle.MODERN_GLASS.name,
        val visibleMetrics: List<String>? = SidePanelConfig().visibleMetrics.map { it.name }
    )

    private fun configPath(): Path =
        Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("trainingdummy-client.json")

    fun load(): ClientVisualPrefs {
        val path = configPath()
        if (!Files.exists(path)) {
            return ClientVisualPrefs(UiThemeProfile.DEFAULT, SidePanelConfig(), overrideDummyThemes = false)
        }
        return try {
            val json = Files.readString(path)
            val dto = gson.fromJson(json, ClientPrefsDto::class.java)
                ?: return ClientVisualPrefs(UiThemeProfile.DEFAULT, SidePanelConfig(), overrideDummyThemes = false)

            val d = UiThemeProfile.DEFAULT
            val t = dto.theme ?: ThemeDto()
            val borderStyle = t.borderStyle?.let { runCatching { UiBorderStyle.valueOf(it) }.getOrNull() } ?: d.borderStyle
            val outputMode = t.outputDisplayMode?.let { runCatching { OutputDisplayMode.valueOf(it) }.getOrNull() } ?: d.outputDisplayMode
            val floatStyle = t.floatingStyle?.let { runCatching { FloatingDamageStyle.valueOf(it) }.getOrNull() } ?: d.floatingStyle
            val outlineStyle = t.floatingOutlineStyle?.let { runCatching { CssOutlineStyle.valueOf(it) }.getOrNull() } ?: d.floatingOutlineStyle
            val outlineMode = t.floatingOutlineMode?.let { runCatching { CssColorMode.valueOf(it) }.getOrNull() } ?: d.floatingOutlineMode
            val textFillMode = t.floatingTextFillMode?.let { runCatching { CssColorMode.valueOf(it) }.getOrNull() } ?: d.floatingTextFillMode
            val floatAnim = t.floatingAnimation?.let { runCatching { FloatingDamageAnimation.valueOf(it) }.getOrNull() } ?: d.floatingAnimation
            val badgeBorderStyle = t.floatingBadgeBorderStyle?.let { runCatching { UiBorderStyle.valueOf(it) }.getOrNull() } ?: d.floatingBadgeBorderStyle
            val panelFillMode = t.panelFillMode?.let { runCatching { CssFillMode.valueOf(it) }.getOrNull() } ?: d.panelFillMode
            val wpBill = t.worldPanelBillboard ?: d.worldPanelBillboard
            val wpPlacement = t.worldPanelPlacement?.let { name ->
                runCatching { org.ian.trainingdummy.core.ui.WorldPanelPlacement.valueOf(name) }.getOrNull()
            } ?: if (wpBill) org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD else org.ian.trainingdummy.core.ui.WorldPanelPlacement.FIXED_SIDE

            val theme = UiThemeProfile(
                themeId = t.themeId?.takeIf { it.isNotBlank() } ?: d.themeId,
                overlayBackground = t.overlayBackground ?: d.overlayBackground,
                panelBackground = t.panelBackground ?: d.panelBackground,
                cardBackground = t.cardBackground ?: d.cardBackground,
                cardHoverBackground = t.cardHoverBackground ?: d.cardHoverBackground,
                subtleBorder = t.subtleBorder ?: d.subtleBorder,
                accentPrimary = t.accentPrimary ?: d.accentPrimary,
                accentSecondary = t.accentSecondary ?: d.accentSecondary,
                globalOpacity = (t.globalOpacity ?: d.globalOpacity).coerceIn(0.35f, 1.0f),
                fontId = UiThemeProfile.sanitizeFontId(t.fontId),
                fontScale = (t.fontScale ?: d.fontScale).coerceIn(0.75f, 1.35f),
                fontShadow = t.fontShadow ?: d.fontShadow,
                fontUppercaseHeaders = t.fontUppercaseHeaders ?: d.fontUppercaseHeaders,
                borderStyle = borderStyle,
                borderSecondaryColor = t.borderSecondaryColor ?: d.borderSecondaryColor,
                borderWidth = (t.borderWidth ?: d.borderWidth).coerceIn(0.5f, 3.0f),
                borderAnimationSpeed = (t.borderAnimationSpeed ?: d.borderAnimationSpeed).coerceIn(0.2f, 4.0f),
                borderFadeAlpha = (t.borderFadeAlpha ?: d.borderFadeAlpha).coerceIn(0.05f, 1.0f),
                frameThemeId = t.frameThemeId?.takeIf { it.isNotBlank() },
                outputDisplayMode = outputMode,
                worldPanelScale = (t.worldPanelScale ?: d.worldPanelScale).coerceIn(0.5f, 2.0f),
                worldPanelBillboard = wpPlacement == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD,
                worldPanelPlacement = wpPlacement,
                worldPanelBaseTiltDeg = kotlin.math.round(t.worldPanelBaseTiltDeg ?: d.worldPanelBaseTiltDeg)
                    .coerceIn(UiThemeProfile.MIN_BASE_TILT_DEG, UiThemeProfile.MAX_BASE_TILT_DEG),
                worldPanelTimeoutSeconds = (t.worldPanelTimeoutSeconds ?: d.worldPanelTimeoutSeconds).coerceIn(2.0f, 30.0f),
                worldPanelAlwaysVisible = t.worldPanelAlwaysVisible ?: d.worldPanelAlwaysVisible,
                floatingStyle = floatStyle,
                floatingPrimaryColor = t.floatingPrimaryColor ?: d.floatingPrimaryColor,
                floatingSecondaryColor = t.floatingSecondaryColor ?: d.floatingSecondaryColor,
                floatingOutlineColor = t.floatingOutlineColor ?: d.floatingOutlineColor,
                floatingScale = (t.floatingScale ?: d.floatingScale).coerceIn(0.6f, 2.0f),
                floatingUseDamageTypeColor = t.floatingUseDamageTypeColor ?: d.floatingUseDamageTypeColor,
                floatingOutlineStyle = outlineStyle,
                floatingOutlineWidth = (t.floatingOutlineWidth ?: d.floatingOutlineWidth).coerceIn(0.5f, 3.0f),
                floatingOutlineMode = outlineMode,
                floatingTextFillMode = textFillMode,
                floatingAnimation = floatAnim,
                floatingBadgeEnabled = t.floatingBadgeEnabled ?: d.floatingBadgeEnabled,
                floatingBadgeRadius = (t.floatingBadgeRadius ?: d.floatingBadgeRadius).coerceIn(0f, 12f),
                floatingBadgeBorderWidth = (t.floatingBadgeBorderWidth ?: d.floatingBadgeBorderWidth).coerceIn(0f, 3f),
                floatingBadgePadding = (t.floatingBadgePadding ?: d.floatingBadgePadding).coerceIn(1f, 10f),
                floatingBadgeBorderStyle = badgeBorderStyle,
                floatingBadgeBgColor = t.floatingBadgeBgColor ?: d.floatingBadgeBgColor,
                panelFillMode = panelFillMode,
                panelFillSecondaryColor = t.panelFillSecondaryColor ?: d.panelFillSecondaryColor,
                panelGradientAngleDeg = t.panelGradientAngleDeg ?: d.panelGradientAngleDeg,
                enablePanelScanlines = t.enablePanelScanlines ?: d.enablePanelScanlines,
                enableDropShadows = t.enableDropShadows ?: d.enableDropShadows,
                enableHoverScale = t.enableHoverScale ?: d.enableHoverScale,
                enableBorderPulse = t.enableBorderPulse ?: d.enableBorderPulse,
                enableAmbientParticles = t.enableAmbientParticles ?: d.enableAmbientParticles
            ).coerced()

            val sp = dto.sidePanel ?: SidePanelDto()
            val anchor = sp.anchor?.let { runCatching { SidePanelAnchor.valueOf(it) }.getOrNull() } ?: SidePanelAnchor.TOP_RIGHT
            val style = sp.visualStyle?.let { runCatching { SidePanelVisualStyle.valueOf(it) }.getOrNull() } ?: SidePanelVisualStyle.MODERN_GLASS
            val metrics = sp.visibleMetrics.orEmpty().mapNotNull { name ->
                runCatching { SidePanelMetric.valueOf(name) }.getOrNull()
            }.toSet().ifEmpty { SidePanelConfig().visibleMetrics }

            val panel = SidePanelConfig(
                enabled = sp.enabled ?: true,
                anchor = anchor,
                offsetX = sp.offsetX ?: 16f,
                offsetY = sp.offsetY ?: 16f,
                scale = sp.scale ?: 1.0f,
                opacity = sp.opacity ?: 0.90f,
                displayTimeoutSeconds = sp.displayTimeoutSeconds ?: 5.0f,
                customAccentColor = sp.customAccentColor,
                customBackgroundColor = sp.customBackgroundColor,
                visualStyle = style,
                visibleMetrics = metrics
            ).coerced()

            val recents = dto.recentMimicryIds.orEmpty().filter { it.isNotBlank() }.distinct().take(6)
            ClientVisualPrefs(theme, panel, dto.overrideDummyThemes ?: false, recents)
        } catch (ex: Exception) {
            TrainingDummyMod.LOGGER.warn("Failed to load client preferences, using defaults", ex)
            ClientVisualPrefs(UiThemeProfile.DEFAULT, SidePanelConfig(), overrideDummyThemes = false)
        }
    }

    fun save(
        theme: UiThemeProfile,
        sidePanel: SidePanelConfig,
        overrideDummyThemes: Boolean = false,
        recentMimicryIds: List<String> = emptyList()
    ) {
        try {
            val sanitized = theme.coerced()
            val path = configPath()
            Files.createDirectories(path.parent)
            val dto = ClientPrefsDto(
                theme = ThemeDto(
                    themeId = sanitized.themeId,
                    overlayBackground = sanitized.overlayBackground,
                    panelBackground = sanitized.panelBackground,
                    cardBackground = sanitized.cardBackground,
                    cardHoverBackground = sanitized.cardHoverBackground,
                    subtleBorder = sanitized.subtleBorder,
                    accentPrimary = sanitized.accentPrimary,
                    accentSecondary = sanitized.accentSecondary,
                    globalOpacity = sanitized.globalOpacity,
                    fontId = sanitized.fontId,
                    fontScale = sanitized.fontScale,
                    fontShadow = sanitized.fontShadow,
                    fontUppercaseHeaders = sanitized.fontUppercaseHeaders,
                    borderStyle = sanitized.borderStyle.name,
                    borderSecondaryColor = sanitized.borderSecondaryColor,
                    borderWidth = sanitized.borderWidth,
                    borderAnimationSpeed = sanitized.borderAnimationSpeed,
                    borderFadeAlpha = sanitized.borderFadeAlpha,
                    frameThemeId = sanitized.frameThemeId,
                    outputDisplayMode = sanitized.outputDisplayMode.name,
                    worldPanelScale = sanitized.worldPanelScale,
                    worldPanelBillboard = sanitized.worldPanelPlacement == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD,
                    worldPanelPlacement = sanitized.worldPanelPlacement.name,
                    worldPanelBaseTiltDeg = sanitized.worldPanelBaseTiltDeg,
                    worldPanelTimeoutSeconds = sanitized.worldPanelTimeoutSeconds,
                    worldPanelAlwaysVisible = sanitized.worldPanelAlwaysVisible,
                    floatingStyle = sanitized.floatingStyle.name,
                    floatingPrimaryColor = sanitized.floatingPrimaryColor,
                    floatingSecondaryColor = sanitized.floatingSecondaryColor,
                    floatingOutlineColor = sanitized.floatingOutlineColor,
                    floatingScale = sanitized.floatingScale,
                    floatingUseDamageTypeColor = sanitized.floatingUseDamageTypeColor,
                    floatingOutlineStyle = sanitized.floatingOutlineStyle.name,
                    floatingOutlineWidth = sanitized.floatingOutlineWidth,
                    floatingOutlineMode = sanitized.floatingOutlineMode.name,
                    floatingTextFillMode = sanitized.floatingTextFillMode.name,
                    floatingAnimation = sanitized.floatingAnimation.name,
                    floatingBadgeEnabled = sanitized.floatingBadgeEnabled,
                    floatingBadgeRadius = sanitized.floatingBadgeRadius,
                    floatingBadgeBorderWidth = sanitized.floatingBadgeBorderWidth,
                    floatingBadgePadding = sanitized.floatingBadgePadding,
                    floatingBadgeBorderStyle = sanitized.floatingBadgeBorderStyle.name,
                    floatingBadgeBgColor = sanitized.floatingBadgeBgColor,
                    panelFillMode = sanitized.panelFillMode.name,
                    panelFillSecondaryColor = sanitized.panelFillSecondaryColor,
                    panelGradientAngleDeg = sanitized.panelGradientAngleDeg,
                    enablePanelScanlines = sanitized.enablePanelScanlines,
                    enableDropShadows = sanitized.enableDropShadows,
                    enableHoverScale = sanitized.enableHoverScale,
                    enableBorderPulse = sanitized.enableBorderPulse,
                    enableAmbientParticles = sanitized.enableAmbientParticles
                ),
                sidePanel = SidePanelDto(
                    enabled = sidePanel.enabled,
                    anchor = sidePanel.anchor.name,
                    offsetX = sidePanel.offsetX,
                    offsetY = sidePanel.offsetY,
                    scale = sidePanel.scale,
                    opacity = sidePanel.opacity,
                    displayTimeoutSeconds = sidePanel.displayTimeoutSeconds,
                    customAccentColor = sidePanel.customAccentColor,
                    customBackgroundColor = sidePanel.customBackgroundColor,
                    visualStyle = sidePanel.visualStyle.name,
                    visibleMetrics = sidePanel.visibleMetrics.map { it.name }
                ),
                overrideDummyThemes = overrideDummyThemes,
                recentMimicryIds = recentMimicryIds.filter { it.isNotBlank() }.distinct().take(6)
            )
            Files.writeString(path, gson.toJson(dto))
        } catch (ex: Exception) {
            TrainingDummyMod.LOGGER.warn("Failed to save client preferences", ex)
        }
    }
}
