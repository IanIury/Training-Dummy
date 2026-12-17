package org.ian.trainingdummy.client.ui.components

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import org.ian.trainingdummy.client.render.ModernUiRenderer
import org.ian.trainingdummy.client.render.VectorIcon
import org.ian.trainingdummy.core.model.EntityMimicryProfile
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.registry.ModEntities
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

/**
 * Crash-safe 3D entity preview card for the Mimicry & Config tab.
 * Caches entity instances per EntityType ID, blacklists any modded entity that throws
 * during creation or rendering, and renders a clean Portuguese fallback notice if 3D preview
 * is unavailable (e.g. non-LivingEntity or custom modded renderer crash).
 */
class SafeMimicryPreviewWidget {

    private var previewYaw: Float = 28f
    private var previewPitch: Float = 8f
    private var dragging: Boolean = false

    private var cardX = 0f
    private var cardY = 0f
    private var cardW = 0f
    private var cardH = 0f

    private var lastEntityId: String = ""
    private var cachedEntity: Entity? = null
    private val failedEntityIds = hashSetOf<String>()

    var pendingTooltipLines: List<Component>? = null
        private set

    fun render(
        guiGraphics: GuiGraphics,
        font: Font,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        profile: EntityMimicryProfile,
        mouseX: Double,
        mouseY: Double,
        clipMinY: Float,
        clipMaxY: Float,
        deltaSec: Float,
        theme: UiThemeProfile
    ) {
        cardX = x
        cardY = y
        cardW = width
        cardH = height
        pendingTooltipLines = null

        val inClip = mouseY >= clipMinY && mouseY <= clipMaxY
        val hovered = inClip && isInside(mouseX, mouseY)
        if (!dragging) {
            previewYaw = (previewYaw + deltaSec * 24f) % 360f
        }

        val borderColor = if (dragging || hovered) theme.accentSecondary else theme.effectiveColor(theme.subtleBorder)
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

        val targetId = profile.entityTypeId.ifBlank { EntityMimicryProfile.DEFAULT_ID }
        val resolved = resolveSafeEntity(targetId)
        val living = resolved as? LivingEntity

        val renderedOk = if (living != null && targetId !in failedEntityIds) {
            renderLivingSafe(guiGraphics, x, y, width, height, targetId, living)
        } else {
            false
        }

        if (!renderedOk) {
            // Clean non-crashing fallback notice when entity cannot be rendered as 3D LivingEntity
            val iconSize = 14f
            ModernUiRenderer.drawVectorIcon(
                guiGraphics,
                VectorIcon.CUBE,
                x + (width - iconSize) * 0.5f,
                y + height * 0.5f - 18f,
                iconSize,
                theme.textMuted,
                1.25f
            )
            val msg1 = ModernUiRenderer.truncateText(font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.mimicry.preview_unavailable_1"), width - 12f, theme)
            val msg2 = ModernUiRenderer.truncateText(font, org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.mimicry.preview_unavailable_2"), width - 12f, theme)
            val w1 = ModernUiRenderer.measureWidth(font, msg1, theme).toFloat()
            val w2 = ModernUiRenderer.measureWidth(font, msg2, theme).toFloat()
            ModernUiRenderer.drawText(guiGraphics, font, msg1, x + (width - w1) * 0.5f, y + height * 0.5f + 2f, theme.textSecondary, theme)
            ModernUiRenderer.drawText(guiGraphics, font, msg2, x + (width - w2) * 0.5f, y + height * 0.5f + 12f, theme.textMuted, theme)
        }

        // Draw crisp border above 3D depth buffer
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

        if (hovered) {
            pendingTooltipLines = buildList {
                val title = if (targetId == EntityMimicryProfile.DEFAULT_ID) {
                    org.ian.trainingdummy.client.ui.ClientI18n.tr("ui.trainingdummy.mimicry.default_dummy")
                } else {
                    profile.displayName
                }
                add(Component.translatable("ui.trainingdummy.mimicry.preview_title", title).withStyle(ChatFormatting.AQUA))
                add(Component.translatable("ui.trainingdummy.mimicry.preview_id", targetId).withStyle(ChatFormatting.DARK_GRAY))
                if (profile.creatureCategory != "none") {
                    add(Component.translatable("ui.trainingdummy.mimicry.preview_category", profile.creatureCategory).withStyle(ChatFormatting.YELLOW))
                }
                add(Component.translatable("ui.trainingdummy.mimicry.preview_controls").withStyle(ChatFormatting.GRAY))
            }
        }
    }

    private fun renderLivingSafe(
        guiGraphics: GuiGraphics,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        entityId: String,
        entity: LivingEntity
    ): Boolean {
        val prevBodyRot = entity.yBodyRot
        val prevBodyRotO = entity.yBodyRotO
        val prevYRot = entity.yRot
        val prevYRotO = entity.yRotO
        val prevHeadRot = entity.yHeadRot
        val prevHeadRotO = entity.yHeadRotO
        val prevXRot = entity.xRot
        val prevXRotO = entity.xRotO

        return try {
            entity.yBodyRot = 180f
            entity.yBodyRotO = 180f
            entity.yRot = 180f
            entity.yRotO = 180f
            entity.yHeadRot = 180f
            entity.yHeadRotO = 180f
            entity.xRot = 0f
            entity.xRotO = 0f

            // Auto-fit entity bounds inside the card cleanly (handles small bees, tall endermen, wide spiders, bosses)
            val bbH = entity.bbHeight.coerceIn(0.4f, 6.0f)
            val bbW = entity.bbWidth.coerceIn(0.4f, 6.0f)
            val maxExtent = max(bbH / 1.85f, bbW / 1.05f).coerceAtLeast(0.75f)
            val baseScale = (min(width, height) * 0.42f / maxExtent).coerceIn(8f, 44f)
            val centerX = x + width * 0.5f
            val baseY = y + height - 8f

            val pose = Quaternionf()
                .rotateZ(PI.toFloat())
                .rotateX(Math.toRadians(previewPitch.toDouble()).toFloat())
                .rotateY(Math.toRadians(previewYaw.toDouble()).toFloat())
            val camOrientation = Quaternionf().rotateX(Math.toRadians(12.0).toFloat())

            ModernUiRenderer.withScissor(
                guiGraphics,
                (x + 2f).toInt(),
                (y + 2f).toInt(),
                (width - 4f).toInt(),
                (height - 4f).toInt()
            ) {
                InventoryScreen.renderEntityInInventory(
                    guiGraphics,
                    centerX,
                    baseY,
                    baseScale,
                    Vector3f(0f, 0.06f, 0f),
                    pose,
                    camOrientation,
                    entity
                )
                guiGraphics.flush()
            }
            true
        } catch (_: Throwable) {
            failedEntityIds.add(entityId)
            false
        } finally {
            entity.yBodyRot = prevBodyRot
            entity.yBodyRotO = prevBodyRotO
            entity.yRot = prevYRot
            entity.yRotO = prevYRotO
            entity.yHeadRot = prevHeadRot
            entity.yHeadRotO = prevHeadRotO
            entity.xRot = prevXRot
            entity.xRotO = prevXRotO
        }
    }

    private fun resolveSafeEntity(entityId: String): Entity? {
        if (entityId in failedEntityIds) return null
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return null
        if (entityId == "minecraft:player") {
            return mc.player
        }
        val current = cachedEntity
        if (lastEntityId == entityId && current != null && current.level() === level) {
            return current
        }

        lastEntityId = entityId
        cachedEntity = null
        return try {
            val created: Entity? = if (entityId == EntityMimicryProfile.DEFAULT_ID) {
                ModEntities.TRAINING_DUMMY.create(level)?.also {
                    (it as? TrainingDummyEntity)?.visualAnim?.initialSpawnChecked = true
                }
            } else {
                val rl = ResourceLocation.tryParse(entityId)
                if (rl != null && BuiltInRegistries.ENTITY_TYPE.containsKey(rl)) {
                    BuiltInRegistries.ENTITY_TYPE.get(rl).create(level)
                } else {
                    null
                }
            }
            if (created == null) {
                failedEntityIds.add(entityId)
            } else {
                cachedEntity = created
            }
            created
        } catch (_: Throwable) {
            failedEntityIds.add(entityId)
            null
        }
    }

    fun mouseClicked(mouseX: Double, mouseY: Double, button: Int, clipMinY: Float, clipMaxY: Float): Boolean {
        if (mouseY < clipMinY || mouseY > clipMaxY || !isInside(mouseX, mouseY)) return false
        if (button == 0) {
            dragging = true
            return true
        }
        if (button == 1) {
            previewYaw = 28f
            previewPitch = 8f
            return true
        }
        return false
    }

    fun mouseDragged(button: Int, dragX: Double, dragY: Double): Boolean {
        if (!dragging || button != 0) return false
        previewYaw = ((previewYaw + dragX.toFloat() * 2.4f) % 360f + 360f) % 360f
        previewPitch = (previewPitch + dragY.toFloat() * 1.1f).coerceIn(-35f, 35f)
        return true
    }

    fun mouseReleased(button: Int): Boolean {
        if (!dragging || button != 0) return false
        dragging = false
        return true
    }

    private fun isInside(mx: Double, my: Double): Boolean =
        mx >= cardX && mx <= cardX + cardW && my >= cardY && my <= cardY + cardH
}
