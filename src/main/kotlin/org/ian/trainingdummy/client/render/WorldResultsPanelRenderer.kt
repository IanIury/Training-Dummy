package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.world.phys.Vec3
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.client.ui.hud.PanelRenderModel
import org.ian.trainingdummy.client.ui.hud.SideResultsHudOverlay
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import kotlin.math.sqrt

/**
 * Custom lightweight 3D in-world floating results panels rendered beside active Training Dummies.
 * Renders in RenderLevelStageEvent.Stage.AFTER_LEVEL after clouds/water using shared
 * mode-specific models matching SideResultsHudOverlay 100%.
 */
object WorldResultsPanelRenderer {

    private const val MAX_RENDER_DISTANCE_SQ = 36.0 * 36.0

    @SubscribeEvent
    fun onRenderLevelStage(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return

        val mc = Minecraft.getInstance()
        val level = mc.level ?: return

        val mvStack = RenderSystem.getModelViewStack()
        mvStack.pushMatrix()
        mvStack.mul(event.modelViewMatrix)
        RenderSystem.applyModelViewMatrix()

        try {
            // Render queued DisplayBlock hologram boards even if Side HUD is disabled
            DisplayBlockRenderer.renderQueuedBoards(event)

            if (mc.options.hideGui) return
            val panelCfg = ClientCombatCache.sidePanelConfig
            if (!panelCfg.enabled) return

            val nowMs = System.currentTimeMillis()
            val timeSec = ModernUiRenderer.currentTimeSeconds()
            val camera = event.camera
            val camPos = camera.position
            val poseStack = event.poseStack
            val bufferSource = mc.renderBuffers().bufferSource()
            val font = mc.font

            for (entity in level.entitiesForRendering()) {
                if (entity !is TrainingDummyEntity) continue
                if (!entity.getTier().supportsSidePanel) continue
                if (entity.distanceToSqr(camPos) > MAX_RENDER_DISTANCE_SQ) continue

                val snap = ClientCombatCache.getTelemetry(entity.id) ?: continue
                val theme = ClientCombatCache.resolveThemeFor(snap.config)
                if (!theme.outputDisplayMode.showsWorldPanel) continue

                val hasResult = snap.lastHit != null || snap.dpsSession.isActive || snap.accumulatorSession.hasData
                if (!hasResult) continue

                if (!theme.worldPanelAlwaysVisible) {
                    val worldTimeoutMs = (theme.worldPanelTimeoutSeconds.coerceIn(2.0f, 30.0f) * 1000.0f).toLong()
                    val clientHitMs = ClientCombatCache.getLastHitClientMs(entity.id)
                    if (clientHitMs <= 0L || (nowMs - clientHitMs) > worldTimeoutMs) continue
                }

                val model = SideResultsHudOverlay.buildPanelModel(
                    font = font,
                    snap = snap,
                    panelCfg = panelCfg,
                    theme = theme,
                    allowEmpty = false,
                    minWidth = 176f,
                    maxWidth = 300f
                ) ?: continue

                renderDummyPanel(
                    poseStack = poseStack,
                    bufferSource = bufferSource,
                    font = font,
                    entity = entity,
                    camPos = camPos,
                    camera = camera,
                    model = model,
                    theme = theme,
                    timeSec = timeSec
                )
            }
        } finally {
            mvStack.popMatrix()
            RenderSystem.applyModelViewMatrix()
        }
    }

    private fun renderDummyPanel(
        poseStack: PoseStack,
        bufferSource: MultiBufferSource.BufferSource,
        font: Font,
        entity: TrainingDummyEntity,
        camPos: Vec3,
        camera: net.minecraft.client.Camera,
        model: PanelRenderModel,
        theme: UiThemeProfile,
        timeSec: Float
    ) {
        val panelW = model.width
        val panelH = model.height
        val placement = theme.worldPanelPlacement

        if (placement == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BASE_STAND) {
            // Match basePlate fixed yaw (immune to hit wobble, hurtTime, and head rotations) with roll = 0 and X centered
            val fixedYaw = entity.yBodyRot
            val standScale = 0.0056f * theme.worldPanelScale.coerceIn(0.5f, 1.8f)
            val radYaw = Math.toRadians(fixedYaw.toDouble())
            val fwdX = -kotlin.math.sin(radYaw)
            val fwdZ = kotlin.math.cos(radYaw)
            // Anchor bottom edge flush on the front rim of the basePlate (+2px / +0.125 blocks forward),
            // leaning smoothly over the base according to worldPanelBaseTiltDeg (default 53 deg -> -37 deg X rot).
            val anchorDist = 0.485
            val tiltDeg = theme.worldPanelBaseTiltDeg.coerceIn(UiThemeProfile.MIN_BASE_TILT_DEG, UiThemeProfile.MAX_BASE_TILT_DEG)
            val xRotDeg = -(90f - tiltDeg)
            val px = entity.x + fwdX * anchorDist
            val py = entity.y + 0.085
            val pz = entity.z + fwdZ * anchorDist

            poseStack.pushPose()
            poseStack.translate(px - camPos.x, py - camPos.y, pz - camPos.z)
            poseStack.mulPose(Axis.YP.rotationDegrees(-fixedYaw))
            poseStack.mulPose(Axis.XP.rotationDegrees(xRotDeg))
            poseStack.scale(standScale, -standScale, standScale)
            poseStack.translate(-panelW * 0.5f, -panelH, 0f)

            WorldPanel3dRenderer.renderPanelContent3d(
                poseStack = poseStack,
                bufferSource = bufferSource,
                font = font,
                model = model,
                theme = theme,
                timeSeconds = timeSec,
                showHeader = true,
                drawBottomEmitterBar = false
            )

            poseStack.popPose()
            return
        }

        val fixedYaw = entity.yBodyRot
        val isBillboard = placement == org.ian.trainingdummy.core.ui.WorldPanelPlacement.BILLBOARD
        val (rightX, rightZ) = if (isBillboard) {
            val dx = entity.x - camPos.x
            val dz = entity.z - camPos.z
            val horizLen = sqrt(dx * dx + dz * dz).coerceAtLeast(0.001)
            (-dz / horizLen) to (dx / horizLen)
        } else {
            val theta = Math.toRadians((-fixedYaw).toDouble())
            kotlin.math.cos(theta) to -kotlin.math.sin(theta)
        }

        val worldScale = 0.0082f * theme.worldPanelScale.coerceIn(0.5f, 2.0f)
        val px = entity.x + rightX * (0.72 + panelW * 0.5 * worldScale)
        val py = entity.y + 1.42
        val pz = entity.z + rightZ * (0.72 + panelW * 0.5 * worldScale)

        poseStack.pushPose()
        poseStack.translate(px - camPos.x, py - camPos.y, pz - camPos.z)
        if (isBillboard) {
            poseStack.mulPose(camera.rotation())
        } else {
            poseStack.mulPose(Axis.YP.rotationDegrees(-fixedYaw))
        }
        poseStack.scale(worldScale, -worldScale, worldScale)
        poseStack.translate(-panelW * 0.5f, -panelH * 0.5f, 0f)

        WorldPanel3dRenderer.renderPanelContent3d(
            poseStack = poseStack,
            bufferSource = bufferSource,
            font = font,
            model = model,
            theme = theme,
            timeSeconds = timeSec,
            showHeader = true,
            drawBottomEmitterBar = false
        )

        poseStack.popPose()
    }
}
