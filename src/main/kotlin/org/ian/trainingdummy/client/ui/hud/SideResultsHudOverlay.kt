package org.ian.trainingdummy.client.ui.hud

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.LayeredDraw
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.ian.trainingdummy.client.render.ModernUiRenderer
import org.ian.trainingdummy.client.render.VectorIcon
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.client.ui.components.TelemetryFormatter
import org.ian.trainingdummy.core.config.SidePanelAnchor
import org.ian.trainingdummy.core.config.SidePanelConfig
import org.ian.trainingdummy.core.config.SidePanelMetric
import org.ian.trainingdummy.core.config.SidePanelVisualStyle
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.DamageStepType
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.WeaponDescriptor
import org.ian.trainingdummy.core.ui.DummyTelemetrySnapshot
import org.ian.trainingdummy.core.ui.UiThemeProfile
import kotlin.math.ceil
import kotlin.math.max

data class PanelMetricRow(
    val label: String,
    val value: String,
    val color: Int,
    val tooltipTitle: String = label,
    val tooltipBody: String = "",
    val badgeText: String? = null,
    val badgeColor: Int? = null
)

data class PanelProgressBarModel(
    val label: String,
    val valueText: String,
    val progress01: Float,
    val fillStartColor: Int,
    val fillEndColor: Int,
    val tooltipTitle: String = label,
    val tooltipBody: String = ""
)

data class ComparisonCriterionRow(
    val label: String,
    val leftValue: String,
    val rightValue: String,
    val leftColor: Int,
    val rightColor: Int
)

data class PanelComparisonModel(
    val leftHit: HitRecord,
    val rightHit: HitRecord,
    val leftWins: Boolean,
    val rightIsBaseline: Boolean,
    val criteriaRows: List<ComparisonCriterionRow>
)

data class PanelRenderModel(
    val mode: CombatMode,
    val title: String,
    val mimicBadge: String?,
    val accentColor: Int,
    val backgroundColor: Int,
    val borderColor: Int,
    val visualStyle: SidePanelVisualStyle,
    val width: Float,
    val height: Float,
    val headerHeight: Float,
    val lineHeight: Float,
    val rows: List<PanelMetricRow>,
    val progressBar: PanelProgressBarModel? = null,
    val comparisonCard: PanelComparisonModel? = null
)

data class RenderedPanelRowBounds(
    val yTop: Float,
    val yBottom: Float,
    val tooltipTitle: String,
    val tooltipBody: String
)

/**
 * Shared telemetry panel builder & renderer used across the in-game Side HUD,
 * the Live Preview HUD mockup in DummyMainScreen, 3D WorldResultsPanelRenderer,
 * and 3D DisplayBlockRenderer — ensuring distinct, mode-accurate visuals everywhere.
 */
object SideResultsHudOverlay : LayeredDraw.Layer {

    override fun render(guiGraphics: GuiGraphics, deltaTracker: DeltaTracker) {
        val mc = Minecraft.getInstance()
        if (mc.options.hideGui || mc.screen != null) return
        if (ClientCombatCache.hudForceHidden) return

        val panelCfg = ClientCombatCache.sidePanelConfig
        if (!panelCfg.enabled) return

        val snap = ClientCombatCache.getActiveTelemetry() ?: return
        if (!snap.config.tier.supportsSidePanel) return

        val theme = ClientCombatCache.resolveThemeFor(snap.config)
        if (!theme.outputDisplayMode.showsHud) return

        val now = System.currentTimeMillis()
        val timeoutMs = (panelCfg.displayTimeoutSeconds.coerceIn(2.0f, 30.0f) * 1000.0f).toLong()
        val lastHitClientMs = ClientCombatCache.lastHitReceivedMs
        if (lastHitClientMs <= 0L || (now - lastHitClientMs) > timeoutMs) {
            return
        }

        renderSnapshotPanel(
            guiGraphics = guiGraphics,
            mc = mc,
            snap = snap,
            panelCfg = panelCfg,
            baseTheme = theme
        )
    }

    fun renderSnapshotPanel(
        guiGraphics: GuiGraphics,
        mc: Minecraft,
        snap: DummyTelemetrySnapshot,
        panelCfg: SidePanelConfig,
        baseTheme: UiThemeProfile
    ) {
        val font = mc.font
        val model = buildPanelModel(
            font = font,
            snap = snap,
            panelCfg = panelCfg,
            theme = baseTheme,
            allowEmpty = false,
            minWidth = 188f,
            maxWidth = 320f
        ) ?: return

        val screenW = guiGraphics.guiWidth().toFloat()
        val screenH = guiGraphics.guiHeight().toFloat()
        val scaledW = model.width * panelCfg.scale
        val scaledH = model.height * panelCfg.scale

        val (x, y) = when (panelCfg.anchor) {
            SidePanelAnchor.TOP_LEFT -> panelCfg.offsetX to panelCfg.offsetY
            SidePanelAnchor.TOP_RIGHT -> (screenW - scaledW - panelCfg.offsetX) to panelCfg.offsetY
            SidePanelAnchor.BOTTOM_LEFT -> panelCfg.offsetX to (screenH - scaledH - panelCfg.offsetY)
            SidePanelAnchor.BOTTOM_RIGHT -> (screenW - scaledW - panelCfg.offsetX) to (screenH - scaledH - panelCfg.offsetY)
            SidePanelAnchor.CUSTOM -> panelCfg.offsetX to panelCfg.offsetY
        }

        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(
            x.coerceIn(4f, (screenW - scaledW - 4f).coerceAtLeast(4f)),
            y.coerceIn(4f, (screenH - scaledH - 4f).coerceAtLeast(4f)),
            0f
        )
        guiGraphics.pose().scale(panelCfg.scale, panelCfg.scale, 1f)

        renderPanelModel(guiGraphics, font, model, baseTheme, drawDropShadow = true)

        guiGraphics.pose().popPose()
    }

