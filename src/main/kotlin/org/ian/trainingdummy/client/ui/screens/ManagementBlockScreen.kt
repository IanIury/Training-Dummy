package org.ian.trainingdummy.client.ui.screens

import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.neoforged.neoforge.network.PacketDistributor
import org.ian.trainingdummy.client.render.ModernUiRenderer
import org.ian.trainingdummy.client.render.VectorIcon
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.client.ui.components.ClickRegionRegistry
import org.ian.trainingdummy.client.ui.components.GlassButton
import org.ian.trainingdummy.client.ui.components.GlassSlider
import org.ian.trainingdummy.core.config.RedstoneOutputType
import org.ian.trainingdummy.core.config.RedstoneRuleConfig
import org.ian.trainingdummy.core.config.RedstoneTriggerMode
import org.ian.trainingdummy.core.ui.SmoothScrollState
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.network.payloads.OpenManagementBlockScreenPayload
import org.ian.trainingdummy.platform.network.payloads.UpdateManagementBlockPayload
import kotlin.math.min
import kotlin.math.round

class ManagementBlockScreen(
    private val payload: OpenManagementBlockScreenPayload
) : Screen(Component.translatable("screen.trainingdummy.management_block")) {

    private var rule: RedstoneRuleConfig = payload.ruleConfig.coerced()
    private var lastFrameNanos = System.nanoTime()
    private var elapsedSeconds = 0f
    private val scroll = SmoothScrollState()
    private val uiRegions = ClickRegionRegistry()
    private var pendingTooltipLines: List<Component>? = null

    private lateinit var minValueSlider: GlassSlider
    private lateinit var maxValueSlider: GlassSlider
    private lateinit var thresholdSlider: GlassSlider
    private lateinit var powerSlider: GlassSlider
    private lateinit var pulseTicksSlider: GlassSlider
    private lateinit var inactivitySlider: GlassSlider

    private val allSliders: List<GlassSlider>
        get() = listOf(minValueSlider, maxValueSlider, thresholdSlider, powerSlider, pulseTicksSlider, inactivitySlider)

    private var uiScale = 1.0f
    private var vWidth = 500f
    private var vHeight = 370f

    private var modalX = 0f
    private var modalY = 0f
    private var modalW = 440f
    private var modalH = 336f
    private var bodyTop = 0f
    private var bodyBottom = 0f
    private var bodyH = 0f

    override fun init() {
        super.init()
        computeLayout()

        minValueSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.min_val"), 0.0, 500.0, rule.minValue.coerceIn(0.0, 500.0), 0, "") {
            val nextMin = round(it)
            rule = rule.copy(minValue = nextMin, maxValue = maxOf(nextMin + 1.0, rule.maxValue))
        }
        maxValueSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.max_val"), 1.0, 1000.0, rule.maxValue.coerceIn(1.0, 1000.0), 0, "") {
            val nextMax = round(it)
            rule = rule.copy(maxValue = maxOf(rule.minValue + 1.0, nextMax))
        }
        thresholdSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.threshold"), 1.0, 500.0, rule.thresholdValue.coerceIn(1.0, 500.0), 0, "") {
            rule = rule.copy(thresholdValue = round(it))
        }
        powerSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.signal_power"), 1.0, 15.0, rule.fixedSignalStrength.toDouble(), 0, "") {
            rule = rule.copy(fixedSignalStrength = round(it).toInt().coerceIn(1, 15))
        }
        pulseTicksSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.pulse_duration"), 2.0, 200.0, rule.pulseDurationTicks.toDouble(), 0, " t") {
            rule = rule.copy(pulseDurationTicks = round(it).toInt().coerceIn(2, 200))
        }
        inactivitySlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.inactivity_timeout"), 10.0, 6000.0, rule.inactivityTimeoutTicks.toDouble(), 0, " t") {
            rule = rule.copy(inactivityTimeoutTicks = round(it).toInt().coerceIn(10, 6000))
        }
    }

    private fun computeLayout() {
        uiScale = min(width / 500f, height / 370f).coerceIn(0.60f, 1.0f)
        vWidth = width / uiScale
        vHeight = height / uiScale

        modalW = (vWidth * 0.82f).coerceIn(400f, 480f).coerceAtMost((vWidth - 16f).coerceAtLeast(300f))
        modalH = (vHeight * 0.88f).coerceIn(290f, 368f).coerceAtMost((vHeight - 16f).coerceAtLeast(220f))
        modalX = (vWidth - modalW) * 0.5f
        modalY = (vHeight - modalH) * 0.5f
        bodyTop = modalY + 38f
        bodyBottom = modalY + modalH - 36f
        bodyH = (bodyBottom - bodyTop).coerceAtLeast(90f)
    }

    private var suppressSuperBackground: Boolean = false

    override fun isPauseScreen(): Boolean = false

    override fun renderBackground(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        if (suppressSuperBackground) return
        guiGraphics.fill(0, 0, width, height, ClientCombatCache.resolveUiTheme().overlayBackground)
    }

    override fun render(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val now = System.nanoTime()
        val deltaSec = ((now - lastFrameNanos) / 1_000_000_000.0f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = now
        elapsedSeconds += deltaSec
        ModernUiRenderer.beginFrame(deltaSec)

        computeLayout()
        uiRegions.clear()
        pendingTooltipLines = null
        renderBackground(guiGraphics, mouseX, mouseY, partialTick)

        val theme = ClientCombatCache.resolveUiTheme()
        ModernUiRenderer.drawAmbientParticles(guiGraphics, width, height, elapsedSeconds, theme)

        val mx = mouseX.toDouble() / uiScale.toDouble()
        val my = mouseY.toDouble() / uiScale.toDouble()

        ModernUiRenderer.withScaledUi(guiGraphics, uiScale) {
            if (theme.enableDropShadows) {
                ModernUiRenderer.drawDropShadow(guiGraphics, modalX, modalY, modalW, modalH, UiThemeProfile.RADIUS_WINDOW_PX, 8f, theme.shadowColor)
            }
            ModernUiRenderer.drawThemedBox(
                guiGraphics = guiGraphics,
                x = modalX,
                y = modalY,
                width = modalW,
                height = modalH,
                radius = UiThemeProfile.RADIUS_WINDOW_PX,
                fillColor = theme.effectiveColor(theme.panelBackground),
                borderColor = theme.effectiveColor(theme.subtleBorder),
                theme = theme,
                timeSeconds = elapsedSeconds,
                drawCustomFrame = true
            )

            // Header
            val hx = modalX + 12f
            val hy = modalY + 11f
            ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.REDSTONE, hx, hy + 1f, 11f, theme.semanticError, 1.25f)
            val rawTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.header_title")
            val title = if (theme.fontUppercaseHeaders) rawTitle.uppercase() else rawTitle
            ModernUiRenderer.drawScaledText(guiGraphics, font, title, hx + 16f, hy + 1f, theme.textPrimary, theme)

            val linkTxt = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.linked_count", payload.linkedCount)
            val pwrTxt = "PWR ${payload.currentPower}/15"
            val pwrW = ModernUiRenderer.measureWidth(font, pwrTxt, theme) + 12f
            val linkW = ModernUiRenderer.measureWidth(font, linkTxt, theme) + 12f
            val pwrX = modalX + modalW - 12f - pwrW
            val linkX = pwrX - 5f - linkW
            ModernUiRenderer.drawTagPill(guiGraphics, font, linkX, modalY + 10f, linkTxt, if (payload.linkedCount > 0) theme.accentPrimary else theme.textMuted, theme)
            ModernUiRenderer.drawTagPill(guiGraphics, font, pwrX, modalY + 10f, pwrTxt, if (payload.currentPower > 0) theme.semanticError else theme.textSecondary, theme)
            ModernUiRenderer.drawDivider(guiGraphics, modalX + 12f, modalY + 32f, modalW - 24f, theme)

            // Scrollable Body
            val scrollOffset = scroll.step(deltaSec)
            var contentH = 220f
            val cx = modalX + 12f
            val cw = modalW - 24f

            ModernUiRenderer.withScissor(guiGraphics, cx.toInt(), bodyTop.toInt(), cw.toInt(), bodyH.toInt()) {
                val cardW = cw - 6f
                val pad = 10f
                val innerW = cardW - pad * 2f
                val colGap = 6f
                val halfW = (innerW - colGap) * 0.5f
                var cy = bodyTop - scrollOffset

                // Card 1: Live Signal Meter, Trigger Mode & Output Type
                val triggerRows = computeTriggerRows(innerW)
                val card1H = pad + 19f + 6f + 22f + triggerRows.size * 20f + 16f + 22f + pad
                ModernUiRenderer.drawCard(guiGraphics, cx, cy, cardW, card1H, hovered = false, focused = false, theme = theme)
                var iy = cy + pad
                iy += ModernUiRenderer.drawCardHeader(guiGraphics, font, cx + pad, iy, innerW, VectorIcon.REDSTONE, theme.semanticError, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.card_meter"), null, theme)
                iy += 6f

                // Segmented 0..15 Redstone Signal Bar
                renderSignalMeter(guiGraphics, cx + pad, iy, innerW, payload.currentPower.coerceIn(0, 15), theme)
                if (isInsideBody(mx, my, cx + pad, iy, innerW, 18f)) {
                    pendingTooltipLines = listOf(
                        Component.translatable("ui.trainingdummy.redstone.tip.current_signal_title", payload.currentPower).withStyle(ChatFormatting.RED),
                        Component.translatable("ui.trainingdummy.redstone.tip.current_signal_body").withStyle(ChatFormatting.GRAY)
                    )
                }
                iy += 22f

                for (row in triggerRows) {
                    var bx = cx + pad
                    for ((mode, lbl, bw) in row) {
                        val hov = isInsideBody(mx, my, bx, iy, bw, 16f)
                        val accent = if (mode == RedstoneTriggerMode.SHIELD_BLOCKED) theme.accentSecondary else theme.accentPrimary
                        ModernUiRenderer.drawBadge(guiGraphics, font, bx, iy, lbl, accent, rule.triggerMode == mode, hov, theme)
                        if (hov) {
                            pendingTooltipLines = triggerTooltip(mode)
                        }
                        uiRegions.register(bx, iy, bw, 16f, cx, bodyTop, cw, bodyH) {
                            rule = rule.copy(triggerMode = mode)
                        }
                        bx += bw + 4f
                    }
                    iy += 20f
                }

                iy += 2f
                ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.output_type"), cx + pad, iy, theme.textSecondary, theme)
                iy += 12f
                var ox = cx + pad
                for (outType in RedstoneOutputType.entries) {
                    val lbl = outputTypeLabel(outType)
                    val bw = (ModernUiRenderer.measureWidth(font, lbl, theme) + 14f).coerceAtLeast(62f)
                    val hov = isInsideBody(mx, my, ox, iy, bw, 16f)
                    ModernUiRenderer.drawBadge(guiGraphics, font, ox, iy, lbl, theme.accentSecondary, rule.outputType == outType, hov, theme)
                    if (hov) {
                        pendingTooltipLines = listOf(
                            Component.literal(lbl).withStyle(ChatFormatting.AQUA),
                            Component.translatable(
                                if (outType == RedstoneOutputType.CONTINUOUS) {
                                    "ui.trainingdummy.redstone.tip.output_continuous"
                                } else {
                                    "ui.trainingdummy.redstone.tip.output_pulse"
                                }
                            ).withStyle(ChatFormatting.GRAY)
                        )
                    }
                    uiRegions.register(ox, iy, bw, 16f, cx, bodyTop, cw, bodyH) {
                        rule = rule.copy(outputType = outType)
                    }
                    ox += bw + 5f
                }
                cy += card1H + 8f

                // Card 2: Compact 2-Column Sliders for All 6 Threshold/Scaling/Timing Fields
                val card2H = pad + 19f + 6f + 3 * 28f + pad
                ModernUiRenderer.drawCard(guiGraphics, cx, cy, cardW, card2H, hovered = false, focused = false, theme = theme)
                iy = cy + pad
                iy += ModernUiRenderer.drawCardHeader(guiGraphics, font, cx + pad, iy, innerW, VectorIcon.SLIDERS, theme.accentPrimary, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.card_limits"), null, theme)
                iy += 6f

                val sliderPairs = listOf(
                    minValueSlider to maxValueSlider,
                    thresholdSlider to powerSlider,
                    pulseTicksSlider to inactivitySlider
                )
                for ((leftS, rightS) in sliderPairs) {
                    leftS.apply {
                        this.x = cx + pad
                        this.y = iy
                        this.width = halfW
                        this.minClipY = bodyTop
                        this.maxClipY = bodyBottom
                        render(guiGraphics, font, mx, my, theme)
                    }
                    if (isInsideBody(mx, my, cx + pad, iy, halfW, 24f)) {
                        pendingTooltipLines = sliderTooltip(leftS)
                    }

                    rightS.apply {
                        this.x = cx + pad + halfW + colGap
                        this.y = iy
                        this.width = halfW
                        this.minClipY = bodyTop
                        this.maxClipY = bodyBottom
                        render(guiGraphics, font, mx, my, theme)
                    }
                    if (isInsideBody(mx, my, cx + pad + halfW + colGap, iy, halfW, 24f)) {
                        pendingTooltipLines = sliderTooltip(rightS)
                    }
                    iy += 28f
                }
                cy += card2H + 4f

                contentH = (cy + scrollOffset) - bodyTop + 4f
            }

            scroll.updateBounds(contentH, bodyH)
            ModernUiRenderer.drawScrollbar(guiGraphics, cx + cw - 4f, bodyTop + 4f, bodyH - 8f, contentH, bodyH, scrollOffset, theme)

            // Footer
            ModernUiRenderer.drawDivider(guiGraphics, modalX + 12f, modalY + modalH - 32f, modalW - 24f, theme)
            val fy = modalY + modalH - 27f

            val clearW = 114f
            val clearBtn = GlassButton(cx, fy, clearW, 21f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.unlink_all"), accent = theme.semanticError, vectorIcon = VectorIcon.CLOSE) {
                PacketDistributor.sendToServer(UpdateManagementBlockPayload(payload.blockPos, rule.coerced(), clearLinks = true))
                onClose()
            }
            clearBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
            uiRegions.register(cx, fy, clearW, 21f) {
                PacketDistributor.sendToServer(UpdateManagementBlockPayload(payload.blockPos, rule.coerced(), clearLinks = true))
                onClose()
            }

            val saveW = 108f
            val cancelW = 78f
            val saveX = modalX + modalW - 12f - saveW
            val cancelX = saveX - 6f - cancelW

            val cancelBtn = GlassButton(cancelX, fy, cancelW, 21f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.cancel"), accent = theme.textSecondary, vectorIcon = VectorIcon.CLOSE) {
                onClose()
            }
            cancelBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
            uiRegions.register(cancelX, fy, cancelW, 21f) { onClose() }

            val saveBtn = GlassButton(saveX, fy, saveW, 21f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.apply_close"), accent = theme.semanticSuccess, vectorIcon = VectorIcon.CHECK) {
                PacketDistributor.sendToServer(UpdateManagementBlockPayload(payload.blockPos, rule.coerced(), clearLinks = false))
                onClose()
            }
            saveBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
            uiRegions.register(saveX, fy, saveW, 21f) {
                PacketDistributor.sendToServer(UpdateManagementBlockPayload(payload.blockPos, rule.coerced(), clearLinks = false))
                onClose()
            }
        }

        pendingTooltipLines?.let { lines ->
            guiGraphics.renderComponentTooltip(font, lines, mouseX, mouseY)
        }
        suppressSuperBackground = true
        try {
            super.render(guiGraphics, mouseX, mouseY, partialTick)
        } finally {
            suppressSuperBackground = false
        }
    }

    private fun renderSignalMeter(guiGraphics: GuiGraphics, x: Float, y: Float, w: Float, power: Int, theme: UiThemeProfile) {
        val label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.redstone.signal_label")
        val labelW = ModernUiRenderer.measureWidth(font, label, theme) + 6f
        val valStr = "$power/15"
        val valW = ModernUiRenderer.measureWidth(font, valStr, theme) + 6f

        ModernUiRenderer.drawRoundedRect(
            guiGraphics, x, y, w, 17f, UiThemeProfile.RADIUS_BUTTON_PX,
            theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BG),
            if (power > 0) UiThemeProfile.withOpacity(theme.semanticError, 0.7f) else theme.effectiveColor(theme.subtleBorder),
            1f
        )
        ModernUiRenderer.drawText(guiGraphics, font, label, x + 6f, y + 4.5f, theme.textSecondary, theme)

        val segStart = x + labelW + 4f
        val segTotalW = (w - labelW - valW - 10f).coerceAtLeast(60f)
        val gap = 2f
        val segW = ((segTotalW - gap * 14f) / 15f).coerceAtLeast(2f)
        for (i in 1..15) {
            val sx = segStart + (i - 1) * (segW + gap)
            val lit = i <= power
            val col = when {
                !lit -> theme.effectiveColor(theme.cardBackground)
                i <= 5 -> 0xFFEF4444.toInt()
                i <= 11 -> 0xFFF97316.toInt()
                else -> 0xFFFACC15.toInt()
            }
            val bdr = if (lit) 0x88FFFFFF.toInt() else theme.effectiveColor(theme.subtleBorder)
            ModernUiRenderer.drawRoundedRect(guiGraphics, sx, y + 4f, segW, 9f, 1.5f, col, bdr, 0.6f)
        }

        val valCol = if (power > 0) theme.semanticError else theme.textMuted
        ModernUiRenderer.drawText(guiGraphics, font, valStr, x + w - valW, y + 4.5f, valCol, theme)
    }

    private fun isInsideBody(mx: Double, my: Double, x: Float, y: Float, w: Float, h: Float): Boolean =
        my >= bodyTop && my <= bodyBottom && mx >= x && mx <= x + w && my >= y && my <= y + h

    private fun computeTriggerRows(maxWidth: Float): List<List<Triple<RedstoneTriggerMode, String, Float>>> {
        val rows = mutableListOf<MutableList<Triple<RedstoneTriggerMode, String, Float>>>()
        var current = mutableListOf<Triple<RedstoneTriggerMode, String, Float>>()
        var curW = 0f
        for (mode in RedstoneTriggerMode.entries) {
            val lbl = triggerLabel(mode)
            val bw = (ModernUiRenderer.measureWidth(font, lbl, null) + 14f).coerceAtLeast(54f)
            if (current.isNotEmpty() && curW + bw > maxWidth) {
                rows.add(current)
                current = mutableListOf()
                curW = 0f
            }
            current.add(Triple(mode, lbl, bw))
            curW += bw + 4f
        }
        if (current.isNotEmpty()) rows.add(current)
        return rows
    }

    private fun triggerLabel(mode: RedstoneTriggerMode): String = org.ian.trainingdummy.client.ui.ClientI18n.tr(
        when (mode) {
            RedstoneTriggerMode.DAMAGE_SCALED -> "ui.trainingdummy.redstone.trigger.damage_scaled"
            RedstoneTriggerMode.DAMAGE_THRESHOLD -> "ui.trainingdummy.redstone.trigger.damage_threshold"
            RedstoneTriggerMode.DPS_SCALED -> "ui.trainingdummy.redstone.trigger.dps_scaled"
            RedstoneTriggerMode.DPS_THRESHOLD -> "ui.trainingdummy.redstone.trigger.dps_threshold"
            RedstoneTriggerMode.TANK_SURVIVAL_PASS -> "ui.trainingdummy.redstone.trigger.tank_survival"
            RedstoneTriggerMode.TANK_LETHAL_FAIL -> "ui.trainingdummy.redstone.trigger.tank_lethal"
            RedstoneTriggerMode.COMPARISON_LEADER_CHANGED -> "ui.trainingdummy.redstone.trigger.new_leader"
            RedstoneTriggerMode.SHIELD_BLOCKED -> "ui.trainingdummy.redstone.trigger.shield_blocked"
        }
    )

    private fun triggerTooltip(mode: RedstoneTriggerMode): List<Component> = when (mode) {
        RedstoneTriggerMode.DAMAGE_SCALED -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.damage_scaled_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.redstone.tip.damage_scaled_body").withStyle(ChatFormatting.GRAY)
        )
        RedstoneTriggerMode.DAMAGE_THRESHOLD -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.damage_threshold_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.redstone.tip.damage_threshold_body").withStyle(ChatFormatting.GRAY)
        )
        RedstoneTriggerMode.DPS_SCALED -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.dps_scaled_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.redstone.tip.dps_scaled_body").withStyle(ChatFormatting.GRAY)
        )
        RedstoneTriggerMode.DPS_THRESHOLD -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.dps_threshold_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.redstone.tip.dps_threshold_body").withStyle(ChatFormatting.GRAY)
        )
        RedstoneTriggerMode.TANK_SURVIVAL_PASS -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.tank_survival_title").withStyle(ChatFormatting.GREEN),
            Component.translatable("ui.trainingdummy.redstone.tip.tank_survival_body").withStyle(ChatFormatting.GRAY)
        )
        RedstoneTriggerMode.TANK_LETHAL_FAIL -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.tank_lethal_title").withStyle(ChatFormatting.RED),
            Component.translatable("ui.trainingdummy.redstone.tip.tank_lethal_body").withStyle(ChatFormatting.GRAY)
        )
        RedstoneTriggerMode.COMPARISON_LEADER_CHANGED -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.new_leader_title").withStyle(ChatFormatting.GOLD),
            Component.translatable("ui.trainingdummy.redstone.tip.new_leader_body").withStyle(ChatFormatting.GRAY)
        )
        RedstoneTriggerMode.SHIELD_BLOCKED -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.shield_blocked_title").withStyle(ChatFormatting.LIGHT_PURPLE),
            Component.translatable("ui.trainingdummy.redstone.tip.shield_blocked_body").withStyle(ChatFormatting.GRAY)
        )
    }

    private fun outputTypeLabel(type: RedstoneOutputType): String = org.ian.trainingdummy.client.ui.ClientI18n.tr(
        when (type) {
            RedstoneOutputType.CONTINUOUS -> "ui.trainingdummy.redstone.output.continuous"
            RedstoneOutputType.PULSE -> "ui.trainingdummy.redstone.output.pulse"
        }
    )

    private fun sliderTooltip(slider: GlassSlider): List<Component> = when (slider) {
        minValueSlider -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.min_val_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.redstone.tip.min_val_body").withStyle(ChatFormatting.GRAY)
        )
        maxValueSlider -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.max_val_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.redstone.tip.max_val_body").withStyle(ChatFormatting.GRAY)
        )
        thresholdSlider -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.threshold_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.redstone.tip.threshold_body").withStyle(ChatFormatting.GRAY)
        )
        powerSlider -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.power_title").withStyle(ChatFormatting.RED),
            Component.translatable("ui.trainingdummy.redstone.tip.power_body").withStyle(ChatFormatting.GRAY)
        )
        pulseTicksSlider -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.pulse_title").withStyle(ChatFormatting.GOLD),
            Component.translatable("ui.trainingdummy.redstone.tip.pulse_body").withStyle(ChatFormatting.GRAY)
        )
        else -> listOf(
            Component.translatable("ui.trainingdummy.redstone.tip.inactivity_title").withStyle(ChatFormatting.GOLD),
            Component.translatable("ui.trainingdummy.redstone.tip.inactivity_body").withStyle(ChatFormatting.GRAY)
        )
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val mx = mouseX / uiScale.toDouble()
        val my = mouseY / uiScale.toDouble()
        if (button == 0 && my >= bodyTop && my <= bodyBottom) {
            if (allSliders.any { it.mouseClicked(mx, my, button) }) return true
        }
        if (uiRegions.handleClick(mx, my, button)) return true
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
        val mx = mouseX / uiScale.toDouble()
        if (allSliders.any { it.mouseDragged(mx) }) return true
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        allSliders.forEach { it.mouseReleased() }
        return super.mouseReleased(mouseX, mouseY, button)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        scroll.scrollBy((-scrollY * 22.0).toFloat())
        return true
    }
}
