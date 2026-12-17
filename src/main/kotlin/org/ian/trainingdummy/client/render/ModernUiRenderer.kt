package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.BufferUploader
import com.mojang.blaze3d.vertex.DefaultVertexFormat
import com.mojang.blaze3d.vertex.Tesselator
import com.mojang.blaze3d.vertex.VertexConsumer
import com.mojang.blaze3d.vertex.VertexFormat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.ShaderInstance
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.FormattedCharSequence
import org.ian.trainingdummy.client.state.ThemePackManager
import org.ian.trainingdummy.core.ui.UiMath
import org.ian.trainingdummy.core.ui.UiMotionBank
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.joml.Matrix4f
import org.lwjgl.opengl.GL11
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

enum class VectorIcon {
    STAR,
    SWORDS,
    SPARKLES,
    SLIDERS,
    PALETTE,
    BOLT,
    SHIELD,
    CUBE,
    CHEVRON_DOWN,
    CHEVRON_UP,
    CHEVRON_RIGHT,
    CHECK,
    CLOSE,
    REFRESH,
    SWAP,
    DOWNLOAD,
    SEARCH,
    ARROW_DIAG,
    CHART,
    EYE,
    LINK,
    REDSTONE,
    BOSS,
    LOCK,
    CURIOS,
    COSMETICS
}

/**
 * High-precision 2D rendering engine ("Modern Dark Glass / Figma-Inspired UI").
 * Uses a custom GLSL Signed Distance Field shader (`ui_sdf_rect`) with derivative-based
 * sub-pixel anti-aliasing, persistent deltaTime motion interpolation, crisp 64x64 GL_LINEAR
 * monochrome icon textures, and clean custom TTF typography handling.
 */
object ModernUiRenderer {

    private const val CORNER_SEGMENTS = 14

    @JvmField
    var activeUiScale: Float = 1.0f

    @JvmField
    var currentDeltaSeconds: Float = 0.016f

    val motion: UiMotionBank = UiMotionBank()

    private val iconTextures: Map<VectorIcon, ResourceLocation> = VectorIcon.entries.associateWith { icon ->
        ResourceLocation.fromNamespaceAndPath(
            TrainingDummyMod.ID,
            "textures/ui/icons/${icon.name.lowercase()}.png"
        )
    }

    private val linearFilteredTexIds = HashSet<Int>()

    inline fun withScaledUi(guiGraphics: GuiGraphics, scale: Float, block: () -> Unit) {
        val prevScale = activeUiScale
        activeUiScale = scale.coerceIn(0.4f, 1.5f)
        guiGraphics.pose().pushPose()
        guiGraphics.pose().scale(activeUiScale, activeUiScale, 1f)
        try {
            block()
        } finally {
            guiGraphics.pose().popPose()
            activeUiScale = prevScale
        }
    }

    private val START_NANOS: Long = System.nanoTime()

    fun beginFrame(deltaSeconds: Float) {
        currentDeltaSeconds = deltaSeconds.coerceIn(0.001f, 0.05f)
        motion.beginFrame()
    }

    fun animateHover(
        key: String,
        activeOrHovered: Boolean,
        speed: Float = 15f,
        initialValue: Float = 0f,
        deltaSeconds: Float = currentDeltaSeconds
    ): Float = motion.step(
        key = key,
        target = if (activeOrHovered) 1f else 0f,
        deltaSeconds = deltaSeconds.coerceIn(0.001f, 0.05f),
        speed = speed,
        initial = initialValue
    )

    fun animateValue(
        key: String,
        target: Float,
        speed: Float = 14f,
        initialValue: Float = target,
        deltaSeconds: Float = currentDeltaSeconds
    ): Float = motion.step(
        key = key,
        target = target,
        deltaSeconds = deltaSeconds.coerceIn(0.001f, 0.05f),
        speed = speed,
        initial = initialValue
    )

    fun currentTimeSeconds(): Float = ((System.nanoTime() - START_NANOS) / 1_000_000_000.0).toFloat()

    fun isCustomTtfFont(fontId: String?): Boolean {
        val id = fontId?.trim().orEmpty()
        return id.isNotEmpty() && id != "minecraft:default" && id != "minecraft:uniform"
    }

    fun isCustomTtfFont(theme: UiThemeProfile?): Boolean = isCustomTtfFont(theme?.fontId)

    fun effectiveFontShadow(theme: UiThemeProfile): Boolean =
        theme.fontShadow && !isCustomTtfFont(theme)

    fun fontStyle(theme: UiThemeProfile?): Style {
        val id = theme?.fontId?.trim().orEmpty()
        if (id.isEmpty() || id == "minecraft:default") return Style.EMPTY
        val rl = ResourceLocation.tryParse(id) ?: return Style.EMPTY
        return Style.EMPTY.withFont(rl)
    }

    fun styledComponent(text: String, theme: UiThemeProfile?): Component {
        val style = fontStyle(theme)
        return if (style === Style.EMPTY) Component.literal(text) else Component.literal(text).withStyle(style)
    }

    fun measureWidth(font: Font, text: String, theme: UiThemeProfile? = null): Int {
        if (text.isEmpty()) return 0
        return if (theme == null || theme.fontId == "minecraft:default") {
            font.width(text)
        } else {
            font.width(styledComponent(text, theme))
        }
    }

    private fun subtleTtfShadowColor(textColor: Int): Int {
        val textAlpha = (textColor ushr 24) and 0xFF
        val shadowAlpha = ((0x44 * textAlpha) / 255).coerceIn(0, 0x44)
        return shadowAlpha shl 24
    }

    fun drawText(
        guiGraphics: GuiGraphics,
        font: Font,
        text: String,
        x: Float,
        y: Float,
        color: Int,
        theme: UiThemeProfile,
        shadow: Boolean = theme.fontShadow
    ) {
        if (text.isEmpty() || ((color ushr 24) and 0xFF) == 0) return
        val ix = round(x).toInt()
        val iy = round(y).toInt()
        val customTtf = isCustomTtfFont(theme)
        if (theme.fontId == "minecraft:default") {
            guiGraphics.drawString(font, text, ix, iy, color, shadow)
        } else {
            val comp = styledComponent(text, theme)
            if (customTtf) {
                if (shadow) {
                    val softCol = subtleTtfShadowColor(color)
                    if ((softCol ushr 24) > 2) {
                        guiGraphics.pose().pushPose()
                        guiGraphics.pose().translate(0.5f, 0.5f, 0f)
                        guiGraphics.drawString(font, comp, ix, iy, softCol, false)
                        guiGraphics.pose().popPose()
                    }
                }
                guiGraphics.drawString(font, comp, ix, iy, color, false)
            } else {
                guiGraphics.drawString(font, comp, ix, iy, color, shadow)
            }
        }
    }

