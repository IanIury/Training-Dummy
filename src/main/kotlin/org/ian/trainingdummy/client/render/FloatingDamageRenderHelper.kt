package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.util.Mth
import org.ian.trainingdummy.core.ui.CssOutlineStyle
import org.ian.trainingdummy.core.ui.FloatingDamageAnimation
import org.ian.trainingdummy.core.ui.UiThemeProfile
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Shared CSS-style Floating Damage renderer used by both FloatingDamageRenderer (3D world AFTER_LEVEL)
 * and the Live Floating Damage Preview mini-card inside DummyMainScreen.
 */
object FloatingDamageRenderHelper {

    data class AnimationSample(
        val scaleMultiplier: Float,
        val offsetX: Float,
        val offsetY: Float,
        val alpha01: Float
    )

    fun evaluateAnimation(
        anim: FloatingDamageAnimation,
        progress: Float,
        isCritical: Boolean
    ): AnimationSample {
        val p = progress.coerceIn(0f, 1f)
        val fadeStart = when (anim) {
            FloatingDamageAnimation.FADE_OUT -> 0.40f
            else -> 0.70f
        }
        val alpha01 = if (p > fadeStart) {
            (1.0f - (p - fadeStart) / (1.0f - fadeStart)).coerceIn(0.03f, 1.0f)
        } else {
            1.0f
        }

        return when (anim) {
            FloatingDamageAnimation.ELASTIC_POP -> {
                val pop = when {
                    p < 0.16f -> Mth.lerp(p / 0.16f, 0.52f, 1.38f)
                    p < 0.32f -> Mth.lerp((p - 0.16f) / 0.16f, 1.38f, 1.0f)
                    else -> 1.0f
                }
                val wobble = if (isCritical && p < 0.30f) sin(p * 28f) * 2.6f else 0f
                AnimationSample(pop, wobble, 0f, alpha01)
            }
            FloatingDamageAnimation.SMOOTH_FLOAT -> {
                val ease = 1f - (1f - (p / 0.25f).coerceIn(0f, 1f)).let { it * it }
                val scale = Mth.lerp(ease, 0.84f, 1.04f)
                val rise = -p * 14f
                AnimationSample(scale, 0f, rise, alpha01)
            }
            FloatingDamageAnimation.GRAVITY_ARC -> {
                val pop = if (p < 0.14f) Mth.lerp(p / 0.14f, 0.72f, 1.22f) else Mth.lerp(((p - 0.14f) / 0.25f).coerceIn(0f, 1f), 1.22f, 0.96f)
                val arcX = p * 12f
                val arcY = (-18f * p) + (28f * p * p)
                AnimationSample(pop, arcX, arcY, alpha01)
            }
            FloatingDamageAnimation.FADE_OUT -> {
                val scale = Mth.lerp(p, 1.08f, 0.92f)
                val rise = -p * 8f
                AnimationSample(scale, 0f, rise, alpha01)
            }
        }
    }

