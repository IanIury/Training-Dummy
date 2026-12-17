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
import org.ian.trainingdummy.client.ui.components.DropdownOption
import org.ian.trainingdummy.client.ui.components.GlassButton
import org.ian.trainingdummy.client.ui.components.GlassDropdown
import org.ian.trainingdummy.client.ui.components.GlassSlider
import org.ian.trainingdummy.client.ui.hud.SideResultsHudOverlay
import org.ian.trainingdummy.core.config.DisplayBlockConfig
import org.ian.trainingdummy.core.config.DisplayContentMode
import org.ian.trainingdummy.core.config.RankingCategory
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.ui.SmoothScrollState
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.network.payloads.OpenDisplayBlockScreenPayload
import org.ian.trainingdummy.platform.network.payloads.UpdateDisplayBlockPayload
import kotlin.math.min
import kotlin.math.round

class DisplayBlockScreen(
    private val payload: OpenDisplayBlockScreenPayload
) : Screen(Component.translatable("screen.trainingdummy.display_block")) {

    private var config: DisplayBlockConfig = payload.config.coerced()
    private var lastFrameNanos = System.nanoTime()
    private var elapsedSeconds = 0f
    private val scroll = SmoothScrollState()
    private val uiRegions = ClickRegionRegistry()
    private var pendingTooltipLines: List<Component>? = null

    private lateinit var contentModeDropdown: GlassDropdown<DisplayContentMode>
    private lateinit var fallbackModeDropdown: GlassDropdown<CombatMode>

    private lateinit var widthSlider: GlassSlider
    private lateinit var heightSlider: GlassSlider
    private lateinit var scaleSlider: GlassSlider
    private lateinit var offsetYSlider: GlassSlider
    private lateinit var entriesSlider: GlassSlider
    private lateinit var opacitySlider: GlassSlider
    private lateinit var pitchSlider: GlassSlider

    private val allSliders: List<GlassSlider>
        get() = listOf(widthSlider, heightSlider, scaleSlider, offsetYSlider, entriesSlider, opacitySlider, pitchSlider)

    private val allDropdowns: List<GlassDropdown<*>>
        get() = listOf(contentModeDropdown, fallbackModeDropdown)

    private var uiScale = 1.0f
    private var vWidth = 500f
    private var vHeight = 360f

    private var modalX = 0f
    private var modalY = 0f
    private var modalW = 420f
    private var modalH = 320f
    private var bodyTop = 0f
    private var bodyBottom = 0f
    private var bodyH = 0f

    override fun init() {
        super.init()
        computeLayout()

        contentModeDropdown = GlassDropdown(
            id = "display_content_mode",
            label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.mode_label"),
            options = DisplayContentMode.entries.map { DropdownOption(it, contentModeLabel(it)) },
            selectedValue = config.contentMode
        ) { chosen ->
            config = config.copy(contentMode = chosen)
        }

        fallbackModeDropdown = GlassDropdown(
            id = "display_fallback_mode",
            label = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.fallback_label"),
            options = CombatMode.entries.map { DropdownOption(it, combatModeLabel(it)) },
            selectedValue = config.fallbackCombatMode
        ) { chosen ->
            config = config.copy(fallbackCombatMode = chosen)
        }

        widthSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.width"), 0.75, 4.0, config.panelWidthBlocks.toDouble(), 2, "m") {
            config = config.copy(panelWidthBlocks = it.toFloat())
        }
        heightSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.height"), 0.5, 3.0, config.panelHeightBlocks.toDouble(), 2, "m") {
            config = config.copy(panelHeightBlocks = it.toFloat())
        }
        scaleSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.scale"), 0.5, 2.0, config.panelScale.toDouble(), 2, "x") {
            config = config.copy(panelScale = it.toFloat())
        }
        offsetYSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.offset_y"), -0.25, 2.5, config.panelOffsetYBlocks.toDouble(), 2, "m") {
            config = config.copy(panelOffsetYBlocks = it.toFloat())
        }
        entriesSlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.max_lines"), 1.0, 10.0, config.maxEntriesShown.toDouble(), 0, "") {
            config = config.copy(maxEntriesShown = round(it).toInt().coerceIn(1, 10))
        }
        opacitySlider = GlassSlider(0f, 0f, 100f, 24f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.bg_opacity"), 0.0, 1.0, config.backgroundOpacity.toDouble(), 2, "") {
            config = config.copy(backgroundOpacity = it.toFloat())
        }
        pitchSlider = GlassSlider(
            0f,
            0f,
            100f,
            24f,
            org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.pitch"),
            DisplayBlockConfig.MIN_PITCH_DEG.toDouble(),
            DisplayBlockConfig.MAX_PITCH_DEG.toDouble(),
            config.panelPitchDeg.toDouble(),
            0,
            "°"
        ) { rawDeg ->
            val snapped = round(rawDeg).coerceIn(
                DisplayBlockConfig.MIN_PITCH_DEG.toDouble(),
                DisplayBlockConfig.MAX_PITCH_DEG.toDouble()
            )
            pitchSlider.value = snapped
            config = config.copy(panelPitchDeg = snapped.toFloat())
        }
    }

    private fun computeLayout() {
        uiScale = min(width / 500f, height / 360f).coerceIn(0.60f, 1.0f)
        vWidth = width / uiScale
        vHeight = height / uiScale

        modalW = (vWidth * 0.80f).coerceIn(390f, 470f).coerceAtMost((vWidth - 16f).coerceAtLeast(300f))
        modalH = (vHeight * 0.88f).coerceIn(280f, 360f).coerceAtMost((vHeight - 16f).coerceAtLeast(220f))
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
        val openDd = allDropdowns.firstOrNull { it.isOpen }
        val popupOpen = openDd != null
        val bgMx = if (popupOpen) -10000.0 else mx
        val bgMy = if (popupOpen) -10000.0 else my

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
            ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.CUBE, hx, hy + 1f, 11f, theme.accentPrimary, 1.25f)
            val rawTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.header_title")
            val title = if (theme.fontUppercaseHeaders) rawTitle.uppercase() else rawTitle
            ModernUiRenderer.drawScaledText(guiGraphics, font, title, hx + 16f, hy + 1f, theme.textPrimary, theme)

            val linkStatus = org.ian.trainingdummy.client.ui.ClientI18n.tr(
                if (payload.hasLinkedDummy) "ui.trainingdummy.display.status_linked" else "ui.trainingdummy.display.status_unlinked"
            )
            val linkCol = if (payload.hasLinkedDummy) theme.semanticSuccess else theme.semanticWarning
            val lw = ModernUiRenderer.measureWidth(font, linkStatus, theme) + 12f
            val pillX = modalX + modalW - 12f - lw
            ModernUiRenderer.drawTagPill(guiGraphics, font, pillX, modalY + 10f, linkStatus, linkCol, theme)
            if (!popupOpen && mx >= pillX && mx <= pillX + lw && my >= modalY + 10f && my <= modalY + 24f) {
                pendingTooltipLines = listOf(
                    Component.translatable(if (payload.hasLinkedDummy) "ui.trainingdummy.display.linked_tooltip_title" else "ui.trainingdummy.display.unlinked_tooltip_title").withStyle(
                        if (payload.hasLinkedDummy) ChatFormatting.GREEN else ChatFormatting.YELLOW
                    ),
                    Component.translatable(
                        if (payload.hasLinkedDummy) "ui.trainingdummy.display.linked_tooltip_body"
                        else "ui.trainingdummy.display.unlinked_tooltip_body"
                    ).withStyle(ChatFormatting.GRAY)
                )
            }
            ModernUiRenderer.drawDivider(guiGraphics, modalX + 12f, modalY + 32f, modalW - 24f, theme)

            // Scrolled body
            val scrollOffset = scroll.step(deltaSec)
            var contentH = 180f
            val cx = modalX + 12f
            val cw = modalW - 24f

            ModernUiRenderer.withScissor(guiGraphics, cx.toInt(), bodyTop.toInt(), cw.toInt(), bodyH.toInt()) {
                val cardW = cw - 6f
                val pad = 10f
                val innerW = cardW - pad * 2f
                val colGap = 6f
                val halfW = (innerW - colGap) * 0.5f
                var cy = bodyTop - scrollOffset

                // Card 1: Conteúdo & Modo do Display
                val extraModeH = when (config.contentMode) {
                    DisplayContentMode.FOLLOW_DUMMY_MODE, DisplayContentMode.RANKING_LEADERBOARD -> 24f
                    else -> 0f
                }
                val card1H = pad + 19f + 6f + 24f + extraModeH + 24f + 13f + pad
                ModernUiRenderer.drawCard(guiGraphics, cx, cy, cardW, card1H, hovered = false, focused = false, theme = theme)
                var iy = cy + pad
                iy += ModernUiRenderer.drawCardHeader(guiGraphics, font, cx + pad, iy, innerW, VectorIcon.CUBE, theme.accentPrimary, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.card_content"), null, theme)
                iy += 6f

                contentModeDropdown.renderTrigger(guiGraphics, font, cx + pad, iy, innerW, bgMx, bgMy, bodyTop, bodyBottom, theme)
                if (!popupOpen && isInsideBody(bgMx, bgMy, cx + pad, iy, innerW, 20f)) {
                    pendingTooltipLines = listOf(
                        Component.translatable("ui.trainingdummy.display.content_mode_title").withStyle(ChatFormatting.AQUA),
                        Component.literal(contentModeDesc(config.contentMode)).withStyle(ChatFormatting.GRAY)
                    )
                }
                iy += 24f

                when (config.contentMode) {
                    DisplayContentMode.FOLLOW_DUMMY_MODE -> {
                        fallbackModeDropdown.renderTrigger(guiGraphics, font, cx + pad, iy, innerW, bgMx, bgMy, bodyTop, bodyBottom, theme)
                        if (!popupOpen && isInsideBody(bgMx, bgMy, cx + pad, iy, innerW, 20f)) {
                            pendingTooltipLines = listOf(
                                Component.translatable("ui.trainingdummy.display.fallback_label").withStyle(ChatFormatting.AQUA),
                                Component.translatable("ui.trainingdummy.display.fallback_desc").withStyle(ChatFormatting.GRAY)
                            )
                        }
                        iy += 24f
                    }
                    DisplayContentMode.RANKING_LEADERBOARD -> {
                        val catLbl = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.category_prefix")
                        ModernUiRenderer.drawText(guiGraphics, font, catLbl, cx + pad, iy + 4f, theme.textSecondary, theme)
                        var rx = cx + pad + ModernUiRenderer.measureWidth(font, catLbl, theme) + 8f
                        for (cat in RankingCategory.entries) {
                            val lbl = when (cat) {
                                RankingCategory.SINGLE_HIT -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.cat_single_hit")
                                RankingCategory.DPS -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.cat_dps")
                                RankingCategory.TANK_SURVIVAL -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.cat_tank")
                            }
                            val bw = (ModernUiRenderer.measureWidth(font, lbl, theme) + 14f).coerceAtLeast(44f)
                            val hov = isInsideBody(bgMx, bgMy, rx, iy, bw, 16f)
                            ModernUiRenderer.drawBadge(guiGraphics, font, rx, iy, lbl, theme.accentSecondary, config.rankingCategory == cat, hov, theme)
                            uiRegions.register(rx, iy, bw, 16f, cx, bodyTop, cw, bodyH) {
                                config = config.copy(rankingCategory = cat)
                            }
                            rx += bw + 5f
                        }
                        iy += 24f
                    }
                    else -> {}
                }

                val hdrHov = isInsideBody(bgMx, bgMy, cx + pad, iy, halfW, 20f)
                ModernUiRenderer.drawPillToggle(guiGraphics, font, cx + pad, iy, halfW, 20f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.show_header"), config.showHeader, hdrHov, theme)
                if (hdrHov) {
                    pendingTooltipLines = listOf(
                        Component.translatable("ui.trainingdummy.display.show_header_title").withStyle(ChatFormatting.AQUA),
                        Component.translatable("ui.trainingdummy.display.show_header_desc").withStyle(ChatFormatting.GRAY)
                    )
                }
                uiRegions.register(cx + pad, iy, halfW, 20f, cx, bodyTop, cw, bodyH) {
                    config = config.copy(showHeader = !config.showHeader)
                }

                val themeX = cx + pad + halfW + colGap
                val themeHov = isInsideBody(bgMx, bgMy, themeX, iy, halfW, 20f)
                ModernUiRenderer.drawPillToggle(guiGraphics, font, themeX, iy, halfW, 20f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.dummy_theme"), config.useLinkedDummyTheme, themeHov, theme)
                if (themeHov) {
                    pendingTooltipLines = listOf(
                        Component.translatable("ui.trainingdummy.display.dummy_theme_title").withStyle(ChatFormatting.LIGHT_PURPLE),
                        Component.translatable("ui.trainingdummy.display.dummy_theme_on").withStyle(ChatFormatting.GRAY),
                        Component.translatable("ui.trainingdummy.display.dummy_theme_off").withStyle(ChatFormatting.YELLOW)
                    )
                }
                uiRegions.register(themeX, iy, halfW, 20f, cx, bodyTop, cw, bodyH) {
                    config = config.copy(useLinkedDummyTheme = !config.useLinkedDummyTheme)
                }
                iy += 24f

                val themeNote = org.ian.trainingdummy.client.ui.ClientI18n.tr(
                    if (config.useLinkedDummyTheme) "ui.trainingdummy.display.theme_note_inherit"
                    else "ui.trainingdummy.display.theme_note_default"
                )
                ModernUiRenderer.drawText(guiGraphics, font, ModernUiRenderer.truncateText(font, themeNote, innerW, theme), cx + pad, iy, theme.textMuted, theme)
                cy += card1H + 8f

                // Card 2: Dimensões, Escala, Opacidade & Inclinação (Compact 2-Column Grid)
                val card2H = pad + 19f + 6f + 4 * 28f + pad
                ModernUiRenderer.drawCard(guiGraphics, cx, cy, cardW, card2H, hovered = false, focused = false, theme = theme)
                iy = cy + pad
                iy += ModernUiRenderer.drawCardHeader(guiGraphics, font, cx + pad, iy, innerW, VectorIcon.SLIDERS, theme.accentSecondary, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.display.card_dimensions"), null, theme)
                iy += 6f

                val sliderPairs = listOf(
                    widthSlider to heightSlider,
                    scaleSlider to offsetYSlider,
                    entriesSlider to opacitySlider
                )
                for ((leftS, rightS) in sliderPairs) {
                    leftS.apply {
                        this.x = cx + pad
                        this.y = iy
                        this.width = halfW
                        this.minClipY = bodyTop
                        this.maxClipY = bodyBottom
                        render(guiGraphics, font, bgMx, bgMy, theme)
                    }
                    if (!popupOpen && isInsideBody(bgMx, bgMy, cx + pad, iy, halfW, 24f)) {
                        pendingTooltipLines = sliderTooltip(leftS)
                    }

                    rightS.apply {
                        this.x = cx + pad + halfW + colGap
                        this.y = iy
                        this.width = halfW
                        this.minClipY = bodyTop
                        this.maxClipY = bodyBottom
                        render(guiGraphics, font, bgMx, bgMy, theme)
                    }
                    if (!popupOpen && isInsideBody(bgMx, bgMy, cx + pad + halfW + colGap, iy, halfW, 24f)) {
                        pendingTooltipLines = sliderTooltip(rightS)
                    }
                    iy += 28f
                }

                // Full-width Pitch (Inclinação) slider
                pitchSlider.apply {
                    this.x = cx + pad
                    this.y = iy
                    this.width = innerW
                    this.minClipY = bodyTop
                    this.maxClipY = bodyBottom
                    render(guiGraphics, font, bgMx, bgMy, theme)
                }
                if (!popupOpen && isInsideBody(bgMx, bgMy, cx + pad, iy, innerW, 24f)) {
                    pendingTooltipLines = sliderTooltip(pitchSlider)
                }
                iy += 28f
                cy += card2H + 4f

                contentH = (cy + scrollOffset) - bodyTop + 4f
            }

            scroll.updateBounds(contentH, bodyH)
            ModernUiRenderer.drawScrollbar(guiGraphics, cx + cw - 4f, bodyTop + 4f, bodyH - 8f, contentH, bodyH, scrollOffset, theme)

            // Footer
            ModernUiRenderer.drawDivider(guiGraphics, modalX + 12f, modalY + modalH - 32f, modalW - 24f, theme)
            val fy = modalY + modalH - 27f
            val saveW = 108f
            val cancelW = 84f
            val saveX = modalX + modalW - 12f - saveW
            val cancelX = saveX - 6f - cancelW

            var kx = modalX + 12f
            val kw = ModernUiRenderer.drawKeycap(guiGraphics, font, kx, fy + 4f, "ESC", theme)
            kx += kw + 4f
            if (kx + 44f < cancelX - 6f) {
                ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.close"), kx, fy + 7f, theme.textMuted, theme)
            }

            val cancelBtn = GlassButton(cancelX, fy, cancelW, 21f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.cancel"), accent = theme.textSecondary, vectorIcon = VectorIcon.CLOSE) {
                onClose()
            }
            cancelBtn.render(guiGraphics, font, bgMx, bgMy, deltaSec, theme)
            uiRegions.register(cancelX, fy, cancelW, 21f) { onClose() }

            val saveBtn = GlassButton(saveX, fy, saveW, 21f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.apply_close"), accent = theme.semanticSuccess, vectorIcon = VectorIcon.CHECK) {
                PacketDistributor.sendToServer(UpdateDisplayBlockPayload(payload.blockPos, config.coerced()))
                onClose()
            }
            saveBtn.render(guiGraphics, font, bgMx, bgMy, deltaSec, theme)
            uiRegions.register(saveX, fy, saveW, 21f) {
                PacketDistributor.sendToServer(UpdateDisplayBlockPayload(payload.blockPos, config.coerced()))
                onClose()
            }

            // Floating dropdown popup rendered LAST at Z = 400f
            openDd?.renderPopup(guiGraphics, font, mx, my, vHeight, deltaSec, theme)
        }

        if (!popupOpen) {
            pendingTooltipLines?.let { lines ->
                guiGraphics.renderComponentTooltip(font, lines, mouseX, mouseY)
            }
        }
        suppressSuperBackground = true
        try {
            super.render(guiGraphics, mouseX, mouseY, partialTick)
        } finally {
            suppressSuperBackground = false
        }
    }

    private fun isInsideBody(mx: Double, my: Double, x: Float, y: Float, w: Float, h: Float): Boolean =
        my >= bodyTop && my <= bodyBottom && mx >= x && mx <= x + w && my >= y && my <= y + h

    private fun sliderTooltip(slider: GlassSlider): List<Component> = when (slider) {
        widthSlider -> listOf(
            Component.translatable("ui.trainingdummy.display.tip.width_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.display.tip.width_body").withStyle(ChatFormatting.GRAY)
        )
        heightSlider -> listOf(
            Component.translatable("ui.trainingdummy.display.tip.height_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.display.tip.height_body").withStyle(ChatFormatting.GRAY)
        )
        scaleSlider -> listOf(
            Component.translatable("ui.trainingdummy.display.tip.scale_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.display.tip.scale_body").withStyle(ChatFormatting.GRAY)
        )
        offsetYSlider -> listOf(
            Component.translatable("ui.trainingdummy.display.tip.offset_y_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.display.tip.offset_y_body").withStyle(ChatFormatting.GRAY)
        )
        entriesSlider -> listOf(
            Component.translatable("ui.trainingdummy.display.tip.max_lines_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.display.tip.max_lines_body").withStyle(ChatFormatting.GRAY)
        )
        pitchSlider -> listOf(
            Component.translatable("ui.trainingdummy.display.tip.pitch_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.display.tip.pitch_body").withStyle(ChatFormatting.GRAY)
        )
        else -> listOf(
            Component.translatable("ui.trainingdummy.display.tip.bg_opacity_title").withStyle(ChatFormatting.AQUA),
            Component.translatable("ui.trainingdummy.display.tip.bg_opacity_body").withStyle(ChatFormatting.GRAY)
        )
    }

    private fun contentModeLabel(mode: DisplayContentMode): String = org.ian.trainingdummy.client.ui.ClientI18n.tr(
        when (mode) {
            DisplayContentMode.FOLLOW_DUMMY_MODE -> "ui.trainingdummy.display.mode.follow"
            DisplayContentMode.DAMAGE_BREAKDOWN -> "ui.trainingdummy.display.mode.breakdown"
            DisplayContentMode.DPS_SUMMARY -> "ui.trainingdummy.display.mode.dps"
            DisplayContentMode.ACCUMULATOR_SUMMARY -> "ui.trainingdummy.display.mode.accumulator"
            DisplayContentMode.COMPARISON_TOP -> "ui.trainingdummy.display.mode.comparison"
            DisplayContentMode.TANK_SURVIVAL -> "ui.trainingdummy.display.mode.tank"
            DisplayContentMode.RANKING_LEADERBOARD -> "ui.trainingdummy.display.mode.ranking"
        }
    )

    private fun contentModeDesc(mode: DisplayContentMode): String = org.ian.trainingdummy.client.ui.ClientI18n.tr(
        when (mode) {
            DisplayContentMode.FOLLOW_DUMMY_MODE -> "ui.trainingdummy.display.mode_desc.follow"
            DisplayContentMode.DAMAGE_BREAKDOWN -> "ui.trainingdummy.display.mode_desc.breakdown"
            DisplayContentMode.DPS_SUMMARY -> "ui.trainingdummy.display.mode_desc.dps"
            DisplayContentMode.ACCUMULATOR_SUMMARY -> "ui.trainingdummy.display.mode_desc.accumulator"
            DisplayContentMode.COMPARISON_TOP -> "ui.trainingdummy.display.mode_desc.comparison"
            DisplayContentMode.TANK_SURVIVAL -> "ui.trainingdummy.display.mode_desc.tank"
            DisplayContentMode.RANKING_LEADERBOARD -> "ui.trainingdummy.display.mode_desc.ranking"
        }
    )

    private fun combatModeLabel(mode: CombatMode): String = SideResultsHudOverlay.modeLabel(mode)

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val mx = mouseX / uiScale.toDouble()
        val my = mouseY / uiScale.toDouble()

        val openDd = allDropdowns.firstOrNull { it.isOpen }
        if (openDd != null) {
            if (openDd.mouseClicked(mx, my, button)) {
                return true
            }
            for (dd in allDropdowns) {
                if (dd !== openDd && dd.mouseClicked(mx, my, button)) {
                    allDropdowns.forEach { if (it !== dd) it.dismiss() }
                    return true
                }
            }
            allDropdowns.forEach { it.dismiss() }
            return true
        }

        for (dd in allDropdowns) {
            if (dd.mouseClicked(mx, my, button)) {
                allDropdowns.forEach { if (it !== dd) it.dismiss() }
                return true
            }
        }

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
        val mx = mouseX / uiScale.toDouble()
        val my = mouseY / uiScale.toDouble()
        val openDd = allDropdowns.firstOrNull { it.isOpen }
        if (openDd != null) {
            openDd.mouseScrolled(mx, my, scrollY)
            return true
        }
        scroll.scrollBy((-scrollY * 22.0).toFloat())
        return true
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (keyCode == 256) {
            val openDd = allDropdowns.firstOrNull { it.isOpen }
            if (openDd != null) {
                openDd.dismiss()
                return true
            }
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun onClose() {
        allDropdowns.forEach { it.dismiss() }
        super.onClose()
    }
}
