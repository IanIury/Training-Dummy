package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.LightTexture
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.neoforged.neoforge.client.event.RenderLevelStageEvent
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.client.ui.hud.SideResultsHudOverlay
import org.ian.trainingdummy.core.config.SidePanelConfig
import org.ian.trainingdummy.core.config.SidePanelVisualStyle
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.block.DisplayBlockEntity

/**
 * Native 3D hologram projection renderer for DisplayBlock (pedestal + floating board).
 * Queues visible DisplayBlock positions during the BlockEntity pass and renders the translucent
 * rounded-glass hologram boards in RenderLevelStageEvent.Stage.AFTER_LEVEL so water, clouds,
 * and sky never darken or overwrite the hologram.
 */
class DisplayBlockRenderer(
    private val context: BlockEntityRendererProvider.Context
) : BlockEntityRenderer<DisplayBlockEntity> {

    override fun render(
        blockEntity: DisplayBlockEntity,
        partialTick: Float,
        poseStack: PoseStack,
        bufferSource: MultiBufferSource,
        packedLight: Int,
        packedOverlay: Int
    ) {
        if (blockEntity.level === Minecraft.getInstance().level) {
            queuedPositions.add(blockEntity.blockPos.immutable())
        }
    }

    companion object {
        private val queuedPositions = linkedSetOf<BlockPos>()
        private const val MAX_DIST_SQ = 64.0 * 64.0

        fun renderQueuedBoards(event: RenderLevelStageEvent) {
            if (queuedPositions.isEmpty()) return
            val mc = Minecraft.getInstance()
            val level = mc.level
            if (level == null) {
                queuedPositions.clear()
                return
            }

            val camPos = event.camera.position
            val poseStack = event.poseStack
            val bufferSource = mc.renderBuffers().bufferSource()
            val font = mc.font
            val timeSec = ModernUiRenderer.currentTimeSeconds()
            val fallbackTheme = ClientCombatCache.themeProfile

            try {
                for (pos in queuedPositions) {
                    val distSq = pos.distToCenterSqr(camPos.x, camPos.y, camPos.z)
                    if (distSq > MAX_DIST_SQ) continue
                    val blockEntity = level.getBlockEntity(pos) as? DisplayBlockEntity ?: continue
                    renderBoard(poseStack, bufferSource, font, blockEntity, camPos, timeSec, fallbackTheme)
                }
            } finally {
                queuedPositions.clear()
            }
        }

        private fun renderBoard(
            poseStack: PoseStack,
            bufferSource: MultiBufferSource.BufferSource,
            font: Font,
            blockEntity: DisplayBlockEntity,
            camPos: net.minecraft.world.phys.Vec3,
            timeSec: Float,
            fallbackTheme: UiThemeProfile
        ) {
            val cfg = blockEntity.displayConfig
            val theme = when {
                ClientCombatCache.overrideDummyThemes -> ClientCombatCache.themeProfile
                cfg.useLinkedDummyTheme && blockEntity.linkedDummyUuid != null ->
                    blockEntity.syncedDummyTheme ?: UiThemeProfile.DEFAULT
                else -> blockEntity.resolveEffectiveTheme(fallbackTheme)
            }
            val facing = blockEntity.blockState.getValue(HorizontalDirectionalBlock.FACING)

            val scale = cfg.panelScale.coerceIn(0.5f, 2.0f)
            val boardW = cfg.panelWidthBlocks
            val boardH = cfg.panelHeightBlocks
            val pos = blockEntity.blockPos

            poseStack.pushPose()
            val centerY = 0.28 + (boardH * scale) * 0.5 + cfg.panelOffsetYBlocks
            poseStack.translate(pos.x + 0.5 - camPos.x, pos.y + centerY - camPos.y, pos.z + 0.5 - camPos.z)
            poseStack.mulPose(Axis.YP.rotationDegrees(facingToYaw(facing)))
            val pitchDeg = cfg.panelPitchDeg.coerceIn(
                org.ian.trainingdummy.core.config.DisplayBlockConfig.MIN_PITCH_DEG,
                org.ian.trainingdummy.core.config.DisplayBlockConfig.MAX_PITCH_DEG
            )
            if (kotlin.math.abs(pitchDeg) > 0.01f) {
                poseStack.mulPose(Axis.XP.rotationDegrees(-pitchDeg))
            }
            poseStack.scale(scale, scale, scale)

            val virtualW = (boardW * 120f).coerceIn(130f, 440f)
            val pixelScale = boardW / virtualW
            val virtualH = boardH / pixelScale

            poseStack.pushPose()
            poseStack.translate(-boardW * 0.5f, boardH * 0.5f, 0f)
            poseStack.scale(pixelScale, -pixelScale, pixelScale)

            val basePanelCfg = ClientCombatCache.sidePanelConfig
            val bgBase = basePanelCfg.customBackgroundColor ?: theme.panelBackground
            val accentBase = basePanelCfg.customAccentColor ?: theme.accentPrimary
            val bgColor = UiThemeProfile.withOpacity(bgBase, kotlin.math.max(0.74f, cfg.backgroundOpacity) * theme.globalOpacity)
            val borderCol = UiThemeProfile.withOpacity(accentBase, 0.85f * cfg.backgroundOpacity * theme.globalOpacity)
            val padX = 10f

            val syncedSnap = blockEntity.syncedSnapshot
            if (syncedSnap != null) {
                val panelCfg = basePanelCfg.copy(
                    enabled = true,
                    opacity = cfg.backgroundOpacity
                )
                val builtModel = SideResultsHudOverlay.buildPanelModel(
                    font = font,
                    snap = syncedSnap,
                    panelCfg = panelCfg,
                    theme = theme,
                    allowEmpty = true,
                    minWidth = virtualW,
                    maxWidth = virtualW
                )
                if (builtModel != null) {
                    val boardModel = builtModel.copy(
                        width = virtualW,
                        height = maxOf(virtualH, builtModel.height)
                    )
                    WorldPanel3dRenderer.renderPanelContent3d(
                        poseStack = poseStack,
                        bufferSource = bufferSource,
                        font = font,
                        model = boardModel,
                        theme = theme,
                        timeSeconds = timeSec,
                        showHeader = cfg.showHeader,
                        drawBottomEmitterBar = true
                    )
                    poseStack.popPose()
                    poseStack.popPose()
                    return
                }
            }

            WorldPanel3dRenderer.drawWorldPanelBox(
                bufferSource = bufferSource,
                matrix = poseStack.last().pose(),
                w = virtualW,
                h = virtualH,
                radius = UiThemeProfile.RADIUS_CARD_PX,
                fillColor = bgColor,
                borderColor = borderCol,
                theme = theme,
                timeSeconds = timeSec,
                drawDropShadow = true,
                drawCustomFrame = true,
                useThemeBorderStyle = true
            ) { consumer, mat ->
                // Projector emitter glow bar along the bottom edge
                val emitterCol = UiThemeProfile.withAlpha(theme.accentPrimary, 165)
                WorldPanel3dRenderer.emitColoredQuad(
                    consumer, mat,
                    10f, virtualH - 2.4f, virtualW - 10f, virtualH - 0.9f, 0.005f,
                    emitterCol, emitterCol, emitterCol, emitterCol
                )
                if (cfg.showHeader) {
                    val divCol = theme.effectiveColor(UiThemeProfile.DEFAULT_DIVIDER)
                    WorldPanel3dRenderer.emitColoredQuad(
                        consumer, mat,
                        padX, 20f, virtualW - padX, 20.8f, 0.005f,
                        divCol, divCol, divCol, divCol
                    )
                }
            }

            // Render text on front face (+Z)
            poseStack.pushPose()
            poseStack.translate(0f, 0f, 0.08f)
            val textMat = poseStack.last().pose()
            val fontShadow = ModernUiRenderer.effectiveFontShadow(theme)
            var cy = 8f

            if (cfg.showHeader) {
                val resolvedTitle = org.ian.trainingdummy.client.ui.ClientI18n.resolveEncodedMessage(blockEntity.cachedTitle)
                val headerStr = ModernUiRenderer.truncateText(font, resolvedTitle, (virtualW - padX * 2f).coerceAtLeast(30f), theme)
                font.drawInBatch(
                    ModernUiRenderer.styledComponent(headerStr, theme),
                    padX,
                    cy,
                    theme.accentPrimary,
                    fontShadow,
                    textMat,
                    bufferSource,
                    Font.DisplayMode.NORMAL,
                    0,
                    LightTexture.FULL_BRIGHT
                )
                cy += 16f
            }

            val lines = blockEntity.cachedLines
            val lineStep = ((virtualH - cy - 8f) / lines.size.coerceAtLeast(1)).coerceIn(10f, 15f)
            for ((rawLabel, rawValue) in lines) {
                if (cy + 9f > virtualH - 4f) break
                val label = org.ian.trainingdummy.client.ui.ClientI18n.resolveEncodedMessage(rawLabel)
                val value = org.ian.trainingdummy.client.ui.ClientI18n.resolveEncodedMessage(rawValue)
                val vw = ModernUiRenderer.measureWidth(font, value, theme)
                val maxLblW = (virtualW - padX * 2f - vw - 10f).coerceAtLeast(24f)
                val safeLabel = ModernUiRenderer.truncateText(font, label, maxLblW, theme)
                font.drawInBatch(
                    ModernUiRenderer.styledComponent(safeLabel, theme),
                    padX,
                    cy,
                    theme.textSecondary,
                    fontShadow,
                    textMat,
                    bufferSource,
                    Font.DisplayMode.NORMAL,
                    0,
                    LightTexture.FULL_BRIGHT
                )
                font.drawInBatch(
                    ModernUiRenderer.styledComponent(value, theme),
                    virtualW - vw - padX,
                    cy,
                    theme.textPrimary,
                    fontShadow,
                    textMat,
                    bufferSource,
                    Font.DisplayMode.NORMAL,
                    0,
                    LightTexture.FULL_BRIGHT
                )
                cy += lineStep
            }

            bufferSource.endBatch()
            poseStack.popPose()
            poseStack.popPose()
            poseStack.popPose()
        }

        private fun facingToYaw(facing: Direction): Float = when (facing) {
            Direction.NORTH -> 180f
            Direction.SOUTH -> 0f
            Direction.WEST -> -90f
            Direction.EAST -> 90f
            else -> 0f
        }
    }
}
