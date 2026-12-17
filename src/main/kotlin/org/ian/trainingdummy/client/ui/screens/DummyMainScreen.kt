package org.ian.trainingdummy.client.ui.screens

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.Screen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.inventory.InventoryMenu
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.network.PacketDistributor
import org.ian.trainingdummy.client.render.FloatingDamageRenderHelper
import org.ian.trainingdummy.client.render.ModernUiRenderer
import org.ian.trainingdummy.client.render.VectorIcon
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.client.state.MimicryCatalogCache
import org.ian.trainingdummy.client.state.PlayerSkinHeadCache
import org.ian.trainingdummy.client.state.ThemePackManager
import org.ian.trainingdummy.client.ui.ClientI18n
import org.ian.trainingdummy.client.ui.components.ClickRegionRegistry
import org.ian.trainingdummy.client.ui.components.ContextPopover
import org.ian.trainingdummy.client.ui.components.DropdownOption
import org.ian.trainingdummy.client.ui.components.DummyPreview3dWidget
import org.ian.trainingdummy.client.ui.components.GlassButton
import org.ian.trainingdummy.client.ui.components.GlassColorPicker
import org.ian.trainingdummy.client.ui.components.GlassDropdown
import org.ian.trainingdummy.client.ui.components.GlassSlider
import org.ian.trainingdummy.client.ui.components.PopoverAction
import org.ian.trainingdummy.client.ui.components.PreviewPanelTab
import org.ian.trainingdummy.client.ui.components.ResultsPreviewWidget
import org.ian.trainingdummy.client.ui.components.SafeMimicryPreviewWidget
import org.ian.trainingdummy.client.ui.components.TelemetryFormatter
import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.config.RankingCategory
import org.ian.trainingdummy.core.config.RankingFilter
import org.ian.trainingdummy.core.config.SidePanelAnchor
import org.ian.trainingdummy.core.config.SidePanelConfig
import org.ian.trainingdummy.core.config.SidePanelMetric
import org.ian.trainingdummy.core.config.SidePanelVisualStyle
import org.ian.trainingdummy.core.engine.MimicrySearchEngine
import org.ian.trainingdummy.core.engine.MimicrySearchEntry
import org.ian.trainingdummy.core.engine.ModSuggestion
import org.ian.trainingdummy.core.engine.RankingEngine
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.DamageCategory
import org.ian.trainingdummy.core.model.DummyBehaviorMode
import org.ian.trainingdummy.core.model.EntityMimicryProfile
import org.ian.trainingdummy.core.ui.CssColorMode
import org.ian.trainingdummy.core.ui.CssFillMode
import org.ian.trainingdummy.core.ui.CssOutlineStyle
import org.ian.trainingdummy.core.ui.DummyTelemetrySnapshot
import org.ian.trainingdummy.core.ui.FloatingDamageAnimation
import org.ian.trainingdummy.core.ui.FloatingDamageStyle
import org.ian.trainingdummy.core.ui.MainScreenSection
import org.ian.trainingdummy.core.ui.OutputDisplayMode
import org.ian.trainingdummy.core.ui.SmoothScrollState
import org.ian.trainingdummy.core.ui.TextInputModel
import org.ian.trainingdummy.core.ui.UiBorderStyle
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.compat.CuriosCompat
import org.ian.trainingdummy.platform.entity.DummyEquipmentHandler
import org.ian.trainingdummy.platform.entity.EntityMimicryBridge
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.network.payloads.DummyEquipActionType
import org.ian.trainingdummy.platform.network.payloads.DummyEquipmentActionPayload
import org.ian.trainingdummy.platform.network.payloads.OpenDummyScreenPayload
import org.ian.trainingdummy.platform.network.payloads.RequestRankingsPayload
import org.ian.trainingdummy.platform.network.payloads.UpdateDummyConfigPayload
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class DummyMainScreen(
    private val initialPayload: OpenDummyScreenPayload
) : Screen(Component.translatable("screen.trainingdummy.main")) {

    private var editingConfig: DummyConfig = initialPayload.config
    private var editingPanel: SidePanelConfig = ClientCombatCache.sidePanelConfig
    private var editingOverride: Boolean = ClientCombatCache.overrideDummyThemes
    private var editingTheme: UiThemeProfile = if (ClientCombatCache.overrideDummyThemes) {
        ClientCombatCache.themeProfile
    } else {
        initialPayload.config.themeProfile ?: UiThemeProfile.DEFAULT
    }
    private var activeSection: MainScreenSection = MainScreenSection.GENERAL_MODES

    private val previewWidget = ResultsPreviewWidget()
    private val preview3d = DummyPreview3dWidget()
    private val mimicryPreview = SafeMimicryPreviewWidget()
    private val centerScroll = SmoothScrollState()
    private val uiRegions = ClickRegionRegistry()
    private var activePopover: ContextPopover? = null

    private var pendingItemTooltip: ItemStack? = null
    private var pendingComponentTooltip: List<Component>? = null

    private var lastFrameNanos = System.nanoTime()
    private var elapsedSeconds = 0f

    private val mimicSearchInput = TextInputModel("")
    private var mimicSearchFocused: Boolean = false
    private var mimicSearchEditBox: EditBox? = null
    private var mimicOnlyLiving: Boolean = true
    private var mimicHighlightIdx: Int = 0
    private var mimicSearchBoxX: Float = 0f
    private var mimicSearchBoxY: Float = 0f
    private var mimicSearchBoxW: Float = 0f
    private val modAutocompleteRegions = mutableListOf<Triple<Float, Float, String>>()
    private var modPopupX: Float = 0f
    private var modPopupY: Float = 0f
    private var modPopupW: Float = 0f
    private var modPopupH: Float = 0f
    private var activeModSuggestionsCache: List<ModSuggestion> = emptyList()
    private var activeMimicFilteredCache: List<MimicrySearchEntry> = emptyList()

    private var inlineRankFilter = RankingFilter(category = RankingCategory.SINGLE_HIT, limit = 15)
    private var rankingsRequestedOnce = false
    private var rankTagsExpanded = true
    private var advancedCssExpanded = false

    // Collapsible Curios & Artifacts docked panel state
    private var curiosPanelExpanded: Boolean = false
    private var curioCosmeticMode: Boolean = false
    private val curiosScroll = SmoothScrollState()
    private var curiosBtnX: Float = 0f
    private var curiosBtnY: Float = 0f
    private var curiosBtnSize: Float = 0f
    private var curiosBtnVisible: Boolean = false
    private var curiosPanelX: Float = 0f
    private var curiosPanelY: Float = 0f
    private var curiosPanelW: Float = 0f
    private var curiosPanelH: Float = 0f
    private var curiosPanelVisible: Boolean = false

    // Drag & Drop + Double-Click equipment state
    private data class DropTargetBounds(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val equipmentSlot: EquipmentSlot?,
        val curioSlotType: String = "",
        val curioSlotIndex: Int = 0,
        val isCosmetic: Boolean = false
    )

    private data class InvSlotBounds(
        val invIdx: Int,
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val stack: ItemStack
    )

    private val dropTargets = mutableListOf<DropTargetBounds>()
    private val invSlotBounds = mutableListOf<InvSlotBounds>()
    private var draggingInvSlot: Int? = null
    private var draggingStack: ItemStack = ItemStack.EMPTY
    private var dragStartX: Double = 0.0
    private var dragStartY: Double = 0.0
    private var dragMouseX: Double = 0.0
    private var dragMouseY: Double = 0.0
    private var isDragMoved: Boolean = false
    private var selectedInvSlot: Int = -1
    private var lastClickedInvSlot: Int = -1
    private var lastClickedInvTimeMs: Long = 0L

    // Persistent sliders for drag responsiveness
    private var tankHpSlider: GlassSlider? = null
    private var dpsWinSlider: GlassSlider? = null
    private var dpsIdleSlider: GlassSlider? = null
    private var hudScaleSlider: GlassSlider? = null
    private var hudOpacitySlider: GlassSlider? = null
    private var hudTimeoutSlider: GlassSlider? = null
    private var hudOffsetXSlider: GlassSlider? = null
    private var hudOffsetYSlider: GlassSlider? = null
    private var worldScaleSlider: GlassSlider? = null
    private var worldPanelBaseTiltSlider: GlassSlider? = null
    private var worldPanelTimeoutSlider: GlassSlider? = null
    private var floatingScaleSlider: GlassSlider? = null
    private var outlineWidthSlider: GlassSlider? = null
    private var themeOpacitySlider: GlassSlider? = null
    private var borderWidthSlider: GlassSlider? = null
    private var borderSpeedSlider: GlassSlider? = null
    private var fontScaleSlider: GlassSlider? = null
    private var panelGradientAngleSlider: GlassSlider? = null
    private var badgeRadiusSlider: GlassSlider? = null
    private var badgeBorderWidthSlider: GlassSlider? = null
    private var badgePaddingSlider: GlassSlider? = null

    // Live Hover Preview snapshot backups
    private var themeBeforeHover: UiThemeProfile? = null
    private var panelBeforeHover: SidePanelConfig? = null

    // Visual & Theme Studio Dropdowns + Color Picker
    private var displayModeDropdown: GlassDropdown<OutputDisplayMode>? = null
    private var worldPanelPlacementDropdown: GlassDropdown<org.ian.trainingdummy.core.ui.WorldPanelPlacement>? = null
    private var packDropdown: GlassDropdown<String>? = null
    private var borderStyleDropdown: GlassDropdown<UiBorderStyle>? = null
    private var fontDropdown: GlassDropdown<String>? = null
    private var floatingStyleDropdown: GlassDropdown<FloatingDamageStyle>? = null
    private var floatingAnimDropdown: GlassDropdown<FloatingDamageAnimation>? = null
    private var outlineStyleDropdown: GlassDropdown<CssOutlineStyle>? = null
    private var outlineModeDropdown: GlassDropdown<CssColorMode>? = null
    private var textFillModeDropdown: GlassDropdown<CssColorMode>? = null
    private var panelFillModeDropdown: GlassDropdown<CssFillMode>? = null
    private var badgeBorderStyleDropdown: GlassDropdown<UiBorderStyle>? = null
    private var hudAnchorDropdown: GlassDropdown<SidePanelAnchor>? = null
    private var hudStyleDropdown: GlassDropdown<SidePanelVisualStyle>? = null
    private var colorPicker: GlassColorPicker? = null

    // Internal responsive virtual canvas + 3-zone layout geometry
    private var uiScale = 1.0f
    private var vWidth = 680f
    private var vHeight = 410f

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

    private val sidebarTabs = listOf(
        Triple(MainScreenSection.GENERAL_MODES, VectorIcon.SWORDS, "ui.trainingdummy.main.tab.lab"),
        Triple(MainScreenSection.ENTITY_COMBAT, VectorIcon.SLIDERS, "ui.trainingdummy.main.tab.mimicry"),
        Triple(MainScreenSection.RANKINGS, VectorIcon.STAR, "ui.trainingdummy.main.tab.rankings"),
        Triple(MainScreenSection.VISUAL_HUD, VectorIcon.PALETTE, "ui.trainingdummy.main.tab.visual")
    )

    override fun init() {
        super.init()
        ThemePackManager.ensureInitialized()
        computeLayout()
        buildSliders()
        buildVisualStudioControls()
        initMimicSearchEditBox()
    }

    /**
     * Real Minecraft EditBox backing the Mimicry search field so external keybind/radial mods
     * (e.g. EasyKeybind) checking `screen.getFocused() instanceof EditBox` or `canConsumeInput()`
     * recognize active text input without rendering vanilla widget chrome over our Dark Glass UI.
     */
    private fun initMimicSearchEditBox() {
        val box = object : EditBox(font, 0, 0, 120, 18, Component.translatable("ui.trainingdummy.main.mimic.card_title")) {
            override fun renderWidget(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
                // Visual rendering is handled exclusively by the Dark Glass SDF search bar.
            }

            override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean = false

            override fun canConsumeInput(): Boolean =
                activeSection == MainScreenSection.ENTITY_COMBAT && mimicSearchFocused && active
        }
        box.setMaxLength(120)
        box.isBordered = false
        box.isVisible = true
        box.setEditable(true)
        box.value = mimicSearchInput.text
        box.isFocused = mimicSearchFocused
        mimicSearchEditBox = box
        addWidget(box)
        if (mimicSearchFocused && activeSection == MainScreenSection.ENTITY_COMBAT) {
            setFocused(box)
        }
    }

    private fun setMimicSearchFocus(focused: Boolean) {
        val effective = focused && activeSection == MainScreenSection.ENTITY_COMBAT && editingConfig.tier.supportsEntityMimicry
        mimicSearchFocused = effective
        val box = mimicSearchEditBox ?: return
        box.isFocused = effective
        if (effective) {
            if (box.value != mimicSearchInput.text) {
                box.value = mimicSearchInput.text
            }
            setFocused(box)
        } else if (getFocused() === box) {
            setFocused(null)
        }
    }

    private fun syncMimicSearchEditBoxValue() {
        val box = mimicSearchEditBox ?: return
        if (box.value != mimicSearchInput.text) {
            box.value = mimicSearchInput.text
        }
    }

    private fun computeLayout() {
        uiScale = min(width / 680f, height / 410f).coerceIn(0.56f, 1.0f)
        vWidth = width / uiScale
        vHeight = height / uiScale

        modalW = (vWidth * 0.94f).coerceIn(580f, 800f).coerceAtMost((vWidth - 10f).coerceAtLeast(360f))
        modalH = (vHeight * 0.92f).coerceIn(360f, 455f).coerceAtMost((vHeight - 10f).coerceAtLeast(280f))
        modalX = (vWidth - modalW) * 0.5f
        modalY = (vHeight - modalH) * 0.5f

        val pad = 12f
        val gap = 8f
        bodyTop = modalY + 38f
        bodyBottom = modalY + modalH - 36f
        bodyH = (bodyBottom - bodyTop).coerceAtLeast(100f)

        val maxTabLabelW = sidebarTabs.maxOfOrNull { ModernUiRenderer.measureWidth(font, ClientI18n.tr(it.third), editingTheme) } ?: 88
        sidebarW = max(124f, (maxTabLabelW + 46f)).coerceAtMost(164f)

        if (activeSection == MainScreenSection.RANKINGS || activeSection == MainScreenSection.ENTITY_COMBAT) {
            rightW = 0f
            sidebarX = modalX + pad
            centerX = sidebarX + sidebarW + gap
            centerW = (modalW - pad * 2f - gap - sidebarW).coerceAtLeast(220f)
            rightX = centerX + centerW
        } else {
            rightW = (modalW * 0.27f).coerceIn(158f, 212f)
            if (modalW - pad * 2f - gap * 2f - sidebarW - rightW < 240f) {
                rightW = (modalW - pad * 2f - gap * 2f - sidebarW - 240f).coerceAtLeast(145f)
            }
            sidebarX = modalX + pad
            centerX = sidebarX + sidebarW + gap
            centerW = (modalW - pad * 2f - gap * 2f - sidebarW - rightW).coerceAtLeast(180f)
            rightX = centerX + centerW + gap
        }
    }

    private fun applyLocalPreviewState() {
        if (editingOverride) {
            ClientCombatCache.updatePreferences(editingTheme, editingPanel, overrideDummyThemes = true)
        } else {
            ClientCombatCache.updatePreferences(ClientCombatCache.themeProfile, editingPanel, overrideDummyThemes = false)
            editingConfig = editingConfig.copy(themeProfile = editingTheme)
            ClientCombatCache.updateLocalConfigPreview(initialPayload.dummyEntityId, editingConfig)
        }
    }

    private fun applyVisualChange(sendToServerIfPerDummy: Boolean = true) {
        if (editingOverride) {
            ClientCombatCache.updatePreferences(editingTheme, editingPanel, overrideDummyThemes = true)
        } else {
            ClientCombatCache.updatePreferences(ClientCombatCache.themeProfile, editingPanel, overrideDummyThemes = false)
            editingConfig = editingConfig.copy(themeProfile = editingTheme)
            ClientCombatCache.updateLocalConfigPreview(initialPayload.dummyEntityId, editingConfig)
            if (sendToServerIfPerDummy) {
                sendUpdate(resetStats = false, clearEquipment = false)
            }
        }
        syncDropdownSelections()
    }

    private fun resetVisualAndThemes() {
        dismissAllDropdowns()
        editingPanel = SidePanelConfig()
        editingTheme = UiThemeProfile.DEFAULT
        if (editingOverride) {
            ClientCombatCache.updatePreferences(editingTheme, editingPanel, overrideDummyThemes = true)
        } else {
            ClientCombatCache.updatePreferences(ClientCombatCache.themeProfile, editingPanel, overrideDummyThemes = false)
            editingConfig = editingConfig.copy(themeProfile = null)
            sendUpdate(resetStats = false, clearEquipment = false)
        }
        buildSliders()
        buildVisualStudioControls()
    }

    private fun buildSliders() {
        tankHpSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.tank_hp"), 5.0, 1000.0, editingConfig.tankMaxHp, 0, " HP") {
            editingConfig = editingConfig.copy(tankMaxHp = kotlin.math.round(it))
        }
        dpsWinSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.dps_window"), 1.0, 30.0, editingConfig.dpsWindowMs / 1000.0, 0, "s") {
            editingConfig = editingConfig.copy(dpsWindowMs = (it * 1000.0).toLong())
        }
        dpsIdleSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.dps_idle"), 1.0, 60.0, editingConfig.dpsInactivityResetMs / 1000.0, 0, "s") {
            editingConfig = editingConfig.copy(dpsInactivityResetMs = (it * 1000.0).toLong())
        }

        hudScaleSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.hud_scale"), 0.6, 1.8, editingPanel.scale.toDouble(), 2, "x") {
            editingPanel = editingPanel.copy(scale = it.toFloat()).coerced()
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        hudOpacitySlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.hud_opacity"), 0.2, 1.0, editingPanel.opacity.toDouble(), 2, "") {
            editingPanel = editingPanel.copy(opacity = it.toFloat()).coerced()
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        hudOffsetXSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.hud_offset_x"), 4.0, 220.0, editingPanel.offsetX.toDouble(), 0, "px") {
            editingPanel = editingPanel.copy(offsetX = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        hudOffsetYSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.hud_offset_y"), 4.0, 180.0, editingPanel.offsetY.toDouble(), 0, "px") {
            editingPanel = editingPanel.copy(offsetY = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        hudTimeoutSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.hud_timeout"), 2.0, 30.0, editingPanel.displayTimeoutSeconds.toDouble(), 0, "s") {
            editingPanel = editingPanel.copy(displayTimeoutSeconds = it.toFloat()).coerced()
            applyVisualChange(sendToServerIfPerDummy = false)
        }

        worldScaleSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.world_scale"), 0.5, 2.0, editingTheme.worldPanelScale.toDouble(), 2, "x") {
            editingTheme = editingTheme.copy(worldPanelScale = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        worldPanelBaseTiltSlider = GlassSlider(
            0f,
            0f,
            100f,
            24f,
            ClientI18n.tr("ui.trainingdummy.main.slider.world_base_tilt"),
            UiThemeProfile.MIN_BASE_TILT_DEG.toDouble(),
            UiThemeProfile.MAX_BASE_TILT_DEG.toDouble(),
            editingTheme.worldPanelBaseTiltDeg.toDouble(),
            0,
            "°"
        ) { rawDeg ->
            val snapped = kotlin.math.round(rawDeg).coerceIn(
                UiThemeProfile.MIN_BASE_TILT_DEG.toDouble(),
                UiThemeProfile.MAX_BASE_TILT_DEG.toDouble()
            )
            worldPanelBaseTiltSlider?.value = snapped
            editingTheme = editingTheme.copy(worldPanelBaseTiltDeg = snapped.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        worldPanelTimeoutSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.world_timeout"), 2.0, 30.0, editingTheme.worldPanelTimeoutSeconds.toDouble(), 0, "s") {
            editingTheme = editingTheme.copy(worldPanelTimeoutSeconds = it.toFloat()).coerced()
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        floatingScaleSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.floating_scale"), 0.6, 2.0, editingTheme.floatingScale.toDouble(), 2, "x") {
            editingTheme = editingTheme.copy(floatingScale = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        outlineWidthSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.outline_width"), 0.5, 3.0, editingTheme.floatingOutlineWidth.toDouble(), 1, "px") {
            editingTheme = editingTheme.copy(floatingOutlineWidth = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        themeOpacitySlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.glass_opacity"), 0.4, 1.0, editingTheme.globalOpacity.toDouble(), 2, "") {
            editingTheme = editingTheme.copy(globalOpacity = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        borderWidthSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.border_width"), 0.5, 3.0, editingTheme.borderWidth.toDouble(), 1, "px") {
            editingTheme = editingTheme.copy(borderWidth = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        borderSpeedSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.border_speed"), 0.2, 4.0, editingTheme.borderAnimationSpeed.toDouble(), 1, "x") {
            editingTheme = editingTheme.copy(borderAnimationSpeed = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        fontScaleSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.font_scale"), 0.80, 1.25, editingTheme.fontScale.toDouble(), 2, "x") {
            editingTheme = editingTheme.copy(fontScale = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        panelGradientAngleSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.gradient_angle"), 0.0, 360.0, editingTheme.panelGradientAngleDeg.toDouble(), 0, "°") {
            editingTheme = editingTheme.copy(panelGradientAngleDeg = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        badgeRadiusSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.badge_radius"), 0.0, 12.0, editingTheme.floatingBadgeRadius.toDouble(), 0, "px") {
            editingTheme = editingTheme.copy(floatingBadgeRadius = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        badgeBorderWidthSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.badge_border"), 0.0, 3.0, editingTheme.floatingBadgeBorderWidth.toDouble(), 1, "px") {
            editingTheme = editingTheme.copy(floatingBadgeBorderWidth = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
        badgePaddingSlider = GlassSlider(0f, 0f, 100f, 24f, ClientI18n.tr("ui.trainingdummy.main.slider.badge_padding"), 1.0, 10.0, editingTheme.floatingBadgePadding.toDouble(), 0, "px") {
            editingTheme = editingTheme.copy(floatingBadgePadding = it.toFloat())
            applyVisualChange(sendToServerIfPerDummy = false)
        }
    }

    private fun buildVisualStudioControls() {
        displayModeDropdown = GlassDropdown(
            id = "display_mode",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.display_mode"),
            options = listOf(
                DropdownOption(OutputDisplayMode.HUD, ClientI18n.tr("ui.trainingdummy.main.dd.display_mode.hud")),
                DropdownOption(OutputDisplayMode.WORLD_PANEL, ClientI18n.tr("ui.trainingdummy.main.dd.display_mode.world")),
                DropdownOption(OutputDisplayMode.BOTH, ClientI18n.tr("ui.trainingdummy.main.dd.display_mode.both")),
                DropdownOption(OutputDisplayMode.OFF, ClientI18n.tr("ui.trainingdummy.main.dd.display_mode.off"))
            ),
            selectedValue = editingTheme.outputDisplayMode,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(outputDisplayMode = previewVal)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(outputDisplayMode = chosen)
                applyVisualChange(true)
            }
        )

        worldPanelPlacementDropdown = GlassDropdown(
            id = "world_panel_placement",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.world_placement"),
            options = listOf(
                DropdownOption(org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD, ClientI18n.tr("ui.trainingdummy.main.dd.world_placement.billboard")),
                DropdownOption(org.ian.trainingdummy.core.ui.WorldPanelPlacement.FIXED_SIDE, ClientI18n.tr("ui.trainingdummy.main.dd.world_placement.fixed_side")),
                DropdownOption(org.ian.trainingdummy.core.ui.WorldPanelPlacement.BASE_STAND, ClientI18n.tr("ui.trainingdummy.main.dd.world_placement.base_stand"))
            ),
            selectedValue = editingTheme.worldPanelPlacement,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(
                        worldPanelPlacement = previewVal,
                        worldPanelBillboard = previewVal == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD
                    )
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(
                    worldPanelPlacement = chosen,
                    worldPanelBillboard = chosen == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD
                )
                applyVisualChange(true)
            }
        )

        val packOpts = buildPackDropdownOptions()
        packDropdown = GlassDropdown(
            id = "theme_pack",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.theme"),
            options = packOpts,
            selectedValue = editingTheme.themeId,
            onHoverPreview = { previewId ->
                if (previewId != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = ThemePackManager.applyPackToProfile(themeBeforeHover!!, previewId)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = ThemePackManager.applyPackToProfile(editingTheme, chosen)
                buildSliders()
                syncDropdownSelections()
                colorPicker?.syncFromTarget(force = true)
                applyVisualChange(true)
            }
        )

        borderStyleDropdown = GlassDropdown(
            id = "border_style",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.border"),
            options = listOf(
                DropdownOption(UiBorderStyle.SOLID, ClientI18n.tr("ui.trainingdummy.main.dd.border.solid")),
                DropdownOption(UiBorderStyle.FADE, ClientI18n.tr("ui.trainingdummy.main.dd.border.fade")),
                DropdownOption(UiBorderStyle.GRADIENT, ClientI18n.tr("ui.trainingdummy.main.dd.border.gradient")),
                DropdownOption(UiBorderStyle.GRADIENT_FADE, ClientI18n.tr("ui.trainingdummy.main.dd.border.gradient_fade")),
                DropdownOption(UiBorderStyle.RAINBOW, ClientI18n.tr("ui.trainingdummy.main.dd.border.rainbow")),
                DropdownOption(UiBorderStyle.RAINBOW_FADE, ClientI18n.tr("ui.trainingdummy.main.dd.border.rainbow_fade")),
                DropdownOption(UiBorderStyle.ANIMATED_PULSE, ClientI18n.tr("ui.trainingdummy.main.dd.border.pulse"))
            ),
            selectedValue = editingTheme.borderStyle,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(borderStyle = previewVal)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(borderStyle = chosen)
                applyVisualChange(true)
            }
        )

        val fontOpts = discoverAvailableFonts().map { (id, lbl) ->
            val rl = ResourceLocation.tryParse(id)
            val previewStyle = if (rl != null && id != "minecraft:default") Style.EMPTY.withFont(rl) else null
            DropdownOption(id, lbl, previewStyle = previewStyle)
        }
        fontDropdown = GlassDropdown(
            id = "mc_font",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.font"),
            options = fontOpts,
            selectedValue = editingTheme.fontId,
            onHoverPreview = { previewFont ->
                if (previewFont != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(fontId = previewFont)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(fontId = chosen)
                applyVisualChange(true)
            }
        )

        floatingStyleDropdown = GlassDropdown(
            id = "floating_style",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.floating_style"),
            options = listOf(
                DropdownOption(FloatingDamageStyle.SOLID_OUTLINE, ClientI18n.tr("ui.trainingdummy.main.dd.floating_style.solid_outline")),
                DropdownOption(FloatingDamageStyle.SHADOW_SOFT, ClientI18n.tr("ui.trainingdummy.main.dd.floating_style.shadow_soft")),
                DropdownOption(FloatingDamageStyle.GRADIENT, ClientI18n.tr("ui.trainingdummy.main.dd.floating_style.gradient")),
                DropdownOption(FloatingDamageStyle.GRADIENT_FADE, ClientI18n.tr("ui.trainingdummy.main.dd.floating_style.gradient_fade")),
                DropdownOption(FloatingDamageStyle.ANIMATED_GRADIENT, ClientI18n.tr("ui.trainingdummy.main.dd.floating_style.animated_gradient")),
                DropdownOption(FloatingDamageStyle.RAINBOW, ClientI18n.tr("ui.trainingdummy.main.dd.floating_style.rainbow")),
                DropdownOption(FloatingDamageStyle.RAINBOW_OUTLINE, ClientI18n.tr("ui.trainingdummy.main.dd.floating_style.rainbow_outline")),
                DropdownOption(FloatingDamageStyle.NEON_GLOW, ClientI18n.tr("ui.trainingdummy.main.dd.floating_style.neon_glow"))
            ),
            selectedValue = editingTheme.floatingStyle,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.applyFloatingStylePreset(previewVal)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.applyFloatingStylePreset(chosen)
                syncDropdownSelections()
                applyVisualChange(true)
            }
        )

        floatingAnimDropdown = GlassDropdown(
            id = "floating_anim",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.floating_anim"),
            options = listOf(
                DropdownOption(FloatingDamageAnimation.ELASTIC_POP, ClientI18n.tr("ui.trainingdummy.main.dd.floating_anim.elastic")),
                DropdownOption(FloatingDamageAnimation.SMOOTH_FLOAT, ClientI18n.tr("ui.trainingdummy.main.dd.floating_anim.smooth")),
                DropdownOption(FloatingDamageAnimation.GRAVITY_ARC, ClientI18n.tr("ui.trainingdummy.main.dd.floating_anim.gravity")),
                DropdownOption(FloatingDamageAnimation.FADE_OUT, ClientI18n.tr("ui.trainingdummy.main.dd.floating_anim.fade"))
            ),
            selectedValue = editingTheme.floatingAnimation,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(floatingAnimation = previewVal)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(floatingAnimation = chosen)
                applyVisualChange(true)
            }
        )

        outlineStyleDropdown = GlassDropdown(
            id = "outline_style",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.outline_style"),
            options = listOf(
                DropdownOption(CssOutlineStyle.SOLID_8WAY, ClientI18n.tr("ui.trainingdummy.main.dd.outline_style.solid_8way")),
                DropdownOption(CssOutlineStyle.SHADOW_SOFT, ClientI18n.tr("ui.trainingdummy.main.dd.outline_style.shadow_soft")),
                DropdownOption(CssOutlineStyle.NEON_GLOW, ClientI18n.tr("ui.trainingdummy.main.dd.outline_style.neon_glow")),
                DropdownOption(CssOutlineStyle.NONE, ClientI18n.tr("ui.trainingdummy.main.dd.outline_style.none"))
            ),
            selectedValue = editingTheme.floatingOutlineStyle,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(floatingOutlineStyle = previewVal)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(floatingOutlineStyle = chosen)
                applyVisualChange(true)
            }
        )

        outlineModeDropdown = GlassDropdown(
            id = "outline_mode",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.outline_mode"),
            options = listOf(
                DropdownOption(CssColorMode.SOLID, ClientI18n.tr("ui.trainingdummy.main.dd.color_mode.solid")),
                DropdownOption(CssColorMode.GRADIENT, ClientI18n.tr("ui.trainingdummy.main.dd.color_mode.gradient")),
                DropdownOption(CssColorMode.FADE, ClientI18n.tr("ui.trainingdummy.main.dd.color_mode.fade")),
                DropdownOption(CssColorMode.RAINBOW, ClientI18n.tr("ui.trainingdummy.main.dd.color_mode.rainbow"))
            ),
            selectedValue = editingTheme.floatingOutlineMode,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(floatingOutlineMode = previewVal)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(floatingOutlineMode = chosen)
                applyVisualChange(true)
            }
        )

        textFillModeDropdown = GlassDropdown(
            id = "text_fill_mode",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.text_fill"),
            options = listOf(
                DropdownOption(CssColorMode.SOLID, ClientI18n.tr("ui.trainingdummy.main.dd.color_mode.solid")),
                DropdownOption(CssColorMode.GRADIENT, ClientI18n.tr("ui.trainingdummy.main.dd.color_mode.gradient")),
                DropdownOption(CssColorMode.FADE, ClientI18n.tr("ui.trainingdummy.main.dd.color_mode.fade")),
                DropdownOption(CssColorMode.RAINBOW, ClientI18n.tr("ui.trainingdummy.main.dd.color_mode.rainbow"))
            ),
            selectedValue = editingTheme.floatingTextFillMode,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(floatingTextFillMode = previewVal)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(floatingTextFillMode = chosen)
                applyVisualChange(true)
            }
        )

        panelFillModeDropdown = GlassDropdown(
            id = "panel_fill_mode",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.panel_fill"),
            options = listOf(
                DropdownOption(CssFillMode.SOLID, ClientI18n.tr("ui.trainingdummy.main.dd.panel_fill.solid")),
                DropdownOption(CssFillMode.LINEAR_GRADIENT, ClientI18n.tr("ui.trainingdummy.main.dd.panel_fill.linear_gradient")),
                DropdownOption(CssFillMode.FADE, ClientI18n.tr("ui.trainingdummy.main.dd.panel_fill.fade")),
                DropdownOption(CssFillMode.RAINBOW, ClientI18n.tr("ui.trainingdummy.main.dd.panel_fill.rainbow"))
            ),
            selectedValue = editingTheme.panelFillMode,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(panelFillMode = previewVal)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(panelFillMode = chosen)
                applyVisualChange(true)
            }
        )

        badgeBorderStyleDropdown = GlassDropdown(
            id = "badge_border_style",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.badge_border"),
            options = listOf(
                DropdownOption(UiBorderStyle.SOLID, ClientI18n.tr("ui.trainingdummy.main.dd.border.solid")),
                DropdownOption(UiBorderStyle.GRADIENT, ClientI18n.tr("ui.trainingdummy.main.dd.border.gradient")),
                DropdownOption(UiBorderStyle.FADE, ClientI18n.tr("ui.trainingdummy.main.dd.border.fade")),
                DropdownOption(UiBorderStyle.RAINBOW, ClientI18n.tr("ui.trainingdummy.main.dd.border.rainbow")),
                DropdownOption(UiBorderStyle.ANIMATED_PULSE, ClientI18n.tr("ui.trainingdummy.main.dd.border.pulse_short"))
            ),
            selectedValue = editingTheme.floatingBadgeBorderStyle,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (themeBeforeHover == null) themeBeforeHover = editingTheme
                    editingTheme = themeBeforeHover!!.copy(floatingBadgeBorderStyle = previewVal)
                    applyLocalPreviewState()
                } else {
                    themeBeforeHover?.let { saved ->
                        editingTheme = saved
                        themeBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                themeBeforeHover = null
                editingTheme = editingTheme.copy(floatingBadgeBorderStyle = chosen)
                applyVisualChange(true)
            }
        )

        hudAnchorDropdown = GlassDropdown(
            id = "hud_anchor",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.hud_anchor"),
            options = listOf(
                DropdownOption(SidePanelAnchor.TOP_LEFT, ClientI18n.tr("ui.trainingdummy.hud.anchor.top_left")),
                DropdownOption(SidePanelAnchor.TOP_RIGHT, ClientI18n.tr("ui.trainingdummy.hud.anchor.top_right")),
                DropdownOption(SidePanelAnchor.BOTTOM_LEFT, ClientI18n.tr("ui.trainingdummy.hud.anchor.bottom_left")),
                DropdownOption(SidePanelAnchor.BOTTOM_RIGHT, ClientI18n.tr("ui.trainingdummy.hud.anchor.bottom_right")),
                DropdownOption(SidePanelAnchor.CUSTOM, ClientI18n.tr("ui.trainingdummy.hud.anchor.custom"))
            ),
            selectedValue = editingPanel.anchor,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (panelBeforeHover == null) panelBeforeHover = editingPanel
                    editingPanel = panelBeforeHover!!.copy(anchor = previewVal)
                    applyLocalPreviewState()
                } else {
                    panelBeforeHover?.let { saved ->
                        editingPanel = saved
                        panelBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                panelBeforeHover = null
                editingPanel = editingPanel.copy(anchor = chosen)
                applyVisualChange(false)
            }
        )

        hudStyleDropdown = GlassDropdown(
            id = "hud_style",
            label = ClientI18n.tr("ui.trainingdummy.main.dd.hud_style"),
            options = listOf(
                DropdownOption(SidePanelVisualStyle.MODERN_GLASS, ClientI18n.tr("ui.trainingdummy.hud.style.dark_glass")),
                DropdownOption(SidePanelVisualStyle.COMPACT_MINIMAL, ClientI18n.tr("ui.trainingdummy.hud.style.minimal")),
                DropdownOption(SidePanelVisualStyle.BORDERLESS, ClientI18n.tr("ui.trainingdummy.hud.style.borderless"))
            ),
            selectedValue = editingPanel.visualStyle,
            onHoverPreview = { previewVal ->
                if (previewVal != null) {
                    if (panelBeforeHover == null) panelBeforeHover = editingPanel
                    editingPanel = panelBeforeHover!!.copy(visualStyle = previewVal)
                    applyLocalPreviewState()
                } else {
                    panelBeforeHover?.let { saved ->
                        editingPanel = saved
                        panelBeforeHover = null
                        applyLocalPreviewState()
                    }
                }
            },
            onSelect = { chosen ->
                panelBeforeHover = null
                editingPanel = editingPanel.copy(visualStyle = chosen)
                applyVisualChange(false)
            }
        )

        colorPicker = GlassColorPicker(
            targets = listOf(
                GlassColorPicker.ColorTarget(
                    id = "accent_primary",
                    label = ClientI18n.tr("ui.trainingdummy.main.color.primary"),
                    getter = { editingTheme.accentPrimary },
                    setter = { col -> editingTheme = editingTheme.copy(accentPrimary = col) },
                    tooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.color.primary.tip_title").withStyle(ChatFormatting.AQUA),
                        ClientI18n.comp("ui.trainingdummy.main.color.primary.tip_body").withStyle(ChatFormatting.GRAY)
                    )
                ),
                GlassColorPicker.ColorTarget(
                    id = "border_sec",
                    label = ClientI18n.tr("ui.trainingdummy.main.color.border_sec"),
                    getter = { editingTheme.borderSecondaryColor },
                    setter = { col -> editingTheme = editingTheme.copy(borderSecondaryColor = col) },
                    tooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.color.border_sec.tip_title").withStyle(ChatFormatting.AQUA),
                        ClientI18n.comp("ui.trainingdummy.main.color.border_sec.tip_body").withStyle(ChatFormatting.GRAY)
                    )
                ),
                GlassColorPicker.ColorTarget(
                    id = "panel_fill_2",
                    label = ClientI18n.tr("ui.trainingdummy.main.color.fill_2"),
                    getter = { editingTheme.panelFillSecondaryColor },
                    setter = { col -> editingTheme = editingTheme.copy(panelFillSecondaryColor = col) },
                    tooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.color.fill_2.tip_title").withStyle(ChatFormatting.AQUA),
                        ClientI18n.comp("ui.trainingdummy.main.color.fill_2.tip_body").withStyle(ChatFormatting.GRAY)
                    )
                ),
                GlassColorPicker.ColorTarget(
                    id = "float_1",
                    label = ClientI18n.tr("ui.trainingdummy.main.color.float_1"),
                    getter = { editingTheme.floatingPrimaryColor },
                    setter = { col -> editingTheme = editingTheme.copy(floatingPrimaryColor = col) },
                    tooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.color.float_1.tip_title").withStyle(ChatFormatting.AQUA),
                        ClientI18n.comp("ui.trainingdummy.main.color.float_1.tip_body").withStyle(ChatFormatting.GRAY)
                    )
                ),
                GlassColorPicker.ColorTarget(
                    id = "float_2",
                    label = ClientI18n.tr("ui.trainingdummy.main.color.float_2"),
                    getter = { editingTheme.floatingSecondaryColor },
                    setter = { col -> editingTheme = editingTheme.copy(floatingSecondaryColor = col) },
                    tooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.color.float_2.tip_title").withStyle(ChatFormatting.AQUA),
                        ClientI18n.comp("ui.trainingdummy.main.color.float_2.tip_body").withStyle(ChatFormatting.GRAY)
                    )
                ),
                GlassColorPicker.ColorTarget(
                    id = "float_outline",
                    label = ClientI18n.tr("ui.trainingdummy.main.color.outline"),
                    getter = { editingTheme.floatingOutlineColor },
                    setter = { col -> editingTheme = editingTheme.copy(floatingOutlineColor = col) },
                    tooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.color.outline.tip_title").withStyle(ChatFormatting.AQUA),
                        ClientI18n.comp("ui.trainingdummy.main.color.outline.tip_body").withStyle(ChatFormatting.GRAY)
                    )
                ),
                GlassColorPicker.ColorTarget(
                    id = "badge_bg",
                    label = ClientI18n.tr("ui.trainingdummy.main.color.badge_bg"),
                    getter = { editingTheme.floatingBadgeBgColor },
                    setter = { col -> editingTheme = editingTheme.copy(floatingBadgeBgColor = col) },
                    tooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.color.badge_bg.tip_title").withStyle(ChatFormatting.AQUA),
                        ClientI18n.comp("ui.trainingdummy.main.color.badge_bg.tip_body").withStyle(ChatFormatting.GRAY)
                    )
                )
            ),
            onPreviewChange = { applyLocalPreviewState() },
            onCommitChange = { applyVisualChange(true) }
        )
    }

    private fun buildPackDropdownOptions(): List<DropdownOption<String>> {
        val list = mutableListOf(
            DropdownOption("dark_glass", "Dark Glass", swatchColor = UiThemeProfile.DEFAULT_ACCENT_PRIMARY)
        )
        for (p in ThemePackManager.availablePacks()) {
            list.add(DropdownOption(p.id, p.displayName, swatchColor = p.profile.accentPrimary))
        }
        return list
    }

    private fun syncDropdownSelections() {
        displayModeDropdown?.selectedValue = editingTheme.outputDisplayMode
        worldPanelPlacementDropdown?.selectedValue = editingTheme.worldPanelPlacement
        packDropdown?.selectedValue = editingTheme.themeId
        borderStyleDropdown?.selectedValue = editingTheme.borderStyle
        fontDropdown?.selectedValue = editingTheme.fontId
        floatingStyleDropdown?.selectedValue = editingTheme.floatingStyle
        floatingAnimDropdown?.selectedValue = editingTheme.floatingAnimation
        outlineStyleDropdown?.selectedValue = editingTheme.floatingOutlineStyle
        outlineModeDropdown?.selectedValue = editingTheme.floatingOutlineMode
        textFillModeDropdown?.selectedValue = editingTheme.floatingTextFillMode
        panelFillModeDropdown?.selectedValue = editingTheme.panelFillMode
        badgeBorderStyleDropdown?.selectedValue = editingTheme.floatingBadgeBorderStyle
        hudAnchorDropdown?.selectedValue = editingPanel.anchor
        hudStyleDropdown?.selectedValue = editingPanel.visualStyle
        colorPicker?.syncFromTarget()
    }

    private fun allDropdowns(): List<GlassDropdown<*>> = listOfNotNull(
        displayModeDropdown,
        worldPanelPlacementDropdown,
        packDropdown,
        borderStyleDropdown,
        fontDropdown,
        floatingStyleDropdown,
        floatingAnimDropdown,
        outlineStyleDropdown,
        outlineModeDropdown,
        textFillModeDropdown,
        panelFillModeDropdown,
        badgeBorderStyleDropdown,
        hudAnchorDropdown,
        hudStyleDropdown
    )

    private fun activeVisualDropdowns(): List<GlassDropdown<*>> = buildList {
        packDropdown?.let { add(it) }
        fontDropdown?.let { add(it) }
        displayModeDropdown?.let { add(it) }
        if (editingTheme.outputDisplayMode.showsWorldPanel) {
            worldPanelPlacementDropdown?.let { add(it) }
        }
        if (editingConfig.effectiveFloatingDamageEnabled()) {
            floatingStyleDropdown?.let { add(it) }
            floatingAnimDropdown?.let { add(it) }
            outlineStyleDropdown?.let { add(it) }
            outlineModeDropdown?.let { add(it) }
            textFillModeDropdown?.let { add(it) }
            if (editingTheme.floatingBadgeEnabled) {
                badgeBorderStyleDropdown?.let { add(it) }
            }
        }
        if (editingPanel.enabled && editingTheme.outputDisplayMode.showsHud) {
            hudAnchorDropdown?.let { add(it) }
            hudStyleDropdown?.let { add(it) }
        }
        if (advancedCssExpanded) {
            borderStyleDropdown?.let { add(it) }
            panelFillModeDropdown?.let { add(it) }
        }
    }

    private fun dismissAllDropdowns(except: GlassDropdown<*>? = null) {
        for (dd in allDropdowns()) {
            if (dd !== except) dd.dismiss()
        }
    }

    private fun discoverAvailableFonts(): List<Pair<String, String>> {
        val excluded = setOf("minecraft:alt", "minecraft:illageralt")
        val seeds = linkedMapOf(
            "minecraft:default" to ClientI18n.tr("ui.trainingdummy.main.font.default"),
            "trainingdummy:clean_sans" to ClientI18n.tr("ui.trainingdummy.main.font.clean_sans"),
            "trainingdummy:classic_mono" to ClientI18n.tr("ui.trainingdummy.main.font.classic_mono"),
            "trainingdummy:fira_code" to ClientI18n.tr("ui.trainingdummy.main.font.fira_code"),
            "trainingdummy:classic_serif" to ClientI18n.tr("ui.trainingdummy.main.font.classic_serif"),
            "minecraft:uniform" to ClientI18n.tr("ui.trainingdummy.main.font.uniform")
        )
        runCatching {
            val resources = Minecraft.getInstance().resourceManager.listResources("font") { rl ->
                rl.path.endsWith(".json")
            }
            for (rl in resources.keys.sortedBy { it.toString() }) {
                val cleanPath = rl.path.removePrefix("font/").removeSuffix(".json")
                if (cleanPath.isBlank() || cleanPath.contains("include/")) continue
                val fontId = "${rl.namespace}:$cleanPath"
                if (fontId in excluded) continue
                if (fontId !in seeds) {
                    val pretty = cleanPath.split('/', '_').joinToString(" ") { part ->
                        part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                    }
                    val nsTag = if (rl.namespace == "minecraft") "" else " [${rl.namespace}]"
                    seeds[fontId] = "$pretty$nsTag"
                }
            }
        }
        return seeds.entries.map { it.key to it.value }
    }

    private var suppressSuperBackground: Boolean = false

    override fun isPauseScreen(): Boolean = false

    override fun renderBackground(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        if (suppressSuperBackground) return
        guiGraphics.fill(0, 0, width, height, editingTheme.overlayBackground)
    }

    override fun render(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        val now = System.nanoTime()
        val deltaSec = ((now - lastFrameNanos) / 1_000_000_000.0f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = now
        elapsedSeconds += deltaSec
        ModernUiRenderer.beginFrame(deltaSec)

        computeLayout()
        uiRegions.clear()
        dropTargets.clear()
        invSlotBounds.clear()
        curiosBtnVisible = false
        curiosPanelVisible = false
        pendingItemTooltip = null
        pendingComponentTooltip = null

        renderBackground(guiGraphics, mouseX, mouseY, partialTick)

        val theme = editingTheme
        ModernUiRenderer.drawAmbientParticles(guiGraphics, width, height, elapsedSeconds, theme)

        val mx = mouseX.toDouble() / uiScale.toDouble()
        val my = mouseY.toDouble() / uiScale.toDouble()

        val anyOpenDropdown = allDropdowns().firstOrNull { it.isOpen }
        val popupOpen = anyOpenDropdown != null || activePopover != null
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
                drawCustomFrame = false
            )

            renderHeader(guiGraphics, bgMx, bgMy, deltaSec, theme)
            ModernUiRenderer.drawFadeDivider(guiGraphics, modalX + 12f, modalY + 32f, modalW - 24f, theme, highlightCenter = true)

            renderSidebar(guiGraphics, bgMx, bgMy, theme)
            renderCenterZone(guiGraphics, bgMx, bgMy, deltaSec, theme)

            if (rightW > 0f) {
                val liveTelemetry = ClientCombatCache.getTelemetry(initialPayload.dummyEntityId) ?: DummyTelemetrySnapshot(
                    config = initialPayload.config,
                    lastHit = initialPayload.lastHit,
                    dpsSession = initialPayload.dpsSession,
                    accumulatorSession = initialPayload.accumulatorSession,
                    comparison = initialPayload.comparison
                )
                previewWidget.render(
                    guiGraphics,
                    font,
                    rightX,
                    bodyTop,
                    rightW,
                    bodyH,
                    initialPayload.dummyEntityId,
                    liveTelemetry,
                    editingConfig,
                    editingPanel,
                    bgMx,
                    bgMy,
                    deltaSec,
                    theme
                ) {
                    sendEquipAction(DummyEquipActionType.CLEAR_HIT_HISTORY)
                }
            }

            ModernUiRenderer.drawDivider(guiGraphics, modalX + 12f, modalY + modalH - 32f, modalW - 24f, theme)
            renderFooter(guiGraphics, bgMx, bgMy, deltaSec, theme)

            // Outer decorative PNG frame (e.g. Cherry Grove vines) overlays above borders, under popups
            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(0f, 0f, 20f)
            ModernUiRenderer.drawFrameOverlay(guiGraphics, modalX, modalY, modalW, modalH, theme)
            guiGraphics.pose().popPose()

            // Floating dropdown popup renders above all cards & scissored areas
            anyOpenDropdown?.renderPopup(guiGraphics, font, mx, my, vHeight, deltaSec, theme)
            if (activeSection == MainScreenSection.ENTITY_COMBAT && mimicSearchFocused) {
                renderMimicModAutocompletePopup(guiGraphics, mx, my, deltaSec, theme)
            }

            // Dragged inventory ItemStack renders smoothly under cursor
            if (draggingInvSlot != null && isDragMoved && !draggingStack.isEmpty) {
                guiGraphics.pose().pushPose()
                guiGraphics.pose().translate(0f, 0f, 250f)
                val ix = (dragMouseX - 8.0).toInt()
                val iy = (dragMouseY - 8.0).toInt()
                guiGraphics.renderItem(draggingStack, ix, iy)
                if (draggingStack.count > 1) {
                    guiGraphics.renderItemDecorations(font, draggingStack, ix, iy)
                }
                guiGraphics.pose().popPose()
            }

            activePopover?.render(guiGraphics, font, mx, my, theme)
        }

        if (!popupOpen && !isDragMoved) {
            val activeTooltip = pendingComponentTooltip
                ?: previewWidget.pendingTooltipLines
                ?: (if (activeSection == MainScreenSection.VISUAL_HUD) colorPicker?.pendingTooltipLines else null)
                ?: (if (activeSection == MainScreenSection.ENTITY_COMBAT) mimicryPreview.pendingTooltipLines else null)
            pendingItemTooltip?.let { stack ->
                guiGraphics.renderTooltip(font, stack, mouseX, mouseY)
            } ?: activeTooltip?.let { lines ->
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
        val rankLabel = ClientI18n.tr("ui.trainingdummy.main.tab.rankings")
        val rankBtnW = (ModernUiRenderer.measureWidth(font, rankLabel, theme) + 34f).coerceAtLeast(88f)
        val rankBtnX = modalX + modalW - 12f - rankBtnW
        val rankBtnY = modalY + 6f

        val embX = modalX + 12f
        val embY = modalY + 5f
        val embSize = 22f
        val embFill = UiThemeProfile.lerpColor(theme.effectiveColor(theme.cardBackground), theme.accentPrimary, 0.16f)
        val embBorder = UiThemeProfile.withOpacity(theme.accentPrimary, 0.65f)
        ModernUiRenderer.drawRoundedRect(guiGraphics, embX, embY, embSize, embSize, 6f, embFill, embBorder, 1.0f)
        ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.SWORDS, embX + 4.5f, embY + 4.5f, 13f, theme.accentPrimary)

        val hx = embX + embSize + 8f
        val hy = modalY + 5.5f
        val maxTitleZoneW = (rankBtnX - 10f - hx).coerceAtLeast(60f)
        val title = if (theme.fontUppercaseHeaders) "TRAINING DUMMY LAB" else "Training Dummy Lab"
        val heroScale = (maxOf(theme.fontScale, 1.0f) * 1.12f).coerceIn(1.06f, 1.24f)
        val safeTitle = ModernUiRenderer.truncateText(font, title, maxTitleZoneW / heroScale, theme)
        val endGradCol = UiThemeProfile.lerpColor(theme.textPrimary, theme.accentPrimary, 0.34f)

        // Crisp Hero Title: left vector emblem + soft glow & ice-white->cyan gradient (no thick bars)
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(hx, hy, 0f)
        guiGraphics.pose().scale(heroScale, heroScale, 1f)
        ModernUiRenderer.drawText(
            guiGraphics,
            font,
            safeTitle,
            0.5f,
            0.6f,
            UiThemeProfile.withOpacity(theme.accentPrimary, 0.22f),
            theme,
            shadow = false
        )
        ModernUiRenderer.drawGradientText(
            guiGraphics,
            font,
            safeTitle,
            0f,
            0f,
            theme.textPrimary,
            endGradCol,
            theme,
            shadow = false
        )
        guiGraphics.pose().popPose()

        val subScale = 0.80f
        val subText = ModernUiRenderer.truncateText(font, ClientI18n.tr("ui.trainingdummy.main.header.subtitle"), maxTitleZoneW / subScale, theme)
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(hx, modalY + 18.5f, 0f)
        guiGraphics.pose().scale(subScale, subScale, 1f)
        ModernUiRenderer.drawText(guiGraphics, font, subText, 0f, 0f, UiThemeProfile.withOpacity(theme.textSecondary, 0.82f), theme, shadow = false)
        guiGraphics.pose().popPose()

        val rankBtn = GlassButton(
            rankBtnX,
            rankBtnY,
            rankBtnW,
            20f,
            rankLabel,
            accent = theme.accentSecondary,
            enabled = editingConfig.tier.supportsRankings,
            vectorIcon = VectorIcon.STAR
        ) {
            openRankingsScreen()
        }
        rankBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        if (editingConfig.tier.supportsRankings) {
            uiRegions.register(rankBtnX, rankBtnY, rankBtnW, 20f) { openRankingsScreen() }
        }
    }

    private fun renderSidebar(guiGraphics: GuiGraphics, mx: Double, my: Double, theme: UiThemeProfile) {
        ModernUiRenderer.drawThemedBox(
            guiGraphics = guiGraphics,
            x = sidebarX,
            y = bodyTop,
            width = sidebarW,
            height = bodyH,
            radius = UiThemeProfile.RADIUS_CARD_PX,
            fillColor = theme.effectiveColor(theme.cardBackground),
            borderColor = theme.effectiveColor(theme.subtleBorder),
            theme = theme,
            timeSeconds = elapsedSeconds,
            drawCustomFrame = false
        )

        val pad = 8f
        val tabW = sidebarW - pad * 2f
        var ty = bodyTop + pad
        val tabH = 26f

        for ((sec, icon, titleKey) in sidebarTabs) {
            val title = ClientI18n.tr(titleKey)
            val active = activeSection == sec
            val hovered = mx >= sidebarX + pad && mx <= sidebarX + pad + tabW && my >= ty && my <= ty + tabH
            val hoverT = ModernUiRenderer.animateHover("sidebar_hov:${sec.name}", hovered, speed = 16f)
            val activeT = ModernUiRenderer.animateValue("sidebar_act:${sec.name}", if (active) 1f else 0f, speed = 16f, initialValue = if (active) 1f else 0f)
            val restBg = UiThemeProfile.lerpColor(
                theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BG),
                theme.effectiveColor(theme.cardHoverBackground),
                hoverT
            )
            val bg = UiThemeProfile.lerpColor(restBg, UiThemeProfile.withOpacity(theme.accentPrimary, 0.24f), activeT)
            val restBdr = UiThemeProfile.lerpColor(
                theme.effectiveColor(theme.subtleBorder),
                UiThemeProfile.withOpacity(theme.accentPrimary, 0.55f),
                hoverT
            )
            val border = UiThemeProfile.lerpColor(restBdr, theme.accentPrimary, activeT)
            ModernUiRenderer.drawRoundedRect(guiGraphics, sidebarX + pad, ty, tabW, tabH, UiThemeProfile.RADIUS_BUTTON_PX, bg, border, 1f)

            if (activeT > 0.02f) {
                ModernUiRenderer.drawRoundedRect(
                    guiGraphics,
                    sidebarX + pad + 2f,
                    ty + 5f,
                    2.5f,
                    tabH - 10f,
                    1.25f,
                    UiThemeProfile.withOpacity(theme.accentPrimary, activeT)
                )
            }

            val iconCol = UiThemeProfile.lerpColor(theme.textSecondary, theme.accentPrimary, maxOf(activeT, hoverT * 0.65f))
            val txtCol = UiThemeProfile.lerpColor(theme.textSecondary, theme.textPrimary, maxOf(activeT, hoverT * 0.65f))
            ModernUiRenderer.drawVectorIcon(guiGraphics, icon, sidebarX + pad + 7f, ty + 8f, 10f, iconCol, 1.2f)
            ModernUiRenderer.drawText(guiGraphics, font, ModernUiRenderer.truncateText(font, title, tabW - 26f, theme), sidebarX + pad + 21f, ty + 9f, txtCol, theme)

            uiRegions.register(sidebarX + pad, ty, tabW, tabH) {
                switchSection(sec)
            }
            ty += tabH + 6f
        }

        val summaryH = 52f
        if (bodyTop + bodyH - ty > summaryH + 8f) {
            val sy = bodyTop + bodyH - pad - summaryH
            ModernUiRenderer.drawDivider(guiGraphics, sidebarX + pad, sy - 6f, tabW, theme)
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                sidebarX + pad,
                sy,
                tabW,
                summaryH,
                UiThemeProfile.RADIUS_BUTTON_PX,
                theme.effectiveColor(theme.panelBackground),
                theme.effectiveColor(theme.subtleBorder),
                1f
            )
            ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.sidebar.current_state"), sidebarX + pad + 6f, sy + 6f, theme.textMuted, theme)
            val modeLbl = ModernUiRenderer.truncateText(font, modeDisplayName(editingConfig.effectiveMode()), tabW - 12f, theme)
            ModernUiRenderer.drawText(guiGraphics, font, modeLbl, sidebarX + pad + 6f, sy + 19f, theme.accentPrimary, theme)
            val mimicName = if (editingConfig.mimicryProfile.isDefaultDummy) ClientI18n.tr("ui.trainingdummy.common.default_dummy") else editingConfig.mimicryProfile.displayName
            val mimicLbl = ModernUiRenderer.truncateText(font, mimicName, tabW - 12f, theme)
            ModernUiRenderer.drawText(guiGraphics, font, mimicLbl, sidebarX + pad + 6f, sy + 32f, theme.textSecondary, theme)
        }
    }

    private fun switchSection(sec: MainScreenSection) {
        dismissAllDropdowns()
        activeSection = sec
        centerScroll.scrollTo(0f)
        setMimicSearchFocus(false)
        colorPicker?.hexFocused = false
        computeLayout()
        if (sec == MainScreenSection.VISUAL_HUD) {
            previewWidget.activeTab = PreviewPanelTab.SIDE_HUD
            syncDropdownSelections()
        } else if (sec == MainScreenSection.GENERAL_MODES) {
            previewWidget.activeTab = PreviewPanelTab.HISTORY
        }
        if (sec == MainScreenSection.RANKINGS && !rankingsRequestedOnce) {
            rankingsRequestedOnce = true
            PacketDistributor.sendToServer(RequestRankingsPayload(inlineRankFilter))
        }
    }

    private fun renderCenterZone(guiGraphics: GuiGraphics, mx: Double, my: Double, deltaSec: Float, theme: UiThemeProfile) {
        val scrollOffset = centerScroll.step(deltaSec)
        var contentHeight = 160f

        val allSliders = listOfNotNull(
            tankHpSlider, dpsWinSlider, dpsIdleSlider,
            hudScaleSlider, hudOpacitySlider, hudTimeoutSlider, hudOffsetXSlider, hudOffsetYSlider,
            worldScaleSlider, worldPanelBaseTiltSlider, worldPanelTimeoutSlider, panelGradientAngleSlider,
            floatingScaleSlider, outlineWidthSlider,
            badgeRadiusSlider, badgeBorderWidthSlider, badgePaddingSlider,
            themeOpacitySlider, borderWidthSlider, borderSpeedSlider, fontScaleSlider
        )
        allSliders.forEach {
            it.minClipY = -100f
            it.maxClipY = -100f
        }

        ModernUiRenderer.withScissor(guiGraphics, centerX.toInt(), bodyTop.toInt(), centerW.toInt(), bodyH.toInt()) {
            val cardW = (centerW - 8f).coerceAtLeast(120f)
            var cy = bodyTop - scrollOffset

            cy = when (activeSection) {
                MainScreenSection.GENERAL_MODES -> renderLab3dAndModesCards(guiGraphics, centerX, cy, cardW, mx, my, deltaSec, theme)
                MainScreenSection.ENTITY_COMBAT -> renderEntityConfigCards(guiGraphics, centerX, cy, cardW, mx, my, deltaSec, theme)
                MainScreenSection.RANKINGS -> renderRankingsCards(guiGraphics, centerX, cy, cardW, mx, my, deltaSec, theme)
                MainScreenSection.VISUAL_HUD -> renderVisualAndThemesCards(guiGraphics, centerX, cy, cardW, mx, my, deltaSec, theme)
            }

            contentHeight = (cy + scrollOffset) - bodyTop + 6f
        }

        centerScroll.updateBounds(contentHeight, bodyH)
        ModernUiRenderer.drawScrollbar(guiGraphics, centerX + centerW - 4f, bodyTop + 4f, bodyH - 8f, contentHeight, bodyH, scrollOffset, theme)
    }

    private data class CompactSlotSpec(
        val slot: EquipmentSlot,
        val label: String,
        val col: Int,
        val row: Int,
        val emptySprite: ResourceLocation
    )

    private fun canAcceptDrop(dummy: TrainingDummyEntity?, stack: ItemStack, specSlot: EquipmentSlot): Boolean {
        if (stack.isEmpty) return false
        if (specSlot == EquipmentSlot.MAINHAND || specSlot == EquipmentSlot.OFFHAND) return true
        if (dummy != null && stack.canEquip(specSlot, dummy)) return true
        return DummyEquipmentHandler.targetSlotForItem(stack) == specSlot
    }

    private fun renderLab3dAndModesCards(
        guiGraphics: GuiGraphics,
        x: Float,
        startY: Float,
        w: Float,
        mx: Double,
        my: Double,
        deltaSec: Float,
        theme: UiThemeProfile
    ): Float {
        var cy = startY
        val pad = 10f
        val innerW = w - pad * 2f
        val dummy = minecraft?.level?.getEntity(initialPayload.dummyEntityId) as? TrainingDummyEntity
        val details = ClientCombatCache.getDetails(initialPayload.dummyEntityId)

        ClientCombatCache.getActiveStatusBanner()?.let { bannerMsg ->
            val msgLines = font.split(ModernUiRenderer.styledComponent(bannerMsg, theme), (innerW - 8f).toInt().coerceAtLeast(40))
            val bh = pad + msgLines.size * 10f + 8f
            ModernUiRenderer.drawCard(guiGraphics, x, cy, w, bh, hovered = false, focused = true, theme = theme, accentOverride = theme.semanticWarning)
            var by = cy + 6f
            for (line in msgLines) {
                ModernUiRenderer.drawFormattedLine(guiGraphics, font, line, x + pad, by, theme.semanticWarning, theme)
                by += 10f
            }
            cy += bh + 8f
        }

        // --- CARD 1: Compact 3D Preview (+ Collapsible Curios Panel) + Square Slots + Actions + Player Inventory ---
        val curioEntries = details?.curioSlots ?: emptyList()
        val curiosLoaded = details?.curiosLoaded == true
        if (!curiosLoaded && curiosPanelExpanded) {
            curiosPanelExpanded = false
        }
        val showCuriosDock = curiosLoaded && curiosPanelExpanded

        val topSubHeight = 112f
        val topGap = if (showCuriosDock) 4f else 6f
        val curioCell = 20f
        val curioGap = 2f
        val curioPad = 4f
        val curioScrollReserve = 5f
        val curioCols = if (innerW >= 324f) 3 else 2
        val curiosDockW = if (showCuriosDock) {
            curioPad * 2f + curioCols * curioCell + (curioCols - 1) * curioGap + curioScrollReserve
        } else {
            0f
        }

        val slotSize = if (showCuriosDock && innerW < 288f) 22f else 24f
        val slotGap = if (showCuriosDock && innerW < 288f) 3f else 4f
        val slotsBlockW = slotSize * 2f + slotGap

        val previewColW = if (showCuriosDock) {
            min(82f, (innerW * 0.25f).coerceAtLeast(66f))
        } else {
            min(104f, (innerW * 0.34f).coerceAtLeast(82f))
        }

        val canEquip = editingConfig.tier.supportsEquipment
        val invSlotSize = min(18f, ((innerW - 8 * 2f) / 9f)).coerceAtLeast(13f)
        val invPitch = invSlotSize + 2f
        val invSectionH = if (canEquip) 15f + 4f * invPitch + 6f else 24f

        val card1H = pad + 19f + 6f + topSubHeight + 6f + invSectionH + pad
        ModernUiRenderer.drawCard(guiGraphics, x, cy, w, card1H, hovered = false, focused = false, theme = theme)

        var iy = cy + pad
        iy += ModernUiRenderer.drawCardHeader(
            guiGraphics, font, x + pad, iy, innerW,
            VectorIcon.SWORDS, theme.accentPrimary,
            ClientI18n.tr("ui.trainingdummy.main.lab.card_preview_equip"),
            null,
            theme
        )
        if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= cy + pad && my <= iy) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.lab.card_preview_equip").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp(
                    if (canEquip) "ui.trainingdummy.main.lab.tip.preview_drag_hint" else "ui.trainingdummy.main.lab.tip.requires_upgrade"
                ).withStyle(ChatFormatting.GRAY)
            )
        }
        iy += 6f

        val topStartY = iy
        val draggingItemNow = draggingInvSlot != null && isDragMoved && !draggingStack.isEmpty
        preview3d.render(
            guiGraphics,
            font,
            x + pad,
            topStartY,
            previewColW,
            topSubHeight,
            dummy,
            mx,
            my,
            theme,
            previewBehaviorMode = editingConfig.effectiveBehaviorMode()
        )

        // Compact inventory-style Curios toggle button in top-left corner of 3D Preview (only when Curios is installed)
        var hoveringCuriosBtn = false
        if (curiosLoaded) {
            val cBtnSize = 16f
            val cBtnX = x + pad + 4f
            val cBtnY = topStartY + 4f
            curiosBtnX = cBtnX
            curiosBtnY = cBtnY
            curiosBtnSize = cBtnSize
            curiosBtnVisible = true

            hoveringCuriosBtn = isInsideViewport(mx, my) && mx >= cBtnX && mx <= cBtnX + cBtnSize && my >= cBtnY && my <= cBtnY + cBtnSize
            val cHovT = ModernUiRenderer.animateHover("curios_toggle_btn", hoveringCuriosBtn, speed = 18f, deltaSeconds = deltaSec)
            val cActT = ModernUiRenderer.animateValue("curios_toggle_act", if (curiosPanelExpanded) 1f else 0f, speed = 16f, deltaSeconds = deltaSec)
            val closedFill = theme.effectiveColor(theme.panelBackground)
            val closedHoverFill = theme.effectiveColor(theme.cardHoverBackground)
            val activeAccent = if (curioCosmeticMode) 0xFFA855F7.toInt() else UiThemeProfile.lerpColor(theme.semanticWarning, 0xFFFACC15.toInt(), 0.55f)
            val activeFill = UiThemeProfile.lerpColor(closedFill, UiThemeProfile.withOpacity(activeAccent, 0.42f), 0.72f)
            val btnFill = UiThemeProfile.lerpColor(
                UiThemeProfile.lerpColor(closedFill, closedHoverFill, cHovT),
                activeFill,
                cActT
            )
            val closedBorder = UiThemeProfile.lerpColor(
                theme.effectiveColor(theme.subtleBorder),
                UiThemeProfile.withOpacity(activeAccent, 0.85f),
                cHovT
            )
            val btnBorder = UiThemeProfile.lerpColor(closedBorder, activeAccent, cActT)
            val closedIconTint = UiThemeProfile.lerpColor(theme.textSecondary, activeAccent, cHovT)
            val iconTint = UiThemeProfile.lerpColor(closedIconTint, 0xFFFDF4FF.toInt(), cActT * 0.55f)

            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(0f, 0f, 228f)
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                cBtnX,
                cBtnY,
                cBtnSize,
                cBtnSize,
                4f,
                btnFill,
                btnBorder,
                if (curiosPanelExpanded) 1.35f else 1.0f
            )
            ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.CURIOS, cBtnX + 2.5f, cBtnY + 2.5f, 11f, iconTint)
            if (curiosPanelExpanded) {
                ModernUiRenderer.drawRoundedRect(
                    guiGraphics,
                    cBtnX + cBtnSize - 4.2f,
                    cBtnY + cBtnSize - 4.2f,
                    2.6f,
                    2.6f,
                    1.3f,
                    activeAccent,
                    0xFF0B0F19.toInt(),
                    0.6f
                )
            }
            guiGraphics.flush()
            guiGraphics.pose().popPose()

            if (hoveringCuriosBtn && !draggingItemNow) {
                val equippedCount = curioEntries.count { !it.stack.isEmpty }
                val cosmeticCount = curioEntries.count { !it.cosmeticStack.isEmpty }
                val lines = mutableListOf(
                    ClientI18n.comp("ui.trainingdummy.main.curios.btn_title").withStyle(ChatFormatting.GOLD),
                    ClientI18n.comp(
                        if (curiosPanelExpanded) "ui.trainingdummy.main.curios.btn_collapse" else "ui.trainingdummy.main.curios.btn_expand"
                    ).withStyle(ChatFormatting.GRAY),
                    ClientI18n.comp("ui.trainingdummy.main.curios.btn_count", equippedCount, curioEntries.size).withStyle(ChatFormatting.LIGHT_PURPLE)
                )
                if (cosmeticCount > 0) {
                    lines.add(ClientI18n.comp("ui.trainingdummy.main.curios.cosmetic_count", cosmeticCount).withStyle(ChatFormatting.DARK_PURPLE))
                }
                pendingComponentTooltip = lines
            }
        }

        if (isInsideViewport(mx, my) && !draggingItemNow && !hoveringCuriosBtn && preview3d.isHovered(mx, my)) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.lab.tip.preview3d_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.lab.tip.preview3d_drag").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.lab.tip.preview3d_lmb").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.lab.tip.preview3d_rmb").withStyle(ChatFormatting.DARK_GRAY)
            )
        }

        // Optional docked scrollable Curios panel next to 3D Preview
        val blockAtlas = minecraft?.getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
        if (showCuriosDock) {
            val cPanelX = x + pad + previewColW + topGap
            val cPanelY = topStartY
            curiosPanelX = cPanelX
            curiosPanelY = cPanelY
            curiosPanelW = curiosDockW
            curiosPanelH = topSubHeight
            curiosPanelVisible = true

            val cosmeticPurple = 0xFFA855F7.toInt()
            val cosmeticPurpleBright = 0xFFC084FC.toInt()
            val panelBorderCol = if (curioCosmeticMode) {
                UiThemeProfile.withOpacity(cosmeticPurple, 0.85f)
            } else {
                UiThemeProfile.withOpacity(theme.accentSecondary, 0.58f)
            }
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                cPanelX,
                cPanelY,
                curiosDockW,
                topSubHeight,
                UiThemeProfile.RADIUS_BUTTON_PX,
                theme.effectiveColor(theme.panelBackground),
                panelBorderCol,
                1.0f
            )

            // Compact header with Title + Cosmetics Mode Toggle (ribbon/bow icon)
            val cHeaderH = 16f
            val cosBtnSize = 13f
            val cosBtnX = cPanelX + curiosDockW - curioPad - cosBtnSize
            val cosBtnY = cPanelY + 1.8f
            val cosBtnHov = isInsideViewport(mx, my) &&
                mx >= cosBtnX && mx <= cosBtnX + cosBtnSize &&
                my >= cosBtnY && my <= cosBtnY + cosBtnSize
            val cosHovT = ModernUiRenderer.animateHover("curios_cosmetic_btn", cosBtnHov, speed = 18f, deltaSeconds = deltaSec)
            val cosActT = ModernUiRenderer.animateValue("curios_cosmetic_act", if (curioCosmeticMode) 1f else 0f, speed = 16f, deltaSeconds = deltaSec)
            val cosFill = UiThemeProfile.lerpColor(
                UiThemeProfile.lerpColor(theme.effectiveColor(theme.cardBackground), theme.effectiveColor(theme.cardHoverBackground), cosHovT),
                UiThemeProfile.withOpacity(cosmeticPurple, 0.34f),
                cosActT
            )
            val cosBorder = UiThemeProfile.lerpColor(
                UiThemeProfile.lerpColor(theme.effectiveColor(theme.subtleBorder), theme.textSecondary, cosHovT),
                cosmeticPurpleBright,
                cosActT
            )
            val cosIconTint = UiThemeProfile.lerpColor(
                UiThemeProfile.lerpColor(theme.textMuted, theme.textPrimary, cosHovT),
                cosmeticPurpleBright,
                cosActT
            )

            val cTitleKey = if (curioCosmeticMode) "ui.trainingdummy.main.curios.cosmetics_short" else "ui.trainingdummy.main.curios.panel_short"
            val cTitleMaxW = (cosBtnX - (cPanelX + curioPad) - 3f).coerceAtLeast(16f)
            val cTitleStr = ModernUiRenderer.truncateText(font, ClientI18n.tr(cTitleKey), cTitleMaxW, theme)
            ModernUiRenderer.drawText(
                guiGraphics,
                font,
                cTitleStr,
                cPanelX + curioPad,
                cPanelY + 4f,
                if (curioCosmeticMode) cosmeticPurpleBright else theme.accentSecondary,
                theme
            )

            ModernUiRenderer.drawRoundedRect(guiGraphics, cosBtnX, cosBtnY, cosBtnSize, cosBtnSize, 3.5f, cosFill, cosBorder, if (curioCosmeticMode) 1.2f else 0.9f)
            ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.COSMETICS, cosBtnX + 1.5f, cosBtnY + 1.5f, 10f, cosIconTint)
            uiRegions.register(cosBtnX, cosBtnY, cosBtnSize, cosBtnSize, centerX, bodyTop, centerW, bodyH) {
                curioCosmeticMode = !curioCosmeticMode
            }
            if (cosBtnHov && !draggingItemNow) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.main.curios.cosmetic_toggle_title").withStyle(ChatFormatting.LIGHT_PURPLE),
                    ClientI18n.comp(
                        if (curioCosmeticMode) "ui.trainingdummy.main.curios.cosmetic_toggle_on" else "ui.trainingdummy.main.curios.cosmetic_toggle_off"
                    ).withStyle(if (curioCosmeticMode) ChatFormatting.GREEN else ChatFormatting.GRAY),
                    ClientI18n.comp("ui.trainingdummy.main.curios.cosmetic_toggle_desc").withStyle(ChatFormatting.DARK_GRAY)
                )
            }

            ModernUiRenderer.drawDivider(guiGraphics, cPanelX + curioPad, cPanelY + cHeaderH, curiosDockW - curioPad * 2f, theme)

            val cViewTop = cPanelY + cHeaderH + 2f
            val cViewBottom = cPanelY + topSubHeight - 3f
            val cViewH = (cViewBottom - cViewTop).coerceAtLeast(16f)
            val curioOffset = curiosScroll.step(deltaSec)
            val cClipTop = max(cViewTop, bodyTop)
            val cClipBottom = min(cViewBottom, bodyBottom)
            val curioRows = if (curioEntries.isNotEmpty()) ceil(curioEntries.size / curioCols.toDouble()).toInt() else 0
            val curioContentH = if (curioRows > 0) curioRows * (curioCell + curioGap) + 2f else 18f

            if (cClipBottom > cClipTop) {
                ModernUiRenderer.withScissor(
                    guiGraphics,
                    (cPanelX + 1f).toInt(),
                    cClipTop.toInt(),
                    (curiosDockW - 2f).toInt(),
                    (cClipBottom - cClipTop).toInt()
                ) {
                    if (curioEntries.isEmpty()) {
                        ModernUiRenderer.drawText(
                            guiGraphics,
                            font,
                            ModernUiRenderer.truncateText(font, ClientI18n.tr("ui.trainingdummy.main.curios.empty_short"), curiosDockW - curioPad * 2f, theme),
                            cPanelX + curioPad,
                            cViewTop + 4f,
                            theme.textMuted,
                            theme
                        )
                    } else {
                        val curioDropValid = draggingItemNow && CuriosCompat.isCurioItem(draggingStack)
                        val gridStartX = cPanelX + curioPad
                        curioEntries.forEachIndexed { idx, entry ->
                            val col = idx % curioCols
                            val row = idx / curioCols
                            val sx = gridStartX + col * (curioCell + curioGap)
                            val sy = cViewTop - curioOffset + row * (curioCell + curioGap)
                            if (sy + curioCell < cClipTop - 2f || sy > cClipBottom + 2f) return@forEachIndexed

                            val inCurioClip = my >= cClipTop && my <= cClipBottom && mx >= cPanelX && mx <= cPanelX + curiosDockW
                            // Small per-slot visibility toggle square in top-right corner, slightly below top border
                            val visSize = 5.5f
                            val visX = sx + curioCell - visSize - 0.8f
                            val visY = sy + 1.8f
                            val visHov = inCurioClip && mx >= visX - 1f && mx <= visX + visSize + 1f && my >= visY - 1f && my <= visY + visSize + 1f
                            val hov = !visHov && inCurioClip && mx >= sx && mx <= sx + curioCell && my >= sy && my <= sy + curioCell

                            val cosmeticEnabledForSlot = curioCosmeticMode && entry.hasCosmetic
                            val cosmeticBlockedForSlot = curioCosmeticMode && !entry.hasCosmetic
                            val shownStack = when {
                                cosmeticEnabledForSlot -> entry.cosmeticStack
                                cosmeticBlockedForSlot -> ItemStack.EMPTY
                                else -> entry.stack
                            }

                            val slotAccepts = curioDropValid && !cosmeticBlockedForSlot && (minecraft?.player?.let { p ->
                                CuriosCompat.canEquipInCurioSlot(p, entry.slotType, entry.slotIndex, draggingStack)
                            } ?: true)

                            val bdr = when {
                                slotAccepts && hov -> theme.semanticSuccess
                                slotAccepts -> if (cosmeticEnabledForSlot) cosmeticPurpleBright else theme.accentSecondary
                                cosmeticEnabledForSlot && hov -> cosmeticPurpleBright
                                cosmeticEnabledForSlot -> UiThemeProfile.withOpacity(cosmeticPurple, if (!shownStack.isEmpty) 0.92f else 0.72f)
                                cosmeticBlockedForSlot -> UiThemeProfile.withOpacity(theme.subtleBorder, 0.55f)
                                hov -> theme.accentSecondary
                                !shownStack.isEmpty -> UiThemeProfile.withOpacity(theme.accentSecondary, 0.68f)
                                else -> theme.effectiveColor(theme.subtleBorder)
                            }

                            if (cosmeticEnabledForSlot) {
                                val topGrad = when {
                                    slotAccepts && hov -> UiThemeProfile.withOpacity(theme.semanticSuccess, 0.36f)
                                    hov -> 0xB86B46A8.toInt()
                                    else -> 0xA8584878.toInt()
                                }
                                val botGrad = when {
                                    slotAccepts && hov -> UiThemeProfile.withOpacity(theme.semanticSuccess, 0.56f)
                                    hov -> 0xE6A855F7.toInt()
                                    else -> 0xD89333EA.toInt()
                                }
                                ModernUiRenderer.drawRoundedGradientRect(
                                    guiGraphics,
                                    sx,
                                    sy,
                                    curioCell,
                                    curioCell,
                                    4f,
                                    topGrad,
                                    botGrad,
                                    bdr,
                                    if (slotAccepts || hov) 1.25f else 0.95f
                                )
                            } else {
                                val fill = when {
                                    cosmeticBlockedForSlot -> UiThemeProfile.withOpacity(theme.panelBackground, 0.65f)
                                    slotAccepts && hov -> UiThemeProfile.withOpacity(theme.semanticSuccess, 0.28f)
                                    slotAccepts -> UiThemeProfile.withOpacity(theme.accentSecondary, 0.18f)
                                    hov -> theme.effectiveColor(theme.cardHoverBackground)
                                    else -> theme.effectiveColor(theme.cardBackground)
                                }
                                ModernUiRenderer.drawRoundedRect(
                                    guiGraphics,
                                    sx,
                                    sy,
                                    curioCell,
                                    curioCell,
                                    4f,
                                    fill,
                                    bdr,
                                    if (slotAccepts) 1.3f else 0.9f
                                )
                            }

                            if (canEquip && !cosmeticBlockedForSlot && sy + curioCell > cClipTop && sy < cClipBottom) {
                                dropTargets.add(
                                    DropTargetBounds(
                                        x = sx,
                                        y = max(sy, cClipTop),
                                        w = curioCell,
                                        h = (min(sy + curioCell, cClipBottom) - max(sy, cClipTop)).coerceAtLeast(1f),
                                        equipmentSlot = null,
                                        curioSlotType = entry.slotType,
                                        curioSlotIndex = entry.slotIndex,
                                        isCosmetic = curioCosmeticMode
                                    )
                                )
                            }

                            val itemOff = ((curioCell - 16f) * 0.5f).toInt()
                            if (!shownStack.isEmpty) {
                                guiGraphics.renderItem(shownStack, sx.toInt() + itemOff, sy.toInt() + itemOff)
                                if (hov && !draggingItemNow) pendingItemTooltip = shownStack
                                if (canEquip) {
                                    uiRegions.register(sx, sy, curioCell, curioCell, cPanelX, cClipTop, curiosDockW, cClipBottom - cClipTop) {
                                        sendEquipAction(
                                            DummyEquipActionType.CURIO_SLOT_CLICK,
                                            curioSlotType = entry.slotType,
                                            curioSlotIndex = entry.slotIndex,
                                            isCosmetic = curioCosmeticMode
                                        )
                                    }
                                }
                            } else {
                                renderOfficialCurioSlotIcon(
                                    guiGraphics = guiGraphics,
                                    blockAtlas = blockAtlas,
                                    slotType = entry.slotType,
                                    ix = sx.toInt() + itemOff,
                                    iy = sy.toInt() + itemOff,
                                    alpha = when {
                                        cosmeticBlockedForSlot -> 0.30f
                                        cosmeticEnabledForSlot -> if (hov) 0.90f else 0.65f
                                        else -> if (hov) 0.85f else 0.52f
                                    },
                                    theme = theme
                                )
                                if (hov && !draggingItemNow) {
                                    val prettyName = resolveCurioSlotDisplayName(entry.slotType)
                                    pendingComponentTooltip = when {
                                        cosmeticBlockedForSlot -> listOf(
                                            ClientI18n.comp("ui.trainingdummy.main.curios.slot_format", prettyName, entry.slotIndex + 1).withStyle(ChatFormatting.GRAY),
                                            ClientI18n.comp("ui.trainingdummy.main.curios.cosmetic_unsupported").withStyle(ChatFormatting.DARK_GRAY)
                                        )
                                        cosmeticEnabledForSlot -> listOf(
                                            ClientI18n.comp("ui.trainingdummy.main.curios.cosmetic_slot_format", prettyName, entry.slotIndex + 1).withStyle(ChatFormatting.LIGHT_PURPLE),
                                            ClientI18n.comp("ui.trainingdummy.main.curios.cosmetic_drop_hint").withStyle(ChatFormatting.GRAY)
                                        )
                                        else -> listOf(
                                            ClientI18n.comp("ui.trainingdummy.main.curios.slot_format", prettyName, entry.slotIndex + 1).withStyle(ChatFormatting.LIGHT_PURPLE),
                                            ClientI18n.comp("ui.trainingdummy.main.curios.drop_hint").withStyle(ChatFormatting.GRAY)
                                        )
                                    }
                                }
                            }

                            // Per-slot Visibility toggle square (rendered on top of item icon; registered AFTER slot region to intercept clicks)
                            val visFill = when {
                                entry.renders && visHov -> 0xFFFFFFFF.toInt()
                                entry.renders -> 0xFFE5E7EB.toInt()
                                visHov -> 0xFF475569.toInt()
                                else -> 0xD01F2937.toInt()
                            }
                            val visBorder = when {
                                visHov -> theme.accentPrimary
                                entry.renders -> 0xFF111827.toInt()
                                else -> 0xFF6B7280.toInt()
                            }
                            guiGraphics.pose().pushPose()
                            guiGraphics.pose().translate(0f, 0f, 200f)
                            ModernUiRenderer.drawRoundedRect(
                                guiGraphics,
                                visX,
                                visY,
                                visSize,
                                visSize,
                                1.2f,
                                visFill,
                                visBorder,
                                0.85f
                            )
                            guiGraphics.pose().popPose()

                            if (canEquip) {
                                uiRegions.register(visX - 1f, visY - 1f, visSize + 2f, visSize + 2f, cPanelX, cClipTop, curiosDockW, cClipBottom - cClipTop) {
                                    sendEquipAction(
                                        DummyEquipActionType.TOGGLE_CURIO_VISIBILITY,
                                        curioSlotType = entry.slotType,
                                        curioSlotIndex = entry.slotIndex
                                    )
                                }
                            }
                            if (visHov && !draggingItemNow) {
                                pendingComponentTooltip = listOf(
                                    ClientI18n.comp("ui.trainingdummy.main.curios.vis_title").withStyle(ChatFormatting.AQUA),
                                    ClientI18n.comp(
                                        if (entry.renders) "ui.trainingdummy.main.curios.vis_shown" else "ui.trainingdummy.main.curios.vis_hidden"
                                    ).withStyle(if (entry.renders) ChatFormatting.GREEN else ChatFormatting.RED),
                                    ClientI18n.comp("ui.trainingdummy.main.curios.vis_note").withStyle(ChatFormatting.GRAY)
                                )
                            }
                        }
                    }
                }
            }

            curiosScroll.updateBounds(curioContentH, cViewH)
            ModernUiRenderer.drawScrollbar(
                guiGraphics,
                cPanelX + curiosDockW - 4.5f,
                cViewTop + 1f,
                cViewH - 2f,
                curioContentH,
                cViewH,
                curioOffset,
                theme
            )
        }

        val slotsX = if (showCuriosDock) {
            x + pad + previewColW + topGap + curiosDockW + topGap
        } else {
            x + pad + previewColW + topGap
        }
        val compactSlots = listOf(
            CompactSlotSpec(EquipmentSlot.HEAD, ClientI18n.tr("ui.trainingdummy.main.slot.helmet"), 0, 0, InventoryMenu.EMPTY_ARMOR_SLOT_HELMET),
            CompactSlotSpec(EquipmentSlot.CHEST, ClientI18n.tr("ui.trainingdummy.main.slot.chestplate"), 0, 1, InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE),
            CompactSlotSpec(EquipmentSlot.LEGS, ClientI18n.tr("ui.trainingdummy.main.slot.leggings"), 0, 2, InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS),
            CompactSlotSpec(EquipmentSlot.FEET, ClientI18n.tr("ui.trainingdummy.main.slot.boots"), 0, 3, InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS),
            CompactSlotSpec(EquipmentSlot.MAINHAND, ClientI18n.tr("ui.trainingdummy.main.slot.mainhand"), 1, 0, ResourceLocation.withDefaultNamespace("item/empty_slot_sword")),
            CompactSlotSpec(EquipmentSlot.OFFHAND, ClientI18n.tr("ui.trainingdummy.main.slot.offhand"), 1, 1, InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD)
        )
        for (spec in compactSlots) {
            val sx = slotsX + spec.col * (slotSize + slotGap)
            val sy = topStartY + spec.row * (slotSize + slotGap)
            val stack = dummy?.getItemBySlot(spec.slot) ?: ItemStack.EMPTY
            val hovered = isInsideViewport(mx, my) && mx >= sx && mx <= sx + slotSize && my >= sy && my <= sy + slotSize
            val canAccept = draggingItemNow && canEquip && canAcceptDrop(dummy, draggingStack, spec.slot)
            val bg = when {
                canAccept && hovered -> UiThemeProfile.withOpacity(theme.semanticSuccess, 0.28f)
                canAccept -> UiThemeProfile.withOpacity(theme.accentPrimary, 0.16f)
                hovered && canEquip -> theme.effectiveColor(theme.cardHoverBackground)
                else -> theme.effectiveColor(theme.panelBackground)
            }
            val border = when {
                canAccept && hovered -> theme.semanticSuccess
                canAccept -> theme.accentPrimary
                hovered && canEquip -> theme.accentPrimary
                !stack.isEmpty -> UiThemeProfile.withOpacity(theme.accentPrimary, 0.65f)
                else -> theme.effectiveColor(theme.subtleBorder)
            }
            ModernUiRenderer.drawRoundedRect(guiGraphics, sx, sy, slotSize, slotSize, 4f, bg, border, if (canAccept) 1.5f else 1f)

            if (canEquip) {
                dropTargets.add(DropTargetBounds(sx, sy, slotSize, slotSize, spec.slot))
            }

            val itemOff = ((slotSize - 16f) * 0.5f).toInt()
            if (!stack.isEmpty) {
                guiGraphics.renderItem(stack, sx.toInt() + itemOff, sy.toInt() + itemOff)
                if (hovered && !draggingItemNow) pendingItemTooltip = stack
                if (canEquip) {
                    uiRegions.register(sx, sy, slotSize, slotSize, centerX, bodyTop, centerW, bodyH) {
                        sendEquipAction(DummyEquipActionType.UNEQUIP_DUMMY_SLOT, equipmentSlot = spec.slot)
                    }
                }
            } else {
                val sprite = blockAtlas?.apply(spec.emptySprite)
                if (sprite != null) {
                    guiGraphics.flush()
                    RenderSystem.enableBlend()
                    RenderSystem.defaultBlendFunc()
                    guiGraphics.setColor(1f, 1f, 1f, 0.42f)
                    guiGraphics.blit(sx.toInt() + itemOff, sy.toInt() + itemOff, 0, 16, 16, sprite)
                    guiGraphics.flush()
                    guiGraphics.setColor(1f, 1f, 1f, 1f)
                }
                if (hovered && !draggingItemNow) {
                    pendingComponentTooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.slot.empty_format", spec.label).withStyle(ChatFormatting.WHITE),
                        ClientI18n.comp(
                            if (canEquip) "ui.trainingdummy.main.slot.drop_or_dblclick" else "ui.trainingdummy.main.lab.tip.requires_upgrade"
                        ).withStyle(ChatFormatting.GRAY)
                    )
                }
            }
        }

        // Subcolumn 3: Action buttons
        val actX = slotsX + slotsBlockW + topGap
        val actW = (x + pad + innerW - actX).coerceAtLeast(50f)
        val btnH = 24f

        val swapBtn = GlassButton(
            actX, topStartY + 4f, actW, btnH,
            ClientI18n.tr(if (hasShiftDown()) "ui.trainingdummy.main.btn.swap_curios" else "ui.trainingdummy.main.btn.swap_gear"),
            accent = theme.accentSecondary,
            enabled = canEquip,
            vectorIcon = VectorIcon.SWAP,
            motionKey = "lab_swap_gear"
        ) {
            sendEquipAction(DummyEquipActionType.QUICK_SWAP, includeCurios = hasShiftDown())
        }
        swapBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        if (canEquip) {
            uiRegions.register(actX, topStartY + 4f, actW, btnH, centerX, bodyTop, centerW, bodyH) {
                sendEquipAction(DummyEquipActionType.QUICK_SWAP, includeCurios = hasShiftDown())
            }
        }
        if (isInsideViewport(mx, my) && mx >= actX && mx <= actX + actW && my >= topStartY + 4f && my <= topStartY + 4f + btnH) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.tip.swap_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.tip.swap_click").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.tip.swap_shift").withStyle(ChatFormatting.LIGHT_PURPLE),
                ClientI18n.comp("ui.trainingdummy.main.tip.swap_binding").withStyle(ChatFormatting.GOLD)
            )
        }

        val clrY = topStartY + 36f
        val clrBtn = GlassButton(
            actX, clrY, actW, btnH,
            ClientI18n.tr("ui.trainingdummy.main.btn.collect_items"),
            accent = theme.semanticWarning,
            enabled = canEquip,
            vectorIcon = VectorIcon.CLOSE
        ) {
            sendUpdate(resetStats = false, clearEquipment = true)
        }
        clrBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        if (canEquip) {
            uiRegions.register(actX, clrY, actW, btnH, centerX, bodyTop, centerW, bodyH) {
                sendUpdate(resetStats = false, clearEquipment = true)
            }
        }
        if (isInsideViewport(mx, my) && mx >= actX && mx <= actX + actW && my >= clrY && my <= clrY + btnH) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.tip.collect_items_title").withStyle(ChatFormatting.GOLD),
                ClientI18n.comp("ui.trainingdummy.main.tip.collect_items_body").withStyle(ChatFormatting.GRAY)
            )
        }

        val collectY = topStartY + 68f
        val collectBtn = GlassButton(
            actX, collectY, actW, btnH,
            ClientI18n.tr("ui.trainingdummy.main.btn.collect_dummy"),
            accent = theme.semanticSuccess,
            vectorIcon = VectorIcon.DOWNLOAD
        ) {
            sendEquipAction(DummyEquipActionType.COLLECT_AS_ITEM)
            onClose()
        }
        collectBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        uiRegions.register(actX, collectY, actW, btnH, centerX, bodyTop, centerW, bodyH) {
            sendEquipAction(DummyEquipActionType.COLLECT_AS_ITEM)
            onClose()
        }
        if (isInsideViewport(mx, my) && mx >= actX && mx <= actX + actW && my >= collectY && my <= collectY + btnH) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.tip.collect_dummy_title").withStyle(ChatFormatting.GREEN),
                ClientI18n.comp("ui.trainingdummy.main.tip.collect_dummy_body").withStyle(ChatFormatting.GRAY)
            )
        }

        iy = topStartY + topSubHeight + 6f

        // Player Inventory + Hotbar drag-and-drop & double-click quick equip strip
        ModernUiRenderer.drawDivider(guiGraphics, x + pad, iy - 2f, innerW, theme)
        if (!canEquip) {
            ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.inv.locked"), x + pad, iy + 4f, theme.semanticWarning, theme)
        } else {
            val invHint = ModernUiRenderer.truncateText(font, ClientI18n.tr("ui.trainingdummy.main.inv.hint"), innerW, theme)
            ModernUiRenderer.drawText(guiGraphics, font, invHint, x + pad, iy + 2f, theme.textSecondary, theme)
            iy += 14f
            val playerInv = minecraft?.player?.inventory
            val gridW = 9 * invSlotSize + 8 * 2f
            val gridX = x + pad + max(0f, (innerW - gridW) * 0.5f)
            val orderedSlots = (9..35).toList() + (0..8).toList()
            for (visualIdx in orderedSlots.indices) {
                val invIdx = orderedSlots[visualIdx]
                val col = visualIdx % 9
                val row = visualIdx / 9
                val extraHotbarGap = if (row == 3) 4f else 0f
                val sx = gridX + col * invPitch
                val sy = iy + row * invPitch + extraHotbarGap
                val stack = playerInv?.getItem(invIdx) ?: ItemStack.EMPTY
                val hov = isInsideViewport(mx, my) && mx >= sx && mx <= sx + invSlotSize && my >= sy && my <= sy + invSlotSize
                val isSelected = selectedInvSlot == invIdx && !stack.isEmpty
                val fill = theme.effectiveColor(if ((hov || isSelected) && !stack.isEmpty) theme.cardHoverBackground else theme.panelBackground)
                val bdr = when {
                    isSelected -> theme.semanticSuccess
                    hov && !stack.isEmpty -> theme.accentPrimary
                    else -> theme.effectiveColor(theme.subtleBorder)
                }
                ModernUiRenderer.drawRoundedRect(guiGraphics, sx, sy, invSlotSize, invSlotSize, 3f, fill, bdr, 1f)
                if (!stack.isEmpty) {
                    invSlotBounds.add(InvSlotBounds(invIdx, sx, sy, invSlotSize, invSlotSize, stack))
                    val itemOff = ((invSlotSize - 16f) * 0.5f).toInt()
                    val isBeingDraggedSingle = draggingItemNow && draggingInvSlot == invIdx && stack.count == 1
                    if (!isBeingDraggedSingle) {
                        guiGraphics.renderItem(stack, sx.toInt() + itemOff, sy.toInt() + itemOff)
                        if (stack.count > 1) {
                            guiGraphics.renderItemDecorations(font, stack, sx.toInt() + itemOff, sy.toInt() + itemOff)
                        }
                    }
                    if (hov && !draggingItemNow) pendingItemTooltip = stack
                }
            }
        }

        cy += card1H + 8f

        // --- CARD 2: Active Status Effects + Non-Default Custom Attributes ---
        val effects = details?.activeEffects ?: emptyList()
        val attrs = details?.attributeDeltas ?: emptyList()

        val effSlot = 20f
        val effCols = ((innerW + 4f) / (effSlot + 4f)).toInt().coerceAtLeast(1)
        val effRows = if (effects.isEmpty()) 0 else ceil(effects.size / effCols.toDouble()).toInt()
        val effSectionH = 14f + if (effRows > 0) effRows * (effSlot + 4f) else 14f

        val attrSectionH = 16f + if (attrs.isEmpty()) 14f else attrs.size * 22f
        val card2H = pad + 19f + 6f + effSectionH + 6f + attrSectionH + pad
        ModernUiRenderer.drawCard(guiGraphics, x, cy, w, card2H, hovered = false, focused = false, theme = theme)

        iy = cy + pad
        iy += ModernUiRenderer.drawCardHeader(
            guiGraphics, font, x + pad, iy, innerW,
            VectorIcon.SPARKLES, theme.accentSecondary,
            ClientI18n.tr("ui.trainingdummy.main.effects.card_title"),
            null,
            theme
        )
        if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= cy + pad && my <= iy) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.effects.tip_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.effects.tip_hover").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.effects.tip_attrs").withStyle(ChatFormatting.DARK_GRAY)
            )
        }
        iy += 6f

        ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.effects.count", effects.size), x + pad, iy, theme.textSecondary, theme)
        iy += 13f
        if (effects.isEmpty()) {
            ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.effects.none"), x + pad, iy, theme.textMuted, theme)
            iy += 14f
        } else {
            val mobTextures = minecraft?.mobEffectTextures
            effects.forEachIndexed { idx, eff ->
                val col = idx % effCols
                val row = idx / effCols
                val ex = x + pad + col * (effSlot + 4f)
                val ey = iy + row * (effSlot + 4f)
                val hov = isInsideViewport(mx, my) && mx >= ex && mx <= ex + effSlot && my >= ey && my <= ey + effSlot
                val tint = if (eff.isBeneficial) theme.semanticSuccess else theme.semanticError
                val bdr = if (hov) tint else UiThemeProfile.withOpacity(tint, 0.55f)
                ModernUiRenderer.drawRoundedRect(guiGraphics, ex, ey, effSlot, effSlot, 4f, theme.effectiveColor(theme.panelBackground), bdr, 1f)

                val rl = ResourceLocation.tryParse(eff.effectId)
                val holder = if (rl != null) BuiltInRegistries.MOB_EFFECT.getHolder(rl).orElse(null) else null
                if (holder != null && mobTextures != null) {
                    val sprite = mobTextures.get(holder)
                    guiGraphics.flush()
                    RenderSystem.enableBlend()
                    RenderSystem.defaultBlendFunc()
                    guiGraphics.setColor(1f, 1f, 1f, 1f)
                    guiGraphics.blit(ex.toInt() + 2, ey.toInt() + 2, 0, 16, 16, sprite)
                } else {
                    ModernUiRenderer.drawText(guiGraphics, font, eff.displayName.take(1).uppercase(), ex + 7f, ey + 6f, tint, theme)
                }

                if (eff.amplifier > 0) {
                    val lvlTxt = eff.romanLevel()
                    ModernUiRenderer.drawText(guiGraphics, font, lvlTxt, ex + effSlot - ModernUiRenderer.measureWidth(font, lvlTxt, theme) - 1f, ey + effSlot - 8f, theme.textPrimary, theme)
                }

                if (hov) {
                    val nameFmt = if (eff.isBeneficial) ChatFormatting.GREEN else ChatFormatting.RED
                    pendingComponentTooltip = listOf(
                        Component.literal("${eff.displayName} ${eff.romanLevel()}").withStyle(nameFmt),
                        ClientI18n.comp("ui.trainingdummy.main.effects.duration", eff.formattedDuration()).withStyle(ChatFormatting.GRAY),
                        ClientI18n.comp("ui.trainingdummy.main.effects.mod", eff.modName).withStyle(ChatFormatting.AQUA)
                    )
                }
            }
            iy += effRows * (effSlot + 4f)
        }

        iy += 5f
        ModernUiRenderer.drawDivider(guiGraphics, x + pad, iy - 3f, innerW, theme)
        ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.attrs.title", attrs.size), x + pad, iy, theme.textSecondary, theme)
        iy += 13f

        if (attrs.isEmpty()) {
            ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.attrs.default_all"), x + pad, iy, theme.textMuted, theme)
            iy += 14f
        } else {
            for (attr in attrs) {
                val positive = attr.delta >= 0.0
                val deltaCol = if (positive) theme.semanticSuccess else theme.semanticError
                val deltaStr = TelemetryFormatter.fmtSigned(attr.delta, 2)
                val curStr = "${TelemetryFormatter.fmtCompact(attr.defaultValue, 2)} → ${TelemetryFormatter.fmtCompact(attr.currentValue, 2)} ($deltaStr)"
                val rowBg = theme.effectiveColor(theme.panelBackground)
                ModernUiRenderer.drawRoundedRect(guiGraphics, x + pad, iy, innerW, 19f, 4f, rowBg, theme.effectiveColor(theme.subtleBorder), 1f)

                val valW = ModernUiRenderer.measureWidth(font, curStr, theme)
                val maxNameW = (innerW - valW - 16f).coerceAtLeast(24f)
                val nameStr = ModernUiRenderer.truncateText(font, "${attr.displayName} [${attr.modName}]", maxNameW, theme)
                ModernUiRenderer.drawText(guiGraphics, font, nameStr, x + pad + 5f, iy + 5f, theme.textPrimary, theme)
                ModernUiRenderer.drawText(guiGraphics, font, curStr, x + pad + innerW - valW - 5f, iy + 5f, deltaCol, theme)
                iy += 22f
            }
        }
        cy += card2H + 8f

        // --- CARD 3: Operation Mode, Real Shield Stance & Feedback ---
        val modeRows = computeModeButtonRows(innerW)
        val colGap3 = 6f
        val halfW3 = (innerW - colGap3) * 0.5f
        val card3H = pad + 19f + 6f + modeRows.size * 21f + 24f + 22f + pad
        ModernUiRenderer.drawCard(guiGraphics, x, cy, w, card3H, hovered = false, focused = false, theme = theme)
        iy = cy + pad
        iy += ModernUiRenderer.drawCardHeader(guiGraphics, font, x + pad, iy, innerW, VectorIcon.SLIDERS, theme.accentPrimary, ClientI18n.tr("ui.trainingdummy.main.modes.card_title"), null, theme)
        iy += 6f

        for (row in modeRows) {
            var bx = x + pad
            for ((mode, label, bw) in row) {
                val supported = editingConfig.tier.supportsMode(mode)
                val active = editingConfig.effectiveMode() == mode
                val hov = isInsideViewport(mx, my) && mx >= bx && mx <= bx + bw && my >= iy && my <= iy + 16f
                ModernUiRenderer.drawBadge(guiGraphics, font, bx, iy, label, theme.accentPrimary, active, hov && supported, theme, disabled = !supported, fixedWidth = bw, motionKey = "mode_badge:${mode.name}")
                if (hov) {
                    pendingComponentTooltip = buildList {
                        add(Component.literal(label).withStyle(if (supported) ChatFormatting.AQUA else ChatFormatting.GOLD))
                        add(Component.literal(modeDescription(mode)).withStyle(ChatFormatting.GRAY))
                        if (!supported) {
                            add(ClientI18n.comp("ui.trainingdummy.main.tip.requires_upgrade_unlock").withStyle(ChatFormatting.RED))
                        }
                    }
                }
                if (supported) {
                    uiRegions.register(bx, iy, bw, 16f, centerX, bodyTop, centerW, bodyH) {
                        editingConfig = editingConfig.copy(activeMode = mode).coerced()
                        sendUpdate(resetStats = false, clearEquipment = false)
                    }
                }
                bx += bw + 6f
            }
            iy += 21f
        }

        // Row 1: Floating Damage + World Right-Click Equip (2-column compact)
        val floatOn = editingConfig.effectiveFloatingDamageEnabled()
        val canToggle = editingConfig.tier.canToggleFloatingDamage
        val floatHov = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + halfW3 && my >= iy && my <= iy + 20f
        val floatLabel = ClientI18n.tr(if (canToggle) "ui.trainingdummy.main.toggle.floating_dmg" else "ui.trainingdummy.main.toggle.floating_dmg_on")
        ModernUiRenderer.drawPillToggle(guiGraphics, font, x + pad, iy, halfW3, 20f, floatLabel, floatOn, floatHov && canToggle, theme, locked = !canToggle)
        if (floatHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.tip.floating_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.tip.floating_body").withStyle(ChatFormatting.GRAY)
            )
        }
        if (canToggle) {
            uiRegions.register(x + pad, iy, halfW3, 20f, centerX, bodyTop, centerW, bodyH) {
                editingConfig = editingConfig.copy(floatingDamageEnabled = !editingConfig.floatingDamageEnabled)
                sendUpdate(resetStats = false, clearEquipment = false)
            }
        }

        val rClickX = x + pad + halfW3 + colGap3
        val rClickHov = isInsideViewport(mx, my) && mx >= rClickX && mx <= rClickX + halfW3 && my >= iy && my <= iy + 20f
        ModernUiRenderer.drawPillToggle(guiGraphics, font, rClickX, iy, halfW3, 20f, ClientI18n.tr("ui.trainingdummy.main.toggle.world_rclick_equip"), editingConfig.allowWorldRightClickEquip, rClickHov, theme)
        if (rClickHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.tip.world_rclick_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.tip.world_rclick_on").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.tip.world_rclick_off").withStyle(ChatFormatting.YELLOW)
            )
        }
        uiRegions.register(rClickX, iy, halfW3, 20f, centerX, bodyTop, centerW, bodyH) {
            editingConfig = editingConfig.copy(allowWorldRightClickEquip = !editingConfig.allowWorldRightClickEquip)
            sendUpdate(resetStats = false, clearEquipment = false)
        }
        iy += 24f

        // Row 2: Real Shield Stance (SHIELD_GUARD) + Future Boss Dummy Hook Badge
        val canShield = editingConfig.tier.supportsShieldBlock
        val shieldActive = editingConfig.effectiveBehaviorMode() == DummyBehaviorMode.SHIELD_GUARD
        val hasOffhandShield = dummy?.getItemBySlot(EquipmentSlot.OFFHAND)?.item is net.minecraft.world.item.ShieldItem
        val shieldHov = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + halfW3 && my >= iy && my <= iy + 20f
        ModernUiRenderer.drawPillToggle(
            guiGraphics, font, x + pad, iy, halfW3, 20f,
            ClientI18n.tr("ui.trainingdummy.main.toggle.shield_stance"),
            shieldActive,
            shieldHov && canShield,
            theme,
            locked = !canShield
        )
        if (shieldHov) {
            pendingComponentTooltip = buildList {
                add(ClientI18n.comp("ui.trainingdummy.main.tip.shield_title").withStyle(if (canShield) ChatFormatting.AQUA else ChatFormatting.GOLD))
                add(ClientI18n.comp("ui.trainingdummy.main.tip.shield_body").withStyle(ChatFormatting.GRAY))
                if (!canShield) {
                    add(ClientI18n.comp("ui.trainingdummy.main.tip.requires_upgrade_unlock").withStyle(ChatFormatting.RED))
                } else if (!hasOffhandShield) {
                    add(ClientI18n.comp("ui.trainingdummy.main.tip.shield_hint").withStyle(ChatFormatting.YELLOW))
                }
            }
        }
        if (canShield) {
            uiRegions.register(x + pad, iy, halfW3, 20f, centerX, bodyTop, centerW, bodyH) {
                val nextMode = if (shieldActive) DummyBehaviorMode.PASSIVE else DummyBehaviorMode.SHIELD_GUARD
                editingConfig = editingConfig.copy(behaviorMode = nextMode).coerced()
                sendUpdate(resetStats = false, clearEquipment = false)
            }
        }

        val bossX = rClickX
        val bossHov = isInsideViewport(mx, my) && mx >= bossX && mx <= bossX + halfW3 && my >= iy && my <= iy + 20f
        ModernUiRenderer.drawRoundedRect(
            guiGraphics,
            bossX,
            iy,
            halfW3,
            20f,
            UiThemeProfile.RADIUS_BUTTON_PX,
            UiThemeProfile.withOpacity(theme.cardBackground, 0.55f),
            theme.effectiveColor(theme.subtleBorder),
            1f
        )
        ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.BOSS, bossX + 7f, iy + 5f, 10f, theme.textMuted, 1.15f)
        ModernUiRenderer.drawText(
            guiGraphics,
            font,
            ModernUiRenderer.truncateText(font, ClientI18n.tr("ui.trainingdummy.main.badge.boss_soon"), halfW3 - 26f, theme),
            bossX + 20f,
            iy + 6f,
            theme.textMuted,
            theme
        )
        if (bossHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.tip.boss_title").withStyle(ChatFormatting.GOLD),
                ClientI18n.comp("ui.trainingdummy.main.tip.boss_body").withStyle(ChatFormatting.GRAY)
            )
        }
        cy += card3H + 8f

        if (!editingConfig.tier.supportsRankings) {
            cy = renderUpgradeNoticeCard(guiGraphics, x, cy, w, ClientI18n.tr("ui.trainingdummy.main.upgrade.lab_unlock_msg"), theme)
        }
        return cy
    }

    /**
     * Tab 2: Mimicry & Config (Compact 2-Column Entity Simulation + Combat Sliders + World Interaction Toggles)
     */
    private fun selectMimicryEntity(entityId: String) {
        if (!editingConfig.tier.supportsEntityMimicry) return
        setMimicSearchFocus(false)
        val profile = EntityMimicryBridge.buildProfile(entityId)
        editingConfig = editingConfig.copy(mimicryProfile = profile)
        ClientCombatCache.recordRecentMimicry(profile.entityTypeId)
        sendUpdate(resetStats = false, clearEquipment = false)
    }

    private fun renderMimicModAutocompletePopup(
        guiGraphics: GuiGraphics,
        mx: Double,
        my: Double,
        deltaSec: Float,
        theme: UiThemeProfile
    ) {
        modAutocompleteRegions.clear()
        val suggestions = activeModSuggestionsCache
        if (suggestions.isEmpty() || mimicSearchBoxW <= 20f) return

        val rowH = 17f
        val pad = 4f
        val popW = mimicSearchBoxW.coerceAtLeast(130f)
        val popH = pad * 2f + suggestions.size * rowH
        val popX = mimicSearchBoxX
        val maxBottom = bodyBottom - 4f
        val popY = if (mimicSearchBoxY + 20f + popH > maxBottom) {
            (mimicSearchBoxY - popH - 3f).coerceAtLeast(bodyTop + 2f)
        } else {
            mimicSearchBoxY + 20f
        }
        modPopupX = popX
        modPopupY = popY
        modPopupW = popW
        modPopupH = popH

        val clampedIdx = mimicHighlightIdx.coerceIn(0, suggestions.lastIndex)

        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(0f, 0f, 220f)
        if (theme.enableDropShadows) {
            ModernUiRenderer.drawDropShadow(guiGraphics, popX, popY, popW, popH, 6f, 6f, theme.shadowColor)
        }
        ModernUiRenderer.drawRoundedRect(
            guiGraphics,
            popX,
            popY,
            popW,
            popH,
            6f,
            0xF5111622.toInt(),
            UiThemeProfile.withOpacity(theme.accentPrimary, 0.85f),
            1.0f
        )

        var ry = popY + pad
        suggestions.forEachIndexed { idx, mod ->
            val hov = mx >= popX + pad && mx <= popX + popW - pad && my >= ry && my <= ry + rowH
            val active = hov || idx == clampedIdx
            val t = ModernUiRenderer.animateHover("mod_ac:${mod.modId}", active, speed = 18f, deltaSeconds = deltaSec)
            if (t > 0.02f) {
                ModernUiRenderer.drawRoundedRect(
                    guiGraphics,
                    popX + pad,
                    ry,
                    popW - pad * 2f,
                    rowH - 1f,
                    4f,
                    UiThemeProfile.withOpacity(theme.accentPrimary, 0.24f * t)
                )
            }
            val countLbl = "${mod.entityCount}"
            val countW = ModernUiRenderer.measureWidth(font, countLbl, theme)
            ModernUiRenderer.drawText(guiGraphics, font, countLbl, popX + popW - pad - 5f - countW, ry + 4f, theme.textMuted, theme)
            val modTxt = ModernUiRenderer.truncateText(font, "@${mod.modId}", popW - pad * 2f - countW - 14f, theme)
            ModernUiRenderer.drawText(
                guiGraphics,
                font,
                modTxt,
                popX + pad + 5f,
                ry + 4f,
                if (active) theme.accentPrimary else theme.textPrimary,
                theme
            )
            modAutocompleteRegions.add(Triple(ry, ry + rowH, mod.modId))
            ry += rowH
        }
        guiGraphics.pose().popPose()
    }

    private fun renderEntityConfigCards(
        guiGraphics: GuiGraphics,
        x: Float,
        startY: Float,
        w: Float,
        mx: Double,
        my: Double,
        deltaSec: Float,
        theme: UiThemeProfile
    ): Float {
        var cy = startY
        val pad = 10f

        if (!editingConfig.tier.supportsEntityMimicry) {
            cy = renderUpgradeNoticeCard(guiGraphics, x, cy, w, ClientI18n.tr("ui.trainingdummy.main.upgrade.mimicry_unlock_msg"), theme)
        }

        val catalog = MimicryCatalogCache.getEntries()
        val query = mimicSearchInput.text
        val activeModPrefix = if (mimicSearchFocused) {
            MimicrySearchEngine.extractActiveModPrefix(query, mimicSearchInput.cursor)
        } else {
            null
        }
        activeModSuggestionsCache = if (activeModPrefix != null) {
            MimicrySearchEngine.suggestMods(catalog, activeModPrefix, onlyLiving = mimicOnlyLiving, limit = 7)
        } else {
            emptyList()
        }

        val twoCol = w >= 420f
        val colGap = 8f
        val leftColW = if (twoCol) (w * 0.56f).coerceIn(220f, 340f) else w
        val rightColW = if (twoCol) (w - leftColW - colGap).coerceAtLeast(180f) else w
        val leftColX = x
        val rightColX = if (twoCol) x + leftColW + colGap else x

        val enabled = editingConfig.tier.supportsEntityMimicry
        val listInnerW = leftColW - pad * 2f

        // Build sections for Left Column (Busca & Lista de Entidades)
        val filteredResults = if (query.isBlank()) {
            MimicrySearchEngine.filter(catalog, "", onlyLiving = mimicOnlyLiving, limit = 32)
                .filter { it.entityId != EntityMimicryProfile.DEFAULT_ID }
        } else {
            MimicrySearchEngine.filter(catalog, query, onlyLiving = mimicOnlyLiving, limit = 40)
        }
        activeMimicFilteredCache = filteredResults

        val recentEntries = if (query.isBlank()) {
            ClientCombatCache.recentMimicryIds
                .mapNotNull { MimicryCatalogCache.findEntry(it) }
                .filter { !mimicOnlyLiving || it.isLiving }
                .take(4)
        } else {
            emptyList()
        }

        val shortcutSpecs = if (query.isBlank()) {
            listOf(
                "minecraft:zombie" to ClientI18n.tr("ui.trainingdummy.main.mimic.shortcut_zombie"),
                "minecraft:spider" to ClientI18n.tr("ui.trainingdummy.main.mimic.shortcut_spider"),
                "minecraft:warden" to ClientI18n.tr("ui.trainingdummy.main.mimic.shortcut_warden"),
                "minecraft:player" to ClientI18n.tr("ui.trainingdummy.main.mimic.shortcut_player")
            ).mapNotNull { (id, label) ->
                val e = MimicryCatalogCache.findEntry(id) ?: return@mapNotNull null
                if (mimicOnlyLiving && !e.isLiving) null else (e to label)
            }
        } else {
            emptyList()
        }

        val entityCols = if (listInnerW >= 205f) 2 else 1
        val itemGap = 5f
        val itemW = if (entityCols == 2) (listInnerW - itemGap) * 0.5f else listInnerW
        val itemH = 22f

        val defaultSectionH = if (query.isBlank()) 24f else 0f
        val recentRows = ceil(recentEntries.size / 2.0).toInt()
        val recentSectionH = if (recentEntries.isNotEmpty()) 13f + recentRows * 20f + 4f else 0f
        val shortcutRows = ceil(shortcutSpecs.size / 2.0).toInt()
        val shortcutSectionH = if (shortcutSpecs.isNotEmpty()) 13f + shortcutRows * 20f + 4f else 0f
        val catalogRows = ceil(filteredResults.size / entityCols.toDouble()).toInt().coerceAtLeast(1)
        val catalogHeaderH = 13f
        val leftCardH = pad + 19f + 6f + 22f + defaultSectionH + recentSectionH + shortcutSectionH + catalogHeaderH + catalogRows * (itemH + 3f) + pad

        // Draw Left Card: Busca & Entidades
        ModernUiRenderer.drawCard(guiGraphics, leftColX, cy, leftColW, leftCardH, hovered = false, focused = false, theme = theme)
        var ly = cy + pad

        // Header + compact LivingEntity toggle pill
        val livingLbl = ClientI18n.tr("ui.trainingdummy.main.mimic.only_living")
        val livingW = (ModernUiRenderer.measureWidth(font, livingLbl, theme) + 18f).coerceAtLeast(58f)
        val livingX = leftColX + leftColW - pad - livingW
        val livingY = ly + 1f
        val livingHov = isInsideViewport(mx, my) && mx >= livingX && mx <= livingX + livingW && my >= livingY && my <= livingY + 16f
        ModernUiRenderer.drawBadge(
            guiGraphics,
            font,
            livingX,
            livingY,
            livingLbl,
            if (mimicOnlyLiving) theme.semanticSuccess else theme.textMuted,
            mimicOnlyLiving,
            livingHov,
            theme,
            fixedWidth = livingW,
            motionKey = "mimic_living_filter"
        )
        if (livingHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.mimic.tip.living_title").withStyle(ChatFormatting.GREEN),
                ClientI18n.comp("ui.trainingdummy.main.mimic.tip.living_on").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.mimic.tip.living_off").withStyle(ChatFormatting.YELLOW)
            )
        }
        uiRegions.register(livingX, livingY, livingW, 16f, centerX, bodyTop, centerW, bodyH) {
            mimicOnlyLiving = !mimicOnlyLiving
            mimicHighlightIdx = 0
        }

        val headerUsed = ModernUiRenderer.drawCardHeader(
            guiGraphics, font, leftColX + pad, ly, listInnerW - livingW - 6f,
            VectorIcon.CUBE, theme.accentSecondary, ClientI18n.tr("ui.trainingdummy.main.mimic.card_title"), null, theme
        )
        if (isInsideViewport(mx, my) && mx >= leftColX + pad && mx <= livingX - 4f && my >= ly && my <= ly + headerUsed) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.mimic.tip.card_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.mimic.tip.card_body").withStyle(ChatFormatting.GRAY)
            )
        }
        ly += headerUsed + 6f

        // Advanced Search Input Box (cursor, selection, @mod autocomplete, bilingual PT/EN)
        val searchX = leftColX + pad
        val searchY = ly
        val searchH = 18f
        mimicSearchBoxX = searchX
        mimicSearchBoxY = searchY
        mimicSearchBoxW = listInnerW
        mimicSearchEditBox?.let { box ->
            box.x = (searchX * uiScale).toInt()
            box.y = (searchY * uiScale).toInt()
            box.width = (listInnerW * uiScale).toInt().coerceAtLeast(16)
            box.height = (searchH * uiScale).toInt().coerceAtLeast(12)
        }

        val boxBorder = if (mimicSearchFocused) theme.accentPrimary else theme.effectiveColor(theme.subtleBorder)
        ModernUiRenderer.drawRoundedRect(
            guiGraphics, searchX, searchY, listInnerW, searchH,
            UiThemeProfile.RADIUS_BUTTON_PX,
            theme.effectiveColor(theme.panelBackground),
            boxBorder,
            if (mimicSearchFocused) 1.2f else 1.0f
        )

        val clearBtnW = if (query.isNotEmpty()) 15f else 0f
        val iconLeftPad = 16f
        ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.SEARCH, searchX + 5f, searchY + 4.5f, 9f, if (mimicSearchFocused) theme.accentPrimary else theme.textMuted, 1.2f)

        val textAreaX = searchX + iconLeftPad
        val textAreaW = (listInnerW - iconLeftPad - clearBtnW - 6f).coerceAtLeast(24f)
        val textY = searchY + 5f

        val clipT = max(searchY + 1f, bodyTop)
        val clipB = min(searchY + searchH - 1f, bodyBottom)
        if (clipB > clipT) {
            ModernUiRenderer.withScissor(guiGraphics, textAreaX.toInt(), clipT.toInt(), textAreaW.toInt(), (clipB - clipT).toInt()) {
                if (query.isEmpty() && !mimicSearchFocused) {
                    val ph = ModernUiRenderer.truncateText(font, ClientI18n.tr("ui.trainingdummy.main.mimic.search_placeholder"), textAreaW, theme)
                    ModernUiRenderer.drawText(guiGraphics, font, ph, textAreaX, textY, theme.textMuted, theme)
                } else {
                    val cursorOffsetW = ModernUiRenderer.measureWidth(font, query.substring(0, mimicSearchInput.cursor), theme).toFloat()
                    val scrollX = (cursorOffsetW - textAreaW + 6f).coerceAtLeast(0f)
                    val drawStartX = textAreaX - scrollX

                    if (mimicSearchInput.hasSelection) {
                        val s0 = ModernUiRenderer.measureWidth(font, query.substring(0, mimicSearchInput.selectionStart), theme).toFloat()
                        val s1 = ModernUiRenderer.measureWidth(font, query.substring(0, mimicSearchInput.selectionEnd), theme).toFloat()
                        val rx = max(textAreaX, drawStartX + s0)
                        val rw = (drawStartX + s1 - rx).coerceAtLeast(1f)
                        ModernUiRenderer.drawRoundedRect(
                            guiGraphics, rx, searchY + 3f, rw, searchH - 6f, 2f,
                            UiThemeProfile.withOpacity(theme.accentPrimary, 0.35f)
                        )
                    }

                    ModernUiRenderer.drawText(guiGraphics, font, query, drawStartX, textY, theme.textPrimary, theme)

                    if (mimicSearchFocused && (System.currentTimeMillis() / 500L) % 2L == 0L) {
                        val caretX = drawStartX + cursorOffsetW
                        ModernUiRenderer.drawRoundedRect(guiGraphics, caretX, searchY + 3f, 1f, searchH - 6f, 0f, theme.accentPrimary)
                    }
                }
            }
        }

        if (query.isNotEmpty()) {
            val clrX = searchX + listInnerW - clearBtnW - 2f
            val clrHov = isInsideViewport(mx, my) && mx >= clrX && mx <= clrX + clearBtnW && my >= searchY && my <= searchY + searchH
            ModernUiRenderer.drawVectorIcon(
                guiGraphics, VectorIcon.CLOSE, clrX + 3.5f, searchY + 5f, 8f,
                if (clrHov) theme.semanticError else theme.textMuted, 1.2f
            )
            uiRegions.register(clrX, searchY, clearBtnW, searchH, centerX, bodyTop, centerW, bodyH) {
                mimicSearchInput.clear()
                syncMimicSearchEditBoxValue()
                mimicHighlightIdx = 0
                setMimicSearchFocus(true)
                centerScroll.scrollTo(0f)
            }
        }

        val searchBoxHov = isInsideViewport(mx, my) && mx >= searchX && mx <= searchX + listInnerW - clearBtnW && my >= searchY && my <= searchY + searchH
        if (searchBoxHov && activeModSuggestionsCache.isEmpty()) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.mimic.tip.search_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.mimic.tip.search_lang").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.mimic.tip.search_mod").withStyle(ChatFormatting.YELLOW),
                ClientI18n.comp("ui.trainingdummy.main.mimic.tip.search_keys").withStyle(ChatFormatting.DARK_GRAY)
            )
        }
        if (enabled) {
            uiRegions.register(searchX, searchY, listInnerW - clearBtnW, searchH, centerX, bodyTop, centerW, bodyH) {
                setMimicSearchFocus(true)
                mimicSearchInput.moveEnd(extendSelection = false)
            }
        }
        ly += 22f

        fun drawMimicEntryCard(
            entry: MimicrySearchEntry,
            bx: Float,
            by: Float,
            bw: Float,
            bh: Float,
            labelOverride: String? = null,
            keyHighlighted: Boolean = false
        ) {
            val selected = editingConfig.mimicryProfile.entityTypeId == entry.entityId
            val hov = isInsideViewport(mx, my) && activeModSuggestionsCache.isEmpty() && mx >= bx && mx <= bx + bw && my >= by && my <= by + bh
            val hovT = ModernUiRenderer.animateHover("mimic_item:${entry.entityId}:${labelOverride ?: ""}", (hov || keyHighlighted) && enabled, speed = 16f)
            val bg = when {
                selected -> UiThemeProfile.withOpacity(theme.accentSecondary, 0.25f)
                keyHighlighted -> UiThemeProfile.withOpacity(theme.accentPrimary, 0.16f)
                else -> UiThemeProfile.lerpColor(theme.effectiveColor(theme.panelBackground), theme.effectiveColor(theme.cardHoverBackground), hovT)
            }
            val border = when {
                selected -> theme.accentSecondary
                keyHighlighted -> theme.accentPrimary
                else -> UiThemeProfile.lerpColor(theme.effectiveColor(theme.subtleBorder), theme.accentSecondary, hovT)
            }
            ModernUiRenderer.drawRoundedRect(guiGraphics, bx, by, bw, bh, UiThemeProfile.RADIUS_BADGE_PX, bg, border, 1f)

            val mainLabel = labelOverride ?: entry.localizedName
            val modTag = if (entry.entityId == EntityMimicryProfile.DEFAULT_ID) ClientI18n.tr("ui.trainingdummy.main.mimic.tag_default") else "@${entry.modId}"
            val modTagW = ModernUiRenderer.measureWidth(font, modTag, theme) + 10f
            val showModTag = bw >= 110f
            val labelMaxW = (bw - 10f - (if (showModTag) modTagW + 4f else 0f)).coerceAtLeast(24f)

            ModernUiRenderer.drawText(
                guiGraphics,
                font,
                ModernUiRenderer.truncateText(font, mainLabel, labelMaxW, theme),
                bx + 5f,
                by + (bh - font.lineHeight) * 0.5f + 0.5f,
                if (enabled) theme.textPrimary else theme.textMuted,
                theme
            )
            if (showModTag) {
                val tagCol = if (entry.entityId == EntityMimicryProfile.DEFAULT_ID) theme.semanticSuccess else theme.accentPrimary
                ModernUiRenderer.drawTagPill(guiGraphics, font, bx + bw - modTagW - 2f, by + (bh - 14f) * 0.5f, modTag, tagCol, theme)
            }

            if (hov) {
                pendingComponentTooltip = buildList {
                    add(Component.literal(entry.localizedName).withStyle(ChatFormatting.AQUA))
                    if (!entry.englishName.equals(entry.localizedName, ignoreCase = true)) {
                        add(ClientI18n.comp("ui.trainingdummy.main.mimic.tip.en_name", entry.englishName).withStyle(ChatFormatting.GRAY))
                    }
                    add(ClientI18n.comp("ui.trainingdummy.main.mimic.tip.id", entry.entityId).withStyle(ChatFormatting.DARK_GRAY))
                    if (entry.category != "none") {
                        add(ClientI18n.comp("ui.trainingdummy.main.mimic.tip.category", entry.category).withStyle(ChatFormatting.YELLOW))
                    }
                    if (!enabled) {
                        add(ClientI18n.comp("ui.trainingdummy.main.tip.requires_upgrade_unlock").withStyle(ChatFormatting.RED))
                    }
                }
            }

            if (enabled) {
                uiRegions.register(bx, by, bw, bh, centerX, bodyTop, centerW, bodyH) {
                    selectMimicryEntity(entry.entityId)
                }
            }
        }

        if (query.isBlank()) {
            // 1. Pinned #1: Default Dummy (No Mimicry)
            val defaultEntry = catalog.firstOrNull { it.entityId == EntityMimicryProfile.DEFAULT_ID }
                ?: MimicrySearchEntry(EntityMimicryProfile.DEFAULT_ID, "trainingdummy", ClientI18n.tr("ui.trainingdummy.common.default_dummy"), "Training Dummy", "none", true)
            drawMimicEntryCard(defaultEntry, leftColX + pad, ly, listInnerW, 20f, labelOverride = ClientI18n.tr("ui.trainingdummy.main.mimic.default_entry"))
            ly += 24f

            // 2. Recents
            if (recentEntries.isNotEmpty()) {
                ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.mimic.recents"), leftColX + pad, ly, theme.textMuted, theme)
                ly += 13f
                val chipW = (listInnerW - itemGap) * 0.5f
                recentEntries.forEachIndexed { idx, entry ->
                    val col = idx % 2
                    val row = idx / 2
                    val cx = leftColX + pad + col * (chipW + itemGap)
                    val rcy = ly + row * 20f
                    drawMimicEntryCard(entry, cx, rcy, chipW, 17f)
                }
                ly += recentRows * 20f + 4f
            }

            // 3. Shortcuts
            if (shortcutSpecs.isNotEmpty()) {
                ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.mimic.shortcuts"), leftColX + pad, ly, theme.textMuted, theme)
                ly += 13f
                val chipW = (listInnerW - itemGap) * 0.5f
                shortcutSpecs.forEachIndexed { idx, (entry, shortLabel) ->
                    val col = idx % 2
                    val row = idx / 2
                    val cx = leftColX + pad + col * (chipW + itemGap)
                    val rcy = ly + row * 20f
                    drawMimicEntryCard(entry, cx, rcy, chipW, 17f, labelOverride = shortLabel)
                }
                ly += shortcutRows * 20f + 4f
            }

            // 4. Catalog
            val catLbl = ClientI18n.tr(if (mimicOnlyLiving) "ui.trainingdummy.main.mimic.catalog_living" else "ui.trainingdummy.main.mimic.catalog_all")
            ModernUiRenderer.drawText(guiGraphics, font, catLbl, leftColX + pad, ly, theme.textMuted, theme)
            ly += 13f
        } else {
            val resLbl = ClientI18n.tr("ui.trainingdummy.main.mimic.results_count", filteredResults.size)
            ModernUiRenderer.drawText(guiGraphics, font, resLbl, leftColX + pad, ly, theme.textMuted, theme)
            ly += 13f
        }

        if (filteredResults.isEmpty()) {
            ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.mimic.none_found"), leftColX + pad, ly + 4f, theme.textMuted, theme)
        } else {
            val keyIdx = if (query.isNotBlank() && mimicSearchFocused && activeModSuggestionsCache.isEmpty()) {
                mimicHighlightIdx.coerceIn(0, filteredResults.lastIndex)
            } else {
                -1
            }
            filteredResults.forEachIndexed { idx, entry ->
                val col = idx % entityCols
                val row = idx / entityCols
                val ex = leftColX + pad + col * (itemW + itemGap)
                val ey = ly + row * (itemH + 3f)
                drawMimicEntryCard(entry, ex, ey, itemW, itemH, keyHighlighted = idx == keyIdx)
            }
        }

        // Draw Right Column: Preview 3D Card (top) + Parâmetros de Combate & Interação Card (bottom)
        var ry = if (twoCol) cy else cy + leftCardH + 8f
        val rInnerW = rightColW - pad * 2f

        val previewBoxH = 112f
        val previewCardH = pad + 19f + 6f + previewBoxH + 20f + pad
        ModernUiRenderer.drawCard(guiGraphics, rightColX, ry, rightColW, previewCardH, hovered = false, focused = false, theme = theme)
        var riy = ry + pad
        riy += ModernUiRenderer.drawCardHeader(guiGraphics, font, rightColX + pad, riy, rInnerW, VectorIcon.EYE, theme.accentPrimary, ClientI18n.tr("ui.trainingdummy.main.mimic.preview3d"), null, theme)
        riy += 6f

        mimicryPreview.render(
            guiGraphics = guiGraphics,
            font = font,
            x = rightColX + pad,
            y = riy,
            width = rInnerW,
            height = previewBoxH,
            profile = editingConfig.mimicryProfile,
            mouseX = mx,
            mouseY = my,
            clipMinY = bodyTop,
            clipMaxY = bodyBottom,
            deltaSec = deltaSec,
            theme = theme
        )
        riy += previewBoxH + 5f

        val activeName = if (editingConfig.mimicryProfile.entityTypeId == EntityMimicryProfile.DEFAULT_ID) {
            ClientI18n.tr("ui.trainingdummy.common.default_dummy")
        } else {
            editingConfig.mimicryProfile.displayName
        }
        val catLabel = editingConfig.mimicryProfile.creatureCategory.takeIf { it != "none" }
        val catW = if (catLabel != null) ModernUiRenderer.measureWidth(font, catLabel, theme) + 12f else 0f
        ModernUiRenderer.drawText(
            guiGraphics,
            font,
            ModernUiRenderer.truncateText(font, activeName, rInnerW - catW - 6f, theme),
            rightColX + pad,
            riy + 2f,
            theme.textPrimary,
            theme
        )
        if (catLabel != null) {
            ModernUiRenderer.drawTagPill(guiGraphics, font, rightColX + rightColW - pad - catW, riy - 1f, catLabel, theme.accentSecondary, theme)
        }
        ry += previewCardH + 8f

        // Card B: Combat Parameters Sliders + World Interaction Toggles
        val card2H = pad + 19f + 6f + 4 * 28f + 2 * 23f + 24f + pad
        ModernUiRenderer.drawCard(guiGraphics, rightColX, ry, rightColW, card2H, hovered = false, focused = false, theme = theme)
        riy = ry + pad
        riy += ModernUiRenderer.drawCardHeader(guiGraphics, font, rightColX + pad, riy, rInnerW, VectorIcon.SLIDERS, theme.accentPrimary, ClientI18n.tr("ui.trainingdummy.main.combat.card_title"), null, theme)
        riy += 6f

        val sliderHints = mapOf(
            tankHpSlider to ClientI18n.tr("ui.trainingdummy.main.combat.hint.tank_hp"),
            dpsWinSlider to ClientI18n.tr("ui.trainingdummy.main.combat.hint.dps_win"),
            dpsIdleSlider to ClientI18n.tr("ui.trainingdummy.main.combat.hint.dps_idle")
        )
        listOfNotNull(tankHpSlider, dpsWinSlider, dpsIdleSlider).forEach { slider ->
            slider.x = rightColX + pad
            slider.y = riy
            slider.width = rInnerW
            slider.minClipY = bodyTop
            slider.maxClipY = bodyBottom
            slider.render(guiGraphics, font, mx, my, theme)
            if (isInsideViewport(mx, my) && mx >= slider.x && mx <= slider.x + slider.width && my >= riy && my <= riy + 24f) {
                sliderHints[slider]?.let { hint ->
                    pendingComponentTooltip = listOf(
                        Component.literal(slider.label).withStyle(ChatFormatting.AQUA),
                        Component.literal(hint).withStyle(ChatFormatting.GRAY)
                    )
                }
            }
            riy += 28f
        }

        hudTimeoutSlider?.apply {
            this.x = rightColX + pad
            this.y = riy
            this.width = rInnerW
            this.minClipY = bodyTop
            this.maxClipY = bodyBottom
            render(guiGraphics, font, mx, my, theme)
        }
        if (isInsideViewport(mx, my) && mx >= rightColX + pad && mx <= rightColX + pad + rInnerW && my >= riy && my <= riy + 24f) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.hud.tip.timeout_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.hud.tip.timeout_body").withStyle(ChatFormatting.GRAY)
            )
        }
        riy += 28f

        val equipWorldHov = isInsideViewport(mx, my) && mx >= rightColX + pad && mx <= rightColX + pad + rInnerW && my >= riy && my <= riy + 19f
        ModernUiRenderer.drawPillToggle(
            guiGraphics, font, rightColX + pad, riy, rInnerW, 19f,
            ClientI18n.tr("ui.trainingdummy.main.combat.toggle.rclick_equip"),
            editingConfig.allowWorldRightClickEquip,
            equipWorldHov,
            theme
        )
        if (equipWorldHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.tip.world_rclick_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.tip.world_rclick_on").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.tip.world_rclick_off").withStyle(ChatFormatting.YELLOW)
            )
        }
        uiRegions.register(rightColX + pad, riy, rInnerW, 19f, centerX, bodyTop, centerW, bodyH) {
            editingConfig = editingConfig.copy(allowWorldRightClickEquip = !editingConfig.allowWorldRightClickEquip)
            sendUpdate(resetStats = false, clearEquipment = false)
        }
        riy += 23f

        val baseOnlyHov = isInsideViewport(mx, my) && mx >= rightColX + pad && mx <= rightColX + pad + rInnerW && my >= riy && my <= riy + 19f
        ModernUiRenderer.drawPillToggle(
            guiGraphics, font, rightColX + pad, riy, rInnerW, 19f,
            ClientI18n.tr("ui.trainingdummy.main.combat.toggle.base_only"),
            editingConfig.openMenuOnlyFromBase,
            baseOnlyHov,
            theme
        )
        if (baseOnlyHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.combat.tip.base_only_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.combat.tip.base_only_off").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.combat.tip.base_only_on").withStyle(ChatFormatting.YELLOW)
            )
        }
        uiRegions.register(rightColX + pad, riy, rInnerW, 19f, centerX, bodyTop, centerW, bodyH) {
            editingConfig = editingConfig.copy(openMenuOnlyFromBase = !editingConfig.openMenuOnlyFromBase)
            sendUpdate(resetStats = false, clearEquipment = false)
        }
        riy += 23f

        val canClearGear = editingConfig.tier.supportsEquipment
        val clearBtn = GlassButton(rightColX + pad, riy + 2f, rInnerW, 20f, ClientI18n.tr("ui.trainingdummy.main.btn.collect_items"), accent = theme.semanticWarning, enabled = canClearGear) {
            sendUpdate(resetStats = false, clearEquipment = true)
        }
        clearBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        if (isInsideViewport(mx, my) && mx >= rightColX + pad && mx <= rightColX + pad + rInnerW && my >= riy + 2f && my <= riy + 22f) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.tip.collect_items_title").withStyle(ChatFormatting.GOLD),
                ClientI18n.comp("ui.trainingdummy.main.tip.collect_items_body").withStyle(ChatFormatting.GRAY)
            )
        }
        if (canClearGear) {
            uiRegions.register(rightColX + pad, riy + 2f, rInnerW, 20f, centerX, bodyTop, centerW, bodyH) {
                sendUpdate(resetStats = false, clearEquipment = true)
            }
        }
        ry += card2H + 8f

        return max(cy + leftCardH + 8f, ry)
    }

    private fun renderRankingsCards(
        guiGraphics: GuiGraphics,
        x: Float,
        startY: Float,
        w: Float,
        mx: Double,
        my: Double,
        deltaSec: Float,
        theme: UiThemeProfile
    ): Float {
        var cy = startY
        val pad = 10f

        if (!editingConfig.tier.supportsRankings) {
            return renderUpgradeNoticeCard(guiGraphics, x, cy, w, ClientI18n.tr("ui.trainingdummy.main.upgrade.rankings_unlock_msg"), theme)
        }

        val rankings = ClientCombatCache.latestRankings
        val rawTags = rankings?.availableWeaponTags ?: listOf("all", "swords", "axes", "hoes", "mace", "bows", "crossbows", "tridents")
        val cleanedTags = buildList {
            add("all")
            for (raw in rawTags) {
                if (raw.equals("all", ignoreCase = true)) continue
                val clean = RankingEngine.cleanWeaponTag(raw) ?: continue
                if (none { it.equals(clean, ignoreCase = true) }) add(clean)
            }
        }

        val filterW = min(136f, w * 0.30f).coerceAtLeast(112f)
        val fPad = 8f
        val fInnerW = filterW - fPad * 2f
        val showMimicToggle = inlineRankFilter.category == RankingCategory.SINGLE_HIT
        val mimicToggleH = if (showMimicToggle) 23f else 0f
        val showTags = inlineRankFilter.category != RankingCategory.TANK_SURVIVAL
        val tagRows = if (showTags && rankTagsExpanded) computeTagRows(cleanedTags, fInnerW) else emptyList()
        val tagsSectionH = if (showTags) {
            8f + 18f + (if (rankTagsExpanded) tagRows.size * 19f else 0f)
        } else 0f
        val filterCardH = fPad + 19f + 6f + 3 * 22f + mimicToggleH + tagsSectionH + 4f + 20f + fPad

        ModernUiRenderer.drawCard(guiGraphics, x, cy, filterW, filterCardH, hovered = false, focused = false, theme = theme)
        var fy = cy + fPad
        fy += ModernUiRenderer.drawCardHeader(guiGraphics, font, x + fPad, fy, fInnerW, VectorIcon.STAR, theme.accentPrimary, ClientI18n.tr("ui.trainingdummy.ranking.filters"), null, theme)
        fy += 6f

        val cats = listOf(
            Triple(RankingCategory.SINGLE_HIT, VectorIcon.SWORDS, ClientI18n.tr("ui.trainingdummy.ranking.cat.single_hit")),
            Triple(RankingCategory.DPS, VectorIcon.BOLT, ClientI18n.tr("ui.trainingdummy.ranking.cat.dps")),
            Triple(RankingCategory.TANK_SURVIVAL, VectorIcon.SHIELD, ClientI18n.tr("ui.trainingdummy.ranking.cat.tank"))
        )
        for ((cat, icon, lbl) in cats) {
            val active = inlineRankFilter.category == cat
            val hov = isInsideViewport(mx, my) && mx >= x + fPad && mx <= x + fPad + fInnerW && my >= fy && my <= fy + 19f
            val hovT = ModernUiRenderer.animateHover("inline_rank_cat:${cat.name}", hov, speed = 16f)
            val bg = if (active) {
                UiThemeProfile.withOpacity(theme.accentPrimary, 0.25f)
            } else {
                UiThemeProfile.lerpColor(theme.effectiveColor(theme.panelBackground), theme.effectiveColor(theme.cardHoverBackground), hovT)
            }
            val border = if (active) {
                theme.accentPrimary
            } else {
                UiThemeProfile.lerpColor(theme.effectiveColor(theme.subtleBorder), theme.accentPrimary, hovT)
            }
            ModernUiRenderer.drawRoundedRect(guiGraphics, x + fPad, fy, fInnerW, 19f, UiThemeProfile.RADIUS_BADGE_PX, bg, border, 1f)
            ModernUiRenderer.drawVectorIcon(guiGraphics, icon, x + fPad + 5f, fy + 5f, 9f, if (active) theme.accentPrimary else theme.textSecondary, 1.15f)
            ModernUiRenderer.drawText(
                guiGraphics,
                font,
                ModernUiRenderer.truncateText(font, lbl, fInnerW - 22f, theme),
                x + fPad + 17f,
                fy + 5f,
                if (active) theme.textPrimary else theme.textSecondary,
                theme
            )
            uiRegions.register(x + fPad, fy, fInnerW, 19f, centerX, bodyTop, centerW, bodyH) {
                inlineRankFilter = inlineRankFilter.copy(category = cat)
                PacketDistributor.sendToServer(RequestRankingsPayload(inlineRankFilter))
            }
            if (hov && cat == RankingCategory.TANK_SURVIVAL) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.ranking.tip.tank_title").withStyle(ChatFormatting.GREEN),
                    ClientI18n.comp("ui.trainingdummy.ranking.tip.tank_body").withStyle(ChatFormatting.GRAY)
                )
            }
            fy += 22f
        }

        if (showMimicToggle) {
            val mimHov = isInsideViewport(mx, my) && mx >= x + fPad && mx <= x + fPad + fInnerW && my >= fy && my <= fy + 19f
            ModernUiRenderer.drawPillToggle(guiGraphics, font, x + fPad, fy, fInnerW, 19f, ClientI18n.tr("ui.trainingdummy.ranking.filter.mimicry"), inlineRankFilter.includeMimicryTargets, mimHov, theme)
            if (mimHov) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.ranking.tip.mimic_title").withStyle(ChatFormatting.AQUA),
                    ClientI18n.comp("ui.trainingdummy.ranking.tip.mimic_off").withStyle(ChatFormatting.GRAY),
                    ClientI18n.comp("ui.trainingdummy.ranking.tip.mimic_on").withStyle(ChatFormatting.YELLOW)
                )
            }
            uiRegions.register(x + fPad, fy, fInnerW, 19f, centerX, bodyTop, centerW, bodyH) {
                inlineRankFilter = inlineRankFilter.copy(includeMimicryTargets = !inlineRankFilter.includeMimicryTargets)
                PacketDistributor.sendToServer(RequestRankingsPayload(inlineRankFilter))
            }
            fy += 23f
        }

        if (showTags) {
            fy += 2f
            ModernUiRenderer.drawDivider(guiGraphics, x + fPad, fy, fInnerW, theme)
            fy += 6f
            val chevron = if (rankTagsExpanded) VectorIcon.CHEVRON_DOWN else VectorIcon.CHEVRON_RIGHT
            val tagHdrHov = isInsideViewport(mx, my) && mx >= x + fPad && mx <= x + fPad + fInnerW && my >= fy && my <= fy + 15f
            val tagCol = if (tagHdrHov) theme.accentSecondary else theme.textSecondary
            val tagsLbl = ClientI18n.tr("ui.trainingdummy.ranking.weapon_tags")
            ModernUiRenderer.drawText(guiGraphics, font, tagsLbl, x + fPad, fy + 3f, tagCol, theme)
            ModernUiRenderer.drawVectorIcon(
                guiGraphics,
                chevron,
                x + fPad + ModernUiRenderer.measureWidth(font, tagsLbl, theme) + 5f,
                fy + 3.5f,
                8f,
                tagCol,
                1.15f
            )
            uiRegions.register(x + fPad, fy, fInnerW, 15f, centerX, bodyTop, centerW, bodyH) {
                rankTagsExpanded = !rankTagsExpanded
            }
            fy += 18f

            if (rankTagsExpanded) {
                for (row in tagRows) {
                    var bx = x + fPad
                    for ((tag, label, bw) in row) {
                        val active = (tag == "all" && inlineRankFilter.weaponCategoryTag.isNullOrBlank()) ||
                            tag.equals(inlineRankFilter.weaponCategoryTag, ignoreCase = true)
                        val hov = isInsideViewport(mx, my) && mx >= bx && mx <= bx + bw && my >= fy && my <= fy + 16f
                        ModernUiRenderer.drawBadge(guiGraphics, font, bx, fy, label, theme.accentSecondary, active, hov, theme, motionKey = "inline_rank_tag:$tag")
                        uiRegions.register(bx, fy, bw, 16f, centerX, bodyTop, centerW, bodyH) {
                            inlineRankFilter = inlineRankFilter.copy(weaponCategoryTag = if (tag == "all") null else tag)
                            PacketDistributor.sendToServer(RequestRankingsPayload(inlineRankFilter))
                        }
                        bx += bw + 4f
                    }
                    fy += 19f
                }
            }
        }

        fy += 4f
        val openFullBtn = GlassButton(x + fPad, fy, fInnerW, 20f, ClientI18n.tr("ui.trainingdummy.main.rank.fullscreen"), accent = theme.accentSecondary, vectorIcon = VectorIcon.ARROW_DIAG) {
            openRankingsScreen()
        }
        openFullBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        uiRegions.register(x + fPad, fy, fInnerW, 20f, centerX, bodyTop, centerW, bodyH) {
            openRankingsScreen()
        }

        // Right Wide Top Rankings Card
        val listX = x + filterW + 8f
        val listW = (w - filterW - 8f).coerceAtLeast(160f)
        val listInnerW = listW - pad * 2f
        val rowCount = when (inlineRankFilter.category) {
            RankingCategory.SINGLE_HIT -> rankings?.singleHitEntries?.size ?: 0
            RankingCategory.DPS -> rankings?.dpsEntries?.size ?: 0
            RankingCategory.TANK_SURVIVAL -> rankings?.tankEntries?.size ?: 0
        }.coerceAtLeast(1)
        val lockBannerH = if (rankings?.isLocked == true) 22f else 0f
        val listCardH = pad + 19f + 6f + (if (lockBannerH > 0f) lockBannerH + 4f else 0f) + rowCount * 29f + pad
        ModernUiRenderer.drawCard(guiGraphics, listX, cy, listW, listCardH, hovered = false, focused = false, theme = theme)
        var iy = cy + pad
        iy += ModernUiRenderer.drawCardHeader(guiGraphics, font, listX + pad, iy, listInnerW, VectorIcon.CHART, theme.semanticSuccess, ClientI18n.tr("ui.trainingdummy.main.rank.live_top_title"), null, theme)
        if (isInsideViewport(mx, my) && mx >= listX + pad && mx <= listX + pad + listInnerW && my >= cy + pad && my <= iy) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.rank.live_top_title").withStyle(ChatFormatting.GREEN),
                ClientI18n.comp("ui.trainingdummy.main.rank.live_top_hint").withStyle(ChatFormatting.GRAY)
            )
        }
        iy += 6f

        if (rankings?.isLocked == true) {
            ModernUiRenderer.drawRoundedRect(
                guiGraphics, listX + pad, iy, listInnerW, 18f, UiThemeProfile.RADIUS_BUTTON_PX,
                UiThemeProfile.withOpacity(theme.semanticError, 0.16f),
                UiThemeProfile.withOpacity(theme.semanticError, 0.78f),
                1f
            )
            ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.LOCK, listX + pad + 5f, iy + 4.5f, 9f, theme.semanticError, 1.15f)
            val lockTxt = ModernUiRenderer.truncateText(font, ClientI18n.tr("ui.trainingdummy.ranking.locked_banner"), listInnerW - 22f, theme)
            ModernUiRenderer.drawText(guiGraphics, font, lockTxt, listX + pad + 17f, iy + 5f, theme.semanticError, theme)
            iy += 22f
        }

        if (rankings == null) {
            ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.ranking.loading"), listX + pad, iy + 4f, theme.textSecondary, theme)
        } else {
            when (inlineRankFilter.category) {
                RankingCategory.SINGLE_HIT -> {
                    if (rankings.singleHitEntries.isEmpty()) {
                        ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.ranking.empty_hit"), listX + pad, iy + 4f, theme.textMuted, theme)
                    } else {
                        rankings.singleHitEntries.forEachIndexed { idx, e ->
                            val hov = isInsideViewport(mx, my) && mx >= listX + pad && mx <= listX + pad + listInnerW && my >= iy && my <= iy + 26f
                            drawInlineRankRow(
                                guiGraphics, listX + pad, iy, listInnerW, idx, e.playerId, e.playerName,
                                "${e.playerName} • ${e.weapon.displayName}",
                                ClientI18n.tr("ui.trainingdummy.ranking.dmg_suffix", TelemetryFormatter.fmtCompact(e.rawDamage)),
                                ClientI18n.tr("ui.trainingdummy.ranking.raw_clean_sub", TelemetryFormatter.fmtCompact(e.finalDamage)),
                                theme.accentPrimary, hov, theme, weapon = e.weapon,
                                attackerEntityTypeId = e.attackerEntityTypeId, attackerIsPlayer = e.attackerIsPlayer
                            )
                            if (hov) {
                                val critPart = if (e.isCritical) ClientI18n.tr("ui.trainingdummy.ranking.crit_paren") else ""
                                pendingComponentTooltip = buildList {
                                    add(Component.literal("#${idx + 1} ${e.playerName} • ${e.weapon.displayName}").withStyle(ChatFormatting.AQUA))
                                    e.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
                                        add(ClientI18n.comp("ui.trainingdummy.rank.tip.owner", owner).withStyle(ChatFormatting.YELLOW))
                                    }
                                    add(ClientI18n.comp("ui.trainingdummy.ranking.tip.raw_damage", TelemetryFormatter.fmtExact(e.rawDamage), critPart).withStyle(ChatFormatting.WHITE))
                                    add(ClientI18n.comp("ui.trainingdummy.ranking.tip.final_damage", TelemetryFormatter.fmtExact(e.finalDamage)).withStyle(ChatFormatting.GRAY))
                                    add(ClientI18n.comp("ui.trainingdummy.ranking.tip.target_clean_dummy").withStyle(ChatFormatting.LIGHT_PURPLE))
                                }
                            }
                            val tag = e.weapon.categories.firstNotNullOfOrNull { RankingEngine.cleanWeaponTag(it) }
                            registerInlineRankPopover(listX + pad, iy, listInnerW, e.playerName, tag)
                            iy += 29f
                        }
                    }
                }
                RankingCategory.DPS -> {
                    if (rankings.dpsEntries.isEmpty()) {
                        ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.ranking.empty_dps"), listX + pad, iy + 4f, theme.textMuted, theme)
                    } else {
                        rankings.dpsEntries.forEachIndexed { idx, e ->
                            val hov = isInsideViewport(mx, my) && mx >= listX + pad && mx <= listX + pad + listInnerW && my >= iy && my <= iy + 26f
                            drawInlineRankRow(
                                guiGraphics, listX + pad, iy, listInnerW, idx, e.playerId, e.playerName,
                                "${e.playerName} • ${e.weapon.displayName}",
                                ClientI18n.tr("ui.trainingdummy.ranking.peak_suffix", TelemetryFormatter.fmtCompact(e.peakDps)),
                                ClientI18n.tr("ui.trainingdummy.ranking.avg_dps_sub", TelemetryFormatter.fmtCompact(e.averageDps), e.hitCount),
                                theme.semanticWarning, hov, theme, weapon = e.weapon,
                                attackerEntityTypeId = e.attackerEntityTypeId, attackerIsPlayer = e.attackerIsPlayer
                            )
                            if (hov) {
                                pendingComponentTooltip = buildList {
                                    add(Component.literal("#${idx + 1} ${e.playerName} • ${e.weapon.displayName}").withStyle(ChatFormatting.GOLD))
                                    e.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
                                        add(ClientI18n.comp("ui.trainingdummy.rank.tip.owner", owner).withStyle(ChatFormatting.YELLOW))
                                    }
                                    add(ClientI18n.comp("ui.trainingdummy.ranking.tip.peak_dps", TelemetryFormatter.fmtExact(e.peakDps)).withStyle(ChatFormatting.WHITE))
                                    add(ClientI18n.comp("ui.trainingdummy.ranking.tip.avg_dps", TelemetryFormatter.fmtExact(e.averageDps), e.hitCount).withStyle(ChatFormatting.GRAY))
                                }
                            }
                            val tag = e.weapon.categories.firstNotNullOfOrNull { RankingEngine.cleanWeaponTag(it) }
                            registerInlineRankPopover(listX + pad, iy, listInnerW, e.playerName, tag)
                            iy += 29f
                        }
                    }
                }
                RankingCategory.TANK_SURVIVAL -> {
                    if (rankings.tankEntries.isEmpty()) {
                        ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.ranking.empty_tank"), listX + pad, iy + 4f, theme.textMuted, theme)
                    } else {
                        rankings.tankEntries.forEachIndexed { idx, e ->
                            val hov = isInsideViewport(mx, my) && mx >= listX + pad && mx <= listX + pad + listInnerW && my >= iy && my <= iy + 26f
                            val title = "${e.playerName} • ${e.armorSummary}"
                            val score = ClientI18n.tr("ui.trainingdummy.ranking.tank_score", TelemetryFormatter.fmtCompact(e.maxSingleHitTanked))
                            val sub = ClientI18n.tr(
                                "ui.trainingdummy.ranking.tank_sub",
                                TelemetryFormatter.fmtCompact(e.armorProtectionPoints, 0),
                                TelemetryFormatter.fmtCompact(e.armorToughnessPoints, 1),
                                TelemetryFormatter.fmtCompact(e.armorProtectionEpf, 0)
                            )
                            drawInlineRankRow(
                                guiGraphics, listX + pad, iy, listInnerW, idx, e.playerId, e.playerName, title, score, sub,
                                theme.semanticSuccess, hov, theme,
                                attackerEntityTypeId = e.attackerEntityTypeId, attackerIsPlayer = e.attackerIsPlayer
                            )
                            if (hov) {
                                pendingComponentTooltip = buildList {
                                    add(ClientI18n.comp("ui.trainingdummy.ranking.tip.tank_player", e.playerName).withStyle(ChatFormatting.GREEN))
                                    e.ownerName?.takeIf { it.isNotBlank() }?.let { owner ->
                                        add(ClientI18n.comp("ui.trainingdummy.rank.tip.owner", owner).withStyle(ChatFormatting.YELLOW))
                                    }
                                    add(ClientI18n.comp("ui.trainingdummy.ranking.tip.armor_set", e.armorSummary).withStyle(ChatFormatting.AQUA))
                                    add(ClientI18n.comp("ui.trainingdummy.ranking.tip.max_hit_tanked", TelemetryFormatter.fmtExact(e.maxSingleHitTanked)).withStyle(ChatFormatting.YELLOW))
                                    add(ClientI18n.comp("ui.trainingdummy.ranking.tip.pure_armor_note").withStyle(ChatFormatting.GRAY))
                                }
                            }
                            registerInlineRankPopover(listX + pad, iy, listInnerW, e.playerName, null)
                            iy += 29f
                        }
                    }
                }
            }
        }
        cy += max(filterCardH, listCardH) + 8f
        return cy
    }

    private fun drawInlineRankRow(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        w: Float,
        idx: Int,
        playerId: String,
        playerName: String,
        title: String,
        score: String,
        subtitle: String,
        scoreCol: Int,
        hovered: Boolean,
        theme: UiThemeProfile,
        weapon: org.ian.trainingdummy.core.model.WeaponDescriptor? = null,
        attackerEntityTypeId: String = "minecraft:player",
        attackerIsPlayer: Boolean = true
    ) {
        val bg = theme.effectiveColor(if (hovered) theme.cardHoverBackground else theme.panelBackground)
        val border = when {
            hovered -> theme.accentPrimary
            idx == 0 -> theme.semanticWarning
            else -> theme.effectiveColor(theme.subtleBorder)
        }
        ModernUiRenderer.drawRoundedRect(guiGraphics, x, y, w, 26f, UiThemeProfile.RADIUS_BUTTON_PX, bg, border, 1f)

        PlayerSkinHeadCache.drawAttackerAvatar(
            guiGraphics, playerId, playerName, attackerEntityTypeId, attackerIsPlayer, x + 5f, y + 6f, 14, theme
        )

        var textX = x + 24f
        val weaponStack = weapon?.let { org.ian.trainingdummy.client.ui.hud.SideResultsHudOverlay.resolveWeaponItemStack(it) }
        if (weaponStack != null && !weaponStack.isEmpty) {
            val iconX = x + 22f
            val iconY = y + 5f
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                iconX,
                iconY,
                16f,
                16f,
                3f,
                theme.effectiveColor(theme.cardBackground),
                theme.effectiveColor(theme.subtleBorder),
                0.75f
            )
            guiGraphics.pose().pushPose()
            guiGraphics.pose().translate(iconX + 1f, iconY + 1f, 0f)
            guiGraphics.pose().scale(0.875f, 0.875f, 1f)
            guiGraphics.renderItem(weaponStack, 0, 0)
            guiGraphics.pose().popPose()
            textX = iconX + 20f
        }

        val sw = ModernUiRenderer.measureWidth(font, score, theme)
        val safeTitle = ModernUiRenderer.truncateText(font, "#${idx + 1} $title", (w - (textX - x) - sw - 10f).coerceAtLeast(30f), theme)
        ModernUiRenderer.drawText(guiGraphics, font, safeTitle, textX, y + 4f, theme.textPrimary, theme)
        ModernUiRenderer.drawText(guiGraphics, font, score, x + w - sw - 6f, y + 4f, scoreCol, theme)
        ModernUiRenderer.drawText(guiGraphics, font, ModernUiRenderer.truncateText(font, subtitle, (w - (textX - x) - 6f).coerceAtLeast(24f), theme), textX, y + 14f, theme.textMuted, theme)
    }

    private fun registerInlineRankPopover(x: Float, y: Float, w: Float, playerName: String, tag: String?) {
        uiRegions.register(x, y, w, 26f, centerX, bodyTop, centerW, bodyH, button = 1) {
            val actions = mutableListOf(
                PopoverAction(ClientI18n.tr("ui.trainingdummy.ranking.popover.filter_player", playerName), accentColor = editingTheme.accentPrimary, vectorIcon = VectorIcon.SEARCH) {
                    inlineRankFilter = inlineRankFilter.copy(playerNameQuery = playerName)
                    PacketDistributor.sendToServer(RequestRankingsPayload(inlineRankFilter))
                }
            )
            if (!tag.isNullOrBlank()) {
                actions.add(PopoverAction(ClientI18n.tr("ui.trainingdummy.ranking.popover.filter_weapon", tag), accentColor = editingTheme.accentSecondary, vectorIcon = VectorIcon.SWORDS) {
                    inlineRankFilter = inlineRankFilter.copy(weaponCategoryTag = tag)
                    PacketDistributor.sendToServer(RequestRankingsPayload(inlineRankFilter))
                })
            }
            actions.add(PopoverAction(ClientI18n.tr("ui.trainingdummy.ranking.popover.clear_filters"), accentColor = editingTheme.semanticWarning, vectorIcon = VectorIcon.REFRESH) {
                inlineRankFilter = RankingFilter(category = inlineRankFilter.category, limit = 15)
                PacketDistributor.sendToServer(RequestRankingsPayload(inlineRankFilter))
            })
            actions.add(PopoverAction(ClientI18n.tr("ui.trainingdummy.main.rank.open_full"), accentColor = null, hasSubmenu = true, vectorIcon = VectorIcon.ARROW_DIAG) {
                openRankingsScreen()
            })
            activePopover = ContextPopover(
                (x + w * 0.45f).coerceAtMost(vWidth - 172f),
                (y + 12f).coerceAtMost(vHeight - actions.size * 21f - 14f),
                actions
            )
        }
    }

    /**
     * Tab 4: Visual & Temas (Compact 2-Column Layout with Live-Hover Dropdowns, Custom Fonts, Floating Damage, & Color Picker)
     */
    private fun renderVisualAndThemesCards(
        guiGraphics: GuiGraphics,
        x: Float,
        startY: Float,
        w: Float,
        mx: Double,
        my: Double,
        deltaSec: Float,
        theme: UiThemeProfile
    ): Float {
        var cy = startY
        val pad = 10f
        val innerW = w - pad * 2f
        val colGap = 6f
        val halfW = (innerW - colGap) * 0.5f

        fun renderSliderPair(leftS: GlassSlider?, rightS: GlassSlider?, yPos: Float): Float {
            if (rightS == null) {
                leftS?.apply {
                    this.x = x + pad
                    this.y = yPos
                    this.width = innerW
                    this.minClipY = bodyTop
                    this.maxClipY = bodyBottom
                    render(guiGraphics, font, mx, my, theme)
                }
            } else {
                leftS?.apply {
                    this.x = x + pad
                    this.y = yPos
                    this.width = halfW
                    this.minClipY = bodyTop
                    this.maxClipY = bodyBottom
                    render(guiGraphics, font, mx, my, theme)
                }
                rightS.apply {
                    this.x = x + pad + halfW + colGap
                    this.y = yPos
                    this.width = halfW
                    this.minClipY = bodyTop
                    this.maxClipY = bodyBottom
                    render(guiGraphics, font, mx, my, theme)
                }
            }
            return yPos + 28f
        }

        // --- CARD 1: Geral & Exibição (Essenciais) ---
        val showsWorldPanel = editingTheme.outputDisplayMode.showsWorldPanel
        val showBaseTilt = showsWorldPanel && editingTheme.worldPanelPlacement == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BASE_STAND
        val showWorldTimeout = showsWorldPanel && !editingTheme.worldPanelAlwaysVisible
        val card1H = pad + 19f + 6f +
            24f + // Tema/Moldura + Fonte
            23f + // Recarregar Pacotes
            24f + // Modo de Exibição
            (if (showsWorldPanel) 28f + 24f + (if (showBaseTilt) 28f else 0f) + 23f + (if (showWorldTimeout) 28f else 0f) else 0f) + // Escala + Posição + Inclinação Base + Sempre Visível + Tempo Painel Mundo
            23f + // Tema Pessoal (Sobrescrever Dummies)
            22f + // Resetar Visual & Temas
            pad

        ModernUiRenderer.drawCard(guiGraphics, x, cy, w, card1H, hovered = false, focused = false, theme = theme)
        var iy = cy + pad
        iy += ModernUiRenderer.drawCardHeader(guiGraphics, font, x + pad, iy, innerW, VectorIcon.EYE, theme.accentPrimary, ClientI18n.tr("ui.trainingdummy.main.visual.card_general"), null, theme)
        if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= cy + pad && my <= iy) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.visual.card_general").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.general_body").withStyle(ChatFormatting.GRAY)
            )
        }
        iy += 6f

        packDropdown?.renderTrigger(guiGraphics, font, x + pad, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
        fontDropdown?.renderTrigger(guiGraphics, font, x + pad + halfW + colGap, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
        iy += 24f

        val reloadBtn = GlassButton(x + pad, iy, innerW, 19f, ClientI18n.tr("ui.trainingdummy.main.visual.btn.reload_packs"), accent = theme.accentPrimary, vectorIcon = VectorIcon.REFRESH) {
            ThemePackManager.reload()
            packDropdown?.options = buildPackDropdownOptions()
        }
        reloadBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + 19f) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.reload_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.reload_body").withStyle(ChatFormatting.GRAY)
            )
        }
        uiRegions.register(x + pad, iy, innerW, 19f, centerX, bodyTop, centerW, bodyH) {
            ThemePackManager.reload()
            packDropdown?.options = buildPackDropdownOptions()
        }
        iy += 23f

        displayModeDropdown?.renderTrigger(guiGraphics, font, x + pad, iy, innerW, mx, my, bodyTop, bodyBottom, theme)
        iy += 24f

        if (showsWorldPanel) {
            iy = renderSliderPair(worldScaleSlider, null, iy)
            if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy - 28f && my <= iy - 4f) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_scale_title").withStyle(ChatFormatting.AQUA),
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_scale_body").withStyle(ChatFormatting.GRAY)
                )
            }

            worldPanelPlacementDropdown?.renderTrigger(guiGraphics, font, x + pad, iy, innerW, mx, my, bodyTop, bodyBottom, theme)
            if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + 20f) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_place_title").withStyle(ChatFormatting.AQUA),
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_place_billboard").withStyle(ChatFormatting.GRAY),
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_place_fixed").withStyle(ChatFormatting.GRAY),
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_place_base").withStyle(ChatFormatting.GOLD)
                )
            }
            iy += 24f

            if (showBaseTilt) {
                iy = renderSliderPair(worldPanelBaseTiltSlider, null, iy)
                if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy - 28f && my <= iy - 4f) {
                    pendingComponentTooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_base_tilt_title").withStyle(ChatFormatting.AQUA),
                        ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_base_tilt_body").withStyle(ChatFormatting.GRAY)
                    )
                }
            }

            val alwaysHov = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + 19f
            ModernUiRenderer.drawPillToggle(guiGraphics, font, x + pad, iy, innerW, 19f, ClientI18n.tr("ui.trainingdummy.main.visual.toggle.world_always"), editingTheme.worldPanelAlwaysVisible, alwaysHov, theme)
            if (alwaysHov) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_always_title").withStyle(ChatFormatting.AQUA),
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_always_body").withStyle(ChatFormatting.GRAY)
                )
            }
            uiRegions.register(x + pad, iy, innerW, 19f, centerX, bodyTop, centerW, bodyH) {
                editingTheme = editingTheme.copy(worldPanelAlwaysVisible = !editingTheme.worldPanelAlwaysVisible)
                applyVisualChange(true)
            }
            iy += 23f

            if (showWorldTimeout) {
                iy = renderSliderPair(worldPanelTimeoutSlider, null, iy)
                if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy - 28f && my <= iy - 4f) {
                    pendingComponentTooltip = listOf(
                        ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_timeout_title").withStyle(ChatFormatting.AQUA),
                        ClientI18n.comp("ui.trainingdummy.main.visual.tip.world_timeout_body").withStyle(ChatFormatting.GRAY)
                    )
                }
            }
        }

        val overrideHov = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + 19f
        ModernUiRenderer.drawPillToggle(guiGraphics, font, x + pad, iy, innerW, 19f, ClientI18n.tr("ui.trainingdummy.main.visual.toggle.personal_theme"), editingOverride, overrideHov, theme)
        if (overrideHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.theme_scope_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.theme_scope_off").withStyle(ChatFormatting.GRAY),
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.theme_scope_on").withStyle(ChatFormatting.YELLOW)
            )
        }
        uiRegions.register(x + pad, iy, innerW, 19f, centerX, bodyTop, centerW, bodyH) {
            editingOverride = !editingOverride
            if (editingOverride) {
                editingTheme = ClientCombatCache.themeProfile
                ClientCombatCache.updatePreferences(editingTheme, editingPanel, overrideDummyThemes = true)
            } else {
                ClientCombatCache.updatePreferences(ClientCombatCache.themeProfile, editingPanel, overrideDummyThemes = false)
                editingTheme = editingConfig.themeProfile ?: UiThemeProfile.DEFAULT
            }
            buildSliders()
            syncDropdownSelections()
        }
        iy += 23f

        val resetVisBtn = GlassButton(x + pad, iy, innerW, 20f, ClientI18n.tr("ui.trainingdummy.main.visual.btn.reset"), accent = theme.semanticWarning, vectorIcon = VectorIcon.REFRESH) {
            resetVisualAndThemes()
        }
        resetVisBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + 20f) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.visual.btn.reset").withStyle(ChatFormatting.GOLD),
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.reset_body").withStyle(ChatFormatting.GRAY)
            )
        }
        uiRegions.register(x + pad, iy, innerW, 20f, centerX, bodyTop, centerW, bodyH) {
            resetVisualAndThemes()
        }
        iy += 22f
        cy += max(card1H, iy - cy + pad) + 8f

        // --- CARD 2: Dano Flutuante no Mundo (Progressive Disclosure) ---
        val showFloating = editingConfig.effectiveFloatingDamageEnabled()
        val showOutlineWidth = showFloating && editingTheme.floatingOutlineStyle != CssOutlineStyle.NONE
        val showBadgeOpts = showFloating && editingTheme.floatingBadgeEnabled
        val previewBoxH = 54f
        val card2H = pad + 19f + 6f +
            23f + // Toggle principal Dano Flutuante
            (if (showFloating) {
                18f + previewBoxH + 7f + // Preview card
                    28f + // Escala Dano Flutuante
                    24f + // Estilo + Animação
                    24f + // Contorno + Cor Contorno
                    24f + // Cor Texto + Cor p/ Tipo Dano
                    (if (showOutlineWidth) 28f else 0f) + // Esp. Contorno
                    23f + // Fundo / Badge ON/OFF
                    (if (showBadgeOpts) 28f + 28f + 24f else 0f) // Raio+Borda, Padding, Estilo Borda Badge
            } else {
                0f
            }) +
            pad

        ModernUiRenderer.drawCard(guiGraphics, x, cy, w, card2H, hovered = false, focused = false, theme = theme)
        iy = cy + pad
        iy += ModernUiRenderer.drawCardHeader(guiGraphics, font, x + pad, iy, innerW, VectorIcon.SPARKLES, theme.accentSecondary, ClientI18n.tr("ui.trainingdummy.main.visual.card_floating"), null, theme)
        if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= cy + pad && my <= iy) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.visual.card_floating").withStyle(ChatFormatting.LIGHT_PURPLE),
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.floating_body").withStyle(ChatFormatting.GRAY)
            )
        }
        iy += 6f

        val canToggleFloat = editingConfig.tier.canToggleFloatingDamage
        val fHov = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + 19f
        ModernUiRenderer.drawPillToggle(guiGraphics, font, x + pad, iy, innerW, 19f, ClientI18n.tr("ui.trainingdummy.main.toggle.floating_dmg"), showFloating, fHov && canToggleFloat, theme, locked = !canToggleFloat)
        if (fHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.visual.card_floating").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp(
                    if (canToggleFloat) "ui.trainingdummy.main.visual.tip.floating_toggle_on"
                    else "ui.trainingdummy.main.visual.tip.floating_toggle_locked"
                ).withStyle(if (canToggleFloat) ChatFormatting.GRAY else ChatFormatting.YELLOW)
            )
        }
        if (canToggleFloat) {
            uiRegions.register(x + pad, iy, innerW, 19f, centerX, bodyTop, centerW, bodyH) {
                editingConfig = editingConfig.copy(floatingDamageEnabled = !editingConfig.floatingDamageEnabled)
                sendUpdate(resetStats = false, clearEquipment = false)
            }
        }
        iy += 23f

        if (showFloating) {
            ModernUiRenderer.drawDivider(guiGraphics, x + pad, iy, innerW, theme)
            iy += 5f
            ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.visual.floating_preview_title"), x + pad, iy, theme.textSecondary, theme)
            iy += 13f

            ModernUiRenderer.drawThemedBox(
                guiGraphics = guiGraphics,
                x = x + pad,
                y = iy,
                width = innerW,
                height = previewBoxH,
                radius = UiThemeProfile.RADIUS_BUTTON_PX,
                fillColor = theme.effectiveColor(theme.panelBackground),
                borderColor = theme.effectiveColor(theme.subtleBorder),
                theme = theme,
                timeSeconds = elapsedSeconds,
                drawCustomFrame = false,
                usePanelCssFill = true
            )
            guiGraphics.flush()

            val prevClipTop = max(iy + 2f, bodyTop)
            val prevClipBottom = min(iy + previewBoxH - 2f, bodyBottom)
            if (prevClipBottom > prevClipTop + 4f) {
                ModernUiRenderer.withScissor(
                    guiGraphics,
                    (x + pad + 2f).toInt(),
                    prevClipTop.toInt(),
                    (innerW - 4f).toInt(),
                    (prevClipBottom - prevClipTop).toInt()
                ) {
                    val animNormP = (elapsedSeconds * 0.62f) % 1.0f
                    val animCritP = ((elapsedSeconds + 0.78f) * 0.62f) % 1.0f
                    val normSample = FloatingDamageRenderHelper.evaluateAnimation(theme.floatingAnimation, animNormP, isCritical = false)
                    val critSample = FloatingDamageRenderHelper.evaluateAnimation(theme.floatingAnimation, animCritP, isCritical = true)

                    val previewUserScale = theme.floatingScale.coerceIn(0.6f, 1.55f)
                    val normCol = if (theme.floatingUseDamageTypeColor) {
                        TelemetryFormatter.categoryColor(DamageCategory.PHYSICAL, theme)
                    } else {
                        theme.floatingPrimaryColor
                    }
                    val critCol = if (theme.floatingUseDamageTypeColor) {
                        theme.semanticWarning
                    } else if (theme.floatingTextFillMode == CssColorMode.SOLID) {
                        theme.floatingSecondaryColor
                    } else {
                        theme.floatingPrimaryColor
                    }

                    val normCx = x + pad + innerW * 0.28f + normSample.offsetX * 0.45f
                    val normCy = iy + 24f + normSample.offsetY * 0.45f
                    FloatingDamageRenderHelper.renderFloatingLabel2d(
                        guiGraphics = guiGraphics,
                        font = font,
                        theme = theme,
                        display = "16.4",
                        subLabel = null,
                        centerX = normCx,
                        centerY = normCy,
                        primaryCol = normCol,
                        scale = 1.02f * previewUserScale * normSample.scaleMultiplier,
                        alpha01 = normSample.alpha01,
                        timeSec = elapsedSeconds,
                        isCritical = false
                    )

                    val critCx = x + pad + innerW * 0.72f + critSample.offsetX * 0.45f
                    val critCy = iy + 23f + critSample.offsetY * 0.45f
                    FloatingDamageRenderHelper.renderFloatingLabel2d(
                        guiGraphics = guiGraphics,
                        font = font,
                        theme = theme,
                        display = "42.8",
                        subLabel = null,
                        centerX = critCx,
                        centerY = critCy,
                        primaryCol = critCol,
                        scale = 1.20f * previewUserScale * critSample.scaleMultiplier,
                        alpha01 = critSample.alpha01,
                        timeSec = elapsedSeconds,
                        isCritical = true
                    )
                    guiGraphics.flush()
                }
            }
            if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + previewBoxH) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.floating_preview_title").withStyle(ChatFormatting.GOLD),
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.floating_preview_body").withStyle(ChatFormatting.GRAY)
                )
            }
            iy += previewBoxH + 7f

            iy = renderSliderPair(floatingScaleSlider, null, iy)

            floatingStyleDropdown?.renderTrigger(guiGraphics, font, x + pad, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
            floatingAnimDropdown?.renderTrigger(guiGraphics, font, x + pad + halfW + colGap, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
            iy += 24f

            outlineStyleDropdown?.renderTrigger(guiGraphics, font, x + pad, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
            outlineModeDropdown?.renderTrigger(guiGraphics, font, x + pad + halfW + colGap, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
            iy += 24f

            textFillModeDropdown?.renderTrigger(guiGraphics, font, x + pad, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
            val dmgColX = x + pad + halfW + colGap
            val dmgColHov = isInsideViewport(mx, my) && mx >= dmgColX && mx <= dmgColX + halfW && my >= iy + 0.5f && my <= iy + 19.5f
            ModernUiRenderer.drawPillToggle(guiGraphics, font, dmgColX, iy + 0.5f, halfW, 19f, ClientI18n.tr("ui.trainingdummy.main.visual.toggle.color_by_type"), editingTheme.floatingUseDamageTypeColor, dmgColHov, theme)
            if (dmgColHov) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.dmg_type_title").withStyle(ChatFormatting.AQUA),
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.dmg_type_on").withStyle(ChatFormatting.GRAY),
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.dmg_type_off").withStyle(ChatFormatting.YELLOW)
                )
            }
            uiRegions.register(dmgColX, iy + 0.5f, halfW, 19f, centerX, bodyTop, centerW, bodyH) {
                editingTheme = editingTheme.copy(floatingUseDamageTypeColor = !editingTheme.floatingUseDamageTypeColor)
                applyVisualChange(true)
            }
            iy += 24f

            if (showOutlineWidth) {
                iy = renderSliderPair(outlineWidthSlider, null, iy)
            }

            val badgeEnHov = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + 19f
            ModernUiRenderer.drawPillToggle(guiGraphics, font, x + pad, iy, innerW, 19f, ClientI18n.tr("ui.trainingdummy.main.visual.toggle.badge_bg"), editingTheme.floatingBadgeEnabled, badgeEnHov, theme)
            if (badgeEnHov) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.badge_title").withStyle(ChatFormatting.GOLD),
                    ClientI18n.comp("ui.trainingdummy.main.visual.tip.badge_body").withStyle(ChatFormatting.GRAY)
                )
            }
            uiRegions.register(x + pad, iy, innerW, 19f, centerX, bodyTop, centerW, bodyH) {
                editingTheme = editingTheme.copy(floatingBadgeEnabled = !editingTheme.floatingBadgeEnabled)
                applyVisualChange(true)
            }
            iy += 23f

            if (showBadgeOpts) {
                iy = renderSliderPair(badgeRadiusSlider, badgeBorderWidthSlider, iy)
                iy = renderSliderPair(badgePaddingSlider, null, iy)
                badgeBorderStyleDropdown?.renderTrigger(guiGraphics, font, x + pad, iy, innerW, mx, my, bodyTop, bodyBottom, theme)
                iy += 24f
            }
        }
        cy += max(card2H, iy - cy + pad) + 8f

        // --- CARD 3: HUD Lateral & Estilo Avançado (Cores / CSS) ---
        val showHudOpts = editingPanel.enabled && editingTheme.outputDisplayMode.showsHud
        val metricRows = SidePanelMetric.entries.chunked(2)
        val showGradAngle = advancedCssExpanded && editingTheme.panelFillMode == CssFillMode.LINEAR_GRADIENT
        val pickerH = if (advancedCssExpanded) (colorPicker?.computeHeight(innerW, font) ?: 120f) else 0f

        val card3H = pad + 19f + 6f +
            23f + // HUD Lateral ON/OFF
            (if (showHudOpts) {
                24f + // Âncora + Estilo HUD
                    28f + // Escala + Opac HUD
                    28f + // Offset X + Y
                    28f + // Tempo de Exibição
                    14f + metricRows.size * 21f + 4f // Métricas
            } else {
                0f
            }) +
            6f + 22f + // Divider + Header recolhível Estilo Avançado
            (if (advancedCssExpanded) {
                6f +
                    24f + // Estilo Borda + Fundo CSS
                    (if (showGradAngle) 28f else 0f) + // Ângulo Gradiente
                    28f + // Opac Vidro + Esp Borda
                    28f + // Vel Borda + Escala Fonte
                    18f + pickerH + 8f + // Divider + Color Picker
                    3 * 22f // 6 toggles em 3 linhas
            } else {
                0f
            }) +
            pad

        ModernUiRenderer.drawCard(guiGraphics, x, cy, w, card3H, hovered = false, focused = false, theme = theme)
        iy = cy + pad
        iy += ModernUiRenderer.drawCardHeader(guiGraphics, font, x + pad, iy, innerW, VectorIcon.SLIDERS, theme.accentPrimary, ClientI18n.tr("ui.trainingdummy.main.visual.card_hud_adv"), null, theme)
        if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= cy + pad && my <= iy) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.visual.card_hud_adv").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.hud_adv_body").withStyle(ChatFormatting.GRAY)
            )
        }
        iy += 6f

        val hudActive = editingPanel.enabled && editingTheme.outputDisplayMode.showsHud
        val hudHov = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + 19f
        ModernUiRenderer.drawPillToggle(guiGraphics, font, x + pad, iy, innerW, 19f, ClientI18n.tr("ui.trainingdummy.preview.tab.hud"), hudActive, hudHov, theme)
        if (hudHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.hud_toggle_title").withStyle(ChatFormatting.AQUA),
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.hud_toggle_body").withStyle(ChatFormatting.GRAY)
            )
        }
        uiRegions.register(x + pad, iy, innerW, 19f, centerX, bodyTop, centerW, bodyH) {
            val nextEnabled = !hudActive
            editingPanel = editingPanel.copy(enabled = nextEnabled)
            if (nextEnabled && !editingTheme.outputDisplayMode.showsHud) {
                val upgradedMode = if (editingTheme.outputDisplayMode == OutputDisplayMode.WORLD_PANEL) {
                    OutputDisplayMode.BOTH
                } else {
                    OutputDisplayMode.HUD
                }
                editingTheme = editingTheme.copy(outputDisplayMode = upgradedMode)
                displayModeDropdown?.selectedValue = upgradedMode
            }
            applyVisualChange(nextEnabled && !editingTheme.outputDisplayMode.showsHud)
        }
        iy += 23f

        if (showHudOpts) {
            hudAnchorDropdown?.renderTrigger(guiGraphics, font, x + pad, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
            hudStyleDropdown?.renderTrigger(guiGraphics, font, x + pad + halfW + colGap, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
            iy += 24f

            iy = renderSliderPair(hudScaleSlider, hudOpacitySlider, iy)
            iy = renderSliderPair(hudOffsetXSlider, hudOffsetYSlider, iy)
            iy = renderSliderPair(hudTimeoutSlider, null, iy)
            if (isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy - 28f && my <= iy - 4f) {
                pendingComponentTooltip = listOf(
                    ClientI18n.comp("ui.trainingdummy.main.hud.tip.timeout_title").withStyle(ChatFormatting.AQUA),
                    ClientI18n.comp("ui.trainingdummy.main.hud.tip.timeout_body").withStyle(ChatFormatting.GRAY)
                )
            }

            ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.visual.visible_metrics"), x + pad, iy, theme.textSecondary, theme)
            iy += 14f
            for (pair in metricRows) {
                val mLeft = pair[0]
                val activeL = mLeft in editingPanel.visibleMetrics
                val hovL = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + halfW && my >= iy && my <= iy + 18f
                ModernUiRenderer.drawPillToggle(guiGraphics, font, x + pad, iy, halfW, 18f, metricDisplayName(mLeft), activeL, hovL, theme)
                uiRegions.register(x + pad, iy, halfW, 18f, centerX, bodyTop, centerW, bodyH) {
                    val next = editingPanel.visibleMetrics.toMutableSet()
                    if (!next.add(mLeft)) next.remove(mLeft)
                    editingPanel = editingPanel.copy(visibleMetrics = next)
                    applyVisualChange(false)
                }
                if (pair.size > 1) {
                    val mRight = pair[1]
                    val rx = x + pad + halfW + colGap
                    val activeR = mRight in editingPanel.visibleMetrics
                    val hovR = isInsideViewport(mx, my) && mx >= rx && mx <= rx + halfW && my >= iy && my <= iy + 18f
                    ModernUiRenderer.drawPillToggle(guiGraphics, font, rx, iy, halfW, 18f, metricDisplayName(mRight), activeR, hovR, theme)
                    uiRegions.register(rx, iy, halfW, 18f, centerX, bodyTop, centerW, bodyH) {
                        val next = editingPanel.visibleMetrics.toMutableSet()
                        if (!next.add(mRight)) next.remove(mRight)
                        editingPanel = editingPanel.copy(visibleMetrics = next)
                        applyVisualChange(false)
                    }
                }
                iy += 21f
            }
            iy += 4f
        }

        // Collapsible Advanced CSS & Color Picker section
        ModernUiRenderer.drawDivider(guiGraphics, x + pad, iy, innerW, theme)
        iy += 6f

        val advHov = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + innerW && my >= iy && my <= iy + 20f
        val advT = ModernUiRenderer.animateHover("visual_adv_css", advHov || advancedCssExpanded, speed = 15f)
        val advBg = UiThemeProfile.lerpColor(
            theme.effectiveColor(theme.panelBackground),
            UiThemeProfile.withOpacity(theme.accentSecondary, 0.20f),
            if (advancedCssExpanded) 0.75f else advT * 0.55f
        )
        val advBorder = UiThemeProfile.lerpColor(
            theme.effectiveColor(theme.subtleBorder),
            theme.accentSecondary,
            if (advancedCssExpanded) 0.75f else advT * 0.55f
        )
        ModernUiRenderer.drawRoundedRect(guiGraphics, x + pad, iy, innerW, 20f, UiThemeProfile.RADIUS_BUTTON_PX, advBg, advBorder, 1f)
        ModernUiRenderer.drawVectorIcon(
            guiGraphics,
            if (advancedCssExpanded) VectorIcon.CHEVRON_UP else VectorIcon.CHEVRON_DOWN,
            x + pad + 6f,
            iy + 5.5f,
            9f,
            if (advancedCssExpanded) theme.accentSecondary else theme.textSecondary,
            1.2f
        )
        ModernUiRenderer.drawText(
            guiGraphics,
            font,
            ModernUiRenderer.truncateText(font, ClientI18n.tr("ui.trainingdummy.main.visual.adv_css_header"), innerW - 26f, theme),
            x + pad + 19f,
            iy + 6f,
            if (advancedCssExpanded) theme.textPrimary else theme.textSecondary,
            theme
        )
        if (advHov) {
            pendingComponentTooltip = listOf(
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.adv_css_title").withStyle(ChatFormatting.LIGHT_PURPLE),
                ClientI18n.comp("ui.trainingdummy.main.visual.tip.adv_css_body").withStyle(ChatFormatting.GRAY)
            )
        }
        uiRegions.register(x + pad, iy, innerW, 20f, centerX, bodyTop, centerW, bodyH) {
            advancedCssExpanded = !advancedCssExpanded
            if (!advancedCssExpanded) {
                colorPicker?.hexFocused = false
                borderStyleDropdown?.dismiss()
                panelFillModeDropdown?.dismiss()
            } else {
                colorPicker?.syncFromTarget(force = true)
            }
        }
        iy += 22f

        if (advancedCssExpanded) {
            iy += 6f
            borderStyleDropdown?.renderTrigger(guiGraphics, font, x + pad, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
            panelFillModeDropdown?.renderTrigger(guiGraphics, font, x + pad + halfW + colGap, iy, halfW, mx, my, bodyTop, bodyBottom, theme)
            iy += 24f

            if (showGradAngle) {
                iy = renderSliderPair(panelGradientAngleSlider, null, iy)
            }

            iy = renderSliderPair(themeOpacitySlider, borderWidthSlider, iy)
            iy = renderSliderPair(borderSpeedSlider, fontScaleSlider, iy)

            ModernUiRenderer.drawDivider(guiGraphics, x + pad, iy, innerW, theme)
            iy += 5f
            ModernUiRenderer.drawText(guiGraphics, font, ClientI18n.tr("ui.trainingdummy.main.visual.color_picker_title"), x + pad, iy, theme.textSecondary, theme)
            iy += 13f

            val drawnPickerH = colorPicker?.render(guiGraphics, font, x + pad, iy, innerW, mx, my, bodyTop, bodyBottom, theme) ?: 0f
            iy += drawnPickerH + 8f

            val themeToggles = listOf(
                Triple(ClientI18n.tr("ui.trainingdummy.main.visual.toggle.scanlines"), editingTheme.enablePanelScanlines) {
                    editingTheme = editingTheme.copy(enablePanelScanlines = !editingTheme.enablePanelScanlines)
                },
                Triple(ClientI18n.tr("ui.trainingdummy.main.visual.toggle.text_shadow"), editingTheme.fontShadow) {
                    editingTheme = editingTheme.copy(fontShadow = !editingTheme.fontShadow)
                },
                Triple(ClientI18n.tr("ui.trainingdummy.main.visual.toggle.caps_headers"), editingTheme.fontUppercaseHeaders) {
                    editingTheme = editingTheme.copy(fontUppercaseHeaders = !editingTheme.fontUppercaseHeaders)
                },
                Triple(ClientI18n.tr("ui.trainingdummy.main.visual.toggle.drop_shadow"), editingTheme.enableDropShadows) {
                    editingTheme = editingTheme.copy(enableDropShadows = !editingTheme.enableDropShadows)
                },
                Triple(ClientI18n.tr("ui.trainingdummy.main.visual.toggle.hover_scale"), editingTheme.enableHoverScale) {
                    editingTheme = editingTheme.copy(enableHoverScale = !editingTheme.enableHoverScale)
                },
                Triple(ClientI18n.tr("ui.trainingdummy.main.visual.toggle.particles_2d"), editingTheme.enableAmbientParticles) {
                    editingTheme = editingTheme.copy(enableAmbientParticles = !editingTheme.enableAmbientParticles)
                }
            )
            for (pair in themeToggles.chunked(2)) {
                val (lblL, actL, fnL) = pair[0]
                val hovL = isInsideViewport(mx, my) && mx >= x + pad && mx <= x + pad + halfW && my >= iy && my <= iy + 19f
                ModernUiRenderer.drawPillToggle(guiGraphics, font, x + pad, iy, halfW, 19f, lblL, actL, hovL, theme)
                uiRegions.register(x + pad, iy, halfW, 19f, centerX, bodyTop, centerW, bodyH) {
                    fnL()
                    applyVisualChange(true)
                }

                if (pair.size > 1) {
                    val (lblR, actR, fnR) = pair[1]
                    val rx = x + pad + halfW + colGap
                    val hovR = isInsideViewport(mx, my) && mx >= rx && mx <= rx + halfW && my >= iy && my <= iy + 19f
                    ModernUiRenderer.drawPillToggle(guiGraphics, font, rx, iy, halfW, 19f, lblR, actR, hovR, theme)
                    uiRegions.register(rx, iy, halfW, 19f, centerX, bodyTop, centerW, bodyH) {
                        fnR()
                        applyVisualChange(true)
                    }
                }
                iy += 22f
            }
        }

        cy += max(card3H, iy - cy + pad) + 8f
        return cy
    }

    private fun renderUpgradeNoticeCard(guiGraphics: GuiGraphics, x: Float, y: Float, w: Float, message: String, theme: UiThemeProfile): Float {
        val pad = 10f
        val innerW = w - pad * 2f
        val lines = font.split(ModernUiRenderer.styledComponent(message, theme), innerW.toInt().coerceAtLeast(40))
        val h = pad * 2f + 16f + lines.size * 10f
        ModernUiRenderer.drawCard(guiGraphics, x, y, w, h, hovered = false, focused = true, theme = theme, accentOverride = theme.semanticWarning)
        ModernUiRenderer.drawTagPill(guiGraphics, font, x + pad, y + pad - 2f, ClientI18n.tr("ui.trainingdummy.main.upgrade.badge"), theme.semanticWarning, theme)
        var ly = y + pad + 16f
        for (line in lines) {
            ModernUiRenderer.drawFormattedLine(guiGraphics, font, line, x + pad, ly, theme.textSecondary, theme)
            ly += 10f
        }
        return y + h + 8f
    }

    private fun renderFooter(guiGraphics: GuiGraphics, mx: Double, my: Double, deltaSec: Float, theme: UiThemeProfile) {
        val fy = modalY + modalH - 27f
        val saveLabel = ClientI18n.tr("ui.trainingdummy.common.apply_close")
        val resetLabel = ClientI18n.tr("ui.trainingdummy.main.footer.reset_stats")
        val saveW = (ModernUiRenderer.measureWidth(font, saveLabel, theme) + 34f).coerceAtLeast(120f)
        val resetW = (ModernUiRenderer.measureWidth(font, resetLabel, theme) + 34f).coerceAtLeast(106f)
        val saveX = modalX + modalW - 12f - saveW
        val resetX = saveX - 6f - resetW

        var kx = modalX + 12f
        val hints = listOf(
            "LMB" to ClientI18n.tr("ui.trainingdummy.hint.select"),
            "Scroll" to ClientI18n.tr("ui.trainingdummy.hint.scroll"),
            "ESC" to ClientI18n.tr("ui.trainingdummy.hint.close")
        )
        for ((key, desc) in hints) {
            val kw = ModernUiRenderer.measureWidth(font, key, theme) + 10f
            val dw = ModernUiRenderer.measureWidth(font, desc, theme) + 8f
            if (kx + kw + dw >= resetX - 8f) break
            kx += ModernUiRenderer.drawKeycap(guiGraphics, font, kx, fy + 4f, key, theme) + 4f
            ModernUiRenderer.drawText(guiGraphics, font, desc, kx, fy + 7f, theme.textMuted, theme)
            kx += dw
        }

        val resetBtn = GlassButton(resetX, fy, resetW, 21f, resetLabel, accent = theme.semanticWarning, vectorIcon = VectorIcon.REFRESH) {
            sendUpdate(resetStats = true, clearEquipment = false)
        }
        resetBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        uiRegions.register(resetX, fy, resetW, 21f) {
            sendUpdate(resetStats = true, clearEquipment = false)
        }

        val saveBtn = GlassButton(saveX, fy, saveW, 21f, saveLabel, accent = theme.semanticSuccess, vectorIcon = VectorIcon.CHECK) {
            sendUpdate(resetStats = false, clearEquipment = false)
            onClose()
        }
        saveBtn.render(guiGraphics, font, mx, my, deltaSec, theme)
        uiRegions.register(saveX, fy, saveW, 21f) {
            sendUpdate(resetStats = false, clearEquipment = false)
            onClose()
        }
    }

    override fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val mx = mouseX / uiScale.toDouble()
        val my = mouseY / uiScale.toDouble()

        activePopover?.let { pop ->
            pop.mouseClicked(mx, my, button)
            activePopover = null
            return true
        }

        val openDd = if (activeSection == MainScreenSection.VISUAL_HUD) allDropdowns().firstOrNull { it.isOpen } else null
        if (openDd != null) {
            if (openDd.mouseClicked(mx, my, button)) {
                return true
            }
            for (dd in allDropdowns()) {
                if (dd !== openDd && dd.mouseClicked(mx, my, button)) {
                    dismissAllDropdowns(except = dd)
                    return true
                }
            }
            dismissAllDropdowns()
            return true
        }

        if (activeSection == MainScreenSection.VISUAL_HUD) {
            for (dd in activeVisualDropdowns()) {
                if (dd.mouseClicked(mx, my, button)) {
                    dismissAllDropdowns(except = dd)
                    return true
                }
            }
            if (advancedCssExpanded && isInsideViewport(mx, my) && colorPicker?.mouseClicked(mx, my, button) == true) {
                setMimicSearchFocus(false)
                return true
            }
        }

        if (activeSection == MainScreenSection.GENERAL_MODES && isInsideViewport(mx, my)) {
            if (button == 0 && curiosBtnVisible &&
                mx >= curiosBtnX && mx <= curiosBtnX + curiosBtnSize &&
                my >= curiosBtnY && my <= curiosBtnY + curiosBtnSize
            ) {
                curiosPanelExpanded = !curiosPanelExpanded
                if (!curiosPanelExpanded) {
                    curiosScroll.scrollTo(0f)
                }
                return true
            }
            if (button == 0 && editingConfig.tier.supportsEquipment) {
                val hitInv = invSlotBounds.firstOrNull { mx >= it.x && mx <= it.x + it.w && my >= it.y && my <= it.y + it.h }
                if (hitInv != null && !hitInv.stack.isEmpty) {
                    if (hasShiftDown()) {
                        sendEquipAction(
                            DummyEquipActionType.SHIFT_CLICK_FROM_PLAYER_INV,
                            playerInvSlot = hitInv.invIdx
                        )
                        selectedInvSlot = hitInv.invIdx
                        lastClickedInvSlot = -1
                        return true
                    }
                    draggingInvSlot = hitInv.invIdx
                    draggingStack = hitInv.stack.copy()
                    dragStartX = mx
                    dragStartY = my
                    dragMouseX = mx
                    dragMouseY = my
                    isDragMoved = false
                    selectedInvSlot = hitInv.invIdx
                    return true
                }
            }
            if (preview3d.mouseClicked(mx, my, button)) {
                return true
            }
        }

        if (activeSection == MainScreenSection.ENTITY_COMBAT && mimicSearchFocused && activeModSuggestionsCache.isNotEmpty()) {
            if (mx >= modPopupX && mx <= modPopupX + modPopupW && my >= modPopupY && my <= modPopupY + modPopupH) {
                val hit = modAutocompleteRegions.firstOrNull { (ry1, ry2, _) -> my >= ry1 && my <= ry2 }
                if (hit != null) {
                    val res = MimicrySearchEngine.applyModAutocomplete(mimicSearchInput.text, mimicSearchInput.cursor, hit.third)
                    mimicSearchInput.setText(res.newQuery, moveCursorToEnd = false)
                    mimicSearchInput.moveCursor(res.newCursorPos, extendSelection = false)
                    syncMimicSearchEditBoxValue()
                    mimicHighlightIdx = 0
                    centerScroll.scrollTo(0f)
                    return true
                }
            }
        }

        if (activeSection == MainScreenSection.ENTITY_COMBAT && isInsideViewport(mx, my)) {
            if (mimicryPreview.mouseClicked(mx, my, button, bodyTop, bodyBottom)) {
                return true
            }
        }

        if (rightW > 0f && previewWidget.mouseClicked(mx, my, button)) {
            return true
        }

        if (button == 0 && isInsideViewport(mx, my)) {
            val sliders = when (activeSection) {
                MainScreenSection.ENTITY_COMBAT -> listOfNotNull(tankHpSlider, dpsWinSlider, dpsIdleSlider, hudTimeoutSlider)
                MainScreenSection.VISUAL_HUD -> listOfNotNull(
                    worldScaleSlider, worldPanelBaseTiltSlider, worldPanelTimeoutSlider, panelGradientAngleSlider,
                    floatingScaleSlider, outlineWidthSlider,
                    badgeRadiusSlider, badgeBorderWidthSlider, badgePaddingSlider,
                    themeOpacitySlider, borderWidthSlider, borderSpeedSlider, fontScaleSlider,
                    hudScaleSlider, hudOpacitySlider, hudTimeoutSlider, hudOffsetXSlider, hudOffsetYSlider
                )
                else -> emptyList()
            }
            if (sliders.filter { it.maxClipY > it.minClipY }.any { it.mouseClicked(mx, my, button) }) {
                return true
            }
        }

        if (uiRegions.handleClick(mx, my, button)) {
            return true
        }

        setMimicSearchFocus(false)
        colorPicker?.hexFocused = false
        return super.mouseClicked(mouseX, mouseY, button)
    }

    override fun mouseDragged(mouseX: Double, mouseY: Double, button: Int, dragX: Double, dragY: Double): Boolean {
        val mx = mouseX / uiScale.toDouble()
        val my = mouseY / uiScale.toDouble()
        val dx = dragX / uiScale.toDouble()
        val dy = dragY / uiScale.toDouble()

        if (draggingInvSlot != null && button == 0) {
            dragMouseX = mx
            dragMouseY = my
            if (hypot(mx - dragStartX, my - dragStartY) > 4.0) {
                isDragMoved = true
            }
            return true
        }

        if (activeSection == MainScreenSection.VISUAL_HUD && colorPicker?.mouseDragged(mx, my) == true) {
            return true
        }

        if (preview3d.mouseDragged(button, dx, dy)) return true
        if (mimicryPreview.mouseDragged(button, dx, dy)) return true
        if (tankHpSlider?.mouseDragged(mx) == true) return true
        if (dpsWinSlider?.mouseDragged(mx) == true) return true
        if (dpsIdleSlider?.mouseDragged(mx) == true) return true
        if (worldScaleSlider?.mouseDragged(mx) == true) return true
        if (worldPanelBaseTiltSlider?.mouseDragged(mx) == true) return true
        if (worldPanelTimeoutSlider?.mouseDragged(mx) == true) return true
        if (panelGradientAngleSlider?.mouseDragged(mx) == true) return true
        if (floatingScaleSlider?.mouseDragged(mx) == true) return true
        if (outlineWidthSlider?.mouseDragged(mx) == true) return true
        if (badgeRadiusSlider?.mouseDragged(mx) == true) return true
        if (badgeBorderWidthSlider?.mouseDragged(mx) == true) return true
        if (badgePaddingSlider?.mouseDragged(mx) == true) return true
        if (themeOpacitySlider?.mouseDragged(mx) == true) return true
        if (borderWidthSlider?.mouseDragged(mx) == true) return true
        if (borderSpeedSlider?.mouseDragged(mx) == true) return true
        if (fontScaleSlider?.mouseDragged(mx) == true) return true
        if (hudScaleSlider?.mouseDragged(mx) == true) return true
        if (hudOpacitySlider?.mouseDragged(mx) == true) return true
        if (hudTimeoutSlider?.mouseDragged(mx) == true) return true
        if (hudOffsetXSlider?.mouseDragged(mx) == true) return true
        if (hudOffsetYSlider?.mouseDragged(mx) == true) return true
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY)
    }

    override fun mouseReleased(mouseX: Double, mouseY: Double, button: Int): Boolean {
        val mx = mouseX / uiScale.toDouble()
        val my = mouseY / uiScale.toDouble()
        val dummy = minecraft?.level?.getEntity(initialPayload.dummyEntityId) as? TrainingDummyEntity

        if (draggingInvSlot != null && button == 0) {
            val invIdx = draggingInvSlot!!
            val wasDragged = isDragMoved
            draggingInvSlot = null
            draggingStack = ItemStack.EMPTY
            isDragMoved = false

            if (wasDragged) {
                if (isInsideViewport(mx, my)) {
                    val target = dropTargets.firstOrNull { mx >= it.x && mx <= it.x + it.w && my >= it.y && my <= it.y + it.h }
                    if (target != null) {
                        sendEquipAction(
                            actionType = DummyEquipActionType.MOVE_PLAYER_TO_DUMMY_SLOT,
                            equipmentSlot = target.equipmentSlot,
                            playerInvSlot = invIdx,
                            curioSlotType = target.curioSlotType,
                            curioSlotIndex = target.curioSlotIndex,
                            isCosmetic = target.isCosmetic
                        )
                        lastClickedInvSlot = -1
                    }
                }
            } else {
                val nowMs = System.currentTimeMillis()
                if (lastClickedInvSlot == invIdx && (nowMs - lastClickedInvTimeMs) <= 420L) {
                    sendEquipAction(DummyEquipActionType.EQUIP_FROM_PLAYER_INV, playerInvSlot = invIdx)
                    lastClickedInvSlot = -1
                } else {
                    lastClickedInvSlot = invIdx
                    lastClickedInvTimeMs = nowMs
                }
            }
            return true
        }

        if (activeSection == MainScreenSection.VISUAL_HUD && colorPicker?.mouseReleased() == true) {
            return true
        }

        if (preview3d.mouseReleased(button, dummy)) return true
        if (mimicryPreview.mouseReleased(button)) return true

        val releasedAny = listOfNotNull(
            tankHpSlider, dpsWinSlider, dpsIdleSlider,
            worldScaleSlider, worldPanelBaseTiltSlider, worldPanelTimeoutSlider, panelGradientAngleSlider,
            floatingScaleSlider, outlineWidthSlider,
            badgeRadiusSlider, badgeBorderWidthSlider, badgePaddingSlider,
            themeOpacitySlider, borderWidthSlider, borderSpeedSlider, fontScaleSlider,
            hudScaleSlider, hudOpacitySlider, hudTimeoutSlider, hudOffsetXSlider, hudOffsetYSlider
        ).any { it.mouseReleased() }
        if (releasedAny) {
            if (activeSection == MainScreenSection.ENTITY_COMBAT) {
                sendUpdate(resetStats = false, clearEquipment = false)
            } else if (activeSection == MainScreenSection.VISUAL_HUD && !editingOverride) {
                sendUpdate(resetStats = false, clearEquipment = false)
            }
            return true
        }
        return super.mouseReleased(mouseX, mouseY, button)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val mx = mouseX / uiScale.toDouble()
        val my = mouseY / uiScale.toDouble()

        if (activePopover != null) {
            return true
        }
        val openDd = allDropdowns().firstOrNull { it.isOpen }
        if (openDd != null) {
            openDd.mouseScrolled(mx, my, scrollY)
            return true
        }

        if (rightW > 0f && previewWidget.mouseScrolled(mx, my, rightX, bodyTop, rightW, bodyH, scrollY)) {
            return true
        }
        if (activeSection == MainScreenSection.GENERAL_MODES && curiosPanelVisible &&
            mx >= curiosPanelX && mx <= curiosPanelX + curiosPanelW &&
            my >= curiosPanelY && my <= curiosPanelY + curiosPanelH
        ) {
            curiosScroll.scrollBy((-scrollY * 18.0).toFloat())
            return true
        }
        if (isInsideViewport(mx, my)) {
            centerScroll.scrollBy((-scrollY * 24.0).toFloat())
            return true
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
    }

    override fun charTyped(codePoint: Char, modifiers: Int): Boolean {
        if (activeSection == MainScreenSection.VISUAL_HUD && colorPicker?.charTyped(codePoint) == true) {
            return true
        }
        if (activeSection == MainScreenSection.ENTITY_COMBAT && mimicSearchFocused) {
            if (codePoint.code >= 32 && mimicSearchInput.insertText(codePoint.toString())) {
                syncMimicSearchEditBoxValue()
                mimicHighlightIdx = 0
                centerScroll.scrollTo(0f)
            }
            return true
        }
        return super.charTyped(codePoint, modifiers)
    }

    override fun keyPressed(keyCode: Int, scanCode: Int, modifiers: Int): Boolean {
        if (keyCode == 256) {
            val openDd = allDropdowns().firstOrNull { it.isOpen }
            if (openDd != null) {
                openDd.dismiss()
                return true
            }
        }
        if (activeSection == MainScreenSection.VISUAL_HUD && colorPicker?.keyPressed(keyCode) == true) {
            return true
        }
        if (activeSection == MainScreenSection.ENTITY_COMBAT && mimicSearchFocused) {
            val ctrl = hasControlDown()
            val shift = hasShiftDown()
            if (isSelectAll(keyCode)) {
                mimicSearchInput.selectAll()
                return true
            }
            if (isCopy(keyCode)) {
                if (mimicSearchInput.hasSelection) {
                    Minecraft.getInstance().keyboardHandler.clipboard = mimicSearchInput.selectedText()
                }
                return true
            }
            if (isCut(keyCode)) {
                if (mimicSearchInput.hasSelection) {
                    Minecraft.getInstance().keyboardHandler.clipboard = mimicSearchInput.selectedText()
                    mimicSearchInput.deleteSelected()
                    syncMimicSearchEditBoxValue()
                    mimicHighlightIdx = 0
                }
                return true
            }
            if (isPaste(keyCode)) {
                val clip = Minecraft.getInstance().keyboardHandler.clipboard
                if (mimicSearchInput.insertText(clip)) {
                    syncMimicSearchEditBoxValue()
                    mimicHighlightIdx = 0
                    centerScroll.scrollTo(0f)
                }
                return true
            }
            when (keyCode) {
                259 -> { // Backspace
                    if (mimicSearchInput.backspace(wholeWord = ctrl)) {
                        syncMimicSearchEditBoxValue()
                        mimicHighlightIdx = 0
                        centerScroll.scrollTo(0f)
                    }
                    return true
                }
                261 -> { // Delete
                    if (mimicSearchInput.deleteForward(wholeWord = ctrl)) {
                        syncMimicSearchEditBoxValue()
                        mimicHighlightIdx = 0
                    }
                    return true
                }
                263 -> { // Left
                    mimicSearchInput.moveLeft(wholeWord = ctrl, extendSelection = shift)
                    return true
                }
                262 -> { // Right
                    mimicSearchInput.moveRight(wholeWord = ctrl, extendSelection = shift)
                    return true
                }
                268 -> { // Home
                    mimicSearchInput.moveHome(extendSelection = shift)
                    return true
                }
                269 -> { // End
                    mimicSearchInput.moveEnd(extendSelection = shift)
                    return true
                }
                265 -> { // Up
                    val maxIdx = if (activeModSuggestionsCache.isNotEmpty()) {
                        activeModSuggestionsCache.lastIndex
                    } else {
                        activeMimicFilteredCache.lastIndex
                    }
                    if (maxIdx >= 0) {
                        mimicHighlightIdx = (mimicHighlightIdx - 1).coerceIn(0, maxIdx)
                    }
                    return true
                }
                264 -> { // Down
                    val maxIdx = if (activeModSuggestionsCache.isNotEmpty()) {
                        activeModSuggestionsCache.lastIndex
                    } else {
                        activeMimicFilteredCache.lastIndex
                    }
                    if (maxIdx >= 0) {
                        mimicHighlightIdx = (mimicHighlightIdx + 1).coerceIn(0, maxIdx)
                    }
                    return true
                }
                258 -> { // Tab -> apply @mod autocomplete if open
                    if (activeModSuggestionsCache.isNotEmpty()) {
                        val mod = activeModSuggestionsCache[mimicHighlightIdx.coerceIn(0, activeModSuggestionsCache.lastIndex)].modId
                        val res = MimicrySearchEngine.applyModAutocomplete(mimicSearchInput.text, mimicSearchInput.cursor, mod)
                        mimicSearchInput.setText(res.newQuery, moveCursorToEnd = false)
                        mimicSearchInput.moveCursor(res.newCursorPos, extendSelection = false)
                        syncMimicSearchEditBoxValue()
                        mimicHighlightIdx = 0
                    }
                    return true
                }
                257, 335 -> { // Enter / KP_Enter
                    if (activeModSuggestionsCache.isNotEmpty()) {
                        val mod = activeModSuggestionsCache[mimicHighlightIdx.coerceIn(0, activeModSuggestionsCache.lastIndex)].modId
                        val res = MimicrySearchEngine.applyModAutocomplete(mimicSearchInput.text, mimicSearchInput.cursor, mod)
                        mimicSearchInput.setText(res.newQuery, moveCursorToEnd = false)
                        mimicSearchInput.moveCursor(res.newCursorPos, extendSelection = false)
                        syncMimicSearchEditBoxValue()
                        mimicHighlightIdx = 0
                        return true
                    }
                    if (mimicSearchInput.text.isNotBlank() && activeMimicFilteredCache.isNotEmpty()) {
                        val chosen = activeMimicFilteredCache[mimicHighlightIdx.coerceIn(0, activeMimicFilteredCache.lastIndex)]
                        selectMimicryEntity(chosen.entityId)
                        return true
                    }
                    setMimicSearchFocus(false)
                    return true
                }
                256 -> { // Escape
                    setMimicSearchFocus(false)
                    return true
                }
            }
            // Consume every other key while search box is focused so global/mod keybinds never trigger
            return true
        }
        return super.keyPressed(keyCode, scanCode, modifiers)
    }

    override fun onClose() {
        setMimicSearchFocus(false)
        ClientCombatCache.setOpenDummyScreenId(-1)
        dismissAllDropdowns()
        super.onClose()
    }

    private fun isInsideViewport(mx: Double, my: Double): Boolean =
        mx >= centerX && mx <= centerX + centerW && my >= bodyTop && my <= bodyBottom

    private fun resolveCurioSlotDisplayName(slotType: String): String {
        val key = "curios.identifier.$slotType"
        if (net.minecraft.client.resources.language.I18n.exists(key)) {
            return net.minecraft.client.resources.language.I18n.get(key)
        }
        return slotType.split('_', '-').joinToString(" ") { part ->
            part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }
    }

    private fun renderOfficialCurioSlotIcon(
        guiGraphics: GuiGraphics,
        blockAtlas: java.util.function.Function<ResourceLocation, net.minecraft.client.renderer.texture.TextureAtlasSprite>?,
        slotType: String,
        ix: Int,
        iy: Int,
        alpha: Float,
        theme: UiThemeProfile
    ) {
        val missingLoc = net.minecraft.client.renderer.texture.MissingTextureAtlasSprite.getLocation()
        val resMgr = minecraft?.resourceManager
        val candidates = buildList {
            CuriosCompat.getSlotIcon(slotType)?.let { add(it) }
            add(ResourceLocation.fromNamespaceAndPath("curios", "slot/empty_${slotType}_slot"))
            add(ResourceLocation.fromNamespaceAndPath("curios", "slot/empty_curio_slot"))
        }.distinct()

        for (iconLoc in candidates) {
            // 1. Direct texture path (e.g. curios:textures/slot/empty_ring_slot.png)
            if (iconLoc.path.endsWith(".png")) {
                if (resMgr?.getResource(iconLoc)?.isPresent == true) {
                    guiGraphics.flush()
                    RenderSystem.enableBlend()
                    RenderSystem.defaultBlendFunc()
                    guiGraphics.setColor(1f, 1f, 1f, alpha)
                    guiGraphics.blit(iconLoc, ix, iy, 0f, 0f, 16, 16, 16, 16)
                    guiGraphics.flush()
                    guiGraphics.setColor(1f, 1f, 1f, 1f)
                    return
                }
                continue
            }

            // 2. Stitched sprite in BLOCK_ATLAS (standard Curios 1.21.1 ISlotType.getIcon() format)
            val sprite = blockAtlas?.apply(iconLoc)
            if (sprite != null && sprite.contents().name() != missingLoc) {
                guiGraphics.flush()
                RenderSystem.enableBlend()
                RenderSystem.defaultBlendFunc()
                guiGraphics.setColor(1f, 1f, 1f, alpha)
                guiGraphics.blit(ix, iy, 0, 16, 16, sprite)
                guiGraphics.flush()
                guiGraphics.setColor(1f, 1f, 1f, 1f)
                return
            }

            // 3. Direct texture fallback from sprite location (textures/<path>.png)
            val directPath = ResourceLocation.fromNamespaceAndPath(iconLoc.namespace, "textures/${iconLoc.path}.png")
            if (resMgr?.getResource(directPath)?.isPresent == true) {
                guiGraphics.flush()
                RenderSystem.enableBlend()
                RenderSystem.defaultBlendFunc()
                guiGraphics.setColor(1f, 1f, 1f, alpha)
                guiGraphics.blit(directPath, ix, iy, 0f, 0f, 16, 16, 16, 16)
                guiGraphics.flush()
                guiGraphics.setColor(1f, 1f, 1f, 1f)
                return
            }
        }

        // Final fallback if Curios texture could not be resolved
        ModernUiRenderer.drawVectorIcon(
            guiGraphics,
            VectorIcon.CURIOS,
            ix + 3f,
            iy + 3f,
            10f,
            UiThemeProfile.withOpacity(theme.textMuted, alpha)
        )
    }

    private fun computeModeButtonRows(maxWidth: Float): List<List<Triple<CombatMode, String, Float>>> {
        val rows = mutableListOf<MutableList<Triple<CombatMode, String, Float>>>()
        var current = mutableListOf<Triple<CombatMode, String, Float>>()
        var curW = 0f
        for (mode in CombatMode.entries) {
            val label = modeDisplayName(mode)
            val bw = ModernUiRenderer.measureWidth(font, label, editingTheme) + 14f
            if (current.isNotEmpty() && curW + bw > maxWidth) {
                rows.add(current)
                current = mutableListOf()
                curW = 0f
            }
            current.add(Triple(mode, label, bw))
            curW += bw + 6f
        }
        if (current.isNotEmpty()) rows.add(current)
        return rows
    }

    private fun computeTagRows(tags: List<String>, maxWidth: Float): List<List<Triple<String, String, Float>>> {
        val rows = mutableListOf<MutableList<Triple<String, String, Float>>>()
        var current = mutableListOf<Triple<String, String, Float>>()
        var curW = 0f
        for (tag in tags) {
            val label = if (tag == "all") ClientI18n.tr("ui.trainingdummy.ranking.tag.all") else tag
            val bw = font.width(label) + 14f
            if (current.isNotEmpty() && curW + bw > maxWidth) {
                rows.add(current)
                current = mutableListOf()
                curW = 0f
            }
            current.add(Triple(tag, label, bw))
            curW += bw + 4f
        }
        if (current.isNotEmpty()) rows.add(current)
        return rows
    }

    private fun modeDisplayName(mode: CombatMode): String = ClientI18n.tr(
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

    private fun modeDescription(mode: CombatMode): String = ClientI18n.tr(
        when (mode) {
            CombatMode.SIMPLE -> "ui.trainingdummy.mode.simple.desc"
            CombatMode.ADVANCED -> "ui.trainingdummy.mode.advanced.desc"
            CombatMode.COMPARISON -> "ui.trainingdummy.mode.comparison.desc"
            CombatMode.DPS -> "ui.trainingdummy.mode.dps.desc"
            CombatMode.TANK -> "ui.trainingdummy.mode.tank.desc"
            CombatMode.PROJECTILE -> "ui.trainingdummy.mode.projectile.desc"
            CombatMode.ACCUMULATOR -> "ui.trainingdummy.mode.accumulator.desc"
        }
    )

    private fun metricDisplayName(metric: SidePanelMetric): String = ClientI18n.tr(
        when (metric) {
            SidePanelMetric.FINAL_DAMAGE -> "ui.trainingdummy.metric.final_damage"
            SidePanelMetric.RAW_AND_BONUS -> "ui.trainingdummy.metric.raw_bonus"
            SidePanelMetric.MITIGATION -> "ui.trainingdummy.metric.mitigation"
            SidePanelMetric.DPS_SUMMARY -> "ui.trainingdummy.metric.dps_summary"
            SidePanelMetric.COMPARISON_LEADER -> "ui.trainingdummy.metric.comp_leader"
            SidePanelMetric.PROJECTILE_METRICS -> "ui.trainingdummy.metric.projectile"
            SidePanelMetric.BREAKDOWN_STEPS -> "ui.trainingdummy.metric.breakdown"
            SidePanelMetric.MIMICRY_BADGE -> "ui.trainingdummy.metric.mimicry_badge"
        }
    )

    private fun sendEquipAction(
        actionType: DummyEquipActionType,
        equipmentSlot: EquipmentSlot? = null,
        playerInvSlot: Int = -1,
        curioSlotType: String = "",
        curioSlotIndex: Int = 0,
        includeCurios: Boolean = false,
        isCosmetic: Boolean = false
    ) {
        PacketDistributor.sendToServer(
            DummyEquipmentActionPayload(
                dummyEntityId = initialPayload.dummyEntityId,
                actionType = actionType,
                equipmentSlotOrdinal = equipmentSlot?.ordinal ?: -1,
                playerInvSlot = playerInvSlot,
                curioSlotType = curioSlotType,
                curioSlotIndex = curioSlotIndex,
                includeCurios = includeCurios,
                isCosmetic = isCosmetic
            )
        )
    }

    private fun sendUpdate(resetStats: Boolean, clearEquipment: Boolean) {
        ClientCombatCache.updateLocalConfigPreview(initialPayload.dummyEntityId, editingConfig)
        PacketDistributor.sendToServer(
            UpdateDummyConfigPayload(
                dummyEntityId = initialPayload.dummyEntityId,
                config = editingConfig,
                resetStats = resetStats,
                clearEquipment = clearEquipment
            )
        )
    }

    private fun openRankingsScreen() {
        dismissAllDropdowns()
        val filter = RankingFilter(category = RankingCategory.SINGLE_HIT)
        PacketDistributor.sendToServer(RequestRankingsPayload(filter))
        Minecraft.getInstance().setScreen(RankingScreen(this, filter))
    }
}
