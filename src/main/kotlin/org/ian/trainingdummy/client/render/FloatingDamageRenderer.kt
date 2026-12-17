package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.systems.RenderSystem
import net.minecraft.client.Minecraft
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.client.ui.components.TelemetryFormatter
import org.ian.trainingdummy.core.model.DamageCategory

/**
 * Customizable world-space floating damage numbers.
 * Renders in RenderLevelStageEvent.Stage.AFTER_LEVEL after clouds, water, and weather
 * using FloatingDamageRenderHelper (CSS outlines, fills, animation curves, and optional badges).
 */
object FloatingDamageRenderer {

    @SubscribeEvent
    fun onRenderLevelStage(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return

        val numbers = ClientCombatCache.floatingNumbers
        if (numbers.isEmpty()) return

        val now = System.currentTimeMillis()
        ClientCombatCache.pruneFloatingNumbers(now)
        if (numbers.isEmpty()) return

        val mc = Minecraft.getInstance()
        val font = mc.font
        val camera = event.camera
        val camPos = camera.position
        val poseStack = event.poseStack
        val bufferSource = mc.renderBuffers().bufferSource()
        val timeSec = ModernUiRenderer.currentTimeSeconds()

        val mvStack = RenderSystem.getModelViewStack()
        mvStack.pushMatrix()
        mvStack.mul(event.modelViewMatrix)
        RenderSystem.applyModelViewMatrix()
        RenderSystem.disableDepthTest()

        try {
            for (item in numbers) {
                val theme = ClientCombatCache.resolveThemeFor(ClientCombatCache.getTelemetry(item.dummyEntityId)?.config)
                val ageMs = (now - item.spawnTimeMs).coerceAtLeast(0L)
                val progress = (ageMs.toFloat() / item.lifetimeMs.toFloat()).coerceIn(0f, 1f)
                val ticksElapsed = ageMs / 50.0

                val wx = item.x + item.vx * ticksElapsed
                val wy = item.y + item.vy * ticksElapsed - 0.0014 * ticksElapsed * ticksElapsed
                val wz = item.z + item.vz * ticksElapsed

                val animSample = FloatingDamageRenderHelper.evaluateAnimation(theme.floatingAnimation, progress, item.isCritical)
                val baseScale = (if (item.isCritical) 0.036f else 0.027f) * theme.floatingScale.coerceIn(0.5f, 2.0f)
                val scale = baseScale * animSample.scaleMultiplier

                val primaryCol = when {
                    item.wasBlockedByShield -> theme.accentPrimary
                    theme.floatingUseDamageTypeColor -> {
                        if (item.isCritical) theme.semanticWarning
                        else TelemetryFormatter.categoryColor(item.category, theme)
                    }
                    else -> {
                        if (item.isCritical && theme.floatingTextFillMode == org.ian.trainingdummy.core.ui.CssColorMode.SOLID) {
                            theme.floatingSecondaryColor
                        } else {
                            theme.floatingPrimaryColor
                        }
                    }
                }

                val valueText = if (item.amount >= 100.0) {
                    TelemetryFormatter.fmtCompact(item.amount, 0)
                } else {
                    TelemetryFormatter.fmtCompact(item.amount, 1)
                }
                val display = buildString {
                    append(valueText)
                    if (item.wasBlockedByShield) append(" [SHIELD]")
                }
                val subLabel = if (!item.isCritical && item.category != DamageCategory.PHYSICAL) {
                    item.damageTypeName
                } else {
                    null
                }

                poseStack.pushPose()
                poseStack.translate(wx - camPos.x, wy - camPos.y, wz - camPos.z)
                poseStack.mulPose(camera.rotation())
                poseStack.scale(scale, -scale, scale)
                if (animSample.offsetX != 0f || animSample.offsetY != 0f) {
                    poseStack.translate(animSample.offsetX, animSample.offsetY, 0f)
                }

                FloatingDamageRenderHelper.renderFloatingLabel3d(
                    poseStack = poseStack,
                    bufferSource = bufferSource,
                    font = font,
                    theme = theme,
                    display = display,
                    subLabel = subLabel,
                    primaryCol = primaryCol,
                    alpha01 = animSample.alpha01,
                    timeSec = timeSec,
                    isCritical = item.isCritical
                )

                poseStack.popPose()
            }
        } finally {
            RenderSystem.enableDepthTest()
            mvStack.popMatrix()
            RenderSystem.applyModelViewMatrix()
        }
    }
}
