package org.ian.trainingdummy.client.ui.components

import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.RenderType
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.Mth
import org.ian.trainingdummy.client.render.ModernUiRenderer
import org.ian.trainingdummy.client.render.VectorIcon
import org.ian.trainingdummy.core.model.DamageCategory
import org.ian.trainingdummy.core.model.NumberFormatter
import org.ian.trainingdummy.core.ui.AccordionState
import org.ian.trainingdummy.core.ui.AnimatedFloat
import org.ian.trainingdummy.core.ui.SmoothScrollState
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.joml.Matrix4f
import kotlin.math.min

object TelemetryFormatter {
    fun fmt(value: Double, decimals: Int = 1): String =
        NumberFormatter.formatCompact(value, decimals)

    fun fmtCompact(value: Double, decimals: Int = 1): String =
        NumberFormatter.formatCompact(value, decimals)

    fun fmtExact(value: Double, decimals: Int = 1): String =
        NumberFormatter.formatExact(value, decimals)

    fun fmtSigned(value: Double, decimals: Int = 1): String =
        NumberFormatter.formatSigned(value, decimals)

    fun categoryColor(category: DamageCategory, theme: UiThemeProfile): Int = when (category) {
        DamageCategory.PHYSICAL -> theme.textPrimary
        DamageCategory.MAGICAL -> theme.accentSecondary
        DamageCategory.ELEMENTAL -> theme.semanticWarning
        DamageCategory.PROJECTILE -> theme.accentPrimary
        DamageCategory.TRUE_DAMAGE -> theme.semanticError
        DamageCategory.OTHER -> theme.textSecondary
    }
}

/**
 * Records clickable regions during render pass (including scissor clip bounds) so
 * scrolled controls never desync between visual layout and mouse hit-testing.
 */
class ClickRegionRegistry {
    data class Region(
        val x: Float,
        val y: Float,
        val w: Float,
        val h: Float,
        val clipX: Float,
        val clipY: Float,
        val clipW: Float,
        val clipH: Float,
        val button: Int = 0,
        val action: () -> Unit
    ) {
        fun contains(mx: Double, my: Double): Boolean {
            if (mx < clipX || mx > clipX + clipW || my < clipY || my > clipY + clipH) return false
            return mx >= x && mx <= x + w && my >= y && my <= y + h
        }
    }

    private val regions = mutableListOf<Region>()

    fun clear() {
        regions.clear()
    }

    fun register(
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        clipX: Float = 0f,
        clipY: Float = 0f,
        clipW: Float = 10000f,
        clipH: Float = 10000f,
        button: Int = 0,
        action: () -> Unit
    ) {
        regions.add(Region(x, y, w, h, clipX, clipY, clipW, clipH, button, action))
    }

    fun handleClick(mx: Double, my: Double, button: Int): Boolean {
        for (i in regions.indices.reversed()) {
            val r = regions[i]
            if (r.button == button && r.contains(mx, my)) {
                r.action()
                return true
            }
        }
        return false
    }
}

class GlassButton(
    var x: Float,
    var y: Float,
    var width: Float,
    var height: Float,
    var label: String,
    var accent: Int? = null,
    var enabled: Boolean = true,
    var selected: Boolean = false,
    var icon: String? = null,
    var vectorIcon: VectorIcon? = null,
    var motionKey: String? = null,
    val onClick: () -> Unit
) {
    fun isHovered(mouseX: Double, mouseY: Double): Boolean =
        enabled && mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height

    fun render(
        guiGraphics: GuiGraphics,
        font: Font,
        mouseX: Double,
        mouseY: Double,
        deltaSeconds: Float,
        theme: UiThemeProfile
    ) {
        val dt = deltaSeconds.coerceIn(0.001f, 0.05f)
        val hovered = isHovered(mouseX, mouseY)
        val key = motionKey ?: "btn:${kotlin.math.round(x).toInt()}:${kotlin.math.round(y).toInt()}:$label"
        val targetScale = if (hovered && theme.enableHoverScale) 1.06f else 1.0f
        val targetBlend = if (hovered) 1.0f else 0.0f
        val scale = ModernUiRenderer.motion.step("$key:scale", targetScale, dt, speed = 16f, initial = 1.0f)
        val blend = ModernUiRenderer.motion.step("$key:blend", targetBlend, dt, speed = 16f, initial = 0.0f)

        val cx = x + width * 0.5f
        val cy = y + height * 0.5f

        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(cx, cy, 0f)
        guiGraphics.pose().scale(scale, scale, 1f)
        guiGraphics.pose().translate(-cx, -cy, 0f)

        val baseBg = theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BG)
        val hoverBg = theme.effectiveColor(theme.cardHoverBackground)
        val accentCol = accent ?: theme.accentPrimary
        val bg = when {
            !enabled -> UiThemeProfile.withOpacity(baseBg, 0.5f)
            selected -> UiThemeProfile.withOpacity(accentCol, 0.24f)
            else -> UiThemeProfile.lerpColor(baseBg, hoverBg, blend)
        }
        val restBorder = theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BORDER)
        val border = when {
            !enabled -> theme.effectiveColor(theme.subtleBorder)
            selected -> accentCol
            else -> UiThemeProfile.lerpColor(restBorder, accentCol, blend)
        }

        ModernUiRenderer.drawRoundedRect(guiGraphics, x, y, width, height, UiThemeProfile.RADIUS_BUTTON_PX, bg, border, 1f)

        val textColor = when {
            !enabled -> theme.textMuted
            selected -> accentCol
            else -> theme.textPrimary
        }

        val vIcon = vectorIcon
        if (vIcon != null) {
            val iconSize = (height - 8f).coerceIn(8f, 11f)
            val gap = if (label.isNotEmpty()) 4f else 0f
            val maxTextW = (width - iconSize - gap - 10f).coerceAtLeast(8f)
            val safeLabel = ModernUiRenderer.truncateText(font, label, maxTextW, theme)
            val tw = ModernUiRenderer.measureWidth(font, safeLabel, theme)
            val totalW = iconSize + gap + tw
            val startX = x + (width - totalW) * 0.5f
            ModernUiRenderer.drawVectorIcon(
                guiGraphics,
                vIcon,
                startX,
                y + (height - iconSize) * 0.5f,
                iconSize,
                textColor,
                1.2f
            )
            if (safeLabel.isNotEmpty()) {
                ModernUiRenderer.drawText(
                    guiGraphics,
                    font,
                    safeLabel,
                    startX + iconSize + gap,
                    y + (height - font.lineHeight) * 0.5f,
                    textColor,
                    theme
                )
            }
        } else {
            val fullLabel = if (icon != null) "$icon $label" else label
            val safeLabel = ModernUiRenderer.truncateText(font, fullLabel, (width - 10f).coerceAtLeast(10f), theme)
            val tw = ModernUiRenderer.measureWidth(font, safeLabel, theme)
            ModernUiRenderer.drawText(
                guiGraphics,
                font,
                safeLabel,
                x + (width - tw) * 0.5f,
                y + (height - font.lineHeight) * 0.5f,
                textColor,
                theme
            )
        }
        guiGraphics.pose().popPose()
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == 0 && isHovered(mouseX, mouseY)) {
            onClick()
            return true
        }
        return false
    }
}