    fun buildPanelModel(
        font: Font,
        snap: DummyTelemetrySnapshot,
        panelCfg: SidePanelConfig,
        theme: UiThemeProfile,
        allowEmpty: Boolean = false,
        minWidth: Float = 182f,
        maxWidth: Float = 320f
    ): PanelRenderModel? {
        val mode = snap.config.effectiveMode()
        val comparisonModel = if (mode == CombatMode.COMPARISON) {
            buildComparisonCardModel(snap, theme)
        } else null
        val progressBar = if (mode == CombatMode.DPS) {
            buildDpsProgressBar(snap, theme)
        } else null

        val rows = if (comparisonModel != null) {
            emptyList()
        } else {
            buildModeRows(mode, snap, panelCfg, theme)
        }

        if (rows.isEmpty() && comparisonModel == null && !allowEmpty) return null

        val rawTitle = "Dummy • ${modeLabel(mode)}"
        val title = if (theme.fontUppercaseHeaders) rawTitle.uppercase() else rawTitle
        val mimicBadge = if (SidePanelMetric.MIMICRY_BADGE in panelCfg.visibleMetrics && !snap.config.mimicryProfile.isDefaultDummy) {
            snap.config.mimicryProfile.displayName
        } else {
            null
        }

        val headerW = ModernUiRenderer.measureWidth(font, title, theme) +
            (if (mimicBadge != null) ModernUiRenderer.measureWidth(font, mimicBadge, theme) + 18f else 0f) + 22f

        val contentMinW = if (comparisonModel != null) {
            val maxRowLabelW = comparisonModel.criteriaRows.maxOfOrNull {
                ModernUiRenderer.measureWidth(font, it.label, theme).toFloat()
            } ?: 56f
            val labelColEst = (maxRowLabelW + 8f).coerceIn(62f, 80f)
            val maxNameW = max(
                ModernUiRenderer.measureWidth(font, comparisonModel.leftHit.weapon.displayName, theme).toFloat(),
                ModernUiRenderer.measureWidth(font, comparisonModel.rightHit.weapon.displayName, theme).toFloat()
            )
            val maxCellValW = comparisonModel.criteriaRows.maxOfOrNull {
                max(
                    ModernUiRenderer.measureWidth(font, it.leftValue, theme),
                    ModernUiRenderer.measureWidth(font, it.rightValue, theme)
                ).toFloat()
            } ?: 42f
            val colEst = max(maxNameW, maxCellValW).coerceIn(58f, 102f) + 6f
            max(246f, 18f + labelColEst + colEst * 2f)
        } else if (rows.isEmpty()) {
            ModernUiRenderer.measureWidth(font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.waiting"), theme) + 24f
        } else {
            rows.maxOf { row ->
                val badgeExtra = if (row.badgeText != null) ModernUiRenderer.measureWidth(font, row.badgeText, theme) + 16f else 0f
                ModernUiRenderer.measureWidth(font, row.label, theme) +
                    ModernUiRenderer.measureWidth(font, row.value, theme) + badgeExtra + 34f
            }
        }

        val effectiveMinW = if (comparisonModel != null) max(minWidth, contentMinW) else minWidth
        val panelW = max(effectiveMinW, max(headerW, contentMinW)).coerceAtMost(maxWidth)
        val lineH = 13f
        val headerH = 23f
        val progressExtraH = if (progressBar != null) 21f else 0f

        val panelH = if (comparisonModel != null) {
            // Header + Top Winner/Loser arena (51f) + divider (5f) + 5 rows (65f) + bottom pad
            headerH + 51f + 5f + comparisonModel.criteriaRows.size * 13f + 8f
        } else {
            val effectiveRows = rows.size.coerceAtLeast(1)
            headerH + effectiveRows * lineH + progressExtraH + 9f
        }

        val accent = panelCfg.customAccentColor ?: theme.accentPrimary
        val bgBase = panelCfg.customBackgroundColor ?: theme.panelBackground
        val bg = UiThemeProfile.withOpacity(bgBase, max(0.74f, panelCfg.opacity) * theme.globalOpacity)
        val border = when (panelCfg.visualStyle) {
            SidePanelVisualStyle.MODERN_GLASS -> UiThemeProfile.withOpacity(accent, 0.80f * panelCfg.opacity)
            SidePanelVisualStyle.COMPACT_MINIMAL -> theme.effectiveColor(theme.subtleBorder)
            SidePanelVisualStyle.BORDERLESS -> 0
        }

        return PanelRenderModel(
            mode = mode,
            title = title,
            mimicBadge = mimicBadge,
            accentColor = accent,
            backgroundColor = bg,
            borderColor = border,
            visualStyle = panelCfg.visualStyle,
            width = panelW,
            height = panelH,
            headerHeight = headerH,
            lineHeight = lineH,
            rows = rows,
            progressBar = progressBar,
            comparisonCard = comparisonModel
        )
    }

    fun renderPanelModel(
        guiGraphics: GuiGraphics,
        font: Font,
        model: PanelRenderModel,
        theme: UiThemeProfile,
        drawDropShadow: Boolean = true,
        timeSeconds: Float = ModernUiRenderer.currentTimeSeconds()
    ): List<RenderedPanelRowBounds> {
        val radius = if (model.visualStyle == SidePanelVisualStyle.COMPACT_MINIMAL) {
            UiThemeProfile.RADIUS_BUTTON_PX
        } else {
            UiThemeProfile.RADIUS_CARD_PX
        }

        when (model.visualStyle) {
            SidePanelVisualStyle.MODERN_GLASS -> {
                if (drawDropShadow && theme.enableDropShadows) {
                    ModernUiRenderer.drawDropShadow(
                        guiGraphics,
                        0f,
                        0f,
                        model.width,
                        model.height,
                        radius,
                        5f,
                        theme.shadowColor
                    )
                }
                ModernUiRenderer.drawThemedBox(
                    guiGraphics = guiGraphics,
                    x = 0f,
                    y = 0f,
                    width = model.width,
                    height = model.height,
                    radius = radius,
                    fillColor = model.backgroundColor,
                    borderColor = model.borderColor,
                    theme = theme,
                    timeSeconds = timeSeconds,
                    drawCustomFrame = true,
                    usePanelCssFill = true
                )
            }
            SidePanelVisualStyle.COMPACT_MINIMAL -> {
                ModernUiRenderer.drawThemedBox(
                    guiGraphics = guiGraphics,
                    x = 0f,
                    y = 0f,
                    width = model.width,
                    height = model.height,
                    radius = radius,
                    fillColor = model.backgroundColor,
                    borderColor = model.borderColor,
                    theme = theme,
                    timeSeconds = timeSeconds,
                    drawCustomFrame = false,
                    usePanelCssFill = true
                )
            }
            SidePanelVisualStyle.BORDERLESS -> {
                ModernUiRenderer.drawThemedBox(
                    guiGraphics = guiGraphics,
                    x = 0f,
                    y = 0f,
                    width = model.width,
                    height = model.height,
                    radius = radius,
                    fillColor = model.backgroundColor,
                    borderColor = 0,
                    theme = theme,
                    timeSeconds = timeSeconds,
                    drawCustomFrame = false,
                    usePanelCssFill = true
                )
            }
        }

        val padX = 9f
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
        ModernUiRenderer.drawText(guiGraphics, font, safeHeader, padX, 7f, model.accentColor, theme)
        if (model.mimicBadge != null) {
            val availMimic = (model.width - padX * 2f - ModernUiRenderer.measureWidth(font, safeHeader, theme) - 8f).coerceAtLeast(16f)
            val tag = ModernUiRenderer.truncateText(font, model.mimicBadge, availMimic, theme)
            if (tag.isNotBlank()) {
                val tw = ModernUiRenderer.measureWidth(font, tag, theme)
                ModernUiRenderer.drawText(guiGraphics, font, tag, model.width - tw - padX, 7f, theme.accentSecondary, theme)
            }
        }
        ModernUiRenderer.drawDivider(guiGraphics, padX, 19f, model.width - padX * 2f, theme)

        val rowBounds = mutableListOf<RenderedPanelRowBounds>()
        val comp = model.comparisonCard
        if (comp != null) {
            renderComparisonCard2d(guiGraphics, font, padX, model.headerHeight + 2f, model.width - padX * 2f, comp, theme, rowBounds)
            return rowBounds
        }

        var cy = model.headerHeight + 2f
        if (model.rows.isEmpty()) {
            ModernUiRenderer.drawText(guiGraphics, font, "Aguardando golpe...", padX, cy, theme.textMuted, theme)
        } else {
            for (row in model.rows) {
                val badgeW = if (row.badgeText != null) ModernUiRenderer.measureWidth(font, row.badgeText, theme) + 10f else 0f
                val badgeGap = if (row.badgeText != null) 4f else 0f
                val vw = ModernUiRenderer.measureWidth(font, row.value, theme)
                val maxLblW = (model.width - padX * 2f - vw - badgeW - badgeGap - 8f).coerceAtLeast(24f)
                val safeLabel = ModernUiRenderer.truncateText(font, row.label, maxLblW, theme)
                ModernUiRenderer.drawText(guiGraphics, font, safeLabel, padX, cy, theme.textSecondary, theme)

                val valX = model.width - padX - badgeW - badgeGap - vw
                ModernUiRenderer.drawText(guiGraphics, font, row.value, valX, cy, row.color, theme)
                if (row.badgeText != null) {
                    val bCol = row.badgeColor ?: theme.semanticWarning
                    ModernUiRenderer.drawTagPill(guiGraphics, font, model.width - padX - badgeW, cy - 2.5f, row.badgeText, bCol, theme)
                }
                rowBounds.add(RenderedPanelRowBounds(cy - 1f, cy + model.lineHeight - 1f, row.tooltipTitle, row.tooltipBody))
                cy += model.lineHeight
            }
        }

        model.progressBar?.let { bar ->
            cy += 2f
            val innerW = model.width - padX * 2f
            val vw = ModernUiRenderer.measureWidth(font, bar.valueText, theme)
            val safeLbl = ModernUiRenderer.truncateText(font, bar.label, (innerW - vw - 8f).coerceAtLeast(24f), theme)
            ModernUiRenderer.drawText(guiGraphics, font, safeLbl, padX, cy, theme.textMuted, theme)
            ModernUiRenderer.drawText(guiGraphics, font, bar.valueText, model.width - padX - vw, cy, theme.accentPrimary, theme)

            val trackY = cy + 11f
            val trackH = 4f
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                padX,
                trackY,
                innerW,
                trackH,
                trackH * 0.5f,
                theme.effectiveColor(theme.subtleBorder)
            )
            val fillW = (innerW * bar.progress01.coerceIn(0f, 1f)).coerceAtLeast(if (bar.progress01 > 0.01f) 4f else 0f)
            if (fillW > 0f) {
                val fillCol = UiThemeProfile.lerpColor(bar.fillEndColor, bar.fillStartColor, bar.progress01.coerceIn(0f, 1f))
                ModernUiRenderer.drawRoundedRect(guiGraphics, padX, trackY, fillW, trackH, trackH * 0.5f, fillCol)
            }
            rowBounds.add(RenderedPanelRowBounds(cy - 1f, trackY + trackH + 2f, bar.tooltipTitle, bar.tooltipBody))
        }

        return rowBounds
    }