    fun drawStyledComponent(
        guiGraphics: GuiGraphics,
        font: Font,
        component: Component,
        x: Float,
        y: Float,
        color: Int,
        theme: UiThemeProfile,
        customTtfOverride: Boolean? = null,
        shadow: Boolean = theme.fontShadow
    ) {
        if (((color ushr 24) and 0xFF) == 0) return
        val ix = round(x).toInt()
        val iy = round(y).toInt()
        val customTtf = customTtfOverride ?: isCustomTtfFont(theme)
        if (customTtf) {
            if (shadow) {
                val softCol = subtleTtfShadowColor(color)
                if ((softCol ushr 24) > 2) {
                    guiGraphics.pose().pushPose()
                    guiGraphics.pose().translate(0.5f, 0.5f, 0f)
                    guiGraphics.drawString(font, component, ix, iy, softCol, false)
                    guiGraphics.pose().popPose()
                }
            }
            guiGraphics.drawString(font, component, ix, iy, color, false)
        } else {
            guiGraphics.drawString(font, component, ix, iy, color, shadow)
        }
    }

    fun drawGradientText(
        guiGraphics: GuiGraphics,
        font: Font,
        text: String,
        x: Float,
        y: Float,
        startColor: Int,
        endColor: Int,
        theme: UiThemeProfile,
        shadow: Boolean = false
    ) {
        if (text.isEmpty()) return
        val baseStyle = fontStyle(theme)
        val comp = Component.empty()
        val denom = (text.length - 1).coerceAtLeast(1).toFloat()
        for (i in text.indices) {
            val t = i.toFloat() / denom
            val rgb = UiThemeProfile.lerpColor(startColor, endColor, t) and 0x00FFFFFF
            comp.append(Component.literal(text[i].toString()).withStyle(baseStyle.withColor(rgb)))
        }
        drawStyledComponent(guiGraphics, font, comp, x, y, startColor, theme, shadow = shadow)
    }

    fun drawFormattedLine(
        guiGraphics: GuiGraphics,
        font: Font,
        line: FormattedCharSequence,
        x: Float,
        y: Float,
        color: Int,
        theme: UiThemeProfile,
        shadow: Boolean = theme.fontShadow
    ) {
        if (((color ushr 24) and 0xFF) == 0) return
        val ix = round(x).toInt()
        val iy = round(y).toInt()
        val customTtf = isCustomTtfFont(theme)
        if (customTtf) {
            if (shadow) {
                val softCol = subtleTtfShadowColor(color)
                if ((softCol ushr 24) > 2) {
                    guiGraphics.pose().pushPose()
                    guiGraphics.pose().translate(0.5f, 0.5f, 0f)
                    guiGraphics.drawString(font, line, ix, iy, softCol, false)
                    guiGraphics.pose().popPose()
                }
            }
            guiGraphics.drawString(font, line, ix, iy, color, false)
        } else {
            guiGraphics.drawString(font, line, ix, iy, color, shadow)
        }
    }

    fun drawRoundedRect(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
        fillColor: Int,
        borderColor: Int = 0,
        borderWidth: Float = 1.0f
    ) {
        if (width <= 0f || height <= 0f) return
        val r = radius.coerceIn(0f, min(width, height) * 0.5f)
        drawSdfRect(
            guiGraphics = guiGraphics,
            x = x,
            y = y,
            width = width,
            height = height,
            radius = r,
            cTL = fillColor,
            cTR = fillColor,
            cBR = fillColor,
            cBL = fillColor,
            borderColor = borderColor,
            borderWidth = borderWidth,
            theme = null,
            timeSeconds = 0f,
            useThemeBorderStyle = false,
            shadowSoftness = 0f,
            scanlineColor = 0
        )
    }

    fun drawRoundedGradientRect(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
        topColor: Int,
        bottomColor: Int,
        borderColor: Int = 0,
        borderWidth: Float = 1.0f
    ) {
        if (width <= 0f || height <= 0f) return
        val r = radius.coerceIn(0f, min(width, height) * 0.5f)
        drawSdfRect(
            guiGraphics = guiGraphics,
            x = x,
            y = y,
            width = width,
            height = height,
            radius = r,
            cTL = topColor,
            cTR = topColor,
            cBR = bottomColor,
            cBL = bottomColor,
            borderColor = borderColor,
            borderWidth = borderWidth,
            theme = null,
            timeSeconds = 0f,
            useThemeBorderStyle = false,
            shadowSoftness = 0f,
            scanlineColor = 0
        )
    }

    fun drawThemedBox(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
        fillColor: Int,
        borderColor: Int,
        theme: UiThemeProfile,
        timeSeconds: Float = currentTimeSeconds(),
        drawCustomFrame: Boolean = true,
        borderWidthOverride: Float? = null,
        usePanelCssFill: Boolean = true
    ) {
        if (width <= 0f || height <= 0f) return
        val r = radius.coerceIn(0f, min(width, height) * 0.5f)
        val hasFill = ((fillColor ushr 24) and 0xFF) > 0
        val corners = when {
            !hasFill -> intArrayOf(0, 0, 0, 0)
            usePanelCssFill -> theme.panelFillCornerColors(fillColor, timeSeconds, applyGlobalOpacity = false)
            else -> intArrayOf(fillColor, fillColor, fillColor, fillColor)
        }
        val scanCol = if (hasFill && usePanelCssFill && theme.enablePanelScanlines) {
            UiThemeProfile.withAlpha(theme.accentPrimary, 18)
        } else {
            0
        }
        val bw = (borderWidthOverride ?: theme.borderWidth).coerceIn(0.05f, 3.0f)

        drawSdfRect(
            guiGraphics = guiGraphics,
            x = x,
            y = y,
            width = width,
            height = height,
            radius = r,
            cTL = corners[0],
            cTR = corners[1],
            cBR = corners[2],
            cBL = corners[3],
            borderColor = borderColor,
            borderWidth = bw,
            theme = theme,
            timeSeconds = timeSeconds,
            useThemeBorderStyle = true,
            shadowSoftness = 0f,
            scanlineColor = scanCol
        )

        if (drawCustomFrame) {
            val pack = ThemePackManager.getPack(theme.frameThemeId)
            if (pack?.frameTexture != null && width >= 16f && height >= 16f) {
                drawNineSliceFrame(guiGraphics, pack.frameTexture, x, y, width, height, pack.frameSlicePx, theme.globalOpacity)
            }
        }
    }