class GlassSlider(
    var x: Float,
    var y: Float,
    var width: Float,
    var height: Float,
    var label: String,
    val minVal: Double,
    val maxVal: Double,
    initialVal: Double,
    val decimals: Int = 0,
    val suffix: String = "",
    val onChange: (Double) -> Unit
) {
    var value: Double = initialVal.coerceIn(minVal, maxVal)
    var dragging: Boolean = false
    var minClipY: Float = 0f
    var maxClipY: Float = 10000f

    fun render(
        guiGraphics: GuiGraphics,
        font: Font,
        mouseX: Double,
        mouseY: Double,
        theme: UiThemeProfile,
        deltaSeconds: Float = ModernUiRenderer.currentDeltaSeconds
    ) {
        val insideClip = mouseY >= minClipY && mouseY <= maxClipY
        val hovered = insideClip && mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height
        val hoverT = ModernUiRenderer.animateHover("slider:$label", hovered || dragging, speed = 16f, deltaSeconds = deltaSeconds)
        val bg = UiThemeProfile.lerpColor(
            theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BG),
            theme.effectiveColor(theme.cardHoverBackground),
            hoverT
        )
        val border = UiThemeProfile.lerpColor(theme.effectiveColor(theme.subtleBorder), theme.accentPrimary, hoverT)

        ModernUiRenderer.drawRoundedRect(guiGraphics, x, y, width, height, UiThemeProfile.RADIUS_BUTTON_PX, bg, border, 1f)

        val valueText = "${TelemetryFormatter.fmt(value, decimals)}$suffix"
        val vw = ModernUiRenderer.measureWidth(font, valueText, theme)
        val safeLabel = ModernUiRenderer.truncateText(font, label, (width - vw - 22f).coerceAtLeast(24f), theme)
        ModernUiRenderer.drawText(guiGraphics, font, safeLabel, x + 8f, y + 4f, theme.textSecondary, theme)
        ModernUiRenderer.drawText(guiGraphics, font, valueText, x + width - vw - 8f, y + 4f, theme.accentPrimary, theme)

        val trackX = x + 8f
        val trackW = (width - 16f).coerceAtLeast(10f)
        val trackY = y + height - 7f
        val ratio = ((value - minVal) / (maxVal - minVal).coerceAtLeast(0.0001)).toFloat().coerceIn(0f, 1f)
        ModernUiRenderer.drawRoundedRect(guiGraphics, trackX, trackY, trackW, 3f, 1.5f, theme.effectiveColor(theme.subtleBorder))
        ModernUiRenderer.drawRoundedRect(guiGraphics, trackX, trackY, trackW * ratio, 3f, 1.5f, theme.accentPrimary)
        val knobX = trackX + trackW * ratio - 4f
        ModernUiRenderer.drawRoundedRect(guiGraphics, knobX, trackY - 2.5f, 8f, 8f, 4f, theme.textPrimary, theme.accentPrimary, 1f)
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (button == 0 && mouseY >= minClipY && mouseY <= maxClipY && mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height) {
            dragging = true
            updateFromMouse(mouseX)
            return true
        }
        return false
    }

    fun mouseDragged(mouseX: Double): Boolean {
        if (!dragging) return false
        updateFromMouse(mouseX)
        return true
    }

    fun mouseReleased(): Boolean {
        val was = dragging
        dragging = false
        return was
    }

    private fun updateFromMouse(mouseX: Double) {
        val trackX = x + 8.0
        val trackW = (width - 16.0).coerceAtLeast(1.0)
        val t = ((mouseX - trackX) / trackW).coerceIn(0.0, 1.0)
        value = minVal + (maxVal - minVal) * t
        onChange(value)
    }
}

class PopoverAction(
    val label: String,
    val icon: String = "•",
    val accentColor: Int? = null,
    val hasSubmenu: Boolean = false,
    val vectorIcon: VectorIcon? = null,
    val action: () -> Unit
)

/**
 * Floating Right-Click Context Popover following Dark Glass styling with opaque backdrop,
 * Z-offset 400f, drop shadow, subtle 0x22FFFFFF dividers, left-aligned vector icons, and hover highlights.
 */
