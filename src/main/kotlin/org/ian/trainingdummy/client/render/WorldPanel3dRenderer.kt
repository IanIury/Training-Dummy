package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.texture.OverlayTexture
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemDisplayContext
import org.ian.trainingdummy.client.state.ThemePackManager
import org.ian.trainingdummy.client.ui.hud.PanelComparisonModel
import org.ian.trainingdummy.client.ui.hud.PanelRenderModel
import org.ian.trainingdummy.client.ui.hud.SideResultsHudOverlay
import org.ian.trainingdummy.core.config.SidePanelVisualStyle
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.joml.Matrix4f
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Shared 3D geometry renderer matching ModernUiRenderer 2D rounded-glass visuals 1:1
 * for WorldResultsPanelRenderer and DisplayBlockRenderer.
 */
object WorldPanel3dRenderer {

    private const val CORNER_SEGMENTS = 12

    /**
     * Renders a full [PanelRenderModel] (header, standard rows, optional DPS progress bar,
     * and Comparison Winner vs Loser 2-column card) inside an already-scaled 3D panel PoseStack.
     */
    fun renderPanelContent3d(
        poseStack: PoseStack,
        bufferSource: MultiBufferSource.BufferSource,
        font: Font,
        model: PanelRenderModel,
        theme: UiThemeProfile,
        timeSeconds: Float,
        showHeader: Boolean = true,
        drawBottomEmitterBar: Boolean = false
    ) {
        val padX = 9f
        val radius = if (model.visualStyle == SidePanelVisualStyle.COMPACT_MINIMAL) {
            UiThemeProfile.RADIUS_BUTTON_PX
        } else {
            UiThemeProfile.RADIUS_CARD_PX
        }
        val useStyledGlass = model.visualStyle == SidePanelVisualStyle.MODERN_GLASS

        drawWorldPanelBox(
            bufferSource = bufferSource,
            matrix = poseStack.last().pose(),
            w = model.width,
            h = model.height,
            radius = radius,
            fillColor = model.backgroundColor,
            borderColor = model.borderColor,
            theme = theme,
            timeSeconds = timeSeconds,
            drawDropShadow = useStyledGlass,
            drawCustomFrame = useStyledGlass,
            useThemeBorderStyle = useStyledGlass
        ) { consumer, mat ->
            if (drawBottomEmitterBar) {
                val emitterCol = UiThemeProfile.withAlpha(theme.accentPrimary, 165)
                emitColoredQuad(
                    consumer, mat,
                    10f, model.height - 2.4f, model.width - 10f, model.height - 0.9f, 0.005f,
                    emitterCol, emitterCol, emitterCol, emitterCol
                )
            }
            if (showHeader) {
                val divCol = theme.effectiveColor(UiThemeProfile.DEFAULT_DIVIDER)
                emitColoredQuad(consumer, mat, padX, 19f, model.width - padX, 19.8f, 0.005f, divCol, divCol, divCol, divCol)
            }
        }

        poseStack.pushPose()
        poseStack.translate(0f, 0f, 0.08f)
        val textMat = poseStack.last().pose()
        val fontShadow = ModernUiRenderer.effectiveFontShadow(theme)

        if (showHeader) {
            val mimicReserve = if (model.mimicBadge != null) {
                ModernUiRenderer.measureWidth(font, model.mimicBadge, theme).coerceAtMost(72) + 12f
            } else {
                0f
            }
            val safeHeader = ModernUiRenderer.truncateText(
                font,
                model.title,
                (model.width - padX * 2f - mimicReserve).coerceAtLeast(30f),
                theme
            )
            font.drawInBatch(
                ModernUiRenderer.styledComponent(safeHeader, theme),
                padX,
                7f,
                model.accentColor,
                fontShadow,
                textMat,
                bufferSource,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
            )
            if (model.mimicBadge != null) {
                val availMimic = (model.width - padX * 2f - ModernUiRenderer.measureWidth(font, safeHeader, theme) - 8f).coerceAtLeast(16f)
                val tag = ModernUiRenderer.truncateText(font, model.mimicBadge, availMimic, theme)
                if (tag.isNotBlank()) {
                    val mw = ModernUiRenderer.measureWidth(font, tag, theme)
                    font.drawInBatch(
                        ModernUiRenderer.styledComponent(tag, theme),
                        model.width - mw - padX,
                        7f,
                        theme.accentSecondary,
                        fontShadow,
                        textMat,
                        bufferSource,
                        Font.DisplayMode.NORMAL,
                        0,
                        LightTexture.FULL_BRIGHT
                    )
                }
            }
        }

        val comp = model.comparisonCard
        if (comp != null) {
            val startY = if (showHeader) model.headerHeight + 2f else 8f
            renderComparisonCard3d(
                poseStack = poseStack,
                bufferSource = bufferSource,
                font = font,
                x = padX,
                startY = startY,
                innerW = model.width - padX * 2f,
                comp = comp,
                theme = theme,
                fontShadow = fontShadow
            )
            poseStack.popPose()
            return
        }

        var cy = if (showHeader) model.headerHeight + 2f else 8f
        if (model.rows.isEmpty()) {
            font.drawInBatch(
                ModernUiRenderer.styledComponent("Aguardando golpe...", theme),
                padX,
                cy,
                theme.textMuted,
                fontShadow,
                textMat,
                bufferSource,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
            )
        } else {
            val badgeBoxes = mutableListOf<Triple<Float, Float, Pair<String, Int>>>()
            for (row in model.rows) {
                val badgeW = if (row.badgeText != null) ModernUiRenderer.measureWidth(font, row.badgeText, theme) + 10f else 0f
                val badgeGap = if (row.badgeText != null) 4f else 0f
                val vw = ModernUiRenderer.measureWidth(font, row.value, theme)
                val maxLblW = (model.width - padX * 2f - vw - badgeW - badgeGap - 8f).coerceAtLeast(24f)
                val safeLabel = ModernUiRenderer.truncateText(font, row.label, maxLblW, theme)
                font.drawInBatch(
                    ModernUiRenderer.styledComponent(safeLabel, theme),
                    padX,
                    cy,
                    theme.textSecondary,
                    fontShadow,
                    textMat,
                    bufferSource,
                    Font.DisplayMode.NORMAL,
                    0,
                    LightTexture.FULL_BRIGHT
                )
                val valX = model.width - padX - badgeW - badgeGap - vw
                font.drawInBatch(
                    ModernUiRenderer.styledComponent(row.value, theme),
                    valX,
                    cy,
                    row.color,
                    fontShadow,
                    textMat,
                    bufferSource,
                    Font.DisplayMode.NORMAL,
                    0,
                    LightTexture.FULL_BRIGHT
                )
                if (row.badgeText != null) {
                    val bCol = row.badgeColor ?: theme.semanticWarning
                    badgeBoxes.add(Triple(model.width - padX - badgeW, cy - 2f, row.badgeText to bCol))
                }
                cy += model.lineHeight
            }
            if (badgeBoxes.isNotEmpty()) {
                val consumer = bufferSource.getBuffer(PanelRenderTypes.WORLD_PANEL_QUAD)
                for ((bx, by, pair) in badgeBoxes) {
                    val bw = ModernUiRenderer.measureWidth(font, pair.first, theme) + 10f
                    val col = pair.second
                    fillRoundedQuad3d(consumer, textMat, bx, by, bw, 12f, 3.5f, 0.01f, UiThemeProfile.withOpacity(col, 0.24f), UiThemeProfile.withOpacity(col, 0.24f), UiThemeProfile.withOpacity(col, 0.24f), UiThemeProfile.withOpacity(col, 0.24f))
                    strokeRoundedQuad3d(consumer, textMat, bx, by, bw, 12f, 3.5f, 0.014f, 0.9f, UiThemeProfile.withOpacity(col, 0.72f), theme, timeSeconds, false)
                    font.drawInBatch(
                        ModernUiRenderer.styledComponent(pair.first, theme),
                        bx + 5f,
                        by + 2f,
                        col,
                        fontShadow,
                        textMat,
                        bufferSource,
                        Font.DisplayMode.NORMAL,
                        0,
                        LightTexture.FULL_BRIGHT
                    )
                }
            }
        }

        model.progressBar?.let { bar ->
            cy += 2f
            val innerW = model.width - padX * 2f
            val vw = ModernUiRenderer.measureWidth(font, bar.valueText, theme)
            val safeLbl = ModernUiRenderer.truncateText(font, bar.label, (innerW - vw - 8f).coerceAtLeast(24f), theme)
            font.drawInBatch(
                ModernUiRenderer.styledComponent(safeLbl, theme),
                padX,
                cy,
                theme.textMuted,
                fontShadow,
                textMat,
                bufferSource,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
            )
            font.drawInBatch(
                ModernUiRenderer.styledComponent(bar.valueText, theme),
                model.width - padX - vw,
                cy,
                theme.accentPrimary,
                fontShadow,
                textMat,
                bufferSource,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
            )

            val trackY = cy + 11f
            val trackH = 4f
            val consumer = bufferSource.getBuffer(PanelRenderTypes.WORLD_PANEL_QUAD)
            val trackBg = theme.effectiveColor(theme.subtleBorder)
            fillRoundedQuad3d(consumer, textMat, padX, trackY, innerW, trackH, 2f, 0.01f, trackBg, trackBg, trackBg, trackBg)
            val ratio = bar.progress01.coerceIn(0f, 1f)
            val fillW = (innerW * ratio).coerceAtLeast(if (ratio > 0.01f) 4f else 0f)
            if (fillW > 0f) {
                val fillCol = UiThemeProfile.lerpColor(bar.fillEndColor, bar.fillStartColor, ratio)
                fillRoundedQuad3d(consumer, textMat, padX, trackY, fillW, trackH, 2f, 0.016f, fillCol, fillCol, fillCol, fillCol)
            }
        }

        bufferSource.endBatch()
        poseStack.popPose()
    }

