package org.ian.trainingdummy.client.ui.screens

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.neoforged.neoforge.network.PacketDistributor
import org.ian.trainingdummy.client.render.ModernUiRenderer
import org.ian.trainingdummy.client.render.VectorIcon
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.client.state.PlayerSkinHeadCache
import org.ian.trainingdummy.client.ui.components.ClickRegionRegistry
import org.ian.trainingdummy.client.ui.components.ContextPopover
import org.ian.trainingdummy.client.ui.components.GlassButton
import org.ian.trainingdummy.client.ui.components.PopoverAction
import org.ian.trainingdummy.client.ui.components.TelemetryFormatter
import org.ian.trainingdummy.client.ui.hud.SideResultsHudOverlay
import org.ian.trainingdummy.core.model.WeaponDescriptor
import org.ian.trainingdummy.core.config.RankingCategory
import org.ian.trainingdummy.core.config.RankingFilter
import org.ian.trainingdummy.core.engine.DpsRankingEntry
import org.ian.trainingdummy.core.engine.RankingEngine
import org.ian.trainingdummy.core.engine.SingleHitRankingEntry
import org.ian.trainingdummy.core.engine.TankRankingEntry
import org.ian.trainingdummy.core.ui.SmoothScrollState
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.network.payloads.RequestRankingsPayload
import kotlin.math.min

/**
 * Dedicated 3-Zone Dark Glass Rankings screen:
 * Zone 1 (Left): Categories, Mimicry toggle, player search, weapon category tags
 * Zone 2 (Center): Scissored leaderboard cards with player heads + compact numbers + right-click ContextPopover
 * Zone 3 (Right): Selected entry Inspector (with exact precision numbers) + Pure-Armor Tank Rule card
 */