    fun drawThemedBorderAndFrame(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
        borderColor: Int,
        theme: UiThemeProfile,
        timeSeconds: Float = currentTimeSeconds(),
        drawCustomFrame: Boolean = true,
        borderWidthOverride: Float? = null
    ) {
        if (width <= 0f || height <= 0f) return
        val r = radius.coerceIn(0f, min(width, height) * 0.5f)
        val pack = if (drawCustomFrame) ThemePackManager.getPack(theme.frameThemeId) else null
        val bw = (borderWidthOverride ?: theme.borderWidth).coerceIn(0.05f, 3.0f)

        if (((borderColor ushr 24) and 0xFF) > 0) {
            drawSdfRect(
                guiGraphics = guiGraphics,
                x = x,
                y = y,
                width = width,
                height = height,
                radius = r,
                cTL = 0,
                cTR = 0,
                cBR = 0,
                cBL = 0,
                borderColor = borderColor,
                borderWidth = bw,
                theme = theme,
                timeSeconds = timeSeconds,
                useThemeBorderStyle = true,
                shadowSoftness = 0f,
                scanlineColor = 0
            )
        }

        if (pack?.frameTexture != null && width >= 16f && height >= 16f) {
            drawNineSliceFrame(guiGraphics, pack.frameTexture, x, y, width, height, pack.frameSlicePx, theme.globalOpacity)
        }
    }

    fun drawFrameOverlay(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        theme: UiThemeProfile
    ) {
        val pack = ThemePackManager.getPack(theme.frameThemeId) ?: return
        val tex = pack.frameTexture ?: return
        if (width < 16f || height < 16f) return
        drawNineSliceFrame(guiGraphics, tex, x, y, width, height, pack.frameSlicePx, theme.globalOpacity)
    }

    /**
     * Renders ONLY the 8 perimeter slices (4 corners + 4 edges) of a frame PNG with GL_LINEAR filtering
     * so the interior remains 100% clear.
     */
    fun drawNineSliceFrame(
        guiGraphics: GuiGraphics,
        texture: ResourceLocation,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        slicePx: Int = 14,
        alpha: Float = 1.0f
    ) {
        val ix = round(x).toInt()
        val iy = round(y).toInt()
        val iw = round(width).toInt().coerceAtLeast(8)
        val ih = round(height).toInt().coerceAtLeast(8)
        val s = slicePx.coerceIn(3, min(iw, ih) / 2)
        val texSize = 64
        val texSlice = slicePx.coerceIn(4, 24)
        val texMid = texSize - texSlice * 2
        val midW = (iw - s * 2).coerceAtLeast(0)
        val midH = (ih - s * 2).coerceAtLeast(0)

        guiGraphics.flush()
        runCatching {
            val texObj = Minecraft.getInstance().textureManager.getTexture(texture)
            if (linearFilteredTexIds.add(texObj.id)) {
                texObj.setFilter(true, false)
            }
        }
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.setShaderColor(1f, 1f, 1f, alpha.coerceIn(0.15f, 1f))

        // Top-Left, Top-Right, Bottom-Left, Bottom-Right corners
        guiGraphics.blit(texture, ix, iy, s, s, 0f, 0f, texSlice, texSlice, texSize, texSize)
        guiGraphics.blit(texture, ix + iw - s, iy, s, s, (texSize - texSlice).toFloat(), 0f, texSlice, texSlice, texSize, texSize)
        guiGraphics.blit(texture, ix, iy + ih - s, s, s, 0f, (texSize - texSlice).toFloat(), texSlice, texSlice, texSize, texSize)
        guiGraphics.blit(texture, ix + iw - s, iy + ih - s, s, s, (texSize - texSlice).toFloat(), (texSize - texSlice).toFloat(), texSlice, texSlice, texSize, texSize)

        // Top & Bottom edges
        if (midW > 0 && texMid > 0) {
            guiGraphics.blit(texture, ix + s, iy, midW, s, texSlice.toFloat(), 0f, texMid, texSlice, texSize, texSize)
            guiGraphics.blit(texture, ix + s, iy + ih - s, midW, s, texSlice.toFloat(), (texSize - texSlice).toFloat(), texMid, texSlice, texSize, texSize)
        }
        // Left & Right edges
        if (midH > 0 && texMid > 0) {
            guiGraphics.blit(texture, ix, iy + s, s, midH, 0f, texSlice.toFloat(), texSlice, texMid, texSize, texSize)
            guiGraphics.blit(texture, ix + iw - s, iy + s, s, midH, (texSize - texSlice).toFloat(), texSlice.toFloat(), texSlice, texMid, texSize, texSize)
        }

        guiGraphics.flush()
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
    }

    fun drawDropShadow(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
        spreadPx: Float = 6f,
        shadowColor: Int = UiThemeProfile.DEFAULT_SHADOW_COLOR
    ) {
        if (width <= 0f || height <= 0f || spreadPx <= 0f) return
        val baseAlpha = (shadowColor ushr 24) and 0xFF
        if (baseAlpha <= 0) return

        if (ModUiShaders.sdfRectShader != null) {
            drawSdfRect(
                guiGraphics = guiGraphics,
                x = x,
                y = y + 1.5f,
                width = width,
                height = height,
                radius = radius.coerceIn(0f, min(width, height) * 0.5f),
                cTL = shadowColor,
                cTR = shadowColor,
                cBR = shadowColor,
                cBL = shadowColor,
                borderColor = 0,
                borderWidth = 0f,
                theme = null,
                timeSeconds = 0f,
                useThemeBorderStyle = false,
                shadowSoftness = spreadPx,
                scanlineColor = 0
            )
            return
        }

        val layers = 3
        val matrix = guiGraphics.pose().last().pose()
        val consumer = guiGraphics.bufferSource().getBuffer(RenderType.gui())
        for (i in layers downTo 1) {
            val t = i.toFloat() / layers.toFloat()
            val pad = spreadPx * t
            val layerAlpha = (baseAlpha * (1.0f - t * 0.72f) / layers.toFloat()).toInt().coerceIn(1, 255)
            val color = UiThemeProfile.withAlpha(shadowColor, layerAlpha)
            fillRoundedQuad(
                consumer,
                matrix,
                x - pad,
                y - pad + 1.5f,
                width + pad * 2f,
                height + pad * 2f,
                radius + pad * 0.6f,
                color
            )
        }
    }