    private fun renderComparisonCard3d(
        poseStack: PoseStack,
        bufferSource: MultiBufferSource.BufferSource,
        font: Font,
        x: Float,
        startY: Float,
        innerW: Float,
        comp: PanelComparisonModel,
        theme: UiThemeProfile,
        fontShadow: Boolean
    ) {
        val mat = poseStack.last().pose()
        val labelColW = (innerW * 0.31f).coerceIn(62f, 80f)
        val colW = ((innerW - labelColW) * 0.5f).coerceAtLeast(52f)
        val leftColX = x + labelColW
        val rightColX = leftColX + colW

        val goldBorder = 0xFFF59E0B.toInt()
        val goldFill = 0x33F59E0B
        val mutedFill = theme.effectiveColor(theme.cardBackground)
        val mutedBorder = theme.effectiveColor(theme.subtleBorder)

        val leftFrameSize = if (comp.leftWins) 26f else 22f
        val leftFrameX = leftColX + (colW - leftFrameSize) * 0.5f
        val leftFrameY = startY + (if (comp.leftWins) 7f else 9f)

        val rightFrameSize = if (!comp.leftWins) 26f else 22f
        val rightFrameX = rightColX + (colW - rightFrameSize) * 0.5f
        val rightFrameY = startY + (if (!comp.leftWins) 7f else 9f)

        val consumer = bufferSource.getBuffer(PanelRenderTypes.WORLD_PANEL_QUAD)
        fillRoundedQuad3d(
            consumer, mat, leftFrameX, leftFrameY, leftFrameSize, leftFrameSize,
            if (comp.leftWins) 6f else 5f, 0.01f,
            if (comp.leftWins) goldFill else mutedFill, if (comp.leftWins) goldFill else mutedFill,
            if (comp.leftWins) goldFill else mutedFill, if (comp.leftWins) goldFill else mutedFill
        )
        strokeRoundedQuad3d(
            consumer, mat, leftFrameX, leftFrameY, leftFrameSize, leftFrameSize,
            if (comp.leftWins) 6f else 5f, 0.015f,
            if (comp.leftWins) 1.35f else 1.0f, if (comp.leftWins) goldBorder else mutedBorder, theme, 0f, false
        )

        fillRoundedQuad3d(
            consumer, mat, rightFrameX, rightFrameY, rightFrameSize, rightFrameSize,
            if (!comp.leftWins) 6f else 5f, 0.01f,
            if (!comp.leftWins) goldFill else mutedFill, if (!comp.leftWins) goldFill else mutedFill,
            if (!comp.leftWins) goldFill else mutedFill, if (!comp.leftWins) goldFill else mutedFill
        )
        strokeRoundedQuad3d(
            consumer, mat, rightFrameX, rightFrameY, rightFrameSize, rightFrameSize,
            if (!comp.leftWins) 6f else 5f, 0.015f,
            if (!comp.leftWins) 1.35f else 1.0f, if (!comp.leftWins) goldBorder else mutedBorder, theme, 0f, false
        )

        val divY = startY + 47f
        val divCol = theme.effectiveColor(UiThemeProfile.DEFAULT_DIVIDER)
        emitColoredQuad(consumer, mat, x, divY, x + innerW, divY + 0.8f, 0.008f, divCol, divCol, divCol, divCol)
        bufferSource.endBatch(PanelRenderTypes.WORLD_PANEL_QUAD)

        // Render 3D Item icons for Left (Hit Atual) and Right (Hit Anterior / Baseline)
        val leftStack = SideResultsHudOverlay.resolveWeaponItemStack(comp.leftHit.weapon)
        if (!leftStack.isEmpty) {
            renderItemIcon3d(
                poseStack, bufferSource, leftStack,
                leftFrameX + (if (comp.leftWins) 2f else 3f),
                leftFrameY + (if (comp.leftWins) 2f else 3f),
                if (comp.leftWins) 22f else 16f,
                if (comp.leftWins) 1.0f else 0.62f
            )
        }
        val rightStack = SideResultsHudOverlay.resolveWeaponItemStack(comp.rightHit.weapon)
        if (!rightStack.isEmpty) {
            renderItemIcon3d(
                poseStack, bufferSource, rightStack,
                rightFrameX + (if (!comp.leftWins) 2f else 3f),
                rightFrameY + (if (!comp.leftWins) 2f else 3f),
                if (!comp.leftWins) 22f else 16f,
                if (!comp.leftWins) 1.0f else 0.62f
            )
        }

        // Centered crown badge above winning column at forward Z so 3D item never occludes it
        val winFrameX = if (comp.leftWins) leftFrameX else rightFrameX
        val winFrameY = if (comp.leftWins) leftFrameY else rightFrameY
        val winFrameSize = if (comp.leftWins) leftFrameSize else rightFrameSize
        val crownBadgeW = 14f
        val crownBadgeH = 10f
        val crownBadgeX = winFrameX + (winFrameSize - crownBadgeW) * 0.5f
        val crownBadgeY = winFrameY - 7f
        val crownQuadConsumer = bufferSource.getBuffer(PanelRenderTypes.WORLD_PANEL_QUAD)
        fillRoundedQuad3d(crownQuadConsumer, mat, crownBadgeX, crownBadgeY, crownBadgeW, crownBadgeH, 3f, 0.42f, 0xFF1F1606.toInt(), 0xFF1F1606.toInt(), 0xFF1F1606.toInt(), 0xFF1F1606.toInt())
        strokeRoundedQuad3d(crownQuadConsumer, mat, crownBadgeX, crownBadgeY, crownBadgeW, crownBadgeH, 3f, 0.425f, 1.0f, goldBorder, theme, 0f, false)
        bufferSource.endBatch(PanelRenderTypes.WORLD_PANEL_QUAD)

        val crownTex = ModernUiRenderer.iconTexture(org.ian.trainingdummy.client.render.VectorIcon.BOSS)
        if (crownTex != null) {
            val crownType = PanelRenderTypes.worldPanelFrame(crownTex)
            val crownConsumer = bufferSource.getBuffer(crownType)
            val cx = crownBadgeX + 2.75f
            val cy = crownBadgeY + 1f
            val cs = 8.5f
            crownConsumer.addVertex(mat, cx, cy + cs, 0.43f).setColor(250, 204, 21, 255).setUv(0f, 1f).setLight(LightTexture.FULL_BRIGHT)
            crownConsumer.addVertex(mat, cx, cy, 0.43f).setColor(250, 204, 21, 255).setUv(0f, 0f).setLight(LightTexture.FULL_BRIGHT)
            crownConsumer.addVertex(mat, cx + cs, cy, 0.43f).setColor(250, 204, 21, 255).setUv(1f, 0f).setLight(LightTexture.FULL_BRIGHT)
            crownConsumer.addVertex(mat, cx + cs, cy + cs, 0.43f).setColor(250, 204, 21, 255).setUv(1f, 1f).setLight(LightTexture.FULL_BRIGHT)
            bufferSource.endBatch(crownType)
        }

        val leftName = ModernUiRenderer.truncateText(font, comp.leftHit.weapon.displayName, colW - 2f, theme)
        val leftNameW = ModernUiRenderer.measureWidth(font, leftName, theme)
        val leftNameCol = if (comp.leftWins) 0xFFFACC15.toInt() else theme.textMuted
        font.drawInBatch(
            ModernUiRenderer.styledComponent(leftName, theme),
            leftColX + (colW - leftNameW) * 0.5f,
            startY + 36f,
            leftNameCol,
            fontShadow,
            mat,
            bufferSource,
            Font.DisplayMode.NORMAL,
            0,
            LightTexture.FULL_BRIGHT
        )

        val vsW = ModernUiRenderer.measureWidth(font, "VS", theme)
        font.drawInBatch(
            ModernUiRenderer.styledComponent("VS", theme),
            x + (labelColW - vsW) * 0.5f,
            startY + 16f,
            theme.textMuted,
            fontShadow,
            mat,
            bufferSource,
            Font.DisplayMode.NORMAL,
            0,
            LightTexture.FULL_BRIGHT
        )

        val rightName = ModernUiRenderer.truncateText(font, comp.rightHit.weapon.displayName, colW - 2f, theme)
        val rightNameW = ModernUiRenderer.measureWidth(font, rightName, theme)
        val rightNameCol = if (!comp.leftWins) 0xFFFACC15.toInt() else theme.textMuted
        font.drawInBatch(
            ModernUiRenderer.styledComponent(rightName, theme),
            rightColX + (colW - rightNameW) * 0.5f,
            startY + 36f,
            rightNameCol,
            fontShadow,
            mat,
            bufferSource,
            Font.DisplayMode.NORMAL,
            0,
            LightTexture.FULL_BRIGHT
        )

        var ry = divY + 4f
        for (row in comp.criteriaRows) {
            val safeLbl = ModernUiRenderer.truncateText(font, row.label, labelColW - 4f, theme)
            font.drawInBatch(
                ModernUiRenderer.styledComponent(safeLbl, theme),
                x,
                ry,
                theme.textSecondary,
                fontShadow,
                mat,
                bufferSource,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
            )
            val lTxt = ModernUiRenderer.truncateText(font, row.leftValue, colW - 4f, theme)
            val lW = ModernUiRenderer.measureWidth(font, lTxt, theme)
            font.drawInBatch(
                ModernUiRenderer.styledComponent(lTxt, theme),
                leftColX + (colW - lW) * 0.5f,
                ry,
                row.leftColor,
                fontShadow,
                mat,
                bufferSource,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
            )
            val rTxt = ModernUiRenderer.truncateText(font, row.rightValue, colW - 4f, theme)
            val rW = ModernUiRenderer.measureWidth(font, rTxt, theme)
            font.drawInBatch(
                ModernUiRenderer.styledComponent(rTxt, theme),
                rightColX + (colW - rW) * 0.5f,
                ry,
                row.rightColor,
                fontShadow,
                mat,
                bufferSource,
                Font.DisplayMode.NORMAL,
                0,
                LightTexture.FULL_BRIGHT
            )
            ry += 13f
        }
        bufferSource.endBatch()
    }