    private fun renderComparisonCard2d(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        startY: Float,
        innerW: Float,
        comp: PanelComparisonModel,
        theme: UiThemeProfile,
        outBounds: MutableList<RenderedPanelRowBounds>
    ) {
        val labelColW = (innerW * 0.31f).coerceIn(62f, 80f)
        val colW = ((innerW - labelColW) * 0.5f).coerceAtLeast(52f)
        val leftColX = x + labelColW
        val rightColX = leftColX + colW

        val goldBorder = 0xFFF59E0B.toInt()
        val goldFill = 0x2CF59E0B
        val mutedFill = theme.effectiveColor(theme.cardBackground)
        val mutedBorder = theme.effectiveColor(theme.subtleBorder)

        // Left Column = Hit Atual (N)
        val leftFrameSize = if (comp.leftWins) 26f else 22f
        val leftFrameX = leftColX + (colW - leftFrameSize) * 0.5f
        val leftFrameY = startY + (if (comp.leftWins) 7f else 9f)
        ModernUiRenderer.drawRoundedRect(
            guiGraphics,
            leftFrameX,
            leftFrameY,
            leftFrameSize,
            leftFrameSize,
            if (comp.leftWins) 6f else 5f,
            if (comp.leftWins) goldFill else mutedFill,
            if (comp.leftWins) goldBorder else mutedBorder,
            if (comp.leftWins) 1.35f else 1f
        )
        drawWeaponIcon2d(
            guiGraphics,
            comp.leftHit.weapon,
            leftFrameX + (if (comp.leftWins) 2f else 3f),
            leftFrameY + (if (comp.leftWins) 2f else 3f),
            if (comp.leftWins) 22f else 16f,
            if (comp.leftWins) 1.0f else 0.62f,
            if (comp.leftWins) goldBorder else theme.textMuted
        )

        // Right Column = Hit Anterior (N-1) or Unarmed 1.0 Baseline
        val rightFrameSize = if (!comp.leftWins) 26f else 22f
        val rightFrameX = rightColX + (colW - rightFrameSize) * 0.5f
        val rightFrameY = startY + (if (!comp.leftWins) 7f else 9f)
        ModernUiRenderer.drawRoundedRect(
            guiGraphics,
            rightFrameX,
            rightFrameY,
            rightFrameSize,
            rightFrameSize,
            if (!comp.leftWins) 6f else 5f,
            if (!comp.leftWins) goldFill else mutedFill,
            if (!comp.leftWins) goldBorder else mutedBorder,
            if (!comp.leftWins) 1.35f else 1f
        )
        drawWeaponIcon2d(
            guiGraphics,
            comp.rightHit.weapon,
            rightFrameX + (if (!comp.leftWins) 2f else 3f),
            rightFrameY + (if (!comp.leftWins) 2f else 3f),
            if (!comp.leftWins) 22f else 16f,
            if (!comp.leftWins) 1.0f else 0.62f,
            if (!comp.leftWins) goldBorder else theme.textMuted
        )

        // Centered crown badge directly above the winning column slot at Z=300 so 3D items never overlap it
        val winFrameX = if (comp.leftWins) leftFrameX else rightFrameX
        val winFrameY = if (comp.leftWins) leftFrameY else rightFrameY
        val winFrameSize = if (comp.leftWins) leftFrameSize else rightFrameSize
        val crownBadgeW = 14f
        val crownBadgeH = 10f
        val crownBadgeX = winFrameX + (winFrameSize - crownBadgeW) * 0.5f
        val crownBadgeY = winFrameY - 7f
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(0f, 0f, 300f)
        ModernUiRenderer.drawRoundedRect(
            guiGraphics,
            crownBadgeX,
            crownBadgeY,
            crownBadgeW,
            crownBadgeH,
            3f,
            0xFF1F1606.toInt(),
            goldBorder,
            1f
        )
        ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.BOSS, crownBadgeX + 2.75f, crownBadgeY + 1f, 8.5f, 0xFFFACC15.toInt())
        guiGraphics.pose().popPose()