class ContextPopover(
    var x: Float,
    var y: Float,
    val actions: List<PopoverAction>
) {
    val width: Float = 172f
    val rowHeight: Float = 21f
    val height: Float = actions.size * rowHeight + 8f

    fun contains(mx: Double, my: Double): Boolean =
        mx >= x && mx <= x + width && my >= y && my <= y + height

    fun render(guiGraphics: GuiGraphics, font: Font, mouseX: Double, mouseY: Double, theme: UiThemeProfile) {
        guiGraphics.flush()
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(0f, 0f, 400f)
        try {
            if (theme.enableDropShadows) {
                ModernUiRenderer.drawDropShadow(guiGraphics, x, y, width, height, UiThemeProfile.RADIUS_CARD_PX, 7f, theme.shadowColor)
            }
            val opaquePanelBg = UiThemeProfile.withAlpha(theme.panelBackground, 248)
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                x,
                y,
                width,
                height,
                UiThemeProfile.RADIUS_CARD_PX,
                opaquePanelBg,
                theme.accentPrimary,
                1f
            )

            actions.forEachIndexed { idx, act ->
                val ry = y + 4f + idx * rowHeight
                val hovered = mouseX >= x + 4f && mouseX <= x + width - 4f && mouseY >= ry && mouseY < ry + rowHeight
                val hoverT = ModernUiRenderer.animateHover("popover:$idx:${act.label}", hovered, speed = 18f)
                if (hoverT > 0.01f) {
                    ModernUiRenderer.drawRoundedRect(
                        guiGraphics,
                        x + 4f,
                        ry,
                        width - 8f,
                        rowHeight - 2f,
                        UiThemeProfile.RADIUS_BADGE_PX,
                        UiThemeProfile.withOpacity(UiThemeProfile.withAlpha(theme.cardHoverBackground, 248), hoverT)
                    )
                }
                val iconCol = act.accentColor ?: UiThemeProfile.lerpColor(theme.textMuted, theme.accentPrimary, hoverT)
                val textCol = act.accentColor ?: UiThemeProfile.lerpColor(theme.textSecondary, theme.textPrimary, hoverT)
                if (act.vectorIcon != null) {
                    ModernUiRenderer.drawVectorIcon(guiGraphics, act.vectorIcon, x + 8f, ry + 5f, 9f, iconCol, 1.15f)
                } else {
                    ModernUiRenderer.drawText(guiGraphics, font, act.icon, x + 9f, ry + 5f, iconCol, theme)
                }
                val safeText = ModernUiRenderer.truncateText(font, act.label, width - 38f, theme)
                ModernUiRenderer.drawText(guiGraphics, font, safeText, x + 22f, ry + 5f, textCol, theme)
                if (act.hasSubmenu) {
                    ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.CHEVRON_RIGHT, x + width - 15f, ry + 6f, 8f, theme.textMuted, 1.1f)
                }
                if (idx < actions.lastIndex) {
                    ModernUiRenderer.drawDivider(guiGraphics, x + 6f, ry + rowHeight - 1f, width - 12f, theme)
                }
            }
            guiGraphics.flush()
        } finally {
            guiGraphics.pose().popPose()
        }
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (mouseX < x || mouseX > x + width || mouseY < y || mouseY > y + height) {
            return false
        }
        if (button == 0) {
            val idx = ((mouseY - (y + 4f)) / rowHeight).toInt()
            if (idx in actions.indices) {
                actions[idx].action()
                return true
            }
        }
        return true
    }
}

/**
 * Expandable Accordion header helper for breakdown/config sections.
 */
class AccordionHeader(
    val title: String,
    initiallyExpanded: Boolean = true
) {
    val state = AccordionState(initiallyExpanded)

    fun renderHeader(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        hovered: Boolean,
        theme: UiThemeProfile
    ): Float {
        val h = 20f
        val hoverT = ModernUiRenderer.animateHover("accordion:$title", hovered, speed = 16f)
        val bg = UiThemeProfile.lerpColor(
            theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BG),
            theme.effectiveColor(theme.cardHoverBackground),
            hoverT
        )
        val border = UiThemeProfile.lerpColor(theme.effectiveColor(theme.subtleBorder), theme.accentPrimary, hoverT)
        ModernUiRenderer.drawRoundedRect(guiGraphics, x, y, width, h, UiThemeProfile.RADIUS_BUTTON_PX, bg, border, 1f)
        val chevron = if (state.expanded) VectorIcon.CHEVRON_DOWN else VectorIcon.CHEVRON_RIGHT
        ModernUiRenderer.drawVectorIcon(guiGraphics, chevron, x + 6f, y + 6f, 8f, theme.textSecondary, 1.2f)
        val safeTitle = ModernUiRenderer.truncateText(font, title, (width - 24f).coerceAtLeast(16f), theme)
        ModernUiRenderer.drawText(guiGraphics, font, safeTitle, x + 17f, y + 6f, theme.textPrimary, theme)
        return h
    }

    fun step(deltaSeconds: Float): Float = Mth.clamp(state.step(deltaSeconds), 0f, 1f)
}

data class DropdownOption<T>(
    val value: T,
    val label: String,
    val swatchColor: Int? = null,
    val previewStyle: Style? = null
)

/**
 * Clean Dark Glass Dropdown with floating opaque Z-elevated popup menu, mouse-wheel scroll for long lists,
 * and live hover preview (`onHoverPreview`) that previews while hovering and reverts on dismiss.
 */