    private fun renderItemIcon3d(
        poseStack: PoseStack,
        bufferSource: MultiBufferSource.BufferSource,
        stack: net.minecraft.world.item.ItemStack,
        x: Float,
        y: Float,
        sizePx: Float,
        alpha: Float
    ) {
        if (stack.isEmpty) return
        val mc = Minecraft.getInstance()
        val itemRenderer = mc.itemRenderer
        val bakedModel = itemRenderer.getModel(stack, mc.level, null, 0)
        poseStack.pushPose()
        poseStack.translate(x + sizePx * 0.5f, y + sizePx * 0.5f, 0.25f)
        // Panel root has -Y scale; scaling by (size, -size, 0.1f) keeps positive determinant & upright item
        poseStack.scale(sizePx, -sizePx, 0.1f)
        RenderSystem.setShaderColor(1f, 1f, 1f, alpha.coerceIn(0.25f, 1f))
        itemRenderer.render(
            stack,
            ItemDisplayContext.GUI,
            false,
            poseStack,
            bufferSource,
            LightTexture.FULL_BRIGHT,
            OverlayTexture.NO_OVERLAY,
            bakedModel
        )
        bufferSource.endBatch()
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
        poseStack.popPose()
    }

    fun drawWorldPanelBox(
        bufferSource: MultiBufferSource.BufferSource,
        matrix: Matrix4f,
        w: Float,
        h: Float,
        radius: Float,
        fillColor: Int,
        borderColor: Int,
        theme: UiThemeProfile,
        timeSeconds: Float,
        drawDropShadow: Boolean,
        drawCustomFrame: Boolean,
        useThemeBorderStyle: Boolean,
        renderType: RenderType = PanelRenderTypes.WORLD_PANEL_QUAD,
        extraOverlayQuads: ((VertexConsumer, Matrix4f) -> Unit)? = null
    ) {
        val r = radius.coerceIn(0f, min(w, h) * 0.5f)
        val consumer = bufferSource.getBuffer(renderType)

        if (drawDropShadow && theme.enableDropShadows) {
            drawDropShadow3d(consumer, matrix, w, h, r, 4.5f, theme.shadowColor)
        }

        val fillAlpha = (fillColor ushr 24) and 0xFF
        if (fillAlpha > 0) {
            val corners = theme.panelFillCornerColors(fillColor, timeSeconds, applyGlobalOpacity = false)
            fillRoundedQuad3d(consumer, matrix, 0f, 0f, w, h, r, 0f, corners[0], corners[1], corners[2], corners[3])
            if (theme.enablePanelScanlines) {
                drawScanlines3d(consumer, matrix, w, h, r, theme)
            }
        }

        extraOverlayQuads?.invoke(consumer, matrix)

        val borderAlpha = (borderColor ushr 24) and 0xFF
        if (borderAlpha > 0) {
            val bw = (theme.borderWidth * 1.15f).coerceIn(0.8f, 3.2f)
            strokeRoundedQuad3d(
                consumer = consumer,
                matrix = matrix,
                x = 0f,
                y = 0f,
                w = w,
                h = h,
                r = r,
                z = 0.006f,
                strokeWidth = bw,
                baseBorderColor = borderColor,
                theme = theme,
                timeSeconds = timeSeconds,
                useThemeStyle = useThemeBorderStyle
            )
        }

        bufferSource.endBatch(renderType)

        if (drawCustomFrame && w >= 16f && h >= 16f) {
            val pack = ThemePackManager.getPack(theme.frameThemeId)
            if (pack?.frameTexture != null) {
                val frameType = PanelRenderTypes.worldPanelFrame(pack.frameTexture)
                val frameConsumer = bufferSource.getBuffer(frameType)
                val frameAlpha = (theme.globalOpacity.coerceIn(0.25f, 1f) * 242f).toInt().coerceIn(20, 255)
                emitTexturedBorderStrip(
                    consumer = frameConsumer,
                    mat = matrix,
                    w = w,
                    h = h,
                    s = pack.frameSlicePx.toFloat().coerceIn(6f, min(w, h) * 0.35f),
                    texSlicePx = pack.frameSlicePx,
                    alpha = frameAlpha
                )
                bufferSource.endBatch(frameType)
            }
        }
    }