    fun renderFloatingLabel3d(
        poseStack: PoseStack,
        bufferSource: MultiBufferSource.BufferSource,
        font: Font,
        theme: UiThemeProfile,
        display: String,
        subLabel: String?,
        primaryCol: Int,
        alpha01: Float,
        timeSec: Float,
        isCritical: Boolean = false
    ) {
        val totalW = ModernUiRenderer.measureWidth(font, display, theme).toFloat()
        val startX = -totalW * 0.5f

        // Optional Fortnite/RPG badge container behind digits
        if (theme.floatingBadgeEnabled) {
            val pad = theme.floatingBadgePadding.coerceIn(1f, 10f)
            val badgeW = totalW + pad * 2f
            val badgeH = 9f + pad * 1.45f
            val bx = startX - pad
            val by = -pad * 0.7f
            val bgCol = UiThemeProfile.withOpacity(theme.floatingBadgeBgColor, alpha01)
            val borderCol = UiThemeProfile.withOpacity(primaryCol, alpha01 * 0.9f)
            val quadConsumer = bufferSource.getBuffer(PanelRenderTypes.WORLD_FLOATING_QUAD)
            val mat = poseStack.last().pose()
            val r = theme.floatingBadgeRadius.coerceIn(0f, minOf(badgeW, badgeH) * 0.5f)
            WorldPanel3dRenderer.fillRoundedQuad3d(quadConsumer, mat, bx, by, badgeW, badgeH, r, 0f, bgCol, bgCol, bgCol, bgCol)
            if (theme.floatingBadgeBorderWidth > 0.05f) {
                val badgeTheme = theme.copy(borderStyle = theme.floatingBadgeBorderStyle)
                WorldPanel3dRenderer.strokeRoundedQuad3d(
                    consumer = quadConsumer,
                    matrix = mat,
                    x = bx,
                    y = by,
                    w = badgeW,
                    h = badgeH,
                    r = r,
                    z = 0.002f,
                    strokeWidth = theme.floatingBadgeBorderWidth,
                    baseBorderColor = borderCol,
                    theme = badgeTheme,
                    timeSeconds = timeSec,
                    useThemeStyle = true
                )
            }
            bufferSource.endBatch(PanelRenderTypes.WORLD_FLOATING_QUAD)
        }

        // Pass 1: CSS Outline / Shadow / Neon Glow
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
        renderOutlinePass3d(poseStack, bufferSource, font, display, startX, 0f, alpha01, timeSec, theme)
        bufferSource.endBatch()

        // Pass 2: Foreground digits pushed slightly forward (+Z)
        poseStack.pushPose()
        poseStack.translate(0f, 0f, 0.05f)
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
        renderTextFillPass3d(poseStack, bufferSource, font, display, startX, 0f, primaryCol, alpha01, timeSec, theme)

        if (isCritical) {
            val critText = "CRIT"
            val critScale = 0.56f
            val critW = ModernUiRenderer.measureWidth(font, critText, theme).toFloat() * critScale
            val rightEdge = startX + totalW + (if (theme.floatingBadgeEnabled) theme.floatingBadgePadding * 0.45f else 1.5f)
            val critY = if (theme.floatingBadgeEnabled) 9.8f + theme.floatingBadgePadding * 0.85f else 9.0f
            val critAlpha = (alpha01.coerceIn(0.05f, 1.0f) * 255f).toInt().coerceIn(8, 255)
            val critGold = UiThemeProfile.withAlpha(
                UiThemeProfile.lerpColor(theme.semanticWarning, 0xFFFFD166.toInt(), 0.35f),
                critAlpha
            )
            val critOutline = UiThemeProfile.withAlpha(theme.floatingOutlineColor, (critAlpha * 0.88f).toInt())

            poseStack.pushPose()
            poseStack.translate(rightEdge - critW, critY, 0.03f)
            poseStack.scale(critScale, critScale, critScale)
            for ((ox, oy) in arrayOf(-0.85f to 0f, 0.85f to 0f, 0f to -0.85f, 0f to 0.85f)) {
                drawBatchString3d(font, critText, ox, oy, critOutline, poseStack, bufferSource, theme)
            }
            bufferSource.endBatch()
            poseStack.translate(0f, 0f, 0.03f)
            drawBatchString3d(font, critText, 0f, 0f, critGold, poseStack, bufferSource, theme)
            poseStack.popPose()
        } else if (!subLabel.isNullOrBlank()) {
            val subW = ModernUiRenderer.measureWidth(font, subLabel, theme).toFloat()
            val subAlpha = (alpha01 * 0.85f * 255f).toInt().coerceIn(8, 255)
            val subShadow = UiThemeProfile.withAlpha(theme.floatingOutlineColor, (subAlpha * 0.72f).toInt())
            val subColor = UiThemeProfile.withAlpha(theme.textSecondary, subAlpha)
            val subY = if (theme.floatingBadgeEnabled) 15.5f + theme.floatingBadgePadding else 15.0f
            poseStack.pushPose()
            poseStack.scale(0.62f, 0.62f, 0.62f)
            drawBatchString3d(font, subLabel, -subW * 0.5f + 0.8f, subY + 0.8f, subShadow, poseStack, bufferSource, theme)
            bufferSource.endBatch()
            poseStack.translate(0f, 0f, 0.03f)
            drawBatchString3d(font, subLabel, -subW * 0.5f, subY, subColor, poseStack, bufferSource, theme)
            poseStack.popPose()
        }
        bufferSource.endBatch()
        poseStack.popPose()
    }

