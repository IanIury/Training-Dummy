package org.ian.trainingdummy.client.ui.components

import net.minecraft.ChatFormatting
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import org.ian.trainingdummy.client.render.ModernUiRenderer
import org.ian.trainingdummy.client.render.VectorIcon
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.client.ui.hud.SideResultsHudOverlay
import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.config.SidePanelAnchor
import org.ian.trainingdummy.core.config.SidePanelConfig
import org.ian.trainingdummy.core.config.SidePanelVisualStyle
import org.ian.trainingdummy.core.engine.DamageBreakdownValidator
import org.ian.trainingdummy.core.model.AccumulatorSession
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.ComparisonSnapshot
import org.ian.trainingdummy.core.model.DamageCategory
import org.ian.trainingdummy.core.model.DamageStep
import org.ian.trainingdummy.core.model.DamageStepType
import org.ian.trainingdummy.core.model.DamageTypeDescriptor
import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.HitHistoryEntry
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.ProjectileMetrics
import org.ian.trainingdummy.core.model.PureArmorSetStats
import org.ian.trainingdummy.core.model.WeaponComparisonEntry
import org.ian.trainingdummy.core.model.WeaponDescriptor
import org.ian.trainingdummy.core.ui.DummyTelemetrySnapshot
import org.ian.trainingdummy.core.ui.SmoothScrollState
import org.ian.trainingdummy.core.ui.UiThemeProfile
import kotlin.math.min

enum class PreviewPanelTab {
    HISTORY,
    SIDE_HUD
}

/**
 * Right-zone panel for DummyMainScreen:
 * - Tab 1 ("Histórico"): Live volatile RAM RingBuffer feed of the last 5-10 hits,
 *   ordered most-recent-first with automatic `xN` grouping for identical damage+cause hits.
 * - Tab 2 ("HUD Lateral"): Live WYSIWYG mockup of the active HUD/WorldPanel in the selected CombatMode.
 */
class ResultsPreviewWidget {
    var activeTab: PreviewPanelTab = PreviewPanelTab.HISTORY
    val scroll = SmoothScrollState()
    var pendingTooltipLines: List<Component>? = null
        private set

    private val clickRegions = ClickRegionRegistry()