    fun drawDropShadow3d(
        consumer: VertexConsumer,
        mat: Matrix4f,
        w: Float,
        h: Float,
        radius: Float,
        spreadPx: Float,
        shadowColor: Int
    ) {
        val baseAlpha = (shadowColor ushr 24) and 0xFF
        if (baseAlpha <= 0 || spreadPx <= 0f) return
        val layers = 3
        for (i in layers downTo 1) {
            val t = i.toFloat() / layers.toFloat()
            val pad = spreadPx * t
            val layerAlpha = (baseAlpha * (1.0f - t * 0.72f) / layers.toFloat()).toInt().coerceIn(1, 255)
            val col = UiThemeProfile.withAlpha(shadowColor, layerAlpha)
            fillRoundedQuad3d(
                consumer = consumer,
                mat = mat,
                x = -pad,
                y = -pad + 1.4f,
                w = w + pad * 2f,
                h = h + pad * 2f,
                r = radius + pad * 0.55f,
                z = -0.004f * i,
                cTL = col,
                cTR = col,
                cBR = col,
                cBL = col
            )
        }
    }

    private fun drawScanlines3d(
        consumer: VertexConsumer,
        mat: Matrix4f,
        w: Float,
        h: Float,
        r: Float,
        theme: UiThemeProfile
    ) {
        val lineCol = UiThemeProfile.withAlpha(theme.accentPrimary, 20)
        val step = 4f
        var y = 3f
        while (y < h - 3f) {
            val inset = if (y < r) {
                val dy = r - y
                (r - kotlin.math.sqrt((r * r - dy * dy).coerceAtLeast(0f))).coerceAtLeast(1f)
            } else if (y > h - r) {
                val dy = y - (h - r)
                (r - kotlin.math.sqrt((r * r - dy * dy).coerceAtLeast(0f))).coerceAtLeast(1f)
            } else 1f
            if (w - inset * 2f > 4f) {
                emitColoredQuad(consumer, mat, inset, y, w - inset, y + 0.8f, 0.003f, lineCol, lineCol, lineCol, lineCol)
            }
            y += step
        }
    }