class RankingScreen(
    private val parentScreen: Screen?,
    initialFilter: RankingFilter = RankingFilter()
) : Screen(Component.translatable("screen.trainingdummy.rankings")) {

    private var filter: RankingFilter = initialFilter
    private var playerSearchText: String = initialFilter.playerNameQuery ?: ""
    private var searchFocused: Boolean = false
    private var searchEditBox: EditBox? = null
    private var selectedIndex: Int = 0

    private val sidebarScroll = SmoothScrollState()
    private val listScroll = SmoothScrollState()
    private val inspectorScroll = SmoothScrollState()
    private val uiRegions = ClickRegionRegistry()
    private var activePopover: ContextPopover? = null
    private var pendingTooltipLines: List<Component>? = null

    private var lastFrameNanos = System.nanoTime()
    private var elapsedSeconds = 0f

    private var uiScale = 1.0f
    private var vWidth = 660f
    private var vHeight = 400f

    private var modalX = 0f
    private var modalY = 0f
    private var modalW = 0f
    private var modalH = 0f

    private var bodyTop = 0f
    private var bodyBottom = 0f
    private var bodyH = 0f
    private var sidebarX = 0f
    private var sidebarW = 0f
    private var centerX = 0f
    private var centerW = 0f
    private var rightX = 0f
    private var rightW = 0f

    override fun init() {
        super.init()
        computeLayout()
        initSearchEditBox()
        requestData()
    }

    private fun initSearchEditBox() {
        val box = object : EditBox(font, 0, 0, 100, 18, Component.translatable("ui.trainingdummy.rank.player")) {
            override fun renderWidget(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {}
            override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean = false
            override fun canConsumeInput(): Boolean = searchFocused && active
        }
        box.setMaxLength(64)
        box.isBordered = false
        box.isVisible = true
        box.setEditable(true)
        box.value = playerSearchText
        box.isFocused = searchFocused
        searchEditBox = box
        addWidget(box)
        if (searchFocused) setFocused(box)
    }

    private fun setPlayerSearchFocus(focused: Boolean) {
        searchFocused = focused
        val box = searchEditBox ?: return
        box.isFocused = focused
        if (focused) {
            if (box.value != playerSearchText) box.value = playerSearchText
            setFocused(box)
        } else if (getFocused() === box) {
            setFocused(null)
        }
    }

    private fun computeLayout() {
        uiScale = min(width / 660f, height / 400f).coerceIn(0.56f, 1.0f)
        vWidth = width / uiScale
        vHeight = height / uiScale

        modalW = (vWidth * 0.92f).coerceIn(560f, 740f).coerceAtMost((vWidth - 10f).coerceAtLeast(360f))
        modalH = (vHeight * 0.90f).coerceIn(340f, 440f).coerceAtMost((vHeight - 10f).coerceAtLeast(260f))
        modalX = (vWidth - modalW) * 0.5f
        modalY = (vHeight - modalH) * 0.5f

        val pad = 12f
        val gap = 8f
        bodyTop = modalY + 38f
        bodyBottom = modalY + modalH - 36f
        bodyH = (bodyBottom - bodyTop).coerceAtLeast(100f)

        sidebarW = maxOf(122f, (font.width(org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.filter_mimicry_measure")) + 52f)).coerceAtMost(148f)
        rightW = (modalW * 0.28f).coerceIn(158f, 214f)
        if (modalW - pad * 2f - gap * 2f - sidebarW - rightW < 180f) {
            rightW = (modalW - pad * 2f - gap * 2f - sidebarW - 180f).coerceAtLeast(144f)
        }
        sidebarX = modalX + pad
        centerX = sidebarX + sidebarW + gap
        centerW = (modalW - pad * 2f - gap * 2f - sidebarW - rightW).coerceAtLeast(160f)
        rightX = centerX + centerW + gap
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
        val popupOpen = activePopover != null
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

            renderHeader(guiGraphics, bgMx, bgMy, deltaSec, theme)
            ModernUiRenderer.drawDivider(guiGraphics, modalX + 12f, modalY + 32f, modalW - 24f, theme)

            renderSidebarFilters(guiGraphics, bgMx, bgMy, deltaSec, theme)
            renderCenterLeaderboard(guiGraphics, bgMx, bgMy, deltaSec, theme)
            renderRightInspector(guiGraphics, deltaSec, theme)

            ModernUiRenderer.drawDivider(guiGraphics, modalX + 12f, modalY + modalH - 32f, modalW - 24f, theme)
            renderFooter(guiGraphics, bgMx, bgMy, deltaSec, theme)

            activePopover?.render(guiGraphics, font, mx, my, theme)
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

    private fun renderHeader(guiGraphics: GuiGraphics, mx: Double, my: Double, deltaSec: Float, theme: UiThemeProfile) {
        val hx = modalX + 12f
        val hy = modalY + 10f
        val rawTitle = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.header_title")
        val title = if (theme.fontUppercaseHeaders) rawTitle.uppercase() else rawTitle
        ModernUiRenderer.drawScaledText(guiGraphics, font, title, hx, hy + 2f, theme.textPrimary, theme)

        var px = hx + ModernUiRenderer.measureWidth(font, title, theme) * theme.fontScale + 10f
        val catLabel = when (filter.category) {
            RankingCategory.SINGLE_HIT -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.cat_single_hit")
            RankingCategory.DPS -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.cat_dps")
            RankingCategory.TANK_SURVIVAL -> org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.cat_tank")
        }
        px += ModernUiRenderer.drawTagPill(guiGraphics, font, px, hy, catLabel, theme.accentPrimary, theme) + 4f
        if (filter.category == RankingCategory.SINGLE_HIT && !filter.includeMimicryTargets) {
            px += ModernUiRenderer.drawTagPill(guiGraphics, font, px, hy, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.pill_target_default"), theme.semanticSuccess, theme) + 4f
        }
        if (!filter.weaponCategoryTag.isNullOrBlank()) {
            px += ModernUiRenderer.drawTagPill(guiGraphics, font, px, hy, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.pill_weapon", filter.weaponCategoryTag!!), theme.accentSecondary, theme) + 4f
        }
        if (!filter.playerNameQuery.isNullOrBlank()) {
            px += ModernUiRenderer.drawTagPill(guiGraphics, font, px, hy, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.pill_player", filter.playerNameQuery!!), theme.semanticSuccess, theme) + 4f
        }
        val refreshLabel = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.refresh")
        val refreshW = (ModernUiRenderer.measureWidth(font, refreshLabel, theme) + 28f).coerceAtLeast(86f)
        val refreshX = modalX + modalW - 12f - refreshW

        if (ClientCombatCache.latestRankings?.isLocked == true) {
            px += ModernUiRenderer.drawTagPill(guiGraphics, font, px, hy, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.pill_locked"), theme.semanticError, theme) + 4f
        }
        val minDmg = ClientCombatCache.latestRankings?.minBaseDamageForRank ?: 0.0
        if (minDmg > 0.0) {
            val minLabel = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.pill_min_dmg", TelemetryFormatter.fmtCompact(minDmg))
            val minPillW = ModernUiRenderer.measureWidth(font, minLabel, theme) + 12f
            if (px + minPillW < refreshX - 6f) {
                ModernUiRenderer.drawTagPill(guiGraphics, font, px, hy, minLabel, theme.semanticWarning, theme)
                if (mx >= px && mx <= px + minPillW && my >= hy && my <= hy + 14f) {
                    pendingTooltipLines = listOf(
                        Component.translatable("ui.trainingdummy.rank.tip.min_dmg_title").withStyle(ChatFormatting.GOLD),
                        Component.translatable("ui.trainingdummy.rank.tip.min_dmg_body", TelemetryFormatter.fmtExact(minDmg)).withStyle(ChatFormatting.GRAY)
                    )
                }
            }
        }
        val refreshBtn = GlassButton(refreshX, modalY + 7f, refreshW, 20f, refreshLabel, accent = theme.accentPrimary, vectorIcon = VectorIcon.REFRESH) {
            requestData()
        }
        refreshBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        uiRegions.register(refreshX, modalY + 7f, refreshW, 20f) { requestData() }
    }

    private fun renderSidebarFilters(guiGraphics: GuiGraphics, mx: Double, my: Double, deltaSec: Float, theme: UiThemeProfile) {
        ModernUiRenderer.drawCard(guiGraphics, sidebarX, bodyTop, sidebarW, bodyH, hovered = false, focused = false, theme = theme)

        val scrollOffset = sidebarScroll.step(deltaSec)
        var contentH = 140f
        val pad = 8f
        val innerW = sidebarW - pad * 2f - 4f

        ModernUiRenderer.withScissor(guiGraphics, sidebarX.toInt() + 2, bodyTop.toInt() + 2, sidebarW.toInt() - 4, bodyH.toInt() - 4) {
            var cy = bodyTop + pad - scrollOffset

            ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.category"), sidebarX + pad, cy, theme.textSecondary, theme)
            cy += 12f

            val cats = listOf(
                Triple(RankingCategory.SINGLE_HIT, VectorIcon.SWORDS, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.cat_single_hit")),
                Triple(RankingCategory.DPS, VectorIcon.BOLT, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.cat_best_dps")),
                Triple(RankingCategory.TANK_SURVIVAL, VectorIcon.SHIELD, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.cat_tank"))
            )
            for ((cat, icon, lbl) in cats) {
                val active = filter.category == cat
                val hov = mx >= sidebarX + pad && mx <= sidebarX + pad + innerW && my >= cy && my <= cy + 20f && my >= bodyTop && my <= bodyBottom
                val hovT = ModernUiRenderer.animateHover("rank_cat:${cat.name}", hov, speed = 16f, deltaSeconds = deltaSec)
                val bg = if (active) {
                    UiThemeProfile.withOpacity(theme.accentPrimary, 0.22f)
                } else {
                    UiThemeProfile.lerpColor(theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BG), theme.effectiveColor(theme.cardHoverBackground), hovT)
                }
                val border = if (active) {
                    theme.accentPrimary
                } else {
                    UiThemeProfile.lerpColor(theme.effectiveColor(theme.subtleBorder), UiThemeProfile.withOpacity(theme.accentPrimary, 0.55f), hovT)
                }
                ModernUiRenderer.drawRoundedRect(guiGraphics, sidebarX + pad, cy, innerW, 20f, UiThemeProfile.RADIUS_BUTTON_PX, bg, border, 1f)
                ModernUiRenderer.drawVectorIcon(guiGraphics, icon, sidebarX + pad + 5f, cy + 5.5f, 9f, if (active) theme.accentPrimary else theme.textSecondary, 1.15f)
                ModernUiRenderer.drawText(guiGraphics, font, ModernUiRenderer.truncateText(font, lbl, innerW - 22f, theme), sidebarX + pad + 17f, cy + 6f, if (active) theme.textPrimary else theme.textSecondary, theme)
                uiRegions.register(sidebarX + pad, cy, innerW, 20f, sidebarX, bodyTop, sidebarW, bodyH) {
                    filter = filter.copy(category = cat)
                    selectedIndex = 0
                    listScroll.scrollTo(0f)
                    requestData()
                }
                cy += 23f
            }

            if (filter.category == RankingCategory.SINGLE_HIT) {
                val mimHov = mx >= sidebarX + pad && mx <= sidebarX + pad + innerW && my >= cy && my <= cy + 19f && my >= bodyTop && my <= bodyBottom
                ModernUiRenderer.drawPillToggle(guiGraphics, font, sidebarX + pad, cy, innerW, 19f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.mimicry_toggle"), filter.includeMimicryTargets, mimHov, theme)
                if (mimHov) {
                    pendingTooltipLines = listOf(
                        Component.translatable("ui.trainingdummy.rank.tip.mimicry_title").withStyle(ChatFormatting.AQUA),
                        Component.translatable("ui.trainingdummy.rank.tip.mimicry_off").withStyle(ChatFormatting.GRAY),
                        Component.translatable("ui.trainingdummy.rank.tip.mimicry_on").withStyle(ChatFormatting.YELLOW)
                    )
                }
                uiRegions.register(sidebarX + pad, cy, innerW, 19f, sidebarX, bodyTop, sidebarW, bodyH) {
                    filter = filter.copy(includeMimicryTargets = !filter.includeMimicryTargets)
                    selectedIndex = 0
                    listScroll.scrollTo(0f)
                    requestData()
                }
                cy += 23f
            }

            cy += 2f
            ModernUiRenderer.drawDivider(guiGraphics, sidebarX + pad, cy, innerW, theme)
            cy += 6f

            ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.player"), sidebarX + pad, cy, theme.textSecondary, theme)
            cy += 11f
            val searchBorder = if (searchFocused) theme.accentPrimary else theme.effectiveColor(theme.subtleBorder)
            ModernUiRenderer.drawRoundedRect(guiGraphics, sidebarX + pad, cy, innerW, 18f, UiThemeProfile.RADIUS_BUTTON_PX, theme.effectiveColor(theme.panelBackground), searchBorder, 1f)
            val searchDisp = if (playerSearchText.isEmpty() && !searchFocused) org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.search_hint") else playerSearchText
            val searchCol = if (playerSearchText.isEmpty() && !searchFocused) theme.textMuted else theme.textPrimary
            ModernUiRenderer.drawText(guiGraphics, font, ModernUiRenderer.truncateText(font, searchDisp, innerW - 10f, theme), sidebarX + pad + 5f, cy + 5f, searchCol, theme)
            uiRegions.register(sidebarX + pad, cy, innerW, 18f, sidebarX, bodyTop, sidebarW, bodyH) {
                setPlayerSearchFocus(true)
            }
            cy += 24f

            if (filter.category != RankingCategory.TANK_SURVIVAL) {
                ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.weapon_tag"), sidebarX + pad, cy, theme.textSecondary, theme)
                cy += 12f

                val rawTags = ClientCombatCache.latestRankings?.availableWeaponTags
                    ?: listOf("all", "swords", "axes", "hoes", "mace", "bows", "crossbows", "tridents")
                val availableTags = buildList {
                    add("all")
                    for (raw in rawTags) {
                        if (raw.equals("all", ignoreCase = true)) continue
                        val clean = RankingEngine.cleanWeaponTag(raw) ?: continue
                        if (none { it.equals(clean, ignoreCase = true) }) add(clean)
                    }
                }
                for (tag in availableTags) {
                    val active = (tag == "all" && filter.weaponCategoryTag.isNullOrBlank()) ||
                        tag.equals(filter.weaponCategoryTag, ignoreCase = true)
                    val label = if (tag == "all") org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.all_weapons") else tag
                    val hov = mx >= sidebarX + pad && mx <= sidebarX + pad + innerW && my >= cy && my <= cy + 16f && my >= bodyTop && my <= bodyBottom
                    val hovT = ModernUiRenderer.animateHover("rank_tag:$tag", hov, speed = 16f, deltaSeconds = deltaSec)
                    val fill = if (active) {
                        UiThemeProfile.withOpacity(theme.accentSecondary, 0.25f)
                    } else {
                        UiThemeProfile.lerpColor(theme.effectiveColor(theme.panelBackground), theme.effectiveColor(theme.cardHoverBackground), hovT)
                    }
                    val bdr = if (active) {
                        theme.accentSecondary
                    } else {
                        UiThemeProfile.lerpColor(theme.effectiveColor(theme.subtleBorder), theme.accentSecondary, hovT)
                    }
                    ModernUiRenderer.drawRoundedRect(guiGraphics, sidebarX + pad, cy, innerW, 16f, UiThemeProfile.RADIUS_BADGE_PX, fill, bdr, 1f)
                    ModernUiRenderer.drawText(guiGraphics, font, ModernUiRenderer.truncateText(font, label, innerW - 10f, theme), sidebarX + pad + 5f, cy + 4f, if (active) theme.accentSecondary else theme.textSecondary, theme)
                    uiRegions.register(sidebarX + pad, cy, innerW, 16f, sidebarX, bodyTop, sidebarW, bodyH) {
                        filter = filter.copy(weaponCategoryTag = if (tag == "all") null else tag)
                        selectedIndex = 0
                        listScroll.scrollTo(0f)
                        requestData()
                    }
                    cy += 19f
                }
            }

            cy += 4f
            val resetBtn = GlassButton(sidebarX + pad, cy, innerW, 19f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.clear_filters"), accent = theme.semanticWarning) {
                playerSearchText = ""
                searchEditBox?.value = ""
                setPlayerSearchFocus(false)
                filter = RankingFilter(category = filter.category)
                selectedIndex = 0
                requestData()
            }
            resetBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
            uiRegions.register(sidebarX + pad, cy, innerW, 19f, sidebarX, bodyTop, sidebarW, bodyH) {
                playerSearchText = ""
                searchEditBox?.value = ""
                setPlayerSearchFocus(false)
                filter = RankingFilter(category = filter.category)
                selectedIndex = 0
                requestData()
            }
            cy += 24f

            contentH = (cy + scrollOffset) - bodyTop + 4f
        }

        sidebarScroll.updateBounds(contentH, bodyH)
        ModernUiRenderer.drawScrollbar(guiGraphics, sidebarX + sidebarW - 5f, bodyTop + 4f, bodyH - 8f, contentH, bodyH, scrollOffset, theme)
    }

    private fun renderCenterLeaderboard(guiGraphics: GuiGraphics, mx: Double, my: Double, deltaSec: Float, theme: UiThemeProfile) {
        ModernUiRenderer.drawCard(guiGraphics, centerX, bodyTop, centerW, bodyH, hovered = false, focused = false, theme = theme)

        val rankings = ClientCombatCache.latestRankings
        val scrollOffset = listScroll.step(deltaSec)
        var contentH = 60f
        val pad = 10f
        val rowW = (centerW - pad * 2f - 4f).coerceAtLeast(80f)
        val cardH = 40f

        ModernUiRenderer.withScissor(guiGraphics, centerX.toInt() + 2, bodyTop.toInt() + 2, centerW.toInt() - 4, bodyH.toInt() - 4) {
            var ry = bodyTop + pad - scrollOffset
            val rx = centerX + pad

            if (rankings == null) {
                ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.loading"), rx, ry + 6f, theme.textSecondary, theme)
                ry += 28f
            } else {
                if (rankings.isLocked) {
                    val bannerH = 22f
                    ModernUiRenderer.drawRoundedRect(
                        guiGraphics, rx, ry, rowW, bannerH, UiThemeProfile.RADIUS_BUTTON_PX,
                        UiThemeProfile.withOpacity(theme.semanticError, 0.16f),
                        UiThemeProfile.withOpacity(theme.semanticError, 0.78f),
                        1f
                    )
                    ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.LOCK, rx + 6f, ry + 6f, 10f, theme.semanticError, 1.2f)
                    val warnTxt = ModernUiRenderer.truncateText(font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.locked_banner"), rowW - 24f, theme)
                    ModernUiRenderer.drawText(guiGraphics, font, warnTxt, rx + 20f, ry + 7f, theme.semanticError, theme)
                    ry += bannerH + 6f
                }
                when (filter.category) {
                    RankingCategory.SINGLE_HIT -> {
                        if (rankings.singleHitEntries.isEmpty()) {
                            ry += drawEmptyState(guiGraphics, rx, ry, rowW, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.empty_single"), theme)
                        } else {
                            rankings.singleHitEntries.forEachIndexed { idx, entry ->
                                val score = "${TelemetryFormatter.fmtCompact(entry.rawDamage)} DMG"
                                val sub = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.entry_sub_single", TelemetryFormatter.fmtCompact(entry.finalDamage))
                                val hovered = isEntryHovered(rx, ry, rowW, cardH, mx, my)
                                ry += renderRankEntryCard(
                                    guiGraphics, rx, ry, rowW, idx, entry.playerId, entry.playerName,
                                    entry.weapon.displayName, score, sub, theme.accentPrimary, hovered, theme,
                                    showCritStar = entry.isCritical, weapon = entry.weapon,
                                    attackerEntityTypeId = entry.attackerEntityTypeId, attackerIsPlayer = entry.attackerIsPlayer
                                )
                                if (hovered) {
                                    val critStr = if (entry.isCritical) " ${org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.crit_paren")}" else ""
                                    pendingTooltipLines = buildList {
                                        add(Component.literal("#${idx + 1} ${entry.playerName} • ${entry.weapon.displayName}").withStyle(ChatFormatting.AQUA))
                                        entry.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
                                            add(Component.translatable("ui.trainingdummy.rank.tip.owner", owner).withStyle(ChatFormatting.YELLOW))
                                        }
                                        add(Component.translatable("ui.trainingdummy.rank.tip.raw_rank", TelemetryFormatter.fmtExact(entry.rawDamage), critStr).withStyle(ChatFormatting.WHITE))
                                        add(Component.translatable("ui.trainingdummy.rank.tip.final_dmg", TelemetryFormatter.fmtExact(entry.finalDamage)).withStyle(ChatFormatting.GRAY))
                                        add(Component.translatable("ui.trainingdummy.rank.tip.target_clean_base").withStyle(ChatFormatting.LIGHT_PURPLE))
                                    }
                                }
                                val firstTag = entry.weapon.categories.firstNotNullOfOrNull { RankingEngine.cleanWeaponTag(it) }
                                registerEntryInteractions(rx, ry - (cardH + 6f), rowW, cardH, idx, entry.playerName, firstTag)
                            }
                        }
                    }
                    RankingCategory.DPS -> {
                        if (rankings.dpsEntries.isEmpty()) {
                            ry += drawEmptyState(guiGraphics, rx, ry, rowW, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.empty_dps"), theme)
                        } else {
                            rankings.dpsEntries.forEachIndexed { idx, entry ->
                                val score = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.score_dps", TelemetryFormatter.fmtCompact(entry.peakDps))
                                val sub = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.sub_dps", TelemetryFormatter.fmtCompact(entry.averageDps), entry.hitCount)
                                val hovered = isEntryHovered(rx, ry, rowW, cardH, mx, my)
                                ry += renderRankEntryCard(
                                    guiGraphics, rx, ry, rowW, idx, entry.playerId, entry.playerName,
                                    entry.weapon.displayName, score, sub, theme.semanticWarning, hovered, theme,
                                    weapon = entry.weapon,
                                    attackerEntityTypeId = entry.attackerEntityTypeId, attackerIsPlayer = entry.attackerIsPlayer
                                )
                                if (hovered) {
                                    pendingTooltipLines = buildList {
                                        add(Component.literal("#${idx + 1} ${entry.playerName} • ${entry.weapon.displayName}").withStyle(ChatFormatting.GOLD))
                                        entry.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
                                            add(Component.translatable("ui.trainingdummy.rank.tip.owner", owner).withStyle(ChatFormatting.YELLOW))
                                        }
                                        add(Component.translatable("ui.trainingdummy.rank.tip.peak_dps", TelemetryFormatter.fmtExact(entry.peakDps)).withStyle(ChatFormatting.WHITE))
                                        add(Component.translatable("ui.trainingdummy.rank.tip.avg_dps", TelemetryFormatter.fmtExact(entry.averageDps), entry.hitCount).withStyle(ChatFormatting.GRAY))
                                    }
                                }
                                val firstTag = entry.weapon.categories.firstNotNullOfOrNull { RankingEngine.cleanWeaponTag(it) }
                                registerEntryInteractions(rx, ry - (cardH + 6f), rowW, cardH, idx, entry.playerName, firstTag)
                            }
                        }
                    }
                    RankingCategory.TANK_SURVIVAL -> {
                        if (rankings.tankEntries.isEmpty()) {
                            ry += drawEmptyState(guiGraphics, rx, ry, rowW, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.empty_tank"), theme)
                        } else {
                            rankings.tankEntries.forEachIndexed { idx, entry ->
                                val score = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.score_tank", TelemetryFormatter.fmtCompact(entry.maxSingleHitTanked))
                                val sub = org.ian.trainingdummy.client.ui.ClientI18n.tr(
                                    "ui.trainingdummy.rank.sub_tank",
                                    TelemetryFormatter.fmtCompact(entry.armorProtectionPoints, 0),
                                    TelemetryFormatter.fmtCompact(entry.armorToughnessPoints, 1),
                                    TelemetryFormatter.fmtCompact(entry.armorProtectionEpf, 0)
                                )
                                val hovered = isEntryHovered(rx, ry, rowW, cardH, mx, my)
                                ry += renderRankEntryCard(
                                    guiGraphics, rx, ry, rowW, idx, entry.playerId, entry.playerName,
                                    entry.armorSummary, score, sub, theme.semanticSuccess, hovered, theme,
                                    attackerEntityTypeId = entry.attackerEntityTypeId, attackerIsPlayer = entry.attackerIsPlayer
                                )
                                if (hovered) {
                                    pendingTooltipLines = buildList {
                                        add(Component.literal("#${idx + 1} ${entry.playerName} • ${entry.armorSummary}").withStyle(ChatFormatting.GREEN))
                                        entry.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
                                            add(Component.translatable("ui.trainingdummy.rank.tip.owner", owner).withStyle(ChatFormatting.YELLOW))
                                        }
                                        add(Component.translatable("ui.trainingdummy.rank.tip.max_tanked", TelemetryFormatter.fmtExact(entry.maxSingleHitTanked)).withStyle(ChatFormatting.WHITE))
                                        add(Component.translatable("ui.trainingdummy.rank.tip.mitigated_limit", TelemetryFormatter.fmtExact(entry.mitigatedDamage)).withStyle(ChatFormatting.GRAY))
                                    }
                                }
                                registerEntryInteractions(rx, ry - (cardH + 6f), rowW, cardH, idx, entry.playerName, null)
                            }
                        }
                    }
                }
            }
            contentH = (ry + scrollOffset) - bodyTop + 6f
        }

        listScroll.updateBounds(contentH, bodyH)
        ModernUiRenderer.drawScrollbar(guiGraphics, centerX + centerW - 5f, bodyTop + 6f, bodyH - 12f, contentH, bodyH, scrollOffset, theme)
    }

    private fun isEntryHovered(x: Float, y: Float, w: Float, h: Float, mx: Double, my: Double): Boolean =
        mx >= x && mx <= x + w && my >= y && my <= y + h && my >= bodyTop && my <= bodyBottom

    private fun renderRankEntryCard(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        w: Float,
        idx: Int,
        playerId: String,
        playerName: String,
        weaponOrSetup: String,
        scoreText: String,
        subtitle: String,
        scoreCol: Int,
        hovered: Boolean,
        theme: UiThemeProfile,
        showCritStar: Boolean = false,
        weapon: WeaponDescriptor? = null,
        attackerEntityTypeId: String = "minecraft:player",
        attackerIsPlayer: Boolean = true
    ): Float {
        val h = 40f
        val selected = idx == selectedIndex
        ModernUiRenderer.drawCard(guiGraphics, x, y, w, h, hovered = hovered, focused = selected, theme = theme, motionKey = "rank_row:${filter.category.name}:$idx")

        val rankBadgeCol = when (idx) {
            0 -> theme.semanticWarning
            1 -> theme.accentPrimary
            2 -> theme.accentSecondary
            else -> theme.textMuted
        }
        val badgeText = "#${idx + 1}"
        val bw = ModernUiRenderer.drawTagPill(guiGraphics, font, x + 7f, y + 6f, badgeText, rankBadgeCol, theme)

        val headSize = 14
        val headX = x + 10f + bw
        val headY = y + 6f
        PlayerSkinHeadCache.drawAttackerAvatar(
            guiGraphics, playerId, playerName, attackerEntityTypeId, attackerIsPlayer, headX, headY, headSize, theme
        )

        var titleStartX = headX + headSize + 6f
        val weaponStack = weapon?.let { SideResultsHudOverlay.resolveWeaponItemStack(it) }
        if (weaponStack != null && !weaponStack.isEmpty) {
            val iconBoxX = headX + headSize + 4f
            val iconBoxY = y + 5f
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                iconBoxX,
                iconBoxY,
                16f,
                16f,
                3f,
                theme.effectiveColor(theme.panelBackground),
                theme.effectiveColor(theme.subtleBorder),
                0.75f
            )
            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(iconBoxX + 1f, iconBoxY + 1f, 0f)
            guiGraphics.pose().scale(0.875f, 0.875f, 1f)
            guiGraphics.renderItem(weaponStack, 0, 0)
            guiGraphics.pose().popPose()
            titleStartX = iconBoxX + 20f
        }

        val starW = if (showCritStar) 11f else 0f
        val sw = ModernUiRenderer.measureWidth(font, scoreText, theme)
        val maxTitleW = (w - (titleStartX - x) - sw - starW - 18f).coerceAtLeast(24f)
        val title = ModernUiRenderer.truncateText(font, "$playerName • $weaponOrSetup", maxTitleW, theme)
        ModernUiRenderer.drawText(guiGraphics, font, title, titleStartX, y + 8f, theme.textPrimary, theme)
        ModernUiRenderer.drawText(guiGraphics, font, scoreText, x + w - sw - starW - 8f, y + 8f, scoreCol, theme)
        if (showCritStar) {
            ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.STAR, x + w - 16f, y + 7.5f, 8.5f, theme.semanticWarning, 1.15f)
        }

        val safeSub = ModernUiRenderer.truncateText(font, subtitle, w - 16f, theme)
        ModernUiRenderer.drawText(guiGraphics, font, safeSub, x + 8f, y + 24f, theme.textSecondary, theme)

        return h + 6f
    }

    private fun registerEntryInteractions(x: Float, y: Float, w: Float, h: Float, idx: Int, playerName: String, firstTag: String?) {
        uiRegions.register(x, y, w, h, centerX, bodyTop, centerW, bodyH, button = 0) {
            selectedIndex = idx
            inspectorScroll.scrollTo(0f)
        }
        uiRegions.register(x, y, w, h, centerX, bodyTop, centerW, bodyH, button = 1) {
            selectedIndex = idx
            openRowPopover(idx, x + w * 0.55f, y + 16f, playerName, firstTag)
        }
    }

    private fun drawEmptyState(guiGraphics: GuiGraphics, x: Float, y: Float, w: Float, msg: String, theme: UiThemeProfile): Float {
        val lines = font.split(ModernUiRenderer.styledComponent(msg, theme), (w - 16f).toInt().coerceAtLeast(40))
        var ly = y + 8f
        for (line in lines) {
            ModernUiRenderer.drawFormattedLine(guiGraphics, font, line, x + 8f, ly, theme.textMuted, theme)
            ly += 11f
        }
        return ly - y + 8f
    }

    private fun renderRightInspector(guiGraphics: GuiGraphics, deltaSec: Float, theme: UiThemeProfile) {
        ModernUiRenderer.drawCard(guiGraphics, rightX, bodyTop, rightW, bodyH, hovered = false, focused = false, theme = theme)

        val pad = 10f
        val innerW = rightW - pad * 2f
        val scrollOffset = inspectorScroll.step(deltaSec)
        var contentH = 120f

        ModernUiRenderer.withScissor(guiGraphics, rightX.toInt() + 2, bodyTop.toInt() + 2, rightW.toInt() - 4, bodyH.toInt() - 4) {
            var cy = bodyTop + pad - scrollOffset
            cy += ModernUiRenderer.drawCardHeader(guiGraphics, font, rightX + pad, cy, innerW - 4f, VectorIcon.EYE, theme.accentPrimary, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.inspector_title"), null, theme)
            cy += 6f
            ModernUiRenderer.drawDivider(guiGraphics, rightX + pad, cy, innerW - 4f, theme)
            cy += 6f

            val rankings = ClientCombatCache.latestRankings
            val w = innerW - 4f
            if (rankings == null) {
                ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.waiting_data"), rightX + pad, cy, theme.textMuted, theme)
                cy += 16f
            } else {
                when (filter.category) {
                    RankingCategory.SINGLE_HIT -> {
                        val e: SingleHitRankingEntry? = rankings.singleHitEntries.getOrNull(selectedIndex) ?: rankings.singleHitEntries.firstOrNull()
                        if (e == null) {
                            ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.select_entry"), rightX + pad, cy, theme.textMuted, theme)
                            cy += 16f
                        } else {
                            cy += drawInspectorPlayerHeader(
                                guiGraphics, rightX + pad, cy, w, e.playerId, e.playerName, e.weapon.displayName, theme,
                                weapon = e.weapon, attackerEntityTypeId = e.attackerEntityTypeId, attackerIsPlayer = e.attackerIsPlayer
                            )
                            e.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
                                cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.owner_lbl"), owner, theme.semanticWarning, theme)
                            }
                            cy += drawInspectorExactLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.raw_damage"), TelemetryFormatter.fmtExact(e.rawDamage), theme.accentPrimary, theme)
                            cy += drawInspectorExactLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.final_damage"), TelemetryFormatter.fmtExact(e.finalDamage), theme.textSecondary, theme)
                            cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.critical"), if (e.isCritical) org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.yes_upper") else org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.no"), if (e.isCritical) theme.semanticWarning else theme.textMuted, theme)
                            cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.target"), e.mimickedEntityId.substringAfter(':'), theme.accentSecondary, theme)
                            val cleanCats = e.weapon.categories.mapNotNull { RankingEngine.cleanWeaponTag(it) }.distinct()
                            if (cleanCats.isNotEmpty()) {
                                cy += 4f
                                ModernUiRenderer.drawText(guiGraphics, font, ModernUiRenderer.truncateText(font, "Tags: ${cleanCats.take(3).joinToString(", ")}", w, theme), rightX + pad, cy, theme.textMuted, theme)
                                cy += 12f
                            }
                        }
                    }
                    RankingCategory.DPS -> {
                        val e: DpsRankingEntry? = rankings.dpsEntries.getOrNull(selectedIndex) ?: rankings.dpsEntries.firstOrNull()
                        if (e == null) {
                            ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.select_entry"), rightX + pad, cy, theme.textMuted, theme)
                            cy += 16f
                        } else {
                            cy += drawInspectorPlayerHeader(
                                guiGraphics, rightX + pad, cy, w, e.playerId, e.playerName, e.weapon.displayName, theme,
                                weapon = e.weapon, attackerEntityTypeId = e.attackerEntityTypeId, attackerIsPlayer = e.attackerIsPlayer
                            )
                            e.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
                                cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.owner_lbl"), owner, theme.semanticWarning, theme)
                            }
                            cy += drawInspectorExactLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.dps_peak"), TelemetryFormatter.fmtExact(e.peakDps), theme.semanticWarning, theme)
                            cy += drawInspectorExactLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.avg_dps_lbl"), TelemetryFormatter.fmtExact(e.averageDps), theme.textPrimary, theme)
                            cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, "Hits", "${e.hitCount}", theme.textSecondary, theme)
                            cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.target"), e.mimickedEntityId.substringAfter(':'), theme.accentSecondary, theme)
                        }
                    }
                    RankingCategory.TANK_SURVIVAL -> {
                        val e: TankRankingEntry? = rankings.tankEntries.getOrNull(selectedIndex) ?: rankings.tankEntries.firstOrNull()
                        if (e == null) {
                            ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.select_entry"), rightX + pad, cy, theme.textMuted, theme)
                            cy += 16f
                        } else {
                            cy += drawInspectorPlayerHeader(
                                guiGraphics, rightX + pad, cy, w, e.playerId, e.playerName, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.tank_mode_sub"), theme,
                                attackerEntityTypeId = e.attackerEntityTypeId, attackerIsPlayer = e.attackerIsPlayer
                            )
                            e.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
                                cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.owner_lbl"), owner, theme.semanticWarning, theme)
                            }
                            cy += drawInspectorExactLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.max_1hit"), "${TelemetryFormatter.fmtExact(e.maxSingleHitTanked)} DMG", theme.semanticSuccess, theme)
                            cy += drawInspectorExactLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.hud.mitigated"), "${TelemetryFormatter.fmtExact(e.mitigatedDamage)} DMG", theme.accentPrimary, theme)
                            cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.armor"), TelemetryFormatter.fmtCompact(e.armorProtectionPoints, 0), theme.textPrimary, theme)
                            cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.toughness"), TelemetryFormatter.fmtCompact(e.armorToughnessPoints, 1), theme.textSecondary, theme)
                            cy += drawInspectorLine(guiGraphics, rightX + pad, cy, w, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.epf_prot"), TelemetryFormatter.fmtCompact(e.armorProtectionEpf, 0), theme.accentSecondary, theme)
                            cy += 4f
                            ModernUiRenderer.drawText(guiGraphics, font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.armor_set"), rightX + pad, cy, theme.textSecondary, theme)
                            cy += 10f
                            val setupLines = font.split(ModernUiRenderer.styledComponent(e.armorSummary, theme), w.toInt().coerceAtLeast(30))
                            for (line in setupLines.take(3)) {
                                ModernUiRenderer.drawFormattedLine(guiGraphics, font, line, rightX + pad, cy, theme.textMuted, theme)
                                cy += 10f
                            }
                        }
                    }
                }
            }

            cy += 8f
            ModernUiRenderer.drawDivider(guiGraphics, rightX + pad, cy, w, theme)
            cy += 8f
            ModernUiRenderer.drawTagPill(guiGraphics, font, rightX + pad, cy, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.tank_rule_pill"), theme.semanticSuccess, theme)
            cy += 18f
            val ruleText = org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.tank_rule_body")
            for (line in font.split(ModernUiRenderer.styledComponent(ruleText, theme), w.toInt().coerceAtLeast(30))) {
                ModernUiRenderer.drawFormattedLine(guiGraphics, font, line, rightX + pad, cy, theme.textSecondary, theme)
                cy += 10f
            }

            contentH = (cy + scrollOffset) - bodyTop + 6f
        }

        inspectorScroll.updateBounds(contentH, bodyH)
        ModernUiRenderer.drawScrollbar(guiGraphics, rightX + rightW - 5f, bodyTop + 4f, bodyH - 8f, contentH, bodyH, scrollOffset, theme)
    }

    private fun drawInspectorPlayerHeader(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        w: Float,
        playerId: String,
        playerName: String,
        subLabel: String,
        theme: UiThemeProfile,
        weapon: WeaponDescriptor? = null,
        attackerEntityTypeId: String = "minecraft:player",
        attackerIsPlayer: Boolean = true
    ): Float {
        PlayerSkinHeadCache.drawAttackerAvatar(
            guiGraphics, playerId, playerName, attackerEntityTypeId, attackerIsPlayer, x, y, 18, theme
        )
        val stack = weapon?.let { SideResultsHudOverlay.resolveWeaponItemStack(it) }
        val hasIcon = stack != null && !stack.isEmpty
        val tx = x + 23f
        val avail = (w - 23f - if (hasIcon) 22f else 0f).coerceAtLeast(24f)
        ModernUiRenderer.drawText(guiGraphics, font, ModernUiRenderer.truncateText(font, playerName, avail, theme), tx, y + 1f, theme.textPrimary, theme)
        ModernUiRenderer.drawText(guiGraphics, font, ModernUiRenderer.truncateText(font, subLabel, avail, theme), tx, y + 10f, theme.accentPrimary, theme)
        if (hasIcon) {
            val ix = x + w - 18f
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                ix,
                y,
                18f,
                18f,
                4f,
                theme.effectiveColor(theme.panelBackground),
                theme.effectiveColor(theme.subtleBorder),
                0.8f
            )
            guiGraphics.renderItem(stack!!, ix.toInt() + 1, y.toInt() + 1)
        }
        return 24f
    }

    private fun drawInspectorExactLine(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        w: Float,
        label: String,
        exactValue: String,
        valueColor: Int,
        theme: UiThemeProfile
    ): Float {
        val vw = ModernUiRenderer.measureWidth(font, exactValue, theme)
        if (vw <= w * 0.62f) {
            val safeLbl = ModernUiRenderer.truncateText(font, label, (w - vw - 6f).coerceAtLeast(16f), theme)
            ModernUiRenderer.drawText(guiGraphics, font, safeLbl, x, y, theme.textSecondary, theme)
            ModernUiRenderer.drawText(guiGraphics, font, exactValue, x + w - vw, y, valueColor, theme)
            return 14f
        }
        // Stack label + wrapped exact number so extreme values like Float.MAX_VALUE display with full precision
        ModernUiRenderer.drawText(guiGraphics, font, label, x, y, theme.textSecondary, theme)
        var cy = y + 11f
        val chunks = wrapExactText(exactValue, w, theme)
        for (chunk in chunks) {
            ModernUiRenderer.drawText(guiGraphics, font, chunk, x + 4f, cy, valueColor, theme)
            cy += 10f
        }
        return (cy - y) + 3f
    }

    private fun wrapExactText(text: String, maxWidth: Float, theme: UiThemeProfile): List<String> {
        if (text.isEmpty()) return listOf("")
        val lines = mutableListOf<String>()
        var idx = 0
        while (idx < text.length) {
            var end = text.length
            while (end > idx + 1 && ModernUiRenderer.measureWidth(font, text.substring(idx, end), theme) > maxWidth - 4f) {
                end--
            }
            lines.add(text.substring(idx, end))
            idx = end
        }
        return lines
    }

    private fun drawInspectorLine(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        w: Float,
        label: String,
        value: String,
        valueColor: Int,
        theme: UiThemeProfile
    ): Float {
        val safeVal = ModernUiRenderer.truncateText(font, value, w * 0.62f, theme)
        val vw = ModernUiRenderer.measureWidth(font, safeVal, theme)
        val safeLbl = ModernUiRenderer.truncateText(font, label, (w - vw - 6f).coerceAtLeast(16f), theme)
        ModernUiRenderer.drawText(guiGraphics, font, safeLbl, x, y, theme.textSecondary, theme)
        ModernUiRenderer.drawText(guiGraphics, font, safeVal, x + w - vw, y, valueColor, theme)
        return 14f
    }

    private fun renderFooter(guiGraphics: GuiGraphics, mx: Double, my: Double, deltaSec: Float, theme: UiThemeProfile) {
        val fy = modalY + modalH - 27f
        val backW = 86f
        val backX = modalX + modalW - 12f - backW

        var kx = modalX + 12f
        val hints = listOf(
            "LMB" to org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.inspect"),
            "RMB" to org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.actions"),
            "ESC" to org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.back")
        )
        for ((key, desc) in hints) {
            val kw = ModernUiRenderer.measureWidth(font, key, theme) + 10f
            val dw = ModernUiRenderer.measureWidth(font, desc, theme) + 8f
            if (kx + kw + dw >= backX - 8f) break
            kx += ModernUiRenderer.drawKeycap(guiGraphics, font, kx, fy + 4f, key, theme) + 4f
            ModernUiRenderer.drawText(guiGraphics, font, desc, kx, fy + 7f, theme.textMuted, theme)
            kx += dw
        }

        val backBtn = GlassButton(backX, fy, backW, 21f, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.common.back"), accent = theme.accentPrimary) {
            Minecraft.getInstance().setScreen(parentScreen)
        }
        backBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        uiRegions.register(backX, fy, backW, 21f) {
            Minecraft.getInstance().setScreen(parentScreen)
        }
    }

    private fun openRowPopover(rowIndex: Int, px: Float, py: Float, playerName: String, firstTag: String?) {
        val theme = ClientCombatCache.resolveUiTheme()
        val actions = mutableListOf(
            PopoverAction(org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.pop_filter_player", playerName), accentColor = theme.accentPrimary, vectorIcon = VectorIcon.SEARCH) {
                playerSearchText = playerName
                filter = filter.copy(playerNameQuery = playerName)
                selectedIndex = 0
                requestData()
            }
        )
        if (!firstTag.isNullOrBlank()) {
            actions.add(
                PopoverAction(org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.pop_filter_weapon", firstTag), accentColor = theme.accentSecondary, vectorIcon = VectorIcon.SWORDS) {
                    filter = filter.copy(weaponCategoryTag = firstTag)
                    selectedIndex = 0
                    requestData()
                }
            )
        }
        actions.add(
            PopoverAction(org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.pop_inspect", rowIndex + 1), accentColor = theme.semanticSuccess, vectorIcon = VectorIcon.EYE) {
                selectedIndex = rowIndex
                inspectorScroll.scrollTo(0f)
            }
        )
        actions.add(
            PopoverAction(org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.rank.pop_reset_filters"), accentColor = theme.semanticWarning, vectorIcon = VectorIcon.REFRESH) {
                playerSearchText = ""
                filter = RankingFilter(category = filter.category)
                selectedIndex = 0
                requestData()
            }
        )
        activePopover = ContextPopover(
            px.coerceAtMost(vWidth - 172f),
            py.coerceAtMost(vHeight - actions.size * 21f - 14f),
            actions
        )
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val mx = mouseX / uiScale.toDouble()
        val my = mouseY / uiScale.toDouble()
        activePopover?.let { pop ->
            pop.mouseClicked(mx, my, button)
            activePopover = null
            return true
        }

        setPlayerSearchFocus(false)
        if (uiRegions.handleClick(mx, my, button)) {
            return true
        }
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (activePopover != null) {
            return true
        }
        val mx = mouseX / uiScale.toDouble()
        val my = mouseY / uiScale.toDouble()
        if (my >= bodyTop && my <= bodyBottom) {
            when {
                mx >= sidebarX && mx <= sidebarX + sidebarW -> {
                    sidebarScroll.scrollBy((-scrollY * 20.0).toFloat())
                    return true
                }
                mx >= centerX && mx <= centerX + centerW -> {
                    listScroll.scrollBy((-scrollY * 24.0).toFloat())
                    return true
                }
                mx >= rightX && mx <= rightX + rightW -> {
                    inspectorScroll.scrollBy((-scrollY * 20.0).toFloat())
                    return true
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
        if (searchFocused) {
            if (codePoint.code >= 32) {
                playerSearchText += codePoint
                searchEditBox?.value = playerSearchText
                filter = filter.copy(playerNameQuery = playerSearchText.ifBlank { null })
                selectedIndex = 0
                requestData()
            }
            return true
        }
        return super.charTyped(codePoint, modifiers)
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (searchFocused) {
            if (keyCode == 259 && playerSearchText.isNotEmpty()) {
                playerSearchText = playerSearchText.dropLast(1)
                searchEditBox?.value = playerSearchText
                filter = filter.copy(playerNameQuery = playerSearchText.ifBlank { null })
                selectedIndex = 0
                requestData()
                return true
            }
            if (keyCode == 257 || keyCode == 335 || keyCode == 256) {
                setPlayerSearchFocus(false)
                return true
            }
            return true
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun onClose() {
        setPlayerSearchFocus(false)
        super.onClose()
    }

    private fun requestData() {
        PacketDistributor.sendToServer(RequestRankingsPayload(filter))
    }
}