    fun renderFloatingLabel2d(
        guiGraphics: GuiGraphics,
        font: Font,
        theme: UiThemeProfile,
        display: String,
        subLabel: String?,
        centerX: Float,
        centerY: Float,
        primaryCol: Int,
        scale: Float,
        alpha01: Float,
        timeSec: Float,
        isCritical: Boolean = false
    ) {
        val totalW = ModernUiRenderer.measureWidth(font, display, theme).toFloat()
        val startX = -totalW * 0.5f
        val startY = -4.5f

        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(centerX, centerY, 0f)
        guiGraphics.pose().scale(scale, scale, 1f)

        if (theme.floatingBadgeEnabled) {
            val pad = theme.floatingBadgePadding.coerceIn(1f, 10f)
            val badgeW = totalW + pad * 2f
            val badgeH = 9f + pad * 1.45f
            val bx = startX - pad
            val by = startY - pad * 0.7f
            val bgCol = UiThemeProfile.withOpacity(theme.floatingBadgeBgColor, alpha01)
            val borderCol = UiThemeProfile.withOpacity(primaryCol, alpha01 * 0.9f)
            val badgeTheme = theme.copy(
                borderStyle = theme.floatingBadgeBorderStyle,
                borderWidth = theme.floatingBadgeBorderWidth
            )
            ModernUiRenderer.drawThemedBox(
                guiGraphics = guiGraphics,
                x = bx,
                y = by,
                width = badgeW,
                height = badgeH,
                radius = theme.floatingBadgeRadius,
                fillColor = bgCol,
                borderColor = if (theme.floatingBadgeBorderWidth > 0.05f) borderCol else 0,
                theme = badgeTheme,
                timeSeconds = timeSec,
                drawCustomFrame = false,
                usePanelCssFill = false
            )
            guiGraphics.flush()
        }

        // Pass 1: Outline in 2D with pixel-crisp offsets
        val w = theme.floatingOutlineWidth.coerceIn(0.5f, 3.0f)
        val diag = if (w <= 1.35f) w else w * 0.75f
        when (theme.floatingOutlineStyle) {
            CssOutlineStyle.NONE -> {}
            CssOutlineStyle.SHADOW_SOFT -> {
                drawPerChar2d(guiGraphics, font, display, startX + w * 0.85f, startY + w * 0.85f, theme) { t ->
                    theme.floatingOutlineColorAt(t, timeSec, alpha01 * 0.70f)
                }
                guiGraphics.flush()
            }
            CssOutlineStyle.SOLID_8WAY -> {
                val offsets = arrayOf(
                    -w to 0f, w to 0f, 0f to -w, 0f to w,
                    -diag to -diag, diag to -diag, -diag to diag, diag to diag
                )
                for ((ox, oy) in offsets) {
                    drawPerChar2d(guiGraphics, font, display, startX + ox, startY + oy, theme) { t ->
                        theme.floatingOutlineColorAt(t, timeSec, alpha01)
                    }
                }
                guiGraphics.flush()
            }
            CssOutlineStyle.NEON_GLOW -> {
                val outer = w * 1.45f
                val inner = w * 0.65f
                val outerOff = arrayOf(-outer to 0f, outer to 0f, 0f to -outer, 0f to outer)
                val innerOff = arrayOf(-inner to -inner, inner to -inner, -inner to inner, inner to inner)
                for ((ox, oy) in outerOff) {
                    drawPerChar2d(guiGraphics, font, display, startX + ox, startY + oy, theme) { t ->
                        theme.floatingOutlineColorAt(t, timeSec, alpha01 * 0.34f)
                    }
                }
                for ((ox, oy) in innerOff) {
                    drawPerChar2d(guiGraphics, font, display, startX + ox, startY + oy, theme) { t ->
                        theme.floatingOutlineColorAt(t, timeSec, alpha01 * 0.68f)
                    }
                }
                guiGraphics.flush()
            }
        }

        // Pass 2: Text fill
        drawPerChar2d(guiGraphics, font, display, startX, startY, theme) { t ->
            theme.floatingTextColorAt(primaryCol, t, timeSec, alpha01)
        }

        if (isCritical) {
            val critText = "CRIT"
            val critScale = 0.60f
            val critW = ModernUiRenderer.measureWidth(font, critText, theme).toFloat() * critScale
            val rightEdge = startX + totalW + (if (theme.floatingBadgeEnabled) theme.floatingBadgePadding * 0.45f else 1.5f)
            val critY = if (theme.floatingBadgeEnabled) startY + 9.8f + theme.floatingBadgePadding * 0.85f else startY + 9.0f
            val critAlpha = (alpha01.coerceIn(0.05f, 1.0f) * 255f).toInt().coerceIn(8, 255)
            val critGold = UiThemeProfile.withAlpha(
                UiThemeProfile.lerpColor(theme.semanticWarning, 0xFFFFD166.toInt(), 0.35f),
                critAlpha
            )
            val critOutline = UiThemeProfile.withAlpha(theme.floatingOutlineColor, (critAlpha * 0.88f).toInt())

            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(rightEdge - critW, critY, 0f)
            guiGraphics.pose().scale(critScale, critScale, 1f)
            for ((ox, oy) in arrayOf(-0.85f to 0f, 0.85f to 0f, 0f to -0.85f, 0f to 0.85f)) {
                ModernUiRenderer.drawText(guiGraphics, font, critText, ox, oy, critOutline, theme, shadow = false)
            }
            ModernUiRenderer.drawText(guiGraphics, font, critText, 0f, 0f, critGold, theme, shadow = false)
            guiGraphics.pose().popPose()
        } else if (!subLabel.isNullOrBlank()) {
            val subW = ModernUiRenderer.measureWidth(font, subLabel, theme).toFloat()
            val subAlpha = (alpha01 * 0.85f * 255f).toInt().coerceIn(8, 255)
            val subCol = UiThemeProfile.withAlpha(theme.textSecondary, subAlpha)
            val subY = if (theme.floatingBadgeEnabled) 10.5f + theme.floatingBadgePadding else 9.5f
            guiGraphics.pose().pushPose()
            guiGraphics.pose().scale(0.68f, 0.68f, 1f)
            ModernUiRenderer.drawText(guiGraphics, font, subLabel, -subW * 0.5f, subY, subCol, theme, shadow = true)
            guiGraphics.pose().popPose()
        }

        guiGraphics.pose().popPose()
    }

