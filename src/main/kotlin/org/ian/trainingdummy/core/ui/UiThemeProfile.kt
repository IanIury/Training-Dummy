package org.ian.trainingdummy.core.ui

enum class UiBorderStyle {
    SOLID,
    FADE,
    GRADIENT,
    GRADIENT_FADE,
    RAINBOW,
    RAINBOW_FADE,
    ANIMATED_PULSE
}

enum class OutputDisplayMode {
    HUD,
    WORLD_PANEL,
    BOTH,
    OFF;

    val showsHud: Boolean get() = this == HUD || this == BOTH
    val showsWorldPanel: Boolean get() = this == WORLD_PANEL || this == BOTH
}

enum class WorldPanelPlacement {
    BILLBOARD,
    FIXED_SIDE,
    BASE_STAND
}

enum class FloatingDamageStyle {
    SOLID_OUTLINE,
    SHADOW_SOFT,
    GRADIENT,
    GRADIENT_FADE,
    ANIMATED_GRADIENT,
    RAINBOW,
    RAINBOW_OUTLINE,
    NEON_GLOW
}

enum class CssOutlineStyle {
    NONE,
    SOLID_8WAY,
    SHADOW_SOFT,
    NEON_GLOW
}

enum class CssColorMode {
    SOLID,
    GRADIENT,
    FADE,
    RAINBOW
}

enum class CssFillMode {
    SOLID,
    LINEAR_GRADIENT,
    FADE,
    RAINBOW
}

enum class FloatingDamageAnimation {
    ELASTIC_POP,
    SMOOTH_FLOAT,
    GRAVITY_ARC,
    FADE_OUT
}

/**
 * Centralized Design System profile ("Modern Dark Glass / Figma-Inspired UI").
 * Zero Minecraft/LWJGL dependencies so themes and colors remain testable and portable.
 */