    fun render(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        dummyEntityId: Int,
        liveTelemetry: DummyTelemetrySnapshot,
        editingConfig: DummyConfig,
        editingPanel: SidePanelConfig,
        mouseX: Double,
        mouseY: Double,
        deltaSeconds: Float,
        theme: UiThemeProfile,
        onClearHistory: () -> Unit = {}
    ) {
        clickRegions.clear()
        pendingTooltipLines = null

        ModernUiRenderer.drawThemedBox(
            guiGraphics = guiGraphics,
            x = x,
            y = y,
            width = width,
            height = height,
            radius = UiThemeProfile.RADIUS_CARD_PX,
            fillColor = theme.effectiveColor(theme.cardBackground),
            borderColor = theme.effectiveColor(theme.subtleBorder),
            theme = theme,
            drawCustomFrame = false
        )

        val pad = 10f
        val innerW = (width - pad * 2f).coerceAtLeast(24f)
        var curY = y + pad

        val modeBadge = modeShortName(editingConfig.effectiveMode())
        val badgeW = ModernUiRenderer.measureWidth(font, modeBadge, theme) + 12f
        val titleMaxW = (innerW - badgeW - 6f).coerceAtLeast(20f)
        val rawTitle = if (activeTab == PreviewPanelTab.HISTORY) {
            val s = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.title_history")
            if (theme.fontUppercaseHeaders) s.uppercase() else s
        } else {
            val s = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.title_live")
            if (theme.fontUppercaseHeaders) s.uppercase() else s
        }
        ModernUiRenderer.drawText(
            guiGraphics,
            font,
            ModernUiRenderer.truncateText(font, rawTitle, titleMaxW, theme),
            x + pad,
            curY,
            theme.textPrimary,
            theme
        )
        ModernUiRenderer.drawTagPill(guiGraphics, font, x + width - pad - badgeW, curY - 2f, modeBadge, theme.accentPrimary, theme)
        curY += 16f

        val tabW = (innerW - 4f) * 0.5f
        val histHover = mouseX >= x + pad && mouseX <= x + pad + tabW && mouseY >= curY && mouseY <= curY + 16f
        ModernUiRenderer.drawBadge(guiGraphics, font, x + pad, curY, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.tab_history"), theme.accentPrimary, activeTab == PreviewPanelTab.HISTORY, histHover, theme, fixedWidth = tabW, motionKey = "preview_tab_history")
        clickRegions.register(x + pad, curY, tabW, 16f, x, y, width, height) {
            activeTab = PreviewPanelTab.HISTORY
            scroll.scrollTo(0f)
        }

        val hudX = x + pad + tabW + 4f
        val hudHover = mouseX >= hudX && mouseX <= hudX + tabW && mouseY >= curY && mouseY <= curY + 16f
        ModernUiRenderer.drawBadge(guiGraphics, font, hudX, curY, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.tab_hud"), theme.accentSecondary, activeTab == PreviewPanelTab.SIDE_HUD, hudHover, theme, fixedWidth = tabW, motionKey = "preview_tab_hud")
        clickRegions.register(hudX, curY, tabW, 16f, x, y, width, height) {
            activeTab = PreviewPanelTab.SIDE_HUD
            scroll.scrollTo(0f)
        }
        curY += 20f

        ModernUiRenderer.drawDivider(guiGraphics, x + pad, curY, innerW, theme)
        curY += 5f

        val accumulator = liveTelemetry.accumulatorSession
        val showPinnedAccumulator = activeTab == PreviewPanelTab.HISTORY &&
            (editingConfig.effectiveMode() == CombatMode.ACCUMULATOR || accumulator.hasData)
        if (showPinnedAccumulator) {
            curY += renderPinnedAccumulatorCard(
                guiGraphics = guiGraphics,
                font = font,
                x = x + pad,
                y = curY,
                w = innerW,
                acc = accumulator,
                isAccumulatorMode = editingConfig.effectiveMode() == CombatMode.ACCUMULATOR,
                mx = mouseX,
                my = mouseY,
                theme = theme
            ) + 6f
        }

        val viewportTop = curY
        val viewportH = (y + height - pad - viewportTop).coerceAtLeast(20f)
        val scrollOffset = scroll.step(deltaSeconds)
        var contentH = 40f

        ModernUiRenderer.withScissor(guiGraphics, (x + 2f).toInt(), viewportTop.toInt(), (width - 4f).toInt(), viewportH.toInt()) {
            val contentW = innerW - 4f
            var cy = viewportTop - scrollOffset

            cy = if (activeTab == PreviewPanelTab.SIDE_HUD) {
                renderHudLiveMockup(
                    guiGraphics, font, x + pad, cy, contentW,
                    viewportTop, viewportH, liveTelemetry, editingConfig, editingPanel,
                    mouseX, mouseY, theme
                )
            } else {
                renderHitHistoryFeed(
                    guiGraphics, font, x + pad, cy, contentW,
                    viewportTop, viewportH, dummyEntityId, ClientCombatCache.getHitHistory(dummyEntityId),
                    accumulator, mouseX, mouseY, theme, onClearHistory
                )
            }

            contentH = (cy + scrollOffset) - viewportTop + 8f
        }

        scroll.updateBounds(contentH, viewportH)
        ModernUiRenderer.drawScrollbar(guiGraphics, x + width - 6f, viewportTop + 2f, viewportH - 4f, contentH, viewportH, scrollOffset, theme)
    }

    private fun renderPinnedAccumulatorCard(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        w: Float,
        acc: AccumulatorSession,
        isAccumulatorMode: Boolean,
        mx: Double,
        my: Double,
        theme: UiThemeProfile
    ): Float {
        val cardH = 38f
        val hovered = mx >= x && mx <= x + w && my >= y && my <= y + cardH
        val accent = if (isAccumulatorMode) theme.accentPrimary else theme.accentSecondary
        ModernUiRenderer.drawCard(
            guiGraphics = guiGraphics,
            x = x,
            y = y,
            width = w,
            height = cardH,
            hovered = hovered,
            focused = true,
            theme = theme,
            accentOverride = accent,
            motionKey = "pinned_accumulator_card"
        )

        val padX = 7f
        val innerW = (w - padX * 2f).coerceAtLeast(20f)

        // Row 1: Icon + "Accumulator" label (left) + Total Accumulated Damage (right, highlighted)
        val totalStr = TelemetryFormatter.fmtCompact(acc.totalDamage)
        val totalW = ModernUiRenderer.measureWidth(font, totalStr, theme)
        val titleMaxW = (innerW - totalW - 18f).coerceAtLeast(18f)
        ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.CHART, x + padX, y + 5.5f, 9f, accent, 1.2f)
        val titleLbl = ModernUiRenderer.truncateText(
            font,
            org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.acc_card_title"),
            titleMaxW,
            theme
        )
        ModernUiRenderer.drawText(guiGraphics, font, titleLbl, x + padX + 12f, y + 6f, theme.textPrimary, theme)
        ModernUiRenderer.drawText(guiGraphics, font, totalStr, x + w - padX - totalW, y + 6f, theme.semanticWarning, theme)

        // Subtle separator
        ModernUiRenderer.drawDivider(guiGraphics, x + padX, y + 19f, innerW, theme)

        // Row 2: Total hits (left) + Avg accumulated DPS (right)
        val hitsTxt = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.acc_hits_fmt", acc.hitCount)
        val dpsTxt = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.acc_dps_fmt", TelemetryFormatter.fmtCompact(acc.averageDps))
        val dpsW = ModernUiRenderer.measureWidth(font, dpsTxt, theme)
        val hitsMaxW = (innerW - dpsW - 6f).coerceAtLeast(18f)
        ModernUiRenderer.drawText(
            guiGraphics,
            font,
            ModernUiRenderer.truncateText(font, hitsTxt, hitsMaxW, theme),
            x + padX,
            y + 24f,
            theme.textSecondary,
            theme
        )
        ModernUiRenderer.drawText(
            guiGraphics,
            font,
            dpsTxt,
            x + w - padX - dpsW,
            y + 24f,
            theme.semanticSuccess,
            theme
        )

        if (hovered) {
            pendingTooltipLines = listOf(
                Component.translatable("ui.trainingdummy.preview.acc_tip_title").withStyle(ChatFormatting.AQUA),
                Component.translatable("ui.trainingdummy.preview.acc_tip_total", TelemetryFormatter.fmtExact(acc.totalDamage)).withStyle(ChatFormatting.GOLD),
                Component.translatable("ui.trainingdummy.preview.acc_tip_hits", acc.hitCount, TelemetryFormatter.fmtExact(acc.averageHit)).withStyle(ChatFormatting.WHITE),
                Component.translatable("ui.trainingdummy.preview.acc_tip_dps", TelemetryFormatter.fmtExact(acc.averageDps)).withStyle(ChatFormatting.GREEN),
                Component.translatable("ui.trainingdummy.preview.acc_tip_reset").withStyle(ChatFormatting.GRAY)
            )
        }

        return cardH
    }

    private fun renderHitHistoryFeed(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        startY: Float,
        w: Float,
        clipY: Float,
        clipH: Float,
        dummyEntityId: Int,
        history: List<HitHistoryEntry>,
        accumulator: AccumulatorSession,
        mx: Double,
        my: Double,
        theme: UiThemeProfile,
        onClearHistory: () -> Unit
    ): Float {
        var cy = startY
        val insideClip = my >= clipY && my <= clipY + clipH
        val cleanLabel = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.clean_btn")
        val cleanBtnW = (ModernUiRenderer.measureWidth(font, cleanLabel, theme) + 12f).coerceAtLeast(32f)
        val cleanBtnH = 12f
        val cleanBtnX = x + w - cleanBtnW
        val cleanBtnY = cy - 1.5f
        val canClean = history.isNotEmpty() || accumulator.hasData
        val cleanHov = canClean && insideClip && mx >= cleanBtnX && mx <= cleanBtnX + cleanBtnW && my >= cleanBtnY && my <= cleanBtnY + cleanBtnH
        val cleanT = ModernUiRenderer.animateHover("hist_clean_btn", cleanHov, speed = 16f)
        val cleanFill = if (!canClean) {
            theme.effectiveColor(theme.panelBackground)
        } else {
            UiThemeProfile.lerpColor(
                theme.effectiveColor(theme.cardBackground),
                UiThemeProfile.withOpacity(theme.semanticError, 0.22f),
                cleanT
            )
        }
        val cleanBorder = if (!canClean) {
            UiThemeProfile.withOpacity(theme.subtleBorder, 0.35f)
        } else {
            UiThemeProfile.lerpColor(
                theme.effectiveColor(theme.subtleBorder),
                theme.semanticError,
                cleanT
            )
        }
        val cleanTxtCol = if (!canClean) {
            theme.textMuted
        } else {
            UiThemeProfile.lerpColor(theme.textSecondary, theme.textPrimary, cleanT)
        }
        ModernUiRenderer.drawRoundedRect(guiGraphics, cleanBtnX, cleanBtnY, cleanBtnW, cleanBtnH, 4f, cleanFill, cleanBorder, 0.9f)
        val cleanTxtW = ModernUiRenderer.measureWidth(font, cleanLabel, theme)
        ModernUiRenderer.drawText(
            guiGraphics,
            font,
            cleanLabel,
            cleanBtnX + (cleanBtnW - cleanTxtW) * 0.5f,
            cleanBtnY + (cleanBtnH - font.lineHeight) * 0.5f + 0.5f,
            cleanTxtCol,
            theme
        )
        if (canClean) {
            clickRegions.register(cleanBtnX, cleanBtnY, cleanBtnW, cleanBtnH, x, clipY, w, clipH) {
                ClientCombatCache.clearHitHistory(dummyEntityId)
                scroll.scrollTo(0f)
                onClearHistory()
            }
        }
        if (cleanHov) {
            pendingTooltipLines = listOf(
                Component.translatable("ui.trainingdummy.preview.clean_title").withStyle(ChatFormatting.RED),
                Component.translatable("ui.trainingdummy.preview.clean_body").withStyle(ChatFormatting.GRAY)
            )
        }

        val headerMaxW = (cleanBtnX - 6f - x).coerceAtLeast(24f)
        val headerLabel = if (history.isEmpty()) {
            org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.history_empty_count")
        } else {
            org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.history_count", history.size)
        }
        ModernUiRenderer.drawText(
            guiGraphics,
            font,
            ModernUiRenderer.truncateText(font, headerLabel, headerMaxW, theme),
            x,
            cy,
            theme.textMuted,
            theme
        )
        cy += 16f

        if (history.isEmpty()) {
            val emptyH = 46f
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                x,
                cy,
                w,
                emptyH,
                UiThemeProfile.RADIUS_BUTTON_PX,
                theme.effectiveColor(theme.panelBackground),
                theme.effectiveColor(theme.subtleBorder),
                1f
            )
            val lines = font.split(
                ModernUiRenderer.styledComponent(org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.history_empty_msg"), theme),
                (w - 12f).toInt().coerceAtLeast(36)
            )
            var ty = cy + 8f
            for (line in lines.take(3)) {
                ModernUiRenderer.drawFormattedLine(guiGraphics, font, line, x + 6f, ty, theme.textSecondary, theme)
                ty += 10f
            }
            return cy + emptyH + 6f
        }

        val cardH = 32f
        history.forEachIndexed { idx, entry ->
            val countText = if (entry.count > 1) "x${entry.count}" else null
            val badgeW = if (countText != null) (ModernUiRenderer.measureWidth(font, countText, theme) + 9f).coerceAtLeast(18f) else 0f
            val badgeH = 11.5f
            val badgeX = x - 3f
            val badgeY = cy - 5.5f
            val hovBadge = countText != null && insideClip && mx >= badgeX && mx <= badgeX + badgeW && my >= badgeY && my <= badgeY + badgeH
            val hovCard = !hovBadge && insideClip && mx >= x && mx <= x + w && my >= cy && my <= cy + cardH

            ModernUiRenderer.drawCard(
                guiGraphics = guiGraphics,
                x = x,
                y = cy,
                width = w,
                height = cardH,
                hovered = hovCard || hovBadge,
                focused = idx == 0,
                theme = theme,
                accentOverride = if (entry.isCritical) theme.semanticWarning else theme.accentPrimary,
                motionKey = "hist:$idx:${entry.groupKey}"
            )

            // Weapon icon box (18x18)
            val iconBoxX = x + 5f
            val iconBoxY = cy + (cardH - 18f) * 0.5f
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                iconBoxX,
                iconBoxY,
                18f,
                18f,
                4f,
                theme.effectiveColor(theme.panelBackground),
                theme.effectiveColor(theme.subtleBorder),
                0.8f
            )
            val stack = SideResultsHudOverlay.resolveWeaponItemStack(entry.weapon)
            if (!stack.isEmpty) {
                guiGraphics.renderItem(stack, iconBoxX.toInt() + 1, iconBoxY.toInt() + 1)
            } else {
                val fallbackIcon = if (entry.weapon.isRanged) VectorIcon.BOLT else VectorIcon.SWORDS
                ModernUiRenderer.drawVectorIcon(guiGraphics, fallbackIcon, iconBoxX + 4f, iconBoxY + 4f, 10f, theme.accentPrimary)
            }

            val tx = iconBoxX + 22f
            val rightEdge = x + w - 6f

            // Top line: Weapon/Cause (left) + Final Damage (right)
            val dmgStr = "${TelemetryFormatter.fmtCompact(entry.finalDamage)}${if (entry.isCritical) " *" else ""}"
            val dmgW = ModernUiRenderer.measureWidth(font, dmgStr, theme)
            val dmgCol = when {
                entry.wasBlockedByShield -> theme.accentSecondary
                entry.isCritical -> theme.semanticWarning
                else -> theme.accentPrimary
            }
            ModernUiRenderer.drawText(guiGraphics, font, dmgStr, rightEdge - dmgW, cy + 5f, dmgCol, theme)

            val maxCauseW = (rightEdge - dmgW - 5f - tx).coerceAtLeast(18f)
            val safeCause = ModernUiRenderer.truncateText(font, entry.weapon.displayName, maxCauseW, theme)
            ModernUiRenderer.drawText(guiGraphics, font, safeCause, tx, cy + 5f, theme.textPrimary, theme)

            // Bottom line: Damage Type (full width; no xN underneath damage value)
            val maxTypeW = (rightEdge - tx).coerceAtLeast(18f)
            val safeType = ModernUiRenderer.truncateText(font, entry.damageTypeName, maxTypeW, theme)
            val typeCol = TelemetryFormatter.categoryColor(entry.damageCategory, theme)
            ModernUiRenderer.drawText(guiGraphics, font, safeType, tx, cy + 17f, typeCol, theme)

            // Floating repeat pill overlapping top-left corner (half outside, half inside)
            if (countText != null) {
                val badgeAccent = if (entry.count >= 5) theme.semanticWarning else theme.accentSecondary
                val badgeHovT = ModernUiRenderer.animateHover("hist_badge:$idx:${entry.groupKey}", hovBadge, speed = 16f)
                val badgeBg = UiThemeProfile.lerpColor(
                    UiThemeProfile.withAlpha(UiThemeProfile.lerpColor(0xFF101624.toInt(), badgeAccent, 0.24f), 0xF4),
                    UiThemeProfile.withAlpha(UiThemeProfile.lerpColor(0xFF141C2E.toInt(), badgeAccent, 0.36f), 0xFA),
                    badgeHovT
                )
                val badgeBorder = UiThemeProfile.lerpColor(
                    UiThemeProfile.withOpacity(badgeAccent, 0.88f),
                    theme.textPrimary,
                    badgeHovT * 0.35f
                )
                ModernUiRenderer.drawRoundedRect(
                    guiGraphics,
                    badgeX,
                    badgeY,
                    badgeW,
                    badgeH,
                    badgeH * 0.5f,
                    badgeBg,
                    badgeBorder,
                    1.0f
                )
                val txtW = ModernUiRenderer.measureWidth(font, countText, theme)
                ModernUiRenderer.drawText(
                    guiGraphics,
                    font,
                    countText,
                    badgeX + (badgeW - txtW) * 0.5f,
                    badgeY + (badgeH - font.lineHeight) * 0.5f + 0.5f,
                    badgeAccent,
                    theme,
                    shadow = false
                )
            }

            if (hovBadge) {
                pendingTooltipLines = listOf(
                    Component.translatable("ui.trainingdummy.preview.badge_hits_title", entry.count).withStyle(ChatFormatting.GOLD),
                    Component.translatable("ui.trainingdummy.preview.badge_hits_body", entry.count).withStyle(ChatFormatting.WHITE),
                    Component.literal("${entry.weapon.displayName} • ${entry.damageTypeName} (${TelemetryFormatter.fmtExact(entry.finalDamage)} DMG)").withStyle(ChatFormatting.GRAY)
                )
            } else if (hovCard) {
                pendingTooltipLines = buildList {
                    add(Component.literal(entry.weapon.displayName).withStyle(ChatFormatting.AQUA))
                    val critSuffix = if (entry.isCritical) " ${org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.crit_suffix")}" else ""
                    add(
                        Component.translatable(
                            "ui.trainingdummy.preview.tip_final_dmg",
                            TelemetryFormatter.fmtExact(entry.finalDamage),
                            critSuffix
                        ).withStyle(if (entry.isCritical) ChatFormatting.GOLD else ChatFormatting.WHITE)
                    )
                    add(Component.translatable("ui.trainingdummy.preview.tip_pre_mit", TelemetryFormatter.fmtExact(entry.rawDamage)).withStyle(ChatFormatting.GRAY))
                    add(Component.translatable("ui.trainingdummy.preview.tip_cause", entry.damageTypeName).withStyle(ChatFormatting.LIGHT_PURPLE))
                    if (entry.count > 1) {
                        add(Component.translatable("ui.trainingdummy.preview.badge_hits_body", entry.count).withStyle(ChatFormatting.GREEN))
                    }
                    if (entry.wasBlockedByShield) {
                        add(Component.translatable("ui.trainingdummy.preview.tip_blocked").withStyle(ChatFormatting.BLUE))
                    }
                }
            }