class GlassDropdown<T>(
    val id: String,
    var label: String,
    var options: List<DropdownOption<T>>,
    var selectedValue: T,
    val accentOverride: Int? = null,
    val onHoverPreview: (T?) -> Unit = {},
    val onSelect: (T) -> Unit
) {
    var x: Float = 0f
    var y: Float = 0f
    var width: Float = 160f
    var height: Float = 20f
    var minClipY: Float = 0f
    var maxClipY: Float = 10000f
    var isOpen: Boolean = false
        private set

    private val popupScroll = SmoothScrollState()
    private var popupX: Float = 0f
    private var popupY: Float = 0f
    private var popupW: Float = 160f
    private var openedPopupW: Float? = null
    private var popupH: Float = 80f
    private val rowH: Float = 19f
    private var lastHoveredOption: T? = null

    fun isMouseOverPopup(mx: Double, my: Double): Boolean =
        isOpen && mx >= popupX && mx <= popupX + popupW && my >= popupY && my <= popupY + popupH

    fun renderTrigger(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        mouseX: Double,
        mouseY: Double,
        clipMinY: Float,
        clipMaxY: Float,
        theme: UiThemeProfile
    ) {
        this.x = x
        this.y = y
        this.width = width
        this.minClipY = clipMinY
        this.maxClipY = clipMaxY

        val insideClip = mouseY >= clipMinY && mouseY <= clipMaxY
        val hovered = insideClip && mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height
        val hoverT = ModernUiRenderer.animateHover("dd_trig:$id", hovered || isOpen, speed = 16f)
        val accent = accentOverride ?: theme.accentPrimary
        val bg = UiThemeProfile.lerpColor(
            theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BG),
            theme.effectiveColor(theme.cardHoverBackground),
            hoverT
        )
        val border = UiThemeProfile.lerpColor(
            theme.effectiveColor(UiThemeProfile.DEFAULT_PILL_BORDER),
            accent,
            hoverT
        )

        ModernUiRenderer.drawRoundedRect(guiGraphics, x, y, width, height, UiThemeProfile.RADIUS_BUTTON_PX, bg, border, 1f)

        val currentOpt = options.firstOrNull { it.value == selectedValue }
        val valueStr = currentOpt?.label ?: selectedValue.toString()
        val labelStr = if (label.isNotBlank()) "$label:" else ""
        val rightEnd = x + width - 15f

        var tx = x + 6f
        if (labelStr.isNotEmpty()) {
            val safeLbl = ModernUiRenderer.truncateText(font, labelStr, (width * 0.42f).coerceAtLeast(24f), theme)
            ModernUiRenderer.drawText(guiGraphics, font, safeLbl, tx, y + (height - font.lineHeight) * 0.5f + 0.5f, theme.textSecondary, theme)
            tx += ModernUiRenderer.measureWidth(font, safeLbl, theme) + 4f
        }

        val swatchSpace = if (currentOpt?.swatchColor != null) 11f else 0f
        val availValW = (rightEnd - tx - swatchSpace - 2f).coerceAtLeast(22f)
        val valText = ModernUiRenderer.truncateText(font, valueStr, availValW, theme)
        val vw = if (currentOpt?.previewStyle != null) {
            font.width(Component.literal(valText).withStyle(currentOpt.previewStyle))
        } else {
            ModernUiRenderer.measureWidth(font, valText, theme)
        }.toFloat()

        val valX = (rightEnd - vw).coerceAtLeast(tx + swatchSpace)
        if (currentOpt?.swatchColor != null) {
            val swSize = 7.5f
            val swX = (valX - 10.5f).coerceAtLeast(tx)
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                swX,
                y + (height - swSize) * 0.5f,
                swSize,
                swSize,
                2f,
                currentOpt.swatchColor,
                0x66FFFFFF,
                0.8f
            )
        }

        val valY = y + (height - font.lineHeight) * 0.5f + 0.5f
        if (currentOpt?.previewStyle != null) {
            val previewIsTtf = ModernUiRenderer.isCustomTtfFont(currentOpt.previewStyle.font.toString())
            ModernUiRenderer.drawStyledComponent(
                guiGraphics,
                font,
                Component.literal(valText).withStyle(currentOpt.previewStyle),
                valX,
                valY,
                accent,
                theme,
                customTtfOverride = previewIsTtf
            )
        } else {
            ModernUiRenderer.drawText(guiGraphics, font, valText, valX, valY, accent, theme)
        }
        val chevronIcon = if (isOpen) VectorIcon.CHEVRON_UP else VectorIcon.CHEVRON_DOWN
        ModernUiRenderer.drawVectorIcon(
            guiGraphics,
            chevronIcon,
            x + width - 12f,
            y + (height - 8f) * 0.5f,
            8f,
            if (isOpen) accent else theme.textMuted,
            1.2f
        )
    }

    fun renderPopup(
        guiGraphics: GuiGraphics,
        font: Font,
        mouseX: Double,
        mouseY: Double,
        canvasHeight: Float,
        deltaSeconds: Float,
        theme: UiThemeProfile
    ) {
        if (!isOpen || options.isEmpty()) return

        val visibleCount = min(options.size, 7)
        val canvasW = (guiGraphics.guiWidth() / ModernUiRenderer.activeUiScale).coerceAtLeast(320f)
        // Lock popup width while open so live theme/font hover previews never shift bounds under the cursor
        val lockedW = openedPopupW ?: run {
            val maxOptionW = options.maxOf { opt ->
                val tw = if (opt.previewStyle != null) {
                    font.width(Component.literal(opt.label).withStyle(opt.previewStyle))
                } else {
                    ModernUiRenderer.measureWidth(font, opt.label, theme)
                }
                tw + (if (opt.swatchColor != null) 12 else 0)
            }.toFloat()
            maxOf(width, maxOptionW + 34f).coerceAtMost((canvasW - 12f).coerceAtLeast(width)).also {
                openedPopupW = it
            }
        }
        popupW = lockedW
        popupH = visibleCount * rowH + 8f
        popupX = x.coerceIn(6f, (canvasW - popupW - 6f).coerceAtLeast(6f))
        val spaceBelow = canvasHeight - (y + height + 6f)
        popupY = if (spaceBelow >= popupH || y < popupH + 10f) {
            (y + height + 3f).coerceAtMost((canvasHeight - popupH - 4f).coerceAtLeast(4f))
        } else {
            (y - popupH - 3f).coerceAtLeast(4f)
        }

        val accent = accentOverride ?: theme.accentPrimary
        val opaquePanelBg = UiThemeProfile.withAlpha(theme.panelBackground, 248)
        val opaqueHoverBg = UiThemeProfile.withAlpha(theme.cardHoverBackground, 248)

        guiGraphics.flush()
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(0f, 0f, 400f)
        try {
            if (theme.enableDropShadows) {
                ModernUiRenderer.drawDropShadow(guiGraphics, popupX, popupY, popupW, popupH, UiThemeProfile.RADIUS_CARD_PX, 8f, theme.shadowColor)
            }
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                popupX,
                popupY,
                popupW,
                popupH,
                UiThemeProfile.RADIUS_CARD_PX,
                opaquePanelBg,
                0,
                0f
            )

            val contentH = options.size * rowH
            val viewportH = popupH - 10f
            val scrollOffset = popupScroll.step(deltaSeconds)
            var newHovered: T? = null

            ModernUiRenderer.withScissor(
                guiGraphics,
                (popupX + 3f).toInt(),
                (popupY + 5f).toInt(),
                (popupW - 6f).toInt(),
                viewportH.toInt()
            ) {
                val itemW = popupW - if (contentH > viewportH) 15f else 10f
                options.forEachIndexed { idx, opt ->
                    val ry = popupY + 5f + idx * rowH - scrollOffset
                    if (ry + rowH < popupY + 2f || ry > popupY + popupH - 2f) return@forEachIndexed
                    val isSelected = opt.value == selectedValue
                    val hov = mouseX >= popupX + 4f && mouseX <= popupX + popupW - 4f &&
                        mouseY >= popupY + 5f && mouseY <= popupY + popupH - 5f &&
                        mouseY >= ry && mouseY < ry + rowH
                    if (hov) {
                        newHovered = opt.value
                    }

                    val rowHoverT = ModernUiRenderer.animateHover("dd_row:$id:$idx", hov, speed = 18f, deltaSeconds = deltaSeconds)
                    if (rowHoverT > 0.01f || isSelected) {
                        val selectedBg = UiThemeProfile.withAlpha(UiThemeProfile.lerpColor(opaquePanelBg, accent, 0.24f), 248)
                        val baseRowBg = if (isSelected) selectedBg else UiThemeProfile.withAlpha(opaquePanelBg, 0)
                        val rowBg = UiThemeProfile.lerpColor(baseRowBg, opaqueHoverBg, rowHoverT)
                        val rowBdr = if (rowHoverT > 0.01f) UiThemeProfile.withOpacity(accent, 0.8f * rowHoverT) else 0
                        ModernUiRenderer.drawRoundedRect(guiGraphics, popupX + 5f, ry + 0.5f, itemW, rowH - 1.5f, UiThemeProfile.RADIUS_BADGE_PX, rowBg, rowBdr, 0.9f)
                    }

                    var tx = popupX + 10f
                    if (opt.swatchColor != null) {
                        ModernUiRenderer.drawRoundedRect(guiGraphics, tx, ry + (rowH - 8f) * 0.5f, 8f, 8f, 2f, opt.swatchColor, 0x66FFFFFF, 0.8f)
                        tx += 12f
                    }

                    val checkW = if (isSelected) 13f else 0f
                    val safeText = ModernUiRenderer.truncateText(font, opt.label, (popupX + 5f + itemW - tx - checkW - 4f).coerceAtLeast(24f), theme)
                    val txtCol = if (isSelected) {
                        accent
                    } else {
                        UiThemeProfile.lerpColor(theme.textSecondary, theme.textPrimary, rowHoverT)
                    }
                    val ty = ry + (rowH - font.lineHeight) * 0.5f + 0.5f
                    if (opt.previewStyle != null) {
                        val previewIsTtf = ModernUiRenderer.isCustomTtfFont(opt.previewStyle.font.toString())
                        ModernUiRenderer.drawStyledComponent(
                            guiGraphics,
                            font,
                            Component.literal(safeText).withStyle(opt.previewStyle),
                            tx,
                            ty,
                            txtCol,
                            theme,
                            customTtfOverride = previewIsTtf
                        )
                    } else {
                        ModernUiRenderer.drawText(guiGraphics, font, safeText, tx, ty, txtCol, theme)
                    }

                    if (isSelected) {
                        ModernUiRenderer.drawVectorIcon(guiGraphics, VectorIcon.CHECK, popupX + itemW - 9f, ry + (rowH - 8f) * 0.5f, 8f, accent, 1.25f)
                    }
                }
            }
            guiGraphics.flush()

            if (newHovered != lastHoveredOption) {
                lastHoveredOption = newHovered
                onHoverPreview(newHovered)
            }

            popupScroll.updateBounds(contentH, viewportH)
            ModernUiRenderer.drawScrollbar(guiGraphics, popupX + popupW - 5f, popupY + 5f, viewportH, contentH, viewportH, scrollOffset, theme)
            // Draw outer rounded border strictly after scissored items so corners remain intact & crisp
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                popupX,
                popupY,
                popupW,
                popupH,
                UiThemeProfile.RADIUS_CARD_PX,
                0,
                accent,
                1.1f
            )
            guiGraphics.flush()
        } finally {
            guiGraphics.pose().popPose()
        }
    }

    fun mouseClicked(mx: Double, my: Double, button: Int): Boolean {
        if (isOpen) {
            if (mx >= popupX && mx <= popupX + popupW && my >= popupY && my <= popupY + popupH) {
                if (button == 0) {
                    val scrollOffset = popupScroll.currentOffset
                    val idx = ((my - (popupY + 5f) + scrollOffset) / rowH).toInt()
                    if (idx in options.indices) {
                        val chosen = options[idx].value
                        selectedValue = chosen
                        lastHoveredOption = null
                        isOpen = false
                        openedPopupW = null
                        onSelect(chosen)
                        return true
                    }
                }
                return true
            }
            val clickedTrigger = mx >= x && mx <= x + width && my >= y && my <= y + height && my >= minClipY && my <= maxClipY
            dismiss()
            return clickedTrigger
        }

        if (button == 0 && my >= minClipY && my <= maxClipY && mx >= x && mx <= x + width && my >= y && my <= y + height) {
            isOpen = true
            openedPopupW = null
            popupScroll.scrollTo(0f)
            lastHoveredOption = null
            return true
        }
        return false
    }

    fun mouseScrolled(mx: Double, my: Double, scrollY: Double): Boolean {
        if (!isOpen) return false
        if (mx >= popupX && mx <= popupX + popupW && my >= popupY && my <= popupY + popupH) {
            popupScroll.scrollBy((-scrollY * rowH * 1.4).toFloat())
            return true
        }
        return false
    }

    fun dismiss() {
        val hadHover = lastHoveredOption != null
        isOpen = false
        openedPopupW = null
        lastHoveredOption = null
        if (hadHover) {
            onHoverPreview(null)
        }
    }
}