data class UiThemeProfile(
    val themeId: String = "dark_glass",
    val overlayBackground: Int = DEFAULT_OVERLAY_BG,
    val panelBackground: Int = DEFAULT_PANEL_BG,
    val cardBackground: Int = DEFAULT_CARD_BG,
    val cardHoverBackground: Int = DEFAULT_CARD_HOVER_BG,
    val subtleBorder: Int = DEFAULT_SUBTLE_BORDER,
    val accentPrimary: Int = DEFAULT_ACCENT_PRIMARY,
    val accentSecondary: Int = DEFAULT_ACCENT_SECONDARY,
    val semanticSuccess: Int = DEFAULT_SEMANTIC_SUCCESS,
    val semanticWarning: Int = DEFAULT_SEMANTIC_WARNING,
    val semanticError: Int = DEFAULT_SEMANTIC_ERROR,
    val textPrimary: Int = DEFAULT_TEXT_PRIMARY,
    val textSecondary: Int = DEFAULT_TEXT_SECONDARY,
    val textMuted: Int = DEFAULT_TEXT_MUTED,
    val shadowColor: Int = DEFAULT_SHADOW_COLOR,
    val scrollbarColor: Int = DEFAULT_SCROLLBAR_COLOR,
    val globalOpacity: Float = 1.0f,
    val fontId: String = "minecraft:default",
    val fontScale: Float = 1.0f,
    val fontShadow: Boolean = true,
    val fontUppercaseHeaders: Boolean = false,
    val borderStyle: UiBorderStyle = UiBorderStyle.SOLID,
    val borderSecondaryColor: Int = DEFAULT_ACCENT_SECONDARY,
    val borderWidth: Float = 1.0f,
    val borderAnimationSpeed: Float = 1.0f,
    val borderFadeAlpha: Float = 0.22f,
    val frameThemeId: String? = null,
    val outputDisplayMode: OutputDisplayMode = OutputDisplayMode.HUD,
    val worldPanelScale: Float = 0.65f,
    val worldPanelBillboard: Boolean = true,
    val worldPanelPlacement: WorldPanelPlacement = if (worldPanelBillboard) WorldPanelPlacement.BILLBOARD else WorldPanelPlacement.FIXED_SIDE,
    val worldPanelBaseTiltDeg: Float = DEFAULT_BASE_TILT_DEG,
    val worldPanelTimeoutSeconds: Float = 10.0f,
    val worldPanelAlwaysVisible: Boolean = false,
    val floatingStyle: FloatingDamageStyle = FloatingDamageStyle.SOLID_OUTLINE,
    val floatingPrimaryColor: Int = DEFAULT_ACCENT_PRIMARY,
    val floatingSecondaryColor: Int = DEFAULT_ACCENT_SECONDARY,
    val floatingOutlineColor: Int = 0xFF0A0F1A.toInt(),
    val floatingScale: Float = 1.0f,
    val floatingUseDamageTypeColor: Boolean = true,
    val floatingOutlineStyle: CssOutlineStyle = CssOutlineStyle.SOLID_8WAY,
    val floatingOutlineWidth: Float = 1.0f,
    val floatingOutlineMode: CssColorMode = CssColorMode.SOLID,
    val floatingTextFillMode: CssColorMode = CssColorMode.SOLID,
    val floatingAnimation: FloatingDamageAnimation = FloatingDamageAnimation.ELASTIC_POP,
    val floatingBadgeEnabled: Boolean = false,
    val floatingBadgeRadius: Float = 5.0f,
    val floatingBadgeBorderWidth: Float = 1.0f,
    val floatingBadgePadding: Float = 4.0f,
    val floatingBadgeBorderStyle: UiBorderStyle = UiBorderStyle.SOLID,
    val floatingBadgeBgColor: Int = DEFAULT_BADGE_BG,
    val panelFillMode: CssFillMode = CssFillMode.SOLID,
    val panelFillSecondaryColor: Int = DEFAULT_PANEL_FILL_SECONDARY,
    val panelGradientAngleDeg: Float = 135f,
    val enablePanelScanlines: Boolean = false,
    val enableDropShadows: Boolean = true,
    val enableHoverScale: Boolean = true,
    val enableBorderPulse: Boolean = true,
    val enableAmbientParticles: Boolean = true
) {
    fun coerced(): UiThemeProfile = copy(
        themeId = themeId.ifBlank { "dark_glass" },
        globalOpacity = globalOpacity.coerceIn(0.35f, 1.0f),
        fontId = sanitizeFontId(fontId),
        fontScale = fontScale.coerceIn(0.75f, 1.35f),
        borderWidth = borderWidth.coerceIn(0.5f, 3.0f),
        borderAnimationSpeed = borderAnimationSpeed.coerceIn(0.2f, 4.0f),
        borderFadeAlpha = borderFadeAlpha.coerceIn(0.05f, 1.0f),
        worldPanelScale = worldPanelScale.coerceIn(0.5f, 2.0f),
        worldPanelBaseTiltDeg = kotlin.math.round(worldPanelBaseTiltDeg).coerceIn(MIN_BASE_TILT_DEG, MAX_BASE_TILT_DEG),
        worldPanelTimeoutSeconds = worldPanelTimeoutSeconds.coerceIn(2.0f, 30.0f),
        floatingScale = floatingScale.coerceIn(0.6f, 2.0f),
        floatingOutlineWidth = floatingOutlineWidth.coerceIn(0.5f, 3.0f),
        floatingBadgeRadius = floatingBadgeRadius.coerceIn(0f, 12f),
        floatingBadgeBorderWidth = floatingBadgeBorderWidth.coerceIn(0f, 3f),
        floatingBadgePadding = floatingBadgePadding.coerceIn(1f, 10f),
        panelGradientAngleDeg = ((panelGradientAngleDeg % 360f) + 360f) % 360f
    )

    fun applyFloatingStylePreset(style: FloatingDamageStyle): UiThemeProfile = when (style) {
        FloatingDamageStyle.SOLID_OUTLINE -> copy(
            floatingStyle = style,
            floatingOutlineStyle = CssOutlineStyle.SOLID_8WAY,
            floatingOutlineMode = CssColorMode.SOLID,
            floatingTextFillMode = CssColorMode.SOLID
        )
        FloatingDamageStyle.SHADOW_SOFT -> copy(
            floatingStyle = style,
            floatingOutlineStyle = CssOutlineStyle.SHADOW_SOFT,
            floatingOutlineMode = CssColorMode.SOLID,
            floatingTextFillMode = CssColorMode.SOLID
        )
        FloatingDamageStyle.GRADIENT -> copy(
            floatingStyle = style,
            floatingOutlineStyle = CssOutlineStyle.SOLID_8WAY,
            floatingOutlineMode = CssColorMode.SOLID,
            floatingTextFillMode = CssColorMode.GRADIENT
        )
        FloatingDamageStyle.GRADIENT_FADE -> copy(
            floatingStyle = style,
            floatingOutlineStyle = CssOutlineStyle.SOLID_8WAY,
            floatingOutlineMode = CssColorMode.FADE,
            floatingTextFillMode = CssColorMode.GRADIENT
        )
        FloatingDamageStyle.ANIMATED_GRADIENT -> copy(
            floatingStyle = style,
            floatingOutlineStyle = CssOutlineStyle.NEON_GLOW,
            floatingOutlineMode = CssColorMode.GRADIENT,
            floatingTextFillMode = CssColorMode.GRADIENT
        )
        FloatingDamageStyle.RAINBOW -> copy(
            floatingStyle = style,
            floatingOutlineStyle = CssOutlineStyle.SOLID_8WAY,
            floatingOutlineMode = CssColorMode.SOLID,
            floatingTextFillMode = CssColorMode.RAINBOW
        )
        FloatingDamageStyle.RAINBOW_OUTLINE -> copy(
            floatingStyle = style,
            floatingOutlineStyle = CssOutlineStyle.SOLID_8WAY,
            floatingOutlineMode = CssColorMode.RAINBOW,
            floatingTextFillMode = CssColorMode.SOLID
        )
        FloatingDamageStyle.NEON_GLOW -> copy(
            floatingStyle = style,
            floatingOutlineStyle = CssOutlineStyle.NEON_GLOW,
            floatingOutlineMode = CssColorMode.GRADIENT,
            floatingTextFillMode = CssColorMode.SOLID
        )
    }

    fun effectiveColor(argb: Int): Int {
        val factor = globalOpacity.coerceIn(0.15f, 1.0f)
        if (factor >= 0.999f) return argb
        val alpha = ((argb ushr 24) and 0xFF)
        val scaledAlpha = (alpha * factor).toInt().coerceIn(0, 255)
        return (scaledAlpha shl 24) or (argb and 0x00FFFFFF)
    }

    fun focusBorderColor(pulsePhase: Float = 1.0f): Int {
        val alpha = (180 + (75 * pulsePhase.coerceIn(0f, 1f))).toInt().coerceIn(0, 255)
        return withAlpha(accentPrimary, alpha)
    }

    /**
     * Computes 4 corner ARGB colors `[topLeft, topRight, bottomRight, bottomLeft]` for CSS-style panel fills.
     */
    fun panelFillCornerColors(
        basePrimaryArgb: Int,
        timeSeconds: Float,
        applyGlobalOpacity: Boolean = true
    ): IntArray {
        val primary = if (applyGlobalOpacity) effectiveColor(basePrimaryArgb) else basePrimaryArgb
        val baseAlpha = (primary ushr 24) and 0xFF
        if (baseAlpha <= 0) return intArrayOf(0, 0, 0, 0)
        if (panelFillMode == CssFillMode.SOLID) {
            return intArrayOf(primary, primary, primary, primary)
        }

        val rad = Math.toRadians((panelGradientAngleDeg - 90f).toDouble())
        val dx = kotlin.math.cos(rad).toFloat()
        val dy = kotlin.math.sin(rad).toFloat()
        val span = (kotlin.math.abs(dx) + kotlin.math.abs(dy)).coerceAtLeast(0.001f)
        val corners = arrayOf(
            -0.5f to -0.5f, // TL
            0.5f to -0.5f,  // TR
            0.5f to 0.5f,   // BR
            -0.5f to 0.5f   // BL
        )
        val speed = borderAnimationSpeed.coerceIn(0.2f, 4.0f)
        val secondary = withAlpha(panelFillSecondaryColor, baseAlpha)

        val out = IntArray(4)
        for (i in 0 until 4) {
            val (cx, cy) = corners[i]
            val t = (((cx * dx + cy * dy) / span) + 0.5f).coerceIn(0f, 1f)
            out[i] = when (panelFillMode) {
                CssFillMode.SOLID -> primary
                CssFillMode.LINEAR_GRADIENT -> lerpColor(primary, secondary, t)
                CssFillMode.FADE -> {
                    val minFade = borderFadeAlpha.coerceIn(0.10f, 1.0f)
                    val fade = 1.0f - (1.0f - minFade) * t
                    withAlpha(lerpColor(primary, secondary, t * 0.45f), (baseAlpha * fade).toInt())
                }
                CssFillMode.RAINBOW -> {
                    val hue = ((t * 0.55f + timeSeconds * 0.10f * speed) % 1.0f + 1.0f) % 1.0f
                    val tint = hsvToArgb(hue, 0.65f, 0.90f, baseAlpha)
                    lerpColor(primary, tint, 0.34f)
                }
            }
        }
        return out
    }

    /**
     * Computes text fill color for a floating damage character/segment according to CSS fill mode.
     */
    fun floatingTextColorAt(
        baseColorArgb: Int,
        charProgress: Float,
        timeSeconds: Float,
        alpha01: Float
    ): Int {
        val p = charProgress.coerceIn(0f, 1f)
        val speed = borderAnimationSpeed.coerceIn(0.2f, 4.0f)
        val rgb = when (floatingTextFillMode) {
            CssColorMode.SOLID -> baseColorArgb
            CssColorMode.GRADIENT -> {
                val wave = 0.5f + 0.5f * kotlin.math.sin((p * 3.14159f + timeSeconds * 2.2f * speed).toDouble()).toFloat()
                lerpColor(baseColorArgb, floatingSecondaryColor, wave)
            }
            CssColorMode.FADE -> lerpColor(baseColorArgb, floatingSecondaryColor, p)
            CssColorMode.RAINBOW -> {
                val hue = ((p * 0.42f + timeSeconds * 0.40f * speed) % 1.0f + 1.0f) % 1.0f
                hsvToArgb(hue, 0.85f, 1.0f, 255)
            }
        }
        val baseA = ((rgb ushr 24) and 0xFF) / 255f
        val fadeMult = if (floatingTextFillMode == CssColorMode.FADE) 0.72f + 0.28f * (1f - p) else 1f
        val finalA = (255f * baseA * alpha01.coerceIn(0f, 1f) * fadeMult).toInt().coerceIn(0, 255)
        return withAlpha(rgb, finalA)
    }

    /**
     * Computes outline/stroke color for floating damage according to CSS outline mode.
     */
    fun floatingOutlineColorAt(
        charProgress: Float,
        timeSeconds: Float,
        alpha01: Float
    ): Int {
        val p = charProgress.coerceIn(0f, 1f)
        val speed = borderAnimationSpeed.coerceIn(0.2f, 4.0f)
        val rgb = when (floatingOutlineMode) {
            CssColorMode.SOLID -> floatingOutlineColor
            CssColorMode.GRADIENT -> {
                val wave = 0.5f + 0.5f * kotlin.math.cos((p * 3.14159f + timeSeconds * 2.4f * speed).toDouble()).toFloat()
                lerpColor(floatingOutlineColor, floatingSecondaryColor, wave)
            }
            CssColorMode.FADE -> floatingOutlineColor
            CssColorMode.RAINBOW -> {
                val hue = ((p * 0.45f + timeSeconds * 0.48f * speed + 0.35f) % 1.0f + 1.0f) % 1.0f
                hsvToArgb(hue, 0.92f, 1.0f, 255)
            }
        }
        val fadeMult = if (floatingOutlineMode == CssColorMode.FADE) 0.45f + 0.55f * (1f - p) else 1f
        val glowScale = if (floatingOutlineStyle == CssOutlineStyle.NEON_GLOW) 0.85f else 1f
        val finalA = (255f * alpha01.coerceIn(0f, 1f) * fadeMult * glowScale).toInt().coerceIn(0, 255)
        return withAlpha(rgb, finalA)
    }

    /**
     * Computes perimeter ARGB color at normalized progress t (0..1 around perimeter) and normalized vertical pos yNorm (0=top..1=bottom).
     */
    fun themedBorderColorAt(
        baseBorderArgb: Int,
        perimeterT: Float,
        yNorm: Float,
        timeSeconds: Float,
        useThemeStyle: Boolean = true
    ): Int {
        val baseAlpha = (baseBorderArgb ushr 24) and 0xFF
        if (baseAlpha <= 0) return 0
        if (!useThemeStyle || borderStyle == UiBorderStyle.SOLID) return baseBorderArgb

        val speed = borderAnimationSpeed.coerceIn(0.1f, 5.0f)
        val fadeMult = when (borderStyle) {
            UiBorderStyle.FADE, UiBorderStyle.GRADIENT_FADE, UiBorderStyle.RAINBOW_FADE -> {
                val minF = borderFadeAlpha.coerceIn(0.05f, 1.0f)
                1.0f - (1.0f - minF) * yNorm.coerceIn(0f, 1f)
            }
            else -> 1.0f
        }

        val pulseWave = 0.5f + 0.5f * kotlin.math.sin((timeSeconds * 3.0f * speed + perimeterT * 6.283185f).toDouble()).toFloat()

        val rgbColor = when (borderStyle) {
            UiBorderStyle.SOLID, UiBorderStyle.FADE -> baseBorderArgb
            UiBorderStyle.GRADIENT, UiBorderStyle.GRADIENT_FADE -> {
                val wave = 0.5f - 0.5f * kotlin.math.cos((perimeterT * kotlin.math.PI * 2.0 + timeSeconds * speed * 0.6).toDouble()).toFloat()
                lerpColor(accentPrimary, borderSecondaryColor, wave)
            }
            UiBorderStyle.RAINBOW, UiBorderStyle.RAINBOW_FADE -> {
                val hue = ((perimeterT + timeSeconds * 0.18f * speed) % 1.0f + 1.0f) % 1.0f
                hsvToArgb(hue, 0.85f, 1.0f, baseAlpha)
            }
            UiBorderStyle.ANIMATED_PULSE -> {
                lerpColor(accentPrimary, borderSecondaryColor, pulseWave)
            }
        }

        val effectiveBaseAlpha = if (borderStyle == UiBorderStyle.ANIMATED_PULSE) {
            val minA = maxOf((baseAlpha * 0.55f).toInt(), 85)
            val maxA = maxOf(baseAlpha, 235)
            minA + ((maxA - minA) * pulseWave).toInt()
        } else {
            baseAlpha
        }
        val finalAlpha = (effectiveBaseAlpha * fadeMult).toInt().coerceIn(0, 255)
        return withAlpha(rgbColor, finalAlpha)
    }

    companion object {
        const val DEFAULT_OVERLAY_BG: Int = 0x88080B12.toInt()
        const val DEFAULT_PANEL_BG: Int = 0xE6111622.toInt()
        const val DEFAULT_CARD_BG: Int = 0xCC182030.toInt()
        const val DEFAULT_CARD_HOVER_BG: Int = 0xE6222D42.toInt()
        const val DEFAULT_PANEL_FILL_SECONDARY: Int = 0xE61B263B.toInt()
        const val DEFAULT_BADGE_BG: Int = 0xCC0F172A.toInt()
        const val DEFAULT_PILL_BG: Int = 0xCC161E2E.toInt()
        const val DEFAULT_PILL_BORDER: Int = 0x44FFFFFF
        const val DEFAULT_KEYCAP_BG: Int = 0xFF1E293B.toInt()
        const val DEFAULT_DIVIDER: Int = 0x22FFFFFF
        const val DEFAULT_SUBTLE_BORDER: Int = 0x33FFFFFF
        const val DEFAULT_ACCENT_PRIMARY: Int = 0xFF38BDF8.toInt()
        const val DEFAULT_ACCENT_SECONDARY: Int = 0xFFA855F7.toInt()
        const val DEFAULT_SEMANTIC_SUCCESS: Int = 0xFF22C55E.toInt()
        const val DEFAULT_SEMANTIC_WARNING: Int = 0xFFF59E0B.toInt()
        const val DEFAULT_SEMANTIC_ERROR: Int = 0xFFEF4444.toInt()
        const val DEFAULT_TEXT_PRIMARY: Int = 0xFFF8FAFC.toInt()
        const val DEFAULT_TEXT_SECONDARY: Int = 0xFF94A3B8.toInt()
        const val DEFAULT_TEXT_MUTED: Int = 0xFF64748B.toInt()
        const val DEFAULT_SHADOW_COLOR: Int = 0x55000000
        const val DEFAULT_SCROLLBAR_COLOR: Int = 0x55FFFFFF

        const val RADIUS_BADGE_PX: Float = 4f
        const val RADIUS_BUTTON_PX: Float = 6f
        const val RADIUS_CARD_PX: Float = 8f
        const val RADIUS_WINDOW_PX: Float = 12f

        const val DEFAULT_BASE_TILT_DEG: Float = 53.0f
        const val MIN_BASE_TILT_DEG: Float = 10.0f
        const val MAX_BASE_TILT_DEG: Float = 75.0f

        val DEFAULT = UiThemeProfile()

        fun sanitizeFontId(id: String?): String {
            if (id.isNullOrBlank()) return "minecraft:default"
            return if (id == "minecraft:alt" || id == "minecraft:illageralt") "minecraft:default" else id
        }

        fun withAlpha(argb: Int, alpha0To255: Int): Int {
            val a = alpha0To255.coerceIn(0, 255)
            return (a shl 24) or (argb and 0x00FFFFFF)
        }

        fun withOpacity(argb: Int, opacity0To1: Float): Int {
            val baseAlpha = (argb ushr 24) and 0xFF
            val scaled = (baseAlpha * opacity0To1.coerceIn(0f, 1f)).toInt()
            return withAlpha(argb, scaled)
        }

        fun lerpColor(fromArgb: Int, toArgb: Int, t: Float): Int {
            val clamped = t.coerceIn(0f, 1f)
            val a1 = (fromArgb ushr 24) and 0xFF
            val r1 = (fromArgb ushr 16) and 0xFF
            val g1 = (fromArgb ushr 8) and 0xFF
            val b1 = fromArgb and 0xFF

            val a2 = (toArgb ushr 24) and 0xFF
            val r2 = (toArgb ushr 16) and 0xFF
            val g2 = (toArgb ushr 8) and 0xFF
            val b2 = toArgb and 0xFF

            val a = (a1 + (a2 - a1) * clamped).toInt().coerceIn(0, 255)
            val r = (r1 + (r2 - r1) * clamped).toInt().coerceIn(0, 255)
            val g = (g1 + (g2 - g1) * clamped).toInt().coerceIn(0, 255)
            val b = (b1 + (b2 - b1) * clamped).toInt().coerceIn(0, 255)
            return (a shl 24) or (r shl 16) or (g shl 8) or b
        }

        fun hsvToArgb(hue0To1: Float, sat: Float, value: Float, alpha: Int = 255): Int {
            val h = ((hue0To1 % 1.0f) + 1.0f) % 1.0f * 6.0f
            val i = kotlin.math.floor(h).toInt()
            val f = h - i
            val p = value * (1.0f - sat)
            val q = value * (1.0f - sat * f)
            val t = value * (1.0f - sat * (1.0f - f))
            val (rf, gf, bf) = when (i % 6) {
                0 -> Triple(value, t, p)
                1 -> Triple(q, value, p)
                2 -> Triple(p, value, t)
                3 -> Triple(p, q, value)
                4 -> Triple(t, p, value)
                else -> Triple(value, p, q)
            }
            val r = kotlin.math.round(rf * 255f).toInt().coerceIn(0, 255)
            val g = kotlin.math.round(gf * 255f).toInt().coerceIn(0, 255)
            val b = kotlin.math.round(bf * 255f).toInt().coerceIn(0, 255)
            return (alpha.coerceIn(0, 255) shl 24) or (r shl 16) or (g shl 8) or b
        }

        fun argbToHsv(argb: Int): Triple<Float, Float, Float> {
            val r = ((argb ushr 16) and 0xFF) / 255f
            val g = ((argb ushr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f
            val maxC = maxOf(r, g, b)
            val minC = minOf(r, g, b)
            val delta = maxC - minC
            val hue = when {
                delta < 0.0001f -> 0f
                maxC == r -> (((g - b) / delta) % 6f + 6f) % 6f / 6f
                maxC == g -> (((b - r) / delta) + 2f) / 6f
                else -> (((r - g) / delta) + 4f) / 6f
            }
            val sat = if (maxC <= 0.0001f) 0f else delta / maxC
            return Triple(hue.coerceIn(0f, 1f), sat.coerceIn(0f, 1f), maxC.coerceIn(0f, 1f))
        }

        fun toHexRgb(argb: Int): String {
            val rgb = argb and 0x00FFFFFF
            return "#" + rgb.toString(16).uppercase().padStart(6, '0')
        }

        fun parseHexRgb(hex: String, alpha: Int = 255): Int? {
            val cleaned = hex.trim().removePrefix("#").removePrefix("0x").removePrefix("0X")
            if (cleaned.length != 6 && cleaned.length != 8) return null
            val parsed = cleaned.toLongOrNull(16) ?: return null
            return if (cleaned.length == 6) {
                ((alpha.coerceIn(0, 255).toLong() shl 24) or parsed).toInt()
            } else {
                parsed.toInt()
            }
        }
    }
}