    fun fillRoundedQuad3d(
        consumer: VertexConsumer,
        mat: Matrix4f,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        r: Float,
        z: Float,
        cTL: Int,
        cTR: Int,
        cBR: Int,
        cBL: Int
    ) {
        if (r <= 0.15f) {
            emitColoredQuad(consumer, mat, x, y, x + w, y + h, z, cTL, cBL, cBR, cTR)
            return
        }
        val xLeft = x + r
        val xRight = x + w - r
        val yTop = y + r
        val yBottom = y + h - r

        fun sample(px: Float, py: Float): Int = sampleBilinear(px, py, x, y, w, h, cTL, cTR, cBR, cBL)

        if (xRight > xLeft) {
            emitColoredQuad(
                consumer, mat, xLeft, y, xRight, y + h, z,
                sample(xLeft, y), sample(xLeft, y + h), sample(xRight, y + h), sample(xRight, y)
            )
        }
        if (yBottom > yTop) {
            emitColoredQuad(
                consumer, mat, x, yTop, xLeft, yBottom, z,
                sample(x, yTop), sample(x, yBottom), sample(xLeft, yBottom), sample(xLeft, yTop)
            )
            emitColoredQuad(
                consumer, mat, xRight, yTop, x + w, yBottom, z,
                sample(xRight, yTop), sample(xRight, yBottom), sample(x + w, yBottom), sample(x + w, yTop)
            )
        }

        emitCornerFan3d(consumer, mat, xLeft, yTop, r, z, PI, PI * 1.5, ::sample)
        emitCornerFan3d(consumer, mat, xRight, yTop, r, z, PI * 1.5, PI * 2.0, ::sample)
        emitCornerFan3d(consumer, mat, xRight, yBottom, r, z, 0.0, PI * 0.5, ::sample)
        emitCornerFan3d(consumer, mat, xLeft, yBottom, r, z, PI * 0.5, PI, ::sample)
    }