/**
 * Interactive Visual Color Picker with Target Tabs, 2D Saturation/Value square, Hue Rainbow bar,
 * Hex #RRGGBB editor, and quick preset swatches.
 */
class GlassColorPicker(
    val targets: List<ColorTarget>,
    val onPreviewChange: () -> Unit,
    val onCommitChange: () -> Unit
) {
    data class ColorTarget(
        val id: String,
        val label: String,
        val getter: () -> Int,
        val setter: (Int) -> Unit,
        val tooltip: List<Component> = emptyList()
    )

    var selectedTargetIndex: Int = 0
        private set

    var pendingTooltipLines: List<Component>? = null
        private set

    private var hue: Float = 0.55f
    private var sat: Float = 0.78f
    private var value: Float = 0.97f
    private var lastSyncedArgb: Int = Int.MIN_VALUE

    private var hexText: String = "#38BDF8"
    var hexFocused: Boolean = false

    private var draggingSv: Boolean = false
    private var draggingHue: Boolean = false

    private var rootX = 0f
    private var rootY = 0f
    private var rootW = 0f
    private var minClipY = 0f
    private var maxClipY = 10000f

    private var svX = 0f
    private var svY = 0f
    private var svW = 0f
    private var svH = 74f

    private var hueX = 0f
    private var hueY = 0f
    private var hueW = 14f
    private var hueH = 74f

    private var hexBoxX = 0f
    private var hexBoxY = 0f
    private var hexBoxW = 74f
    private var hexBoxH = 18f

    private val tabBounds = mutableListOf<Triple<Float, Float, Pair<Float, Float>>>() // x, y, (w, h)
    private val swatchBounds = mutableListOf<Triple<Float, Float, Int>>() // x, y, argb

    private val quickSwatches = listOf(
        0xFF38BDF8.toInt(),
        0xFFA855F7.toInt(),
        0xFF22C55E.toInt(),
        0xFFF59E0B.toInt(),
        0xFFEF4444.toInt(),
        0xFFF472B6.toInt(),
        0xFFFFFFFF.toInt(),
        0xFF0F172A.toInt()
    )

    fun activeTarget(): ColorTarget = targets.getOrElse(selectedTargetIndex) { targets.first() }

    fun syncFromTarget(force: Boolean = false) {
        val current = activeTarget().getter()
        if (!force && current == lastSyncedArgb) return
        lastSyncedArgb = current
        val (h, s, v) = UiThemeProfile.argbToHsv(current)
        if (s > 0.02f) hue = h
        sat = s
        value = v
        hexText = UiThemeProfile.toHexRgb(current)
    }

    fun computeHeight(width: Float, font: Font): Float {
        var rows = 1
        var rx = 0f
        for (t in targets) {
            val bw = font.width(t.label) + 14f
            if (rx > 0f && rx + bw > width) {
                rows++
                rx = 0f
            }
            rx += bw + 4f
        }
        return rows * 20f + 4f + svH + 6f + 20f
    }

    fun render(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        mouseX: Double,
        mouseY: Double,
        clipMinY: Float,
        clipMaxY: Float,
        theme: UiThemeProfile
    ): Float {
        syncFromTarget()
        pendingTooltipLines = null
        rootX = x
        rootY = y
        rootW = width
        minClipY = clipMinY
        maxClipY = clipMaxY

        var cy = y
        tabBounds.clear()
        var tx = x
        for ((idx, t) in targets.withIndex()) {
            val bw = ModernUiRenderer.measureWidth(font, t.label, theme) + 14f
            if (tx > x && tx + bw > x + width) {
                tx = x
                cy += 20f
            }
            val active = idx == selectedTargetIndex
            val hov = mouseY >= clipMinY && mouseY <= clipMaxY && mouseX >= tx && mouseX <= tx + bw && mouseY >= cy && mouseY <= cy + 16f
            if (hov && t.tooltip.isNotEmpty()) {
                pendingTooltipLines = t.tooltip
            }
            ModernUiRenderer.drawBadge(guiGraphics, font, tx, cy, t.label, t.getter(), active, hov, theme, fixedWidth = bw)
            tabBounds.add(Triple(tx, cy, bw to 16f))
            tx += bw + 4f
        }
        cy += 22f

        // 2D Saturation/Value square + Hue Bar
        hueW = 14f
        svW = (width - hueW - 6f).coerceAtLeast(60f)
        svX = x
        svY = cy
        hueX = svX + svW + 6f
        hueY = cy
        hueH = svH

        ModernUiRenderer.drawRoundedRect(guiGraphics, svX - 1f, svY - 1f, svW + 2f, svH + 2f, 3f, 0xFF000000.toInt(), theme.effectiveColor(theme.subtleBorder), 1f)
        renderSvSquare(guiGraphics, svX, svY, svW, svH, hue)

        // SV selector reticle
        val selX = svX + sat * svW
        val selY = svY + (1f - value) * svH
        ModernUiRenderer.drawRoundedRect(guiGraphics, selX - 3.5f, selY - 3.5f, 7f, 7f, 3.5f, 0, 0xFF000000.toInt(), 1.5f)
        ModernUiRenderer.drawRoundedRect(guiGraphics, selX - 2.5f, selY - 2.5f, 5f, 5f, 2.5f, activeTarget().getter(), 0xFFFFFFFF.toInt(), 1f)

        // Hue rainbow vertical bar
        ModernUiRenderer.drawRoundedRect(guiGraphics, hueX - 1f, hueY - 1f, hueW + 2f, hueH + 2f, 3f, 0xFF000000.toInt(), theme.effectiveColor(theme.subtleBorder), 1f)
        renderHueBar(guiGraphics, hueX, hueY, hueW, hueH)
        val hueMarkerY = (hueY + hue * hueH).coerceIn(hueY + 1f, hueY + hueH - 1f)
        ModernUiRenderer.drawRoundedRect(guiGraphics, hueX - 1.5f, hueMarkerY - 1.5f, hueW + 3f, 3f, 1f, 0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0.8f)

        cy += svH + 6f

        // Bottom strip: Active color preview swatch + Hex input + Quick preset swatches
        val currentCol = activeTarget().getter()
        ModernUiRenderer.drawRoundedRect(guiGraphics, x, cy, 18f, 18f, 3f, currentCol, 0x88FFFFFF.toInt(), 1f)

        hexBoxX = x + 22f
        hexBoxY = cy
        hexBoxW = 68f
        hexBoxH = 18f
        val hexBorder = if (hexFocused) theme.accentPrimary else theme.effectiveColor(theme.subtleBorder)
        ModernUiRenderer.drawRoundedRect(guiGraphics, hexBoxX, hexBoxY, hexBoxW, hexBoxH, 4f, theme.effectiveColor(theme.panelBackground), hexBorder, 1f)
        ModernUiRenderer.drawText(guiGraphics, font, hexText, hexBoxX + 6f, hexBoxY + 5f, theme.textPrimary, theme)

        swatchBounds.clear()
        var swX = hexBoxX + hexBoxW + 6f
        val swSize = 14f
        for (swatch in quickSwatches) {
            if (swX + swSize > x + width + 1f) break
            val isMatch = (swatch and 0x00FFFFFF) == (currentCol and 0x00FFFFFF)
            val swY = cy + 2f
            val hov = mouseY >= clipMinY && mouseY <= clipMaxY && mouseX >= swX && mouseX <= swX + swSize && mouseY >= swY && mouseY <= swY + swSize
            ModernUiRenderer.drawRoundedRect(
                guiGraphics,
                swX,
                swY,
                swSize,
                swSize,
                3f,
                swatch,
                if (isMatch || hov) 0xFFFFFFFF.toInt() else 0x55FFFFFF,
                if (isMatch) 1.5f else 0.9f
            )
            swatchBounds.add(Triple(swX, swY, swatch))
            swX += swSize + 3f
        }

        return (cy + 20f) - y
    }

    private fun renderSvSquare(guiGraphics: GuiGraphics, x: Float, y: Float, w: Float, h: Float, hueVal: Float) {
        val consumer = guiGraphics.bufferSource().getBuffer(RenderType.gui())
        val mat = guiGraphics.pose().last().pose()
        val cols = 16
        val rows = 12
        val stepW = w / cols.toFloat()
        val stepH = h / rows.toFloat()
        for (row in 0 until rows) {
            val vTop = 1f - row.toFloat() / rows.toFloat()
            val vBot = 1f - (row + 1).toFloat() / rows.toFloat()
            val y1 = y + row * stepH
            val y2 = y + (row + 1) * stepH
            for (col in 0 until cols) {
                val s1 = col.toFloat() / cols.toFloat()
                val s2 = (col + 1).toFloat() / cols.toFloat()
                val x1 = x + col * stepW
                val x2 = x + (col + 1) * stepW
                val cTL = UiThemeProfile.hsvToArgb(hueVal, s1, vTop, 255)
                val cTR = UiThemeProfile.hsvToArgb(hueVal, s2, vTop, 255)
                val cBL = UiThemeProfile.hsvToArgb(hueVal, s1, vBot, 255)
                val cBR = UiThemeProfile.hsvToArgb(hueVal, s2, vBot, 255)
                emitColorQuad(consumer, mat, x1, y1, x2, y2, cTL, cBL, cBR, cTR)
            }
        }
        guiGraphics.flush()
    }

    private fun renderHueBar(guiGraphics: GuiGraphics, x: Float, y: Float, w: Float, h: Float) {
        val consumer = guiGraphics.bufferSource().getBuffer(RenderType.gui())
        val mat = guiGraphics.pose().last().pose()
        val stops = 6
        val segH = h / stops.toFloat()
        for (i in 0 until stops) {
            val h1 = i.toFloat() / stops.toFloat()
            val h2 = (i + 1).toFloat() / stops.toFloat()
            val cTop = UiThemeProfile.hsvToArgb(h1, 1f, 1f, 255)
            val cBot = UiThemeProfile.hsvToArgb(h2, 1f, 1f, 255)
            emitColorQuad(consumer, mat, x, y + i * segH, x + w, y + (i + 1) * segH, cTop, cBot, cBot, cTop)
        }
        guiGraphics.flush()
    }

    private fun emitColorQuad(
        consumer: VertexConsumer,
        mat: Matrix4f,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        cTL: Int,
        cBL: Int,
        cBR: Int,
        cTR: Int
    ) {
        addColorVertex(consumer, mat, x1, y1, cTL)
        addColorVertex(consumer, mat, x1, y2, cBL)
        addColorVertex(consumer, mat, x2, y2, cBR)
        addColorVertex(consumer, mat, x2, y1, cTR)
    }

    private fun addColorVertex(consumer: VertexConsumer, mat: Matrix4f, x: Float, y: Float, argb: Int) {
        consumer.addVertex(mat, x, y, 0f)
            .setColor((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)
    }

    fun mouseClicked(mx: Double, my: Double, button: Int): Boolean {
        if (button != 0) {
            hexFocused = false
            return false
        }
        val insideClip = my >= minClipY && my <= maxClipY
        if (!insideClip) {
            hexFocused = false
            return false
        }

        for ((idx, b) in tabBounds.withIndex()) {
            val (tx, ty, size) = b
            if (mx >= tx && mx <= tx + size.first && my >= ty && my <= ty + size.second) {
                selectedTargetIndex = idx
                hexFocused = false
                syncFromTarget(force = true)
                return true
            }
        }

        if (mx >= svX && mx <= svX + svW && my >= svY && my <= svY + svH) {
            hexFocused = false
            draggingSv = true
            updateSvFromMouse(mx, my)
            return true
        }

        if (mx >= hueX && mx <= hueX + hueW && my >= hueY && my <= hueY + hueH) {
            hexFocused = false
            draggingHue = true
            updateHueFromMouse(my)
            return true
        }

        if (mx >= hexBoxX && mx <= hexBoxX + hexBoxW && my >= hexBoxY && my <= hexBoxY + hexBoxH) {
            hexFocused = true
            return true
        }

        for ((sx, sy, col) in swatchBounds) {
            if (mx >= sx && mx <= sx + 14f && my >= sy && my <= sy + 14f) {
                hexFocused = false
                applyPickedArgb(col, commit = true)
                return true
            }
        }

        hexFocused = false
        return false
    }

    fun mouseDragged(mx: Double, my: Double): Boolean {
        if (draggingSv) {
            updateSvFromMouse(mx, my)
            return true
        }
        if (draggingHue) {
            updateHueFromMouse(my)
            return true
        }
        return false
    }

    fun mouseReleased(): Boolean {
        val was = draggingSv || draggingHue
        draggingSv = false
        draggingHue = false
        if (was) {
            onCommitChange()
        }
        return was
    }

    fun charTyped(c: Char): Boolean {
        if (!hexFocused) return false
        val upper = c.uppercaseChar()
        if (upper in '0'..'9' || upper in 'A'..'F' || (upper == '#' && hexText.isEmpty())) {
            val maxLen = if (hexText.startsWith('#')) 7 else 6
            if (hexText.length < maxLen) {
                hexText += upper
                UiThemeProfile.parseHexRgb(hexText)?.let { parsed ->
                    applyPickedArgb(parsed, commit = false)
                }
            }
            return true
        }
        return false
    }

    fun keyPressed(keyCode: Int): Boolean {
        if (!hexFocused) return false
        if (keyCode == 259 && hexText.isNotEmpty()) { // Backspace
            if (hexText != "#") {
                hexText = hexText.dropLast(1)
                UiThemeProfile.parseHexRgb(hexText)?.let { parsed ->
                    applyPickedArgb(parsed, commit = false)
                }
            }
            return true
        }
        if (keyCode == 257 || keyCode == 335) { // Enter
            UiThemeProfile.parseHexRgb(hexText)?.let { parsed ->
                applyPickedArgb(parsed, commit = true)
            } ?: syncFromTarget(force = true)
            hexFocused = false
            return true
        }
        if (keyCode == 256) { // Escape
            syncFromTarget(force = true)
            hexFocused = false
            return true
        }
        return false
    }

    private fun updateSvFromMouse(mx: Double, my: Double) {
        sat = ((mx - svX) / svW.coerceAtLeast(1f)).toFloat().coerceIn(0f, 1f)
        value = (1f - ((my - svY) / svH.coerceAtLeast(1f)).toFloat()).coerceIn(0f, 1f)
        val col = UiThemeProfile.hsvToArgb(hue, sat, value, 255)
        lastSyncedArgb = col
        hexText = UiThemeProfile.toHexRgb(col)
        activeTarget().setter(col)
        onPreviewChange()
    }

    private fun updateHueFromMouse(my: Double) {
        hue = ((my - hueY) / hueH.coerceAtLeast(1f)).toFloat().coerceIn(0f, 0.9999f)
        val col = UiThemeProfile.hsvToArgb(hue, sat, value, 255)
        lastSyncedArgb = col
        hexText = UiThemeProfile.toHexRgb(col)
        activeTarget().setter(col)
        onPreviewChange()
    }

    private fun applyPickedArgb(col: Int, commit: Boolean) {
        val (h, s, v) = UiThemeProfile.argbToHsv(col)
        if (s > 0.02f) hue = h
        sat = s
        value = v
        lastSyncedArgb = col
        hexText = UiThemeProfile.toHexRgb(col)
        activeTarget().setter(col)
        if (commit) onCommitChange() else onPreviewChange()
    }
}