    private fun renderOutlinePass3d(
        poseStack: PoseStack,
        bufferSource: MultiBufferSource.BufferSource,
        font: Font,
        text: String,
        startX: Float,
        y: Float,
        alpha01: Float,
        timeSec: Float,
        theme: UiThemeProfile
    ) {
        val w = theme.floatingOutlineWidth.coerceIn(0.5f, 3.0f)
        val diag = if (w <= 1.35f) w else w * 0.75f
        when (theme.floatingOutlineStyle) {
            CssOutlineStyle.NONE -> {}
            CssOutlineStyle.SHADOW_SOFT -> {
                drawPerChar3d(font, text, startX + w * 0.85f, y + w * 0.85f, poseStack, bufferSource, theme) { t ->
                    theme.floatingOutlineColorAt(t, timeSec, alpha01 * 0.70f)
                }
            }
            CssOutlineStyle.SOLID_8WAY -> {
                val offsets = arrayOf(
                    -w to 0f, w to 0f, 0f to -w, 0f to w,
                    -diag to -diag, diag to -diag, -diag to diag, diag to diag
                )
                for ((ox, oy) in offsets) {
                    drawPerChar3d(font, text, startX + ox, y + oy, poseStack, bufferSource, theme) { t ->
                        theme.floatingOutlineColorAt(t, timeSec, alpha01)
                    }
                }
            }
            CssOutlineStyle.NEON_GLOW -> {
                val outer = w * 1.45f
                val inner = w * 0.65f
                val outerOffsets = arrayOf(-outer to 0f, outer to 0f, 0f to -outer, 0f to outer)
                val innerOffsets = arrayOf(-inner to -inner, inner to -inner, -inner to inner, inner to inner)
                for ((ox, oy) in outerOffsets) {
                    drawPerChar3d(font, text, startX + ox, y + oy, poseStack, bufferSource, theme) { t ->
                        theme.floatingOutlineColorAt(t, timeSec, alpha01 * 0.34f)
                    }
                }
                for ((ox, oy) in innerOffsets) {
                    drawPerChar3d(font, text, startX + ox, y + oy, poseStack, bufferSource, theme) { t ->
                        theme.floatingOutlineColorAt(t, timeSec, alpha01 * 0.68f)
                    }
                }
            }
        }
    }