    private inline fun emitCornerFan3d(
        consumer: VertexConsumer,
        mat: Matrix4f,
        cx: Float,
        cy: Float,
        r: Float,
        z: Float,
        startAngle: Double,
        endAngle: Double,
        sample: (Float, Float) -> Int
    ) {
        val cCol = sample(cx, cy)
        for (i in 0 until CORNER_SEGMENTS) {
            val a1 = startAngle + (endAngle - startAngle) * (i.toDouble() / CORNER_SEGMENTS)
            val a2 = startAngle + (endAngle - startAngle) * ((i + 1).toDouble() / CORNER_SEGMENTS)
            val x1 = cx + (cos(a1) * r).toFloat()
            val y1 = cy + (sin(a1) * r).toFloat()
            val x2 = cx + (cos(a2) * r).toFloat()
            val y2 = cy + (sin(a2) * r).toFloat()
            val col1 = sample(x1, y1)
            val col2 = sample(x2, y2)

            addColorVertex(consumer, mat, cx, cy, z, cCol)
            addColorVertex(consumer, mat, x2, y2, z, col2)
            addColorVertex(consumer, mat, x1, y1, z, col1)
            addColorVertex(consumer, mat, cx, cy, z, cCol)
        }
    }

    fun strokeRoundedQuad3d(
        consumer: VertexConsumer,
        matrix: Matrix4f,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        r: Float,
        z: Float,
        strokeWidth: Float,
        baseBorderColor: Int,
        theme: UiThemeProfile?,
        timeSeconds: Float,
        useThemeStyle: Boolean
    ) {
        val minGeo = 0.35f
        val sw = kotlin.math.max(strokeWidth, minGeo).coerceAtMost(min(w, h) * 0.45f)
        if (strokeWidth <= 0.04f || sw <= 0.04f) return
        val subpixelAlphaScale = if (strokeWidth < minGeo) (strokeWidth / minGeo).coerceIn(0.15f, 1.0f) else 1.0f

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

            addColorVertex(consumer, matrix, o1.first, o1.second, z, col1)
            addColorVertex(consumer, matrix, i1.first, i1.second, z, col1)
            addColorVertex(consumer, matrix, i2.first, i2.second, z, col2)
            addColorVertex(consumer, matrix, o2.first, o2.second, z, col2)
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
            return listOf(x to y, (x + w) to y, (x + w) to (y + h), x to (y + h)) to
                listOf((x + sw) to (y + sw), (x + w - sw) to (y + sw), (x + w - sw) to (y + h - sw), (x + sw) to (y + h - sw))
        }
        val capacity = (CORNER_SEGMENTS + 1) * 4
        val outer = ArrayList<Pair<Float, Float>>(capacity)
        val inner = ArrayList<Pair<Float, Float>>(capacity)
        val innerR = (r - sw).coerceAtLeast(0f)