    fun drawCard(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        hovered: Boolean = false,
        focused: Boolean = false,
        theme: UiThemeProfile,
        accentOverride: Int? = null,
        pulsePhase: Float = 0.8f,
        motionKey: String? = null
    ) {
        val hoverT = if (motionKey != null) {
            animateHover("card:$motionKey", hovered, speed = 15f, initialValue = if (hovered) 1f else 0f)
        } else {
            if (hovered) 1f else 0f
        }
        val baseBg = theme.effectiveColor(theme.cardBackground)
        val hoverBg = theme.effectiveColor(theme.cardHoverBackground)
        val bg = UiThemeProfile.lerpColor(baseBg, hoverBg, hoverT)

        val accent = accentOverride ?: theme.accentPrimary
        val subtle = theme.effectiveColor(theme.subtleBorder)
        val hoverBorder = UiThemeProfile.withOpacity(accent, 0.72f)
        val border = when {
            focused -> UiThemeProfile.withAlpha(accent, (185 + (70 * pulsePhase.coerceIn(0f, 1f))).toInt().coerceIn(0, 255))
            else -> UiThemeProfile.lerpColor(subtle, hoverBorder, hoverT)
        }

        drawThemedBox(
            guiGraphics = guiGraphics,
            x = x,
            y = y,
            width = width,
            height = height,
            radius = UiThemeProfile.RADIUS_CARD_PX,
            fillColor = bg,
            borderColor = border,
            theme = theme,
            timeSeconds = currentTimeSeconds(),
            drawCustomFrame = false,
            usePanelCssFill = true
        )
    }

    fun iconTexture(icon: VectorIcon): ResourceLocation? = iconTextures[icon]

    fun drawVectorIcon(
        guiGraphics: GuiGraphics,
        icon: VectorIcon,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        strokeWidth: Float = 1.25f
    ) {
        if (size <= 1f || ((color ushr 24) and 0xFF) == 0) return
        val texLoc = iconTextures[icon] ?: return
        val mc = runCatching { Minecraft.getInstance() }.getOrNull() ?: return

        guiGraphics.flush()
        val texObj = mc.textureManager.getTexture(texLoc)
        if (linearFilteredTexIds.add(texObj.id)) {
            texObj.setFilter(true, false)
        }

        val a = ((color ushr 24) and 0xFF) / 255f
        val r = ((color ushr 16) and 0xFF) / 255f
        val g = ((color ushr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f

        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.setShaderTexture(0, texLoc)
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR)
        RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR)
        RenderSystem.setShaderColor(r, g, b, a)
        RenderSystem.setShader(GameRenderer::getPositionTexShader)

        val mat = guiGraphics.pose().last().pose()
        val builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX)
        builder.addVertex(mat, x, y, 0f).setUv(0f, 0f)
        builder.addVertex(mat, x, y + size, 0f).setUv(0f, 1f)
        builder.addVertex(mat, x + size, y + size, 0f).setUv(1f, 1f)
        builder.addVertex(mat, x + size, y, 0f).setUv(1f, 0f)
        BufferUploader.drawWithShader(builder.buildOrThrow())

        RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
    }

    fun drawCardHeader(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        icon: VectorIcon,
        iconAccent: Int,
        title: String,
        subtitle: String? = null,
        theme: UiThemeProfile
    ): Float {
        val boxSize = 18f
        drawRoundedRect(
            guiGraphics,
            x,
            y,
            boxSize,
            boxSize,
            UiThemeProfile.RADIUS_BADGE_PX,
            UiThemeProfile.withOpacity(iconAccent, 0.22f),
            UiThemeProfile.withOpacity(iconAccent, 0.68f),
            1f
        )
        drawVectorIcon(guiGraphics, icon, x + 3f, y + 3f, 12f, iconAccent, 1.2f)

        val tx = x + boxSize + 7f
        val maxTextW = (width - boxSize - 10f).coerceAtLeast(24f)
        val formattedTitle = if (theme.fontUppercaseHeaders) title.uppercase() else title
        val safeTitle = truncateText(font, formattedTitle, maxTextW, theme)
        drawScaledText(guiGraphics, font, safeTitle, tx, y + 1f, theme.textPrimary, theme)
        if (!subtitle.isNullOrBlank()) {
            val safeSub = truncateText(font, subtitle, maxTextW, theme)
            drawText(guiGraphics, font, safeSub, tx, y + 11f, theme.textSecondary, theme)
            return 22f
        }
        return 19f
    }

    fun drawCardHeader(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        icon: String,
        iconAccent: Int,
        title: String,
        subtitle: String? = null,
        theme: UiThemeProfile
    ): Float {
        val boxSize = 18f
        drawRoundedRect(
            guiGraphics,
            x,
            y,
            boxSize,
            boxSize,
            UiThemeProfile.RADIUS_BADGE_PX,
            UiThemeProfile.withOpacity(iconAccent, 0.22f),
            UiThemeProfile.withOpacity(iconAccent, 0.68f),
            1f
        )
        val iw = measureWidth(font, icon, theme)
        drawText(guiGraphics, font, icon, x + (boxSize - iw) * 0.5f, y + 5f, iconAccent, theme)

        val tx = x + boxSize + 7f
        val maxTextW = (width - boxSize - 10f).coerceAtLeast(24f)
        val formattedTitle = if (theme.fontUppercaseHeaders) title.uppercase() else title
        val safeTitle = truncateText(font, formattedTitle, maxTextW, theme)
        drawScaledText(guiGraphics, font, safeTitle, tx, y + 1f, theme.textPrimary, theme)
        if (!subtitle.isNullOrBlank()) {
            val safeSub = truncateText(font, subtitle, maxTextW, theme)
            drawText(guiGraphics, font, safeSub, tx, y + 11f, theme.textSecondary, theme)
            return 22f
        }
        return 19f
    }

    fun drawScaledText(
        guiGraphics: GuiGraphics,
        font: Font,
        text: String,
        x: Float,
        y: Float,
        color: Int,
        theme: UiThemeProfile
    ) {
        val scale = theme.fontScale.coerceIn(0.75f, 1.35f)
        if (abs(scale - 1.0f) < 0.02f) {
            drawText(guiGraphics, font, text, x, y, color, theme)
            return
        }
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(x, y, 0f)
        guiGraphics.pose().scale(scale, scale, 1f)
        drawText(guiGraphics, font, text, 0f, 0f, color, theme)
        guiGraphics.pose().popPose()
    }

    fun drawDivider(guiGraphics: GuiGraphics, x: Float, y: Float, width: Float, theme: UiThemeProfile) {
        if (width <= 2f) return
        val consumer = guiGraphics.bufferSource().getBuffer(RenderType.gui())
        val mat = guiGraphics.pose().last().pose()
        val col = theme.effectiveColor(UiThemeProfile.DEFAULT_DIVIDER)
        emitQuad(consumer, mat, x, y, x + width, y + 1f, col, col, col, col)
    }

    fun drawFadeDivider(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        theme: UiThemeProfile,
        highlightCenter: Boolean = false
    ) {
        if (width <= 6f) return
        val consumer = guiGraphics.bufferSource().getBuffer(RenderType.gui())
        val mat = guiGraphics.pose().last().pose()
        val base = theme.effectiveColor(UiThemeProfile.DEFAULT_DIVIDER)
        val peak = if (highlightCenter) {
            UiThemeProfile.lerpColor(base, UiThemeProfile.withOpacity(theme.accentPrimary, 0.50f), 0.55f)
        } else {
            base
        }
        val transparent = UiThemeProfile.withAlpha(peak, 0)
        val transparentEnd = UiThemeProfile.withAlpha(base, 0)
        val fadeInEnd = x + width * 0.16f
        val fadeOutStart = x + width * 0.72f
        emitQuad(consumer, mat, x, y, fadeInEnd, y + 1f, transparent, transparent, peak, peak)
        emitQuad(consumer, mat, fadeInEnd, y, fadeOutStart, y + 1f, peak, peak, base, base)
        emitQuad(consumer, mat, fadeOutStart, y, x + width, y + 1f, base, base, transparentEnd, transparentEnd)
    }

    fun drawScrollbar(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        trackHeight: Float,
        contentHeight: Float,
        viewportHeight: Float,
        scrollOffset: Float,
        theme: UiThemeProfile
    ) {
        if (contentHeight <= viewportHeight || trackHeight <= 4f) return
        val thumbRatio = (viewportHeight / contentHeight).coerceIn(0.08f, 1.0f)
        val thumbHeight = (trackHeight * thumbRatio).coerceAtLeast(16f)
        val maxScroll = (contentHeight - viewportHeight).coerceAtLeast(1f)
        val scrollProgress = (scrollOffset / maxScroll).coerceIn(0f, 1f)
        val thumbY = y + (trackHeight - thumbHeight) * scrollProgress
        drawRoundedRect(
            guiGraphics,
            x,
            thumbY,
            3.5f,
            thumbHeight,
            1.75f,
            theme.effectiveColor(theme.scrollbarColor)
        )
    }

    fun drawPillToggle(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        label: String,
        enabled: Boolean,
        hovered: Boolean,
        theme: UiThemeProfile,
        locked: Boolean = false,
        motionKey: String? = null
    ) {
        val baseKey = motionKey ?: "pill:${round(x).toInt()}:$label"
        val hoverT = animateHover("$baseKey:hov", hovered && !locked, speed = 16f, initialValue = 0f)
        val activeTarget = if (enabled && !locked) 1f else 0f
        val activeT = animateValue("$baseKey:on", activeTarget, speed = 18f, initialValue = activeTarget)

        val baseBg = theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BG)
        val hoverBg = theme.effectiveColor(theme.cardHoverBackground)
        val bg = if (locked) {
            theme.effectiveColor(UiThemeProfile.withOpacity(UiThemeProfile.DEFAULT_PILL_BG, 0.65f))
        } else {
            UiThemeProfile.lerpColor(baseBg, hoverBg, hoverT)
        }

        val restOffBorder = theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BORDER)
        val hoverOffBorder = theme.focusBorderColor(0.8f)
        val offBorder = UiThemeProfile.lerpColor(restOffBorder, hoverOffBorder, hoverT)
        val onBorder = UiThemeProfile.lerpColor(
            UiThemeProfile.withOpacity(theme.semanticSuccess, 0.78f),
            theme.semanticSuccess,
            hoverT
        )
        val border = if (locked) {
            theme.effectiveColor(theme.subtleBorder)
        } else {
            UiThemeProfile.lerpColor(offBorder, onBorder, activeT)
        }

        drawRoundedRect(guiGraphics, x, y, width, height, UiThemeProfile.RADIUS_BUTTON_PX, bg, border, 1f)

        val stateLabel = if (locked) "LOCK" else if (enabled) "ON" else "OFF"
        val pillW = (measureWidth(font, stateLabel, theme) + 20f).coerceAtLeast(38f).coerceAtMost((width * 0.45f).coerceAtLeast(32f))
        val pillH = (height - 6f).coerceIn(11f, 16f)
        val pillX = x + width - pillW - 5f
        val pillY = y + (height - pillH) * 0.5f

        val maxLabelW = (width - pillW - 15f).coerceAtLeast(16f)
        val safeLabel = truncateText(font, label, maxLabelW, theme)
        val textColor = if (locked) theme.textMuted else theme.textPrimary
        drawText(guiGraphics, font, safeLabel, x + 7f, y + (height - font.lineHeight) * 0.5f + 0.5f, textColor, theme)

        val pillAccent = if (locked) {
            theme.textMuted
        } else {
            UiThemeProfile.lerpColor(theme.textMuted, theme.semanticSuccess, activeT)
        }
        val pillFill = if (locked) {
            theme.effectiveColor(theme.cardBackground)
        } else {
            UiThemeProfile.lerpColor(
                theme.effectiveColor(theme.cardBackground),
                UiThemeProfile.withOpacity(theme.semanticSuccess, 0.28f),
                activeT
            )
        }
        drawRoundedRect(guiGraphics, pillX, pillY, pillW, pillH, pillH * 0.5f, pillFill, pillAccent, 1f)

        val knobSize = pillH - 4f
        val knobX = UiMath.lerp(pillX + 2f, pillX + pillW - knobSize - 2f, activeT)
        val knobY = pillY + 2f
        val knobCol = if (locked) {
            theme.textSecondary
        } else {
            UiThemeProfile.lerpColor(theme.textSecondary, theme.textPrimary, activeT)
        }
        drawRoundedRect(guiGraphics, knobX, knobY, knobSize, knobSize, knobSize * 0.5f, knobCol)

        val stateColor = if (locked) {
            theme.textSecondary
        } else {
            UiThemeProfile.lerpColor(theme.textSecondary, theme.semanticSuccess, activeT)
        }
        val textX = if (enabled && !locked) pillX + 5f else pillX + knobSize + 4f
        drawText(guiGraphics, font, stateLabel, textX, pillY + (pillH - font.lineHeight) * 0.5f + 0.5f, stateColor, theme)
    }

    fun drawBadge(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        text: String,
        accentColor: Int,
        active: Boolean,
        hovered: Boolean,
        theme: UiThemeProfile,
        disabled: Boolean = false,
        fixedWidth: Float? = null,
        motionKey: String? = null
    ): Float {
        val padX = 7f
        val w = fixedWidth ?: (measureWidth(font, text, theme) + padX * 2f)
        val h = 16f

        val baseKey = motionKey ?: "badge:${round(x).toInt()}:$text"
        val hoverT = animateHover("$baseKey:hov", hovered && !disabled, speed = 16f, initialValue = 0f)
        val activeT = animateValue("$baseKey:act", if (active && !disabled) 1f else 0f, speed = 16f, initialValue = if (active && !disabled) 1f else 0f)

        val restFill = UiThemeProfile.lerpColor(
            theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BG),
            theme.effectiveColor(theme.cardHoverBackground),
            hoverT
        )
        val fill = if (disabled) {
            UiThemeProfile.withOpacity(theme.cardBackground, 0.55f)
        } else {
            UiThemeProfile.lerpColor(restFill, UiThemeProfile.withOpacity(accentColor, 0.28f), activeT)
        }

        val restBorder = theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BORDER)
        val border = if (disabled) {
            theme.effectiveColor(theme.subtleBorder)
        } else {
            UiThemeProfile.lerpColor(restBorder, accentColor, max(activeT, hoverT))
        }

        drawRoundedRect(guiGraphics, x, y, w, h, UiThemeProfile.RADIUS_BADGE_PX, fill, border, 1f)
        val txtColor = if (disabled) {
            theme.textMuted
        } else {
            val baseTxt = UiThemeProfile.lerpColor(theme.textSecondary, theme.textPrimary, hoverT)
            UiThemeProfile.lerpColor(baseTxt, accentColor, activeT)
        }
        val safe = truncateText(font, text, (w - 8f).coerceAtLeast(10f), theme)
        val tw = measureWidth(font, safe, theme)
        val tx = x + (w - tw) * 0.5f
        drawText(guiGraphics, font, safe, tx, y + 4f, txtColor, theme)
        return w
    }

    fun drawTagPill(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        text: String,
        color: Int,
        theme: UiThemeProfile
    ): Float {
        val padX = 6f
        val w = measureWidth(font, text, theme) + padX * 2f
        val h = 14f
        drawRoundedRect(
            guiGraphics,
            x,
            y,
            w,
            h,
            UiThemeProfile.RADIUS_BADGE_PX,
            UiThemeProfile.withOpacity(color, 0.22f),
            UiThemeProfile.withOpacity(color, 0.55f),
            1f
        )
        drawText(guiGraphics, font, text, x + padX, y + 3f, color, theme)
        return w
    }

    fun drawKeycap(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        keyText: String,
        theme: UiThemeProfile,
        focused: Boolean = false
    ): Float {
        val padX = 5f
        val w = measureWidth(font, keyText, theme) + padX * 2f
        val h = 14f
        val border = if (focused) theme.accentPrimary else 0x55FFFFFF
        drawRoundedRect(
            guiGraphics,
            x,
            y,
            w,
            h,
            UiThemeProfile.RADIUS_BADGE_PX,
            theme.effectiveColor(UiThemeProfile.DEFAULT_KEYCAP_BG),
            border,
            1f
        )
        val consumer = guiGraphics.bufferSource().getBuffer(RenderType.gui())
        val mat = guiGraphics.pose().last().pose()
        emitQuad(consumer, mat, x + 2f, y + 1f, x + w - 2f, y + 2f, 0x44FFFFFF, 0x44FFFFFF, 0x44FFFFFF, 0x44FFFFFF)
        drawText(guiGraphics, font, keyText, x + padX, y + 3f, theme.textPrimary, theme)
        return w
    }

    fun drawAmbientParticles(
        guiGraphics: GuiGraphics,
        width: Int,
        height: Int,
        timeSeconds: Float,
        theme: UiThemeProfile
    ) {
        if (!theme.enableAmbientParticles || width <= 0 || height <= 0) return
        val count = 16
        for (i in 0 until count) {
            val seed = i * 1.371f
            val xNorm = ((i + 0.5f) / count.toFloat()) + 0.03f * sin(timeSeconds * 0.45f + seed)
            val ySpeed = 0.018f + (i % 4) * 0.006f
            val yNorm = 1.0f - ((timeSeconds * ySpeed + i * 0.19f) % 1.0f)
            val px = (xNorm.coerceIn(0.02f, 0.98f) * width)
            val py = (yNorm * height)
            val size = if (i % 3 == 0) 2.5f else 1.8f
            val baseCol = if (i % 2 == 0) theme.accentPrimary else theme.accentSecondary
            val alpha = (0.14f + 0.10f * sin(timeSeconds * 1.3f + seed)).coerceIn(0.05f, 0.25f)
            drawRoundedRect(
                guiGraphics,
                px,
                py,
                size,
                size,
                size * 0.5f,
                UiThemeProfile.withOpacity(baseCol, alpha)
            )
        }
    }

    fun truncateText(font: Font, text: String, maxWidth: Float, theme: UiThemeProfile? = null): String {
        val limit = maxWidth.toInt()
        if (limit <= 4) return ""
        if (measureWidth(font, text, theme) <= limit) return text
        val ellipsis = "..."
        val ellipsisW = measureWidth(font, ellipsis, theme)
        val avail = (limit - ellipsisW).coerceAtLeast(1)
        if (theme == null || theme.fontId == "minecraft:default") {
            return font.plainSubstrByWidth(text, avail) + ellipsis
        }
        val style = fontStyle(theme)
        var lo = 0
        var hi = text.length
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (font.width(Component.literal(text.substring(0, mid)).withStyle(style)) <= avail) {
                lo = mid
            } else {
                hi = mid - 1
            }
        }
        return text.substring(0, lo) + ellipsis
    }

    fun pulseFactor(timeSeconds: Float): Float =
        0.5f + 0.5f * sin(timeSeconds * 3.0f)

    inline fun withScissor(guiGraphics: GuiGraphics, x: Int, y: Int, width: Int, height: Int, block: () -> Unit) {
        if (width <= 0 || height <= 0) return
        val s = activeUiScale
        val sx1 = kotlin.math.floor(x * s).toInt()
        val sy1 = kotlin.math.floor(y * s).toInt()
        val sx2 = kotlin.math.ceil((x + width) * s).toInt()
        val sy2 = kotlin.math.ceil((y + height) * s).toInt()
        if (sx2 <= sx1 || sy2 <= sy1) return
        guiGraphics.enableScissor(sx1, sy1, sx2, sy2)
        try {
            block()
        } finally {
            guiGraphics.disableScissor()
        }
    }

    private fun drawSdfRect(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        radius: Float,
        cTL: Int,
        cTR: Int,
        cBR: Int,
        cBL: Int,
        borderColor: Int,
        borderWidth: Float,
        theme: UiThemeProfile?,
        timeSeconds: Float,
        useThemeBorderStyle: Boolean,
        shadowSoftness: Float,
        scanlineColor: Int
    ) {
        val hasFill = ((cTL ushr 24) and 0xFF) > 0 ||
            ((cTR ushr 24) and 0xFF) > 0 ||
            ((cBR ushr 24) and 0xFF) > 0 ||
            ((cBL ushr 24) and 0xFF) > 0
        val hasBorder = borderWidth > 0.001f && ((borderColor ushr 24) and 0xFF) > 0
        if (!hasFill && !hasBorder) return

        val shader = ModUiShaders.sdfRectShader
        if (shader == null) {
            // Safe headless / fallback path when shaders have not loaded yet
            val matrix = guiGraphics.pose().last().pose()
            val consumer = guiGraphics.bufferSource().getBuffer(RenderType.gui())
            if (hasFill) {
                fillRoundedQuad(consumer, matrix, x, y, width, height, radius, cTL, cTR, cBR, cBL)
            }
            if (hasBorder) {
                strokeRoundedQuad(
                    consumer, matrix, x, y, width, height, radius,
                    borderWidth, borderColor, theme, timeSeconds, useThemeBorderStyle
                )
            }
            return
        }

        val pad = if (shadowSoftness > 0.001f) {
            shadowSoftness + 1.5f
        } else {
            2.0f / activeUiScale.coerceIn(0.4f, 1.5f)
        }
        val halfW = width * 0.5f
        val halfH = height * 0.5f
        val x1 = x - pad
        val y1 = y - pad
        val x2 = x + width + pad
        val y2 = y + height + pad
        val uMin = -halfW - pad
        val vMin = -halfH - pad
        val uMax = halfW + pad
        val vMax = halfH + pad

        guiGraphics.flush()
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
        RenderSystem.setShader { shader }

        shader.safeGetUniform("RectSize").set(width, height)
        shader.safeGetUniform("GeomParams").set(
            radius,
            if (hasBorder) borderWidth else 0f,
            shadowSoftness,
            timeSeconds
        )
        setUniformColor(shader, "BorderColor", if (hasBorder) borderColor else 0)
        val accent = theme?.accentPrimary ?: UiThemeProfile.DEFAULT_ACCENT_PRIMARY
        val secondary = theme?.borderSecondaryColor ?: accent
        setUniformColor(shader, "BorderAccent", accent)
        setUniformColor(shader, "BorderSecondary", secondary)

        val modeOrdinal = if (useThemeBorderStyle && theme != null) theme.borderStyle.ordinal.toFloat() else -1.0f
        val animSpeed = theme?.borderAnimationSpeed ?: 1.0f
        val minFade = theme?.borderFadeAlpha ?: 0.22f
        shader.safeGetUniform("BorderMode").set(modeOrdinal, animSpeed, minFade, 0f)
        setUniformColor(shader, "ScanlineColor", scanlineColor)

        val matrix = guiGraphics.pose().last().pose()
        val builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR)
        addSdfVertex(builder, matrix, x1, y1, uMin, vMin, cTL)
        addSdfVertex(builder, matrix, x1, y2, uMin, vMax, cBL)
        addSdfVertex(builder, matrix, x2, y2, uMax, vMax, cBR)
        addSdfVertex(builder, matrix, x2, y1, uMax, vMin, cTR)
        BufferUploader.drawWithShader(builder.buildOrThrow())

        RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
    }

    private fun setUniformColor(shader: ShaderInstance, name: String, argb: Int) {
        val a = ((argb ushr 24) and 0xFF) / 255f
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        shader.safeGetUniform(name).set(r, g, b, a)
    }

    private fun addSdfVertex(
        consumer: VertexConsumer,
        matrix: Matrix4f,
        x: Float,
        y: Float,
        u: Float,
        v: Float,
        argb: Int
    ) {
        val a = (argb ushr 24) and 0xFF
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        consumer.addVertex(matrix, x, y, 0f).setUv(u, v).setColor(r, g, b, a)
    }

    private fun fillRoundedQuad(
        consumer: VertexConsumer,
        matrix: Matrix4f,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        r: Float,
        argb: Int
    ) {
        fillRoundedQuad(consumer, matrix, x, y, w, h, r, argb, argb, argb, argb)
    }

    private fun fillRoundedQuad(
        consumer: VertexConsumer,
        matrix: Matrix4f,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        r: Float,
        cTL: Int,
        cTR: Int,
        cBR: Int,
        cBL: Int
    ) {
        if (r <= 0.15f) {
            emitQuad(consumer, matrix, x, y, x + w, y + h, cTL, cBL, cBR, cTR)
            return
        }

        fun sample(px: Float, py: Float): Int {
            if (cTL == cTR && cTR == cBR && cBR == cBL) return cTL
            val u = ((px - x) / w.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val v = ((py - y) / h.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val top = UiThemeProfile.lerpColor(cTL, cTR, u)
            val bot = UiThemeProfile.lerpColor(cBL, cBR, u)
            return UiThemeProfile.lerpColor(top, bot, v)
        }

        val xLeft = x + r
        val xRight = x + w - r
        val yTop = y + r
        val yBottom = y + h - r

        if (xRight > xLeft) {
            emitQuad(
                consumer, matrix, xLeft, y, xRight, y + h,
                sample(xLeft, y), sample(xLeft, y + h), sample(xRight, y + h), sample(xRight, y)
            )
        }
        if (yBottom > yTop) {
            emitQuad(
                consumer, matrix, x, yTop, xLeft, yBottom,
                sample(x, yTop), sample(x, yBottom), sample(xLeft, yBottom), sample(xLeft, yTop)
            )
            emitQuad(
                consumer, matrix, xRight, yTop, x + w, yBottom,
                sample(xRight, yTop), sample(xRight, yBottom), sample(x + w, yBottom), sample(x + w, yTop)
            )
        }

        emitCornerFan(consumer, matrix, xLeft, yTop, r, PI, PI * 1.5, ::sample)
        emitCornerFan(consumer, matrix, xRight, yTop, r, PI * 1.5, PI * 2.0, ::sample)
        emitCornerFan(consumer, matrix, xRight, yBottom, r, 0.0, PI * 0.5, ::sample)
        emitCornerFan(consumer, matrix, xLeft, yBottom, r, PI * 0.5, PI, ::sample)
    }

    private inline fun emitCornerFan(
        consumer: VertexConsumer,
        matrix: Matrix4f,
        cx: Float,
        cy: Float,
        r: Float,
        startAngle: Double,
        endAngle: Double,
        sample: (Float, Float) -> Int
    ) {
        val centerCol = sample(cx, cy)
        val ca = (centerCol ushr 24) and 0xFF
        val cr = (centerCol ushr 16) and 0xFF
        val cg = (centerCol ushr 8) and 0xFF
        val cb = centerCol and 0xFF

        for (i in 0 until CORNER_SEGMENTS) {
            val t1 = i.toDouble() / CORNER_SEGMENTS.toDouble()
            val t2 = (i + 1).toDouble() / CORNER_SEGMENTS.toDouble()
            val a1 = startAngle + (endAngle - startAngle) * t1
            val a2 = startAngle + (endAngle - startAngle) * t2
            val x1 = cx + (cos(a1) * r).toFloat()
            val y1 = cy + (sin(a1) * r).toFloat()
            val x2 = cx + (cos(a2) * r).toFloat()
            val y2 = cy + (sin(a2) * r).toFloat()

            val col1 = sample(x1, y1)
            val col2 = sample(x2, y2)

            consumer.addVertex(matrix, cx, cy, 0f).setColor(cr, cg, cb, ca)
            consumer.addVertex(matrix, x2, y2, 0f).setColor((col2 ushr 16) and 0xFF, (col2 ushr 8) and 0xFF, col2 and 0xFF, (col2 ushr 24) and 0xFF)
            consumer.addVertex(matrix, x1, y1, 0f).setColor((col1 ushr 16) and 0xFF, (col1 ushr 8) and 0xFF, col1 and 0xFF, (col1 ushr 24) and 0xFF)
            consumer.addVertex(matrix, cx, cy, 0f).setColor(cr, cg, cb, ca)
        }
    }

    private fun strokeRoundedQuad(
        consumer: VertexConsumer,
        matrix: Matrix4f,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        r: Float,
        strokeWidth: Float,
        baseBorderColor: Int,
        theme: UiThemeProfile?,
        timeSeconds: Float,
        useThemeStyle: Boolean
    ) {
        val minPhysicalStroke = 1.0f / activeUiScale.coerceIn(0.4f, 1.5f)
        if (strokeWidth <= 0.05f) return
        val sw = max(strokeWidth, minPhysicalStroke).coerceAtMost(min(w, h) * 0.45f)
        val subpixelAlphaScale = if (strokeWidth < minPhysicalStroke) {
            (strokeWidth / minPhysicalStroke).coerceIn(0.12f, 1.0f)
        } else {
            1.0f
        }

        val (outer, inner) = buildStrokeRing(x, y, w, h, r, sw)
        val invH = 1.0f / h.coerceAtLeast(1f)

        val count = outer.size
        for (i in 0 until count) {
            val next = (i + 1) % count
            val o1 = outer[i]
            val o2 = outer[next]
            val i1 = inner[i]
            val i2 = inner[next]

            val t1 = i.toFloat() / count.toFloat()
            val t2 = next.toFloat() / count.toFloat()
            val yNorm1 = ((o1.second - y) * invH).coerceIn(0f, 1f)
            val yNorm2 = ((o2.second - y) * invH).coerceIn(0f, 1f)

            val rawCol1 = if (theme != null && useThemeStyle) {
                theme.themedBorderColorAt(baseBorderColor, t1, yNorm1, timeSeconds, true)
            } else {
                baseBorderColor
            }
            val rawCol2 = if (theme != null && useThemeStyle) {
                theme.themedBorderColorAt(baseBorderColor, t2, yNorm2, timeSeconds, true)
            } else {
                baseBorderColor
            }
            val col1 = if (subpixelAlphaScale < 0.999f) UiThemeProfile.withOpacity(rawCol1, subpixelAlphaScale) else rawCol1
            val col2 = if (subpixelAlphaScale < 0.999f) UiThemeProfile.withOpacity(rawCol2, subpixelAlphaScale) else rawCol2

            addVertex(consumer, matrix, o1.first, o1.second, col1)
            addVertex(consumer, matrix, i1.first, i1.second, col1)
            addVertex(consumer, matrix, i2.first, i2.second, col2)
            addVertex(consumer, matrix, o2.first, o2.second, col2)
        }
    }

    private fun buildStrokeRing(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        r: Float,
        sw: Float
    ): Pair<List<Pair<Float, Float>>, List<Pair<Float, Float>>> {
        if (r <= 0.1f) {
            val outer = listOf(
                x to y,
                (x + w) to y,
                (x + w) to (y + h),
                x to (y + h)
            )
            val inner = listOf(
                (x + sw) to (y + sw),
                (x + w - sw) to (y + sw),
                (x + w - sw) to (y + h - sw),
                (x + sw) to (y + h - sw)
            )
            return outer to inner
        }

        val capacity = (CORNER_SEGMENTS + 1) * 4
        val outer = ArrayList<Pair<Float, Float>>(capacity)
        val inner = ArrayList<Pair<Float, Float>>(capacity)
        val innerR = (r - sw).coerceAtLeast(0f)

        data class CornerSpec(
            val ocx: Float,
            val ocy: Float,
            val icx: Float,
            val icy: Float,
            val aStart: Double,
            val aEnd: Double
        )

        val corners = listOf(
            CornerSpec(x + r, y + r, x + sw + innerR, y + sw + innerR, PI, PI * 1.5),
            CornerSpec(x + w - r, y + r, x + w - sw - innerR, y + sw + innerR, PI * 1.5, PI * 2.0),
            CornerSpec(x + w - r, y + h - r, x + w - sw - innerR, y + h - sw - innerR, 0.0, PI * 0.5),
            CornerSpec(x + r, y + h - r, x + sw + innerR, y + h - sw - innerR, PI * 0.5, PI)
        )

        for (c in corners) {
            for (i in 0..CORNER_SEGMENTS) {
                val t = i.toDouble() / CORNER_SEGMENTS.toDouble()
                val angle = c.aStart + (c.aEnd - c.aStart) * t
                val ux = cos(angle).toFloat()
                val uy = sin(angle).toFloat()
                outer.add((c.ocx + ux * r) to (c.ocy + uy * r))

                if (r >= sw) {
                    val diagComp = 1.0f - 0.18f * abs(sin(2.0 * angle)).toFloat()
                    val radIn = (r - sw * diagComp).coerceAtLeast(0f)
                    inner.add((c.ocx + ux * radIn) to (c.ocy + uy * radIn))
                } else {
                    inner.add(c.icx to c.icy)
                }
            }
        }
        return outer to inner
    }

    private fun emitQuad(
        consumer: VertexConsumer,
        matrix: Matrix4f,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        cTopLeft: Int,
        cBottomLeft: Int,
        cBottomRight: Int,
        cTopRight: Int
    ) {
        addVertex(consumer, matrix, x1, y1, cTopLeft)
        addVertex(consumer, matrix, x1, y2, cBottomLeft)
        addVertex(consumer, matrix, x2, y2, cBottomRight)
        addVertex(consumer, matrix, x2, y1, cTopRight)
    }

    private fun addVertex(consumer: VertexConsumer, matrix: Matrix4f, x: Float, y: Float, argb: Int) {
        val a = (argb ushr 24) and 0xFF
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        consumer.addVertex(matrix, x, y, 0f).setColor(r, g, b, a)
    }
}