        val leftName = ModernUiRenderer.truncateText(font, comp.leftHit.weapon.displayName, colW - 2f, theme)
        val leftNameW = ModernUiRenderer.measureWidth(font, leftName, theme)
        val leftNameCol = if (comp.leftWins) 0xFFFACC15.toInt() else theme.textMuted
        ModernUiRenderer.drawText(guiGraphics, font, leftName, leftColX + (colW - leftNameW) * 0.5f, startY + 36f, leftNameCol, theme)

        // Subtle "VS" marker in left-middle header lane
        val vsW = ModernUiRenderer.measureWidth(font, "VS", theme)
        ModernUiRenderer.drawText(guiGraphics, font, "VS", x + (labelColW - vsW) * 0.5f, startY + 16f, theme.textMuted, theme)

        val rightName = ModernUiRenderer.truncateText(font, comp.rightHit.weapon.displayName, colW - 2f, theme)
        val rightNameW = ModernUiRenderer.measureWidth(font, rightName, theme)
        val rightNameCol = if (!comp.leftWins) 0xFFFACC15.toInt() else theme.textMuted
        ModernUiRenderer.drawText(guiGraphics, font, rightName, rightColX + (colW - rightNameW) * 0.5f, startY + 36f, rightNameCol, theme)

        val divY = startY + 47f
        ModernUiRenderer.drawDivider(guiGraphics, x, divY, innerW, theme)

