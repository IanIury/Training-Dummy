package org.ian.trainingdummy.client.ui.components

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import org.ian.trainingdummy.client.render.ModernUiRenderer
import org.ian.trainingdummy.core.model.DummyBehaviorMode
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.registry.ModEntities
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.min

/**
 * Interactive 3D Training Dummy preview card.
 * - Left-click + drag: 360° yaw + clamped pitch rotation
 * - Left-click (no drag): triggers Dummy hit wobble animation
 * - Right-click: resets camera rotation
 */
class DummyPreview3dWidget {

    var previewYaw: Float = 24f
    var previewPitch: Float = 8f

    private var dragging: Boolean = false
    private var dragAccumPx: Double = 0.0

    private var cardX = 0f
    private var cardY = 0f
    private var cardW = 0f
    private var cardH = 0f

    private var fallbackDummy: TrainingDummyEntity? = null

    fun render(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        worldDummy: TrainingDummyEntity?,
        mouseX: Double,
        mouseY: Double,
        theme: UiThemeProfile,
        previewBehaviorMode: DummyBehaviorMode = DummyBehaviorMode.PASSIVE
    ) {
        cardX = x
        cardY = y
        cardW = width
        cardH = height

        val hovered = isInside(mouseX, mouseY)
        val borderColor = if (dragging || hovered) theme.accentPrimary else theme.effectiveColor(theme.subtleBorder)
        ModernUiRenderer.drawThemedBox(
            guiGraphics = guiGraphics,
            x = x,
            y = y,
            width = width,
            height = height,
            radius = UiThemeProfile.RADIUS_CARD_PX,
            fillColor = theme.effectiveColor(theme.panelBackground),
            borderColor = 0,
            theme = theme,
            drawCustomFrame = false,
            usePanelCssFill = true
        )
        guiGraphics.flush()

        val entity = worldDummy ?: resolveFallbackDummy()
        if (entity != null) {
            val previewLeft = (x + 2f).toInt()
            val previewTop = (y + 2f).toInt()
            val previewW = (width - 4f).toInt().coerceAtLeast(24)
            val previewH = (height - 4f).toInt().coerceAtLeast(24)
            val scale = (min(width, height) * 0.44f).coerceIn(24f, 56f)
            val centerX = x + width * 0.5f
            val baseY = y + height - 8f

            val prevBodyRot = entity.yBodyRot
            val prevBodyRotO = entity.yBodyRotO
            val prevYRot = entity.yRot
            val prevYRotO = entity.yRotO
            val prevHeadRot = entity.yHeadRot
            val prevHeadRotO = entity.yHeadRotO
            val prevXRot = entity.xRot
            val prevXRotO = entity.xRotO
            val prevBehaviorOverride = entity.previewBehaviorOverride

            entity.yBodyRot = 180f
            entity.yBodyRotO = 180f
            entity.yRot = 180f
            entity.yRotO = 180f
            entity.yHeadRot = 180f
            entity.yHeadRotO = 180f
            entity.xRot = 0f
            entity.xRotO = 0f
            entity.previewBehaviorOverride = previewBehaviorMode

            val pose = Quaternionf()
                .rotateZ(PI.toFloat())
                .rotateX(Math.toRadians(previewPitch.toDouble()).toFloat())
                .rotateY(Math.toRadians(previewYaw.toDouble()).toFloat())
            val camOrientation = Quaternionf().rotateX(Math.toRadians(12.0).toFloat())

            try {
                ModernUiRenderer.withScissor(
                    guiGraphics,
                    previewLeft,
                    previewTop,
                    previewW,
                    previewH
                ) {
                    InventoryScreen.renderEntityInInventory(
                        guiGraphics,
                        centerX,
                        baseY,
                        scale,
                        Vector3f(0f, 0.06f, 0f),
                        pose,
                        camOrientation,
                        entity
                    )
                    guiGraphics.flush()
                }
            } finally {
                entity.yBodyRot = prevBodyRot
                entity.yBodyRotO = prevBodyRotO
                entity.yRot = prevYRot
                entity.yRotO = prevYRotO
                entity.yHeadRot = prevHeadRot
                entity.yHeadRotO = prevHeadRotO
                entity.xRot = prevXRot
                entity.xRotO = prevXRotO
                entity.previewBehaviorOverride = prevBehaviorOverride
            }
        }

        // Draw border & optional frame strictly ABOVE the 3D entity depth buffer
        guiGraphics.pose().pushPose()
        guiGraphics.pose().translate(0f, 0f, 220f)
        ModernUiRenderer.drawThemedBorderAndFrame(
            guiGraphics = guiGraphics,
            x = x,
            y = y,
            width = width,
            height = height,
            radius = UiThemeProfile.RADIUS_CARD_PX,
            borderColor = borderColor,
            theme = theme,
            drawCustomFrame = false
        )
        guiGraphics.flush()
        guiGraphics.pose().popPose()
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (!isInside(mouseX, mouseY)) return false
        if (button == 0) {
            dragging = true
            dragAccumPx = 0.0
            return true
        }
        if (button == 1) {
            previewYaw = 24f
            previewPitch = 8f
            return true
        }
        return false
    }

    fun mouseDragged(button: Int, dragX: Double, dragY: Double): Boolean {
        if (!dragging || button != 0) return false
        dragAccumPx += hypot(dragX, dragY)
        previewYaw = ((previewYaw + dragX.toFloat() * 2.4f) % 360f + 360f) % 360f
        previewPitch = (previewPitch + dragY.toFloat() * 1.1f).coerceIn(-35f, 35f)
        return true
    }

    fun mouseReleased(button: Int, worldDummy: TrainingDummyEntity?): Boolean {
        if (!dragging || button != 0) return false
        dragging = false
        if (dragAccumPx < 4.5) {
            val target = worldDummy ?: fallbackDummy
            target?.visualAnim?.requestHit(-1.0f, 0.0f, 1.0f, false, 12f, false)
        }
        return true
    }

    fun isHovered(mx: Double, my: Double): Boolean = isInside(mx, my)

    private fun isInside(mx: Double, my: Double): Boolean =
        mx >= cardX && mx <= cardX + cardW && my >= cardY && my <= cardY + cardH

    private fun resolveFallbackDummy(): TrainingDummyEntity? {
        val level = Minecraft.getInstance().level ?: return null
        val existing = fallbackDummy
        if (existing != null && existing.level() === level) return existing
        val created = ModEntities.TRAINING_DUMMY.create(level) ?: return null
        created.visualAnim.initialSpawnChecked = true
        fallbackDummy = created
        return created
    }
}