            cy += cardH + 7f
        }
        return cy
    }

    private fun renderHudLiveMockup(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        startY: Float,
        w: Float,
        clipY: Float,
        clipH: Float,
        live: DummyTelemetrySnapshot,
        cfg: DummyConfig,
        panelCfg: SidePanelConfig,
        mx: Double,
        my: Double,
        theme: UiThemeProfile
    ): Float {
        var cy = startY

        val snap = resolvePreviewTelemetry(live, cfg)
        val model = SideResultsHudOverlay.buildPanelModel(
            font = font,
            snap = snap,
            panelCfg = panelCfg,
            theme = theme,
            allowEmpty = true,
            minWidth = w,
            maxWidth = 300f
        ) ?: return cy

        val fitScale = min(1.0f, w / model.width.coerceAtLeast(1f))
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(x, cy, 0f)
        guiGraphics.pose().scale(fitScale, fitScale, 1f)
        val rowBounds = SideResultsHudOverlay.renderPanelModel(guiGraphics, font, model, theme, drawDropShadow = false)
        guiGraphics.pose().popPose()

        val insideClip = my >= clipY && my <= clipY + clipH
        if (insideClip && mx >= x && mx <= x + model.width * fitScale) {
            for (rb in rowBounds) {
                val ry1 = cy + rb.yTop * fitScale
                val ry2 = cy + rb.yBottom * fitScale
                if (my >= ry1 && my <= ry2) {
                    pendingTooltipLines = listOf(
                        Component.literal(rb.tooltipTitle).withStyle(ChatFormatting.AQUA),
                        Component.literal(rb.tooltipBody).withStyle(ChatFormatting.GRAY)
                    )
                    break
                }
            }
        }

        return cy + model.height * fitScale + 6f
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean =
        clickRegions.handleClick(mouseX, mouseY, button)

    fun mouseScrolled(mouseX: Double, mouseY: Double, x: Float, y: Float, width: Float, height: Float, scrollY: Double): Boolean {
        if (mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height) {
            scroll.scrollBy((-scrollY * 22.0).toFloat())
            return true
        }
        return false
    }

    private fun drawKeyValWithTooltip(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        clipY: Float,
        clipH: Float,
        mx: Double,
        my: Double,
        label: String,
        value: String,
        valueColor: Int,
        theme: UiThemeProfile,
        tooltipTitle: String,
        tooltipBody: String
    ): Float {
        val rowH = 13f
        val hov = my >= clipY && my <= clipY + clipH && mx >= x && mx <= x + width && my >= y && my < y + rowH
        if (hov) {
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                x - 2f,
                y - 1f,
                width + 4f,
                rowH - 1f,
                3f,
                UiThemeProfile.withOpacity(theme.cardHoverBackground, 0.55f)
            )
            pendingTooltipLines = listOf(
                Component.literal(tooltipTitle).withStyle(ChatFormatting.AQUA),
                Component.literal(tooltipBody).withStyle(ChatFormatting.GRAY)
            )
        }

        val vw = ModernUiRenderer.measureWidth(font, value, theme)
        val maxLblW = (width - vw - 6f).coerceAtLeast(18f)
        val safeLbl = ModernUiRenderer.truncateText(font, label, maxLblW, theme)
        ModernUiRenderer.drawText(guiGraphics, font, safeLbl, x, y, if (hov) theme.textPrimary else theme.textSecondary, theme)
        ModernUiRenderer.drawText(guiGraphics, font, value, x + width - vw, y, valueColor, theme)
        return rowH
    }

    private fun modeShortName(mode: CombatMode): String = SideResultsHudOverlay.modeLabel(mode)

    private fun anchorLabel(anchor: SidePanelAnchor): String = org.ian.trainingdummy.client.ui.ClientI18n.tr(
        when (anchor) {
            SidePanelAnchor.TOP_LEFT -> "ui.trainingdummy.hud.anchor.top_left"
            SidePanelAnchor.TOP_RIGHT -> "ui.trainingdummy.hud.anchor.top_right"
            SidePanelAnchor.BOTTOM_LEFT -> "ui.trainingdummy.hud.anchor.bottom_left"
            SidePanelAnchor.BOTTOM_RIGHT -> "ui.trainingdummy.hud.anchor.bottom_right"
            SidePanelAnchor.CUSTOM -> "ui.trainingdummy.hud.anchor.custom"
        }
    )

    private fun styleLabel(style: SidePanelVisualStyle): String = org.ian.trainingdummy.client.ui.ClientI18n.tr(
        when (style) {
            SidePanelVisualStyle.MODERN_GLASS -> "ui.trainingdummy.hud.style.dark_glass"
            SidePanelVisualStyle.COMPACT_MINIMAL -> "ui.trainingdummy.hud.style.minimal"
            SidePanelVisualStyle.BORDERLESS -> "ui.trainingdummy.hud.style.borderless"
        }
    )

    private fun resolvePreviewTelemetry(live: DummyTelemetrySnapshot, cfg: DummyConfig): DummyTelemetrySnapshot {
        if (live.lastHit != null) {
            return live.copy(config = cfg)
        }

        val sampleWin = HitRecord(
            hitId = 2L,
            timestampMs = System.currentTimeMillis(),
            attackerId = "preview",
            attackerName = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_attacker"),
            weapon = WeaponDescriptor(
                "minecraft:iron_sword",
                org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_iron_sword"),
                setOf("swords")
            ),
            breakdown = DamageBreakdownValidator.build(
                rawDamage = 6.0,
                steps = listOf(
                    DamageStep(DamageStepType.RAW_BASE, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_raw_base"), 6.0),
                    DamageStep(DamageStepType.ENCHANTMENT_OFFENSIVE, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_sharpness_v"), 3.0),
                    DamageStep(DamageStepType.STATUS_EFFECT_BONUS, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_strength_i"), 3.0),
                    DamageStep(DamageStepType.CRITICAL_MULTIPLIER, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_crit_15"), 6.0, multiplier = 1.5),
                    DamageStep(DamageStepType.ARMOR_MITIGATION, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_armor"), -4.0)
                ),
                damageType = DamageTypeDescriptor(
                    "minecraft:player_attack",
                    org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_player_attack"),
                    DamageCategory.PHYSICAL
                ),
                isCritical = true,
                criticalMultiplier = 1.5
            ),
            dummyMaxHp = cfg.tankMaxHp,
            projectileMetrics = ProjectileMetrics(
                "minecraft:arrow",
                org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_arrow"),
                24.5,
                2.85,
                420L,
                isHeadshot = true
            ),
            mimickedEntity = cfg.mimicryProfile,
            pureArmorSet = PureArmorSetStats(
                "diamond_sample",
                org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_diamond_set"),
                20.0,
                8.0,
                16.0
            )
        )

        val sampleLose = HitRecord(
            hitId = 1L,
            timestampMs = System.currentTimeMillis() - 1500L,
            attackerId = "preview",
            attackerName = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_attacker"),
            weapon = WeaponDescriptor(
                "minecraft:netherite_sword",
                org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_netherite_sword"),
                setOf("swords")
            ),
            breakdown = DamageBreakdownValidator.build(
                rawDamage = 8.0,
                steps = listOf(
                    DamageStep(DamageStepType.RAW_BASE, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_raw_base"), 8.0),
                    DamageStep(DamageStepType.ENCHANTMENT_OFFENSIVE, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_sharpness_iii"), 2.0),
                    DamageStep(DamageStepType.ARMOR_MITIGATION, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_armor"), -2.5)
                ),
                damageType = DamageTypeDescriptor(
                    "minecraft:player_attack",
                    org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.preview.sample_player_attack"),
                    DamageCategory.PHYSICAL
                ),
                isCritical = false,
                criticalMultiplier = 1.0
            ),
            dummyMaxHp = cfg.tankMaxHp
        )

        return DummyTelemetrySnapshot(
            config = cfg,
            lastHit = sampleWin,
            dpsSession = DpsSession(
                isActive = true,
                totalDamage = 148.5,
                hitCount = 9,
                currentWindowDps = 38.4,
                averageDps = 34.2,
                peakDps = 46.8,
                highestHit = sampleWin.finalDamage,
                lastHitDamage = sampleWin.finalDamage,
                combatDurationSeconds = 4.3,
                idleRemainingSeconds = (cfg.dpsInactivityResetMs / 1000.0) * 0.72
            ),
            accumulatorSession = AccumulatorSession(
                totalDamage = 312.5,
                totalRawDamage = 385.0,
                totalMitigatedDamage = 72.5,
                hitCount = 18,
                highestHit = 26.4,
                lastHitDamage = sampleWin.finalDamage,
                firstHitTimeMs = System.currentTimeMillis() - 9200L,
                lastHitTimeMs = System.currentTimeMillis()
            ),
            comparison = ComparisonSnapshot(
                entries = listOf(
                    WeaponComparisonEntry("w1", sampleWin.weapon, 5, 70.0, 14.0, 12.0, 16.0, 1.5, 89.0, 42.5, 1.0),
                    WeaponComparisonEntry("w2", sampleLose.weapon, 4, 30.0, 7.5, 7.5, 7.5, 0.0, 100.0, 28.0, 0.0)
                ),
                bestByDpsKey = "w1",
                bestByAvgHitKey = "w1"
            ),
            recentComparisonHits = listOf(sampleWin, sampleLose)
        )
    }
}