        var ry = divY + 4f
        for (row in comp.criteriaRows) {
            val safeLbl = ModernUiRenderer.truncateText(font, row.label, labelColW - 4f, theme)
            ModernUiRenderer.drawText(guiGraphics, font, safeLbl, x, ry, theme.textSecondary, theme)

            val lTxt = ModernUiRenderer.truncateText(font, row.leftValue, colW - 4f, theme)
            val lW = ModernUiRenderer.measureWidth(font, lTxt, theme)
            ModernUiRenderer.drawText(guiGraphics, font, lTxt, leftColX + (colW - lW) * 0.5f, ry, row.leftColor, theme)

            val rTxt = ModernUiRenderer.truncateText(font, row.rightValue, colW - 4f, theme)
            val rW = ModernUiRenderer.measureWidth(font, rTxt, theme)
            ModernUiRenderer.drawText(guiGraphics, font, rTxt, rightColX + (colW - rW) * 0.5f, ry, row.rightColor, theme)

            outBounds.add(
                RenderedPanelRowBounds(
                    yTop = ry - 1f,
                    yBottom = ry + 12f,
                    tooltipTitle = row.label,
                    tooltipBody = "${row.leftValue}  vs  ${row.rightValue}"
                )
            )
            ry += 13f
        }
    }

    private fun drawWeaponIcon2d(
        guiGraphics: GuiGraphics,
        weapon: WeaponDescriptor,
        x: Float,
        y: Float,
        targetSize: Float,
        alpha: Float,
        fallbackColor: Int
    ) {
        val stack = resolveWeaponItemStack(weapon)
        if (stack.isEmpty) {
            val icon = if (weapon.isRanged) VectorIcon.BOLT else VectorIcon.SWORDS
            val pad = targetSize * 0.16f
            ModernUiRenderer.drawVectorIcon(
                guiGraphics,
                icon,
                x + pad,
                y + pad,
                targetSize - pad * 2f,
                UiThemeProfile.withOpacity(fallbackColor, alpha)
            )
            return
        }
        guiGraphics.flush()
        val scale = targetSize / 16f
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(x, y, 0f)
        guiGraphics.pose().scale(scale, scale, 1f)
        RenderSystem.enableBlend()
        RenderSystem.defaultBlendFunc()
        RenderSystem.setShaderColor(1f, 1f, 1f, alpha.coerceIn(0.2f, 1f))
        guiGraphics.renderItem(stack, 0, 0)
        guiGraphics.flush()
        guiGraphics.pose().popPose()
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f)
    }

    fun resolveWeaponItemStack(weapon: WeaponDescriptor): ItemStack {
        return org.ian.trainingdummy.platform.combat.WeaponStackCodec.resolveRenderItemStack(
            weapon,
            Minecraft.getInstance().level?.registryAccess()
        )
    }

    private fun buildModeRows(
        mode: CombatMode,
        snap: DummyTelemetrySnapshot,
        cfg: SidePanelConfig,
        theme: UiThemeProfile
    ): List<PanelMetricRow> {
        val hit = snap.lastHit
        val dps = snap.dpsSession
        val accent = cfg.customAccentColor ?: theme.accentPrimary

        return when (mode) {
            CombatMode.SIMPLE -> buildSimpleRows(hit, accent, theme)
            CombatMode.ADVANCED -> buildAdvancedRows(hit, accent, theme)
            CombatMode.DPS -> buildDpsRows(dps, accent, theme)
            CombatMode.TANK -> buildTankRows(snap, hit, theme)
            CombatMode.PROJECTILE -> buildProjectileRows(hit, accent, theme)
            CombatMode.ACCUMULATOR -> buildAccumulatorRows(snap.accumulatorSession, accent, theme)
            CombatMode.COMPARISON -> emptyList()
        }
    }

    private fun buildSimpleRows(hit: HitRecord?, accent: Int, theme: UiThemeProfile): List<PanelMetricRow> {
        if (hit == null) return emptyList()
        val bd = hit.breakdown
        val dmgCol = when {
            bd.wasBlockedByShield -> theme.accentSecondary
            bd.isCritical -> theme.semanticWarning
            else -> accent
        }
            val badgeTxt = when {
            bd.isCritical -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.badge.crit")
            bd.wasBlockedByShield -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.badge.shield")
            else -> null
        }
        return listOf(
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.final_damage"),
                value = TelemetryFormatter.fmtCompact(bd.finalDamage),
                color = dmgCol,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.final_damage_title", TelemetryFormatter.fmtExact(bd.finalDamage)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.final_damage_body_simple"),
                badgeText = badgeTxt,
                badgeColor = dmgCol
            )
        )
    }

    private fun buildAdvancedRows(hit: HitRecord?, accent: Int, theme: UiThemeProfile): List<PanelMetricRow> {
        if (hit == null) return emptyList()
        val bd = hit.breakdown
        val out = mutableListOf<PanelMetricRow>()

        // 1. Base / Raw Damage
        out.add(
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.base_raw"),
                value = TelemetryFormatter.fmtCompact(bd.rawDamage),
                color = theme.textPrimary,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.base_raw_title", TelemetryFormatter.fmtExact(bd.rawDamage)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.base_raw_body")
            )
        )

        // 2. Positive Offensive Modifiers (+)
        val posSteps = bd.steps.filter { it.type != DamageStepType.RAW_BASE && it.delta > 0.005 }
        for (step in posSteps.take(5)) {
            val col = when (step.type) {
                DamageStepType.CRITICAL_MULTIPLIER -> theme.semanticWarning
                DamageStepType.ENCHANTMENT_OFFENSIVE -> accent
                else -> theme.semanticSuccess
            }
            out.add(
                PanelMetricRow(
                    label = "+ ${step.label}",
                    value = TelemetryFormatter.fmtSigned(step.delta),
                    color = col,
                    tooltipTitle = step.label,
                    tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.bonus_step_body", TelemetryFormatter.fmtExact(step.delta))
                )
            )
        }

        // 3. Defensive Reductions & Negative Penalties (-)
        val negSteps = bd.steps.filter { it.delta < -0.005 }
        for (step in negSteps.take(5)) {
            val col = if (step.type == DamageStepType.SHIELD_BLOCK) theme.accentSecondary else theme.semanticError
            out.add(
                PanelMetricRow(
                    label = "- ${step.label}",
                    value = TelemetryFormatter.fmtSigned(step.delta),
                    color = col,
                    tooltipTitle = step.label,
                    tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.penalty_step_body", TelemetryFormatter.fmtExact(kotlin.math.abs(step.delta)))
                )
            )
        }

        // 4. Final Applied Damage & DamageType
        out.add(
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.final_damage"),
                value = TelemetryFormatter.fmtCompact(bd.finalDamage),
                color = if (bd.isCritical) theme.semanticWarning else accent,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.final_damage_title", TelemetryFormatter.fmtExact(bd.finalDamage)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.final_damage_body_adv"),
                badgeText = if (bd.isCritical) org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.badge.crit") else null,
                badgeColor = theme.semanticWarning
            )
        )
        out.add(
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.damage_type"),
                value = bd.damageType.displayName,
                color = TelemetryFormatter.categoryColor(bd.damageType.category, theme),
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.damage_type_title", bd.damageType.displayName),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.damage_type_body", bd.damageType.id)
            )
        )

        return out
    }

    private fun buildDpsRows(
        dps: org.ian.trainingdummy.core.model.DpsSession,
        accent: Int,
        theme: UiThemeProfile
    ): List<PanelMetricRow> {
        if (!dps.isActive && dps.hitCount == 0) return emptyList()
        return listOf(
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.dps_window"),
                value = TelemetryFormatter.fmtCompact(dps.currentWindowDps),
                color = accent,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.dps_window_title", TelemetryFormatter.fmtExact(dps.currentWindowDps)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.dps_window_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.dps_peak"),
                value = TelemetryFormatter.fmtCompact(dps.peakDps),
                color = theme.semanticWarning,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.dps_peak_title", TelemetryFormatter.fmtExact(dps.peakDps)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.dps_peak_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.dps_avg"),
                value = TelemetryFormatter.fmtCompact(dps.averageDps),
                color = theme.textPrimary,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.dps_avg_title", TelemetryFormatter.fmtExact(dps.averageDps)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.dps_avg_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.total_hits"),
                value = "${dps.hitCount} (${TelemetryFormatter.fmtCompact(dps.totalDamage)})",
                color = theme.semanticSuccess,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.total_hits_title", TelemetryFormatter.fmtExact(dps.totalDamage)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.total_hits_body", dps.hitCount)
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.active_time"),
                value = "${TelemetryFormatter.fmtCompact(dps.combatDurationSeconds, 1)}s",
                color = theme.textSecondary,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.active_time_title"),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.active_time_body")
            )
        )
    }

    private fun buildDpsProgressBar(snap: DummyTelemetrySnapshot, theme: UiThemeProfile): PanelProgressBarModel? {
        val dps = snap.dpsSession
        if (!dps.isActive && dps.hitCount == 0) return null
        val maxSec = (snap.config.dpsInactivityResetMs.coerceAtLeast(1000L) / 1000.0).coerceAtLeast(1.0)
        val ratio = (dps.idleRemainingSeconds / maxSec).toFloat().coerceIn(0f, 1f)
        return PanelProgressBarModel(
            label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.dps_idle_reset"),
            valueText = "${TelemetryFormatter.fmtCompact(dps.idleRemainingSeconds, 1)}s",
            progress01 = ratio,
            fillStartColor = theme.accentPrimary,
            fillEndColor = theme.semanticWarning,
            tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.dps_idle_title"),
            tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.dps_idle_body")
        )
    }

    private fun buildTankRows(snap: DummyTelemetrySnapshot, hit: HitRecord?, theme: UiThemeProfile): List<PanelMetricRow> {
        if (hit == null) return emptyList()
        val armor = hit.pureArmorSet
        val armorVal = if (armor.hasArmor) {
            org.ian.trainingdummy.client.ui.ClientI18n.tr(
                "ui.trainingdummy.hud.armor_summary_fmt",
                TelemetryFormatter.fmtCompact(armor.armorPoints, 0),
                TelemetryFormatter.fmtCompact(armor.armorToughness, 1)
            )
        } else {
            org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.unarmored")
        }

        val maxHp = hit.dummyMaxHp.coerceAtLeast(1.0)
        val survivalText: String
        val survivalCol: Int
        if (hit.finalDamage <= 0.0001) {
            survivalText = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.immune")
            survivalCol = theme.semanticSuccess
        } else {
            val hitsToKill = ceil(maxHp / hit.finalDamage).toInt().coerceAtLeast(1)
            if (hit.finalDamage >= maxHp) {
                survivalText = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.lethal")
                survivalCol = theme.semanticError
            } else {
                survivalText = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.hits_to_kill", hitsToKill, TelemetryFormatter.fmtCompact(maxHp, 0))
                survivalCol = if (hitsToKill >= 4) theme.semanticSuccess else theme.semanticWarning
            }
        }

        return listOf(
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.dummy_armor"),
                value = armorVal,
                color = theme.accentPrimary,
                tooltipTitle = armor.summaryLabel,
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr(
                    "ui.trainingdummy.hud.tip.dummy_armor_body",
                    TelemetryFormatter.fmtCompact(armor.armorPoints, 0),
                    TelemetryFormatter.fmtCompact(armor.armorToughness, 1),
                    TelemetryFormatter.fmtCompact(armor.protectionEpf, 0)
                )
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.raw_damage"),
                value = TelemetryFormatter.fmtCompact(hit.preMitigationDamage),
                color = theme.textPrimary,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.raw_damage_title", TelemetryFormatter.fmtExact(hit.preMitigationDamage)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.raw_damage_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.mitigated"),
                value = "${TelemetryFormatter.fmtCompact(hit.mitigatedDamage)} (${TelemetryFormatter.fmtCompact(hit.breakdown.mitigationPercent, 0)}%)",
                color = theme.semanticSuccess,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.mitigated_title", TelemetryFormatter.fmtExact(hit.mitigatedDamage)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.mitigated_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.damage_taken"),
                value = TelemetryFormatter.fmtCompact(hit.finalDamage),
                color = survivalCol,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.damage_taken_title", TelemetryFormatter.fmtExact(hit.finalDamage)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.damage_taken_body", TelemetryFormatter.fmtCompact(snap.config.tankMaxHp, 0))
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.survival"),
                value = survivalText,
                color = survivalCol,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.survival_title"),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.survival_body", TelemetryFormatter.fmtCompact(maxHp, 0))
            )
        )
    }

    private fun buildProjectileRows(hit: HitRecord?, accent: Int, theme: UiThemeProfile): List<PanelMetricRow> {
        if (hit == null) return emptyList()
        val pm = hit.projectileMetrics ?: return listOf(
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.projectile"),
                value = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.projectile_hint"),
                color = theme.textMuted,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.projectile_mode_title"),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.projectile_mode_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.last_hit"),
                value = TelemetryFormatter.fmtCompact(hit.finalDamage),
                color = accent,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.last_hit"),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.last_hit_non_proj_body")
            )
        )

        val hitLabel = when {
            pm.isHeadshot && hit.breakdown.isCritical -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.hit_headshot_crit")
            pm.isHeadshot -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.hit_headshot")
            hit.breakdown.isCritical -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.hit_crit_mult", TelemetryFormatter.fmtCompact(hit.breakdown.criticalMultiplier, 2))
            else -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.hit_normal")
        }
        val hitCol = if (pm.isHeadshot || hit.breakdown.isCritical) theme.semanticWarning else theme.textSecondary

        val speedTxt = if (pm.impactSpeedBlocksPerSecond > 0.01) {
            "${TelemetryFormatter.fmtCompact(pm.impactSpeedBlocksPerSecond, 1)} b/s"
        } else {
            org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.speed_instant")
        }
        val flightTxt = if (pm.flightDurationMs > 0L) {
            "${TelemetryFormatter.fmtCompact(pm.flightDurationMs / 1000.0, 2)}s"
        } else {
            "0.00s"
        }

        return listOf(
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.projectile_dmg"),
                value = TelemetryFormatter.fmtCompact(hit.finalDamage),
                color = accent,
                tooltipTitle = "${pm.projectileDisplayName} (${TelemetryFormatter.fmtExact(hit.finalDamage)})",
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.projectile_dmg_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.distance"),
                value = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.distance_blocks", TelemetryFormatter.fmtCompact(pm.distanceBlocks, 2)),
                color = theme.semanticSuccess,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.distance_title"),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.distance_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.speed"),
                value = speedTxt,
                color = theme.semanticWarning,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.speed_title"),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.speed_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.flight_time"),
                value = flightTxt,
                color = theme.textPrimary,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.flight_title", pm.flightDurationMs),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.flight_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.hit_kind"),
                value = hitLabel,
                color = hitCol,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.hit_kind_title"),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.hit_kind_body")
            )
        )
    }

    private fun buildAccumulatorRows(
        acc: org.ian.trainingdummy.core.model.AccumulatorSession,
        accent: Int,
        theme: UiThemeProfile
    ): List<PanelMetricRow> {
        if (!acc.hasData) return emptyList()
        return listOf(
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.acc_total_damage"),
                value = TelemetryFormatter.fmtCompact(acc.totalDamage),
                color = accent,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_total_title", TelemetryFormatter.fmtExact(acc.totalDamage)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_total_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.acc_hits"),
                value = "${acc.hitCount}",
                color = theme.semanticSuccess,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_hits_title", acc.hitCount),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_hits_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.acc_avg_dps"),
                value = TelemetryFormatter.fmtCompact(acc.averageDps),
                color = theme.semanticWarning,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_avg_dps_title", TelemetryFormatter.fmtExact(acc.averageDps)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_avg_dps_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.acc_avg_hit"),
                value = TelemetryFormatter.fmtCompact(acc.averageHit),
                color = theme.textPrimary,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_avg_hit_title", TelemetryFormatter.fmtExact(acc.averageHit)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_avg_hit_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.acc_highest_hit"),
                value = TelemetryFormatter.fmtCompact(acc.highestHit),
                color = theme.accentSecondary,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_highest_title", TelemetryFormatter.fmtExact(acc.highestHit)),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_highest_body")
            ),
            PanelMetricRow(
                label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.active_time"),
                value = "${TelemetryFormatter.fmtCompact(acc.durationSeconds, 1)}s",
                color = theme.textSecondary,
                tooltipTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.active_time_title"),
                tooltipBody = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.tip.acc_duration_body")
            )
        )
    }

    private fun buildComparisonCardModel(snap: DummyTelemetrySnapshot, theme: UiThemeProfile): PanelComparisonModel? {
        val rawPair = if (snap.recentComparisonHits.isNotEmpty()) {
            snap.recentComparisonHits
        } else {
            snap.lastHit?.let { listOf(it) } ?: emptyList()
        }
        val (leftHit, rightHit) = org.ian.trainingdummy.core.engine.ComparisonEngine.resolveSlidingPairWithBaseline(rawPair)
            ?: return null
        val rightIsBaseline = rawPair.size < 2
        val leftWins = leftHit.finalDamage >= rightHit.finalDamage

        val winCol = theme.semanticSuccess
        val loseCol = theme.semanticError
        val tieCol = theme.textPrimary

        fun rowCompare(
            label: String,
            lNum: Double,
            rNum: Double,
            lStr: String,
            rStr: String
        ): ComparisonCriterionRow {
            val (lc, rc) = when {
                lNum > rNum + 0.005 -> winCol to loseCol
                rNum > lNum + 0.005 -> loseCol to winCol
                else -> tieCol to tieCol
            }
            return ComparisonCriterionRow(label, lStr, rStr, lc, rc)
        }

        val lb = leftHit.breakdown
        val rb = rightHit.breakdown

        val rows = listOf(
            rowCompare(
                org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.final_damage"),
                lb.finalDamage,
                rb.finalDamage,
                TelemetryFormatter.fmtCompact(lb.finalDamage),
                TelemetryFormatter.fmtCompact(rb.finalDamage)
            ),
            rowCompare(
                org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.base_damage"),
                lb.rawDamage,
                rb.rawDamage,
                TelemetryFormatter.fmtCompact(lb.rawDamage),
                TelemetryFormatter.fmtCompact(rb.rawDamage)
            ),
            rowCompare(
                org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.enchantments_short"),
                lb.offensiveEnchantmentBonus,
                rb.offensiveEnchantmentBonus,
                TelemetryFormatter.fmtSigned(lb.offensiveEnchantmentBonus),
                TelemetryFormatter.fmtSigned(rb.offensiveEnchantmentBonus)
            ),
            rowCompare(
                org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.attr_relics_short"),
                lb.totalAttributeAndRelicAndEffectBonus,
                rb.totalAttributeAndRelicAndEffectBonus,
                TelemetryFormatter.fmtSigned(lb.totalAttributeAndRelicAndEffectBonus),
                TelemetryFormatter.fmtSigned(rb.totalAttributeAndRelicAndEffectBonus)
            ),
            rowCompare(
                org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.critical"),
                if (lb.isCritical) lb.criticalMultiplier else 0.0,
                if (rb.isCritical) rb.criticalMultiplier else 0.0,
                if (lb.isCritical) "${TelemetryFormatter.fmtCompact(lb.criticalMultiplier, 2)}x" else org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.no"),
                if (rb.isCritical) "${TelemetryFormatter.fmtCompact(rb.criticalMultiplier, 2)}x" else org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.no")
            )
        )

        return PanelComparisonModel(leftHit, rightHit, leftWins, rightIsBaseline, rows)
    }

    fun modeLabel(mode: CombatMode): String = org.ian.trainingdummy.client.ui.ClientI18n.tr(
        when (mode) {
            CombatMode.SIMPLE -> "ui.trainingdummy.mode.simple"
            CombatMode.ADVANCED -> "ui.trainingdummy.mode.advanced"
            CombatMode.COMPARISON -> "ui.trainingdummy.mode.comparison"
            CombatMode.DPS -> "ui.trainingdummy.mode.dps"
            CombatMode.TANK -> "ui.trainingdummy.mode.tank"
            CombatMode.PROJECTILE -> "ui.trainingdummy.mode.projectile"
            CombatMode.ACCUMULATOR -> "ui.trainingdummy.mode.accumulator"
        }
    )
}
