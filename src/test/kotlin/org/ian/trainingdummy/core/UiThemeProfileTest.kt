package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.ui.CssColorMode
import org.ian.trainingdummy.core.ui.CssFillMode
import org.ian.trainingdummy.core.ui.CssOutlineStyle
import org.ian.trainingdummy.core.ui.FloatingDamageStyle
import org.ian.trainingdummy.core.ui.UiThemeProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class UiThemeProfileTest {

    @Test
    fun `sanitizeFontId strips unreadable galactic and illager fonts`() {
        assertEquals("minecraft:default", UiThemeProfile.sanitizeFontId("minecraft:alt"))
        assertEquals("minecraft:default", UiThemeProfile.sanitizeFontId("minecraft:illageralt"))
        assertEquals("minecraft:default", UiThemeProfile.sanitizeFontId(""))
        assertEquals("minecraft:default", UiThemeProfile.sanitizeFontId(null))
        assertEquals("trainingdummy:clean_sans", UiThemeProfile.sanitizeFontId("trainingdummy:clean_sans"))
        assertEquals("trainingdummy:fira_code", UiThemeProfile.sanitizeFontId("trainingdummy:fira_code"))
    }

    @Test
    fun `coerced clamps CSS floating and panel bounds cleanly`() {
        val raw = UiThemeProfile(
            fontId = "minecraft:alt",
            floatingOutlineWidth = 99f,
            floatingBadgeRadius = -4f,
            floatingBadgeBorderWidth = 10f,
            floatingBadgePadding = 0f,
            panelGradientAngleDeg = -90f
        ).coerced()

        assertEquals("minecraft:default", raw.fontId)
        assertEquals(3.0f, raw.floatingOutlineWidth)
        assertEquals(0.0f, raw.floatingBadgeRadius)
        assertEquals(3.0f, raw.floatingBadgeBorderWidth)
        assertEquals(1.0f, raw.floatingBadgePadding)
        assertEquals(270f, raw.panelGradientAngleDeg)
    }

    @Test
    fun `applyFloatingStylePreset maps presets to matching CSS outline and color modes`() {
        val base = UiThemeProfile.DEFAULT

        val neon = base.applyFloatingStylePreset(FloatingDamageStyle.NEON_GLOW)
        assertEquals(CssOutlineStyle.NEON_GLOW, neon.floatingOutlineStyle)
        assertEquals(CssColorMode.GRADIENT, neon.floatingOutlineMode)
        assertEquals(CssColorMode.SOLID, neon.floatingTextFillMode)

        val rainbowOutline = base.applyFloatingStylePreset(FloatingDamageStyle.RAINBOW_OUTLINE)
        assertEquals(CssOutlineStyle.SOLID_8WAY, rainbowOutline.floatingOutlineStyle)
        assertEquals(CssColorMode.RAINBOW, rainbowOutline.floatingOutlineMode)
        assertEquals(CssColorMode.SOLID, rainbowOutline.floatingTextFillMode)

        val shadow = base.applyFloatingStylePreset(FloatingDamageStyle.SHADOW_SOFT)
        assertEquals(CssOutlineStyle.SHADOW_SOFT, shadow.floatingOutlineStyle)
    }

    @Test
    fun `panelFillCornerColors computes linear gradients fades and rainbow corners`() {
        val solid = UiThemeProfile.DEFAULT.copy(panelFillMode = CssFillMode.SOLID)
            .panelFillCornerColors(0xFF102030.toInt(), 0f, applyGlobalOpacity = false)
        assertEquals(solid[0], solid[1])
        assertEquals(solid[1], solid[2])
        assertEquals(solid[2], solid[3])

        val linear90 = UiThemeProfile.DEFAULT.copy(
            panelFillMode = CssFillMode.LINEAR_GRADIENT,
            panelFillSecondaryColor = 0xFF8040C0.toInt(),
            panelGradientAngleDeg = 90f
        ).panelFillCornerColors(0xFF102030.toInt(), 0f, applyGlobalOpacity = false)
        // Left-to-right gradient: TL == BL, TR == BR, TL != TR
        assertEquals(linear90[0], linear90[3])
        assertEquals(linear90[1], linear90[2])
        assertNotEquals(linear90[0], linear90[1])

        val fade0 = UiThemeProfile.DEFAULT.copy(
            panelFillMode = CssFillMode.FADE,
            panelGradientAngleDeg = 180f,
            borderFadeAlpha = 0.25f
        ).panelFillCornerColors(0xFF102030.toInt(), 0f, applyGlobalOpacity = false)
        val topAlpha = (fade0[0] ushr 24) and 0xFF
        val botAlpha = (fade0[2] ushr 24) and 0xFF
        assertTrue(topAlpha > botAlpha, "Expected top alpha ($topAlpha) > bottom alpha ($botAlpha) in vertical fade")

        val rainbow = UiThemeProfile.DEFAULT.copy(panelFillMode = CssFillMode.RAINBOW)
            .panelFillCornerColors(0xFF102030.toInt(), 1.2f, applyGlobalOpacity = false)
        assertNotEquals(rainbow[0], rainbow[2])
    }

    @Test
    fun `floatingTextColorAt and floatingOutlineColorAt respect alpha and CSS modes`() {
        val gradTheme = UiThemeProfile.DEFAULT.copy(
            floatingTextFillMode = CssColorMode.GRADIENT,
            floatingOutlineMode = CssColorMode.RAINBOW,
            floatingSecondaryColor = 0xFFFF00FF.toInt()
        )
        val c0 = gradTheme.floatingTextColorAt(0xFF38BDF8.toInt(), 0f, 0.5f, 0.5f)
        val c1 = gradTheme.floatingTextColorAt(0xFF38BDF8.toInt(), 1f, 0.5f, 0.5f)
        assertNotEquals(c0, c1)
        val alpha0 = (c0 ushr 24) and 0xFF
        assertTrue(alpha0 in 120..135, "Expected ~50% alpha, got $alpha0")

        val o0 = gradTheme.floatingOutlineColorAt(0f, 0.2f, 1.0f)
        val o1 = gradTheme.floatingOutlineColorAt(1f, 0.2f, 1.0f)
        assertNotEquals(o0, o1)
    }

    @Test
    fun `themedBorderColorAt ANIMATED_PULSE visibly modulates color and alpha on subtle borders`() {
        val pulseTheme = UiThemeProfile.DEFAULT.copy(
            borderStyle = org.ian.trainingdummy.core.ui.UiBorderStyle.ANIMATED_PULSE,
            accentPrimary = 0xFF38BDF8.toInt(),
            borderSecondaryColor = 0xFFF59E0B.toInt()
        )
        val subtle = UiThemeProfile.DEFAULT_SUBTLE_BORDER // 0x33FFFFFF (alpha 51)
        val cT0 = pulseTheme.themedBorderColorAt(subtle, perimeterT = 0.0f, yNorm = 0.5f, timeSeconds = 0.0f, useThemeStyle = true)
        val cT1 = pulseTheme.themedBorderColorAt(subtle, perimeterT = 0.0f, yNorm = 0.5f, timeSeconds = 0.52f, useThemeStyle = true)
        assertNotEquals(cT0, cT1)
        val alphaPeak = maxOf((cT0 ushr 24) and 0xFF, (cT1 ushr 24) and 0xFF)
        assertTrue(alphaPeak >= 150, "Expected ANIMATED_PULSE peak alpha >= 150, got $alphaPeak")
    }

    @Test
    fun `default theme uses 0_65 world panel scale 53deg base tilt and 10s world timeout`() {
        val def = UiThemeProfile.DEFAULT
        assertEquals(0.65f, def.worldPanelScale)
        assertEquals(53.0f, def.worldPanelBaseTiltDeg)
        assertEquals(10.0f, def.worldPanelTimeoutSeconds)
        assertEquals(false, def.worldPanelAlwaysVisible)

        val clamped = def.copy(worldPanelScale = 5.0f, worldPanelBaseTiltDeg = 3.4f, worldPanelTimeoutSeconds = 0.2f).coerced()
        assertEquals(2.0f, clamped.worldPanelScale)
        assertEquals(10.0f, clamped.worldPanelBaseTiltDeg)
        assertEquals(2.0f, clamped.worldPanelTimeoutSeconds)

        val roundedStep = def.copy(worldPanelBaseTiltDeg = 42.6f).coerced()
        assertEquals(43.0f, roundedStep.worldPanelBaseTiltDeg)
    }
}