        data class Corner(val ocx: Float, val ocy: Float, val icx: Float, val icy: Float, val a0: Double, val a1: Double)
        val corners = listOf(
            Corner(x + r, y + r, x + sw + innerR, y + sw + innerR, PI, PI * 1.5),
            Corner(x + w - r, y + r, x + w - sw - innerR, y + sw + innerR, PI * 1.5, PI * 2.0),
            Corner(x + w - r, y + h - r, x + w - sw - innerR, y + h - sw - innerR, 0.0, PI * 0.5),
            Corner(x + r, y + h - r, x + sw + innerR, y + h - sw - innerR, PI * 0.5, PI)
        )

        for (c in corners) {
            for (i in 0..CORNER_SEGMENTS) {
                val t = i.toDouble() / CORNER_SEGMENTS.toDouble()
                val angle = c.a0 + (c.a1 - c.a0) * t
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

    private fun emitTexturedBorderStrip(
        consumer: VertexConsumer,
        mat: Matrix4f,
        w: Float,
        h: Float,
        s: Float,
        texSlicePx: Int,
        alpha: Int
    ) {
        val uSlice = texSlicePx.coerceIn(4, 24) / 64f
        emitTexQuad(consumer, mat, 0f, 0f, s, s, 0f, 0f, uSlice, uSlice, alpha)
        emitTexQuad(consumer, mat, w - s, 0f, w, s, 1f - uSlice, 0f, 1f, uSlice, alpha)
        emitTexQuad(consumer, mat, 0f, h - s, s, h, 0f, 1f - uSlice, uSlice, 1f, alpha)
        emitTexQuad(consumer, mat, w - s, h - s, w, h, 1f - uSlice, 1f - uSlice, 1f, 1f, alpha)
        emitTexQuad(consumer, mat, s, 0f, w - s, s, uSlice, 0f, 1f - uSlice, uSlice, alpha)
        emitTexQuad(consumer, mat, s, h - s, w - s, h, uSlice, 1f - uSlice, 1f - uSlice, 1f, alpha)
        emitTexQuad(consumer, mat, 0f, s, s, h - s, 0f, uSlice, uSlice, 1f - uSlice, alpha)
        emitTexQuad(consumer, mat, w - s, s, w, h - s, 1f - uSlice, uSlice, 1f, 1f - uSlice, alpha)
    }

    private fun emitTexQuad(
        consumer: VertexConsumer,
        mat: Matrix4f,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        u1: Float,
        v1: Float,
        u2: Float,
        v2: Float,
        alpha: Int
    ) {
        consumer.addVertex(mat, x1, y2, 0.012f).setColor(255, 255, 255, alpha).setUv(u1, v2).setLight(LightTexture.FULL_BRIGHT)
        consumer.addVertex(mat, x1, y1, 0.012f).setColor(255, 255, 255, alpha).setUv(u1, v1).setLight(LightTexture.FULL_BRIGHT)
        consumer.addVertex(mat, x2, y1, 0.012f).setColor(255, 255, 255, alpha).setUv(u2, v1).setLight(LightTexture.FULL_BRIGHT)
        consumer.addVertex(mat, x2, y2, 0.012f).setColor(255, 255, 255, alpha).setUv(u2, v2).setLight(LightTexture.FULL_BRIGHT)
    }

    fun emitColoredQuad(
        consumer: VertexConsumer,
        mat: Matrix4f,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        z: Float,
        cTL: Int,
        cBL: Int,
        cBR: Int,
        cTR: Int
    ) {
        addColorVertex(consumer, mat, x1, y2, z, cBL)
        addColorVertex(consumer, mat, x1, y1, z, cTL)
        addColorVertex(consumer, mat, x2, y1, z, cTR)
        addColorVertex(consumer, mat, x2, y2, z, cBR)
    }

    private fun addColorVertex(consumer: VertexConsumer, mat: Matrix4f, x: Float, y: Float, z: Float, argb: Int) {
        val a = (argb ushr 24) and 0xFF
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        consumer.addVertex(mat, x, y, z).setColor(r, g, b, a)
    }

    private fun sampleBilinear(
        px: Float,
        py: Float,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        cTL: Int,
        cTR: Int,
        cBR: Int,
        cBL: Int
    ): Int {
        if (cTL == cTR && cTR == cBR && cBR == cBL) return cTL
        val u = ((px - x) / w.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val v = ((py - y) / h.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val top = UiThemeProfile.lerpColor(cTL, cTR, u)
        val bot = UiThemeProfile.lerpColor(cBL, cBR, u)
        return UiThemeProfile.lerpColor(top, bot, v)
    }
}