    private fun renderTextFillPass3d(
        poseStack: PoseStack,
        bufferSource: MultiBufferSource.BufferSource,
        font: Font,
        text: String,
        startX: Float,
        y: Float,
        primaryCol: Int,
        alpha01: Float,
        timeSec: Float,
        theme: UiThemeProfile
    ) {
        drawPerChar3d(font, text, startX, y, poseStack, bufferSource, theme) { t ->
            theme.floatingTextColorAt(primaryCol, t, timeSec, alpha01)
        }
    }

    private inline fun drawPerChar3d(
        font: Font,
        text: String,
        startX: Float,
        y: Float,
        poseStack: PoseStack,
        bufferSource: MultiBufferSource.BufferSource,
        theme: UiThemeProfile,
        colorAt: (Float) -> Int
    ) {
        val len = text.length.coerceAtLeast(1)
        var cx = startX
        for (i in text.indices) {
            val ch = text.substring(i, i + 1)
            val t = if (len <= 1) 0f else i.toFloat() / (len - 1).toFloat()
            val col = colorAt(t)
            if (((col ushr 24) and 0xFF) > 2) {
                drawBatchString3d(font, ch, cx, y, col, poseStack, bufferSource, theme)
            }
            cx += ModernUiRenderer.measureWidth(font, ch, theme).toFloat()
        }
    }

    private inline fun drawPerChar2d(
        guiGraphics: GuiGraphics,
        font: Font,
        text: String,
        startX: Float,
        y: Float,
        theme: UiThemeProfile,
        colorAt: (Float) -> Int
    ) {
        val len = text.length.coerceAtLeast(1)
        var cx = startX
        val mat = guiGraphics.pose().last().pose()
        val buf = guiGraphics.bufferSource()
        for (i in text.indices) {
            val ch = text.substring(i, i + 1)
            val t = if (len <= 1) 0f else i.toFloat() / (len - 1).toFloat()
            val col = colorAt(t)
            if (((col ushr 24) and 0xFF) > 2) {
                font.drawInBatch(
                    ModernUiRenderer.styledComponent(ch, theme),
                    cx,
                    y,
                    col,
                    false,
                    mat,
                    buf,
                    Font.DisplayMode.NORMAL,
                    0,
                    LightTexture.FULL_BRIGHT
                )
            }
            cx += ModernUiRenderer.measureWidth(font, ch, theme).toFloat()
        }
    }

    private fun drawBatchString3d(
        font: Font,
        text: String,
        x: Float,
        y: Float,
        color: Int,
        poseStack: PoseStack,
        bufferSource: MultiBufferSource.BufferSource,
        theme: UiThemeProfile
    ) {
        val comp = ModernUiRenderer.styledComponent(text, theme)
        font.drawInBatch(
            comp,
            x,
            y,
            color,
            false,
            poseStack.last().pose(),
            bufferSource,
            Font.DisplayMode.SEE_THROUGH,
            0,
            LightTexture.FULL_BRIGHT
        )
    }
}
