package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.model.HumanoidArmorModel
import net.minecraft.client.model.HumanoidModel
import net.minecraft.client.model.geom.EntityModelSet
import net.minecraft.client.model.geom.ModelLayers
import net.minecraft.client.renderer.ItemInHandRenderer
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.EntityRendererProvider
import net.minecraft.client.renderer.entity.ItemRenderer
import net.minecraft.client.renderer.entity.LivingEntityRenderer
import net.minecraft.client.renderer.entity.RenderLayerParent
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer
import net.minecraft.client.renderer.entity.layers.ElytraLayer
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer
import net.minecraft.client.renderer.entity.layers.RenderLayer
import net.minecraft.client.resources.model.ModelManager
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.Mth
import net.minecraft.world.entity.EquipmentSlot
import net.neoforged.fml.ModList
import org.ian.trainingdummy.client.compat.CuriosClientRenderCompat
import org.ian.trainingdummy.client.state.ClientCombatCache
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.compat.CuriosCompat
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor

/**
 * Custom renderer for TrainingDummyEntity using the original training_dummy.png texture,
 * synchronized wobble-node armor/weapon/head/elytra layers, and legacy Easter eggs (jeb_, render effects).
 */
class TrainingDummyRenderer(context: EntityRendererProvider.Context) :
    LivingEntityRenderer<TrainingDummyEntity, TrainingDummyModel>(
        context,
        TrainingDummyModel(context.bakeLayer(TrainingDummyModel.LAYER_LOCATION)),
        0.5f
    ) {

    private var lastCheckedLayerCount: Int = -1

    init {
        val innerArmor = HumanoidArmorModel<TrainingDummyEntity>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR))
        val outerArmor = HumanoidArmorModel<TrainingDummyEntity>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR))

        addLayer(JebColorLayer())
        addLayer(NamedRenderEffectLayer())
        addLayer(DummyArmorLayer(this, innerArmor, outerArmor, context.modelManager))
        addLayer(DummyItemInHandLayer(this, context.itemInHandRenderer))
        addLayer(DummyCustomHeadLayer(this, context.modelSet, context.itemInHandRenderer))
        addLayer(DummyElytraLayer(this, context.modelSet))
        if (ModList.get().isLoaded("curios")) {
            addLayer(DummyCuriosRenderLayer(this))
        }
        lastCheckedLayerCount = this.layers.size
    }

    override fun render(
        entity: TrainingDummyEntity,
        entityYaw: Float,
        partialTicks: Float,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        packedLight: Int
    ) {
        if (this.layers.size != lastCheckedLayerCount) {
            wrapExternalLayers()
        }
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight)
    }

    /**
     * Automatically wraps third-party RenderLayers injected via EntityRenderersEvent.AddLayers
     * (e.g., Sophisticated Backpacks' BackpackLayer, Create Backtank, capes, etc.)
     * with the Dummy's hierarchical root animation transform (hit wobble + Mace squash)
     * so external mod attachments remain anchored to the Dummy's torso/head in every animation.
     */
    private fun wrapExternalLayers() {
        for (i in this.layers.indices) {
            val layer = this.layers[i]
            if (layer !is DummyManagedLayer) {
                this.layers[i] = ExternalModLayerWrapper(this, layer)
            }
        }
        lastCheckedLayerCount = this.layers.size
    }

    private interface DummyManagedLayer

    override fun getTextureLocation(entity: TrainingDummyEntity): ResourceLocation = DUMMY_TEXTURE

    override fun shouldShowName(entity: TrainingDummyEntity): Boolean {
        if (entity.getSecretAnimMode() != 0) return false
        val mimic = entity.dummyConfig.mimicryProfile
        return entity.hasCustomName() || (entity.getTier().supportsEntityMimicry && !mimic.isDefaultDummy)
    }

    override fun renderNameTag(
        entity: TrainingDummyEntity,
        displayName: Component,
        poseStack: PoseStack,
        bufferSource: MultiBufferSource,
        packedLight: Int,
        partialTick: Float
    ) {
        val mimic = entity.dummyConfig.mimicryProfile
        val label = if (!mimic.isDefaultDummy && entity.getTier().supportsEntityMimicry) {
            Component.literal("[${mimic.displayName}]")
        } else {
            displayName
        }
        super.renderNameTag(entity, label, poseStack, bufferSource, packedLight, partialTick)
    }

    private fun shouldSkipWobbleLayers(entity: TrainingDummyEntity): Boolean {
        return entity.getSecretAnimMode() == 2 || !this.model.wobbleNode.visible
    }

    private inner class ExternalModLayerWrapper(
        parent: RenderLayerParent<TrainingDummyEntity, TrainingDummyModel>,
        private val delegate: RenderLayer<TrainingDummyEntity, TrainingDummyModel>
    ) : RenderLayer<TrainingDummyEntity, TrainingDummyModel>(parent), DummyManagedLayer {

        override fun render(
            poseStack: PoseStack,
            buffer: MultiBufferSource,
            packedLight: Int,
            entity: TrainingDummyEntity,
            limbSwing: Float,
            limbSwingAmount: Float,
            partialTick: Float,
            ageInTicks: Float,
            netHeadYaw: Float,
            headPitch: Float
        ) {
            if (shouldSkipWobbleLayers(entity)) return
            poseStack.pushPose()
            this@TrainingDummyRenderer.model.applyRootTransform(poseStack)
            try {
                delegate.render(
                    poseStack,
                    buffer,
                    packedLight,
                    entity,
                    limbSwing,
                    limbSwingAmount,
                    partialTick,
                    ageInTicks,
                    netHeadYaw,
                    headPitch
                )
            } catch (ex: Throwable) {
                if (loggedFailedExternalLayers.add(delegate.javaClass.name)) {
                    TrainingDummyMod.LOGGER.debug(
                        "External RenderLayer {} failed on TrainingDummyEntity: {}",
                        delegate.javaClass.name,
                        ex.message
                    )
                }
            } finally {
                poseStack.popPose()
            }
        }
    }

    /**
     * Soft-dependency RenderLayer for Curios/Artifacts equipped on TrainingDummyEntity.
     * Invokes CuriosRendererRegistry.getRenderer(stack) (ICurioRenderer.render) with the
     * Dummy's base-pivoted root transform (wobble + Mace squash) and standard HumanoidModel
     * bone hierarchy (head, body, arms, legs) in both the world and 3D GUI previews.
     */
    private inner class DummyCuriosRenderLayer(
        parent: RenderLayerParent<TrainingDummyEntity, TrainingDummyModel>
    ) : RenderLayer<TrainingDummyEntity, TrainingDummyModel>(parent), DummyManagedLayer {

        override fun render(
            poseStack: PoseStack,
            buffer: MultiBufferSource,
            packedLight: Int,
            entity: TrainingDummyEntity,
            limbSwing: Float,
            limbSwingAmount: Float,
            partialTick: Float,
            ageInTicks: Float,
            netHeadYaw: Float,
            headPitch: Float
        ) {
            if (shouldSkipWobbleLayers(entity)) return
            if (!CuriosClientRenderCompat.isAvailable()) return

            val curioSlots = entity.getCurioSlots().ifEmpty {
                ClientCombatCache.getDetails(entity.id)?.curioSlots?.map {
                    CuriosCompat.CurioSlotEntry(
                        slotType = it.slotType,
                        slotIndex = it.slotIndex,
                        stack = it.stack,
                        cosmeticStack = it.cosmeticStack,
                        renders = it.renders,
                        hasCosmetic = it.hasCosmetic
                    )
                } ?: emptyList()
            }
            if (curioSlots.isEmpty()) return

            for (entry in curioSlots) {
                if (!entry.renders) continue
                val renderStack = if (!entry.cosmeticStack.isEmpty) entry.cosmeticStack else entry.stack
                if (renderStack.isEmpty) continue
                poseStack.pushPose()
                this@TrainingDummyRenderer.model.applyRootTransform(poseStack)
                try {
                    CuriosClientRenderCompat.renderCurio(
                        stack = renderStack,
                        slotType = entry.slotType,
                        slotIndex = entry.slotIndex,
                        entity = entity,
                        poseStack = poseStack,
                        renderLayerParent = this@TrainingDummyRenderer,
                        bufferSource = buffer,
                        packedLight = packedLight,
                        limbSwing = limbSwing,
                        limbSwingAmount = limbSwingAmount,
                        partialTick = partialTick,
                        ageInTicks = ageInTicks,
                        netHeadYaw = netHeadYaw,
                        headPitch = headPitch,
                        isCosmetic = !entry.cosmeticStack.isEmpty
                    )
                } finally {
                    poseStack.popPose()
                }
            }
        }
    }

    private inner class DummyArmorLayer<A : HumanoidModel<TrainingDummyEntity>>(
        parent: RenderLayerParent<TrainingDummyEntity, TrainingDummyModel>,
        innerModel: A,
        outerModel: A,
        modelManager: ModelManager
    ) : HumanoidArmorLayer<TrainingDummyEntity, TrainingDummyModel, A>(parent, innerModel, outerModel, modelManager), DummyManagedLayer {

        override fun render(
            poseStack: PoseStack,
            buffer: MultiBufferSource,
            packedLight: Int,
            entity: TrainingDummyEntity,
            limbSwing: Float,
            limbSwingAmount: Float,
            partialTick: Float,
            ageInTicks: Float,
            netHeadYaw: Float,
            headPitch: Float
        ) {
            if (shouldSkipWobbleLayers(entity)) return
            poseStack.pushPose()
            this@TrainingDummyRenderer.model.applyRootTransform(poseStack)
            super.render(poseStack, buffer, packedLight, entity, limbSwing, limbSwingAmount, partialTick, ageInTicks, netHeadYaw, headPitch)
            poseStack.popPose()
        }

        override fun setPartVisibility(model: A, slot: EquipmentSlot) {
            model.setAllVisible(false)
            model.rightArm.xScale = 1.0f
            model.rightArm.yScale = 1.0f
            model.rightArm.zScale = 1.0f
            model.leftArm.xScale = 1.0f
            model.leftArm.yScale = 1.0f
            model.leftArm.zScale = 1.0f

            when (slot) {
                EquipmentSlot.HEAD -> {
                    model.head.visible = true
                    model.hat.visible = true
                }
                EquipmentSlot.CHEST -> {
                    model.body.visible = true
                    model.rightArm.visible = true
                    model.leftArm.visible = true
                    model.rightArm.xScale = 1.01f
                    model.rightArm.yScale = 1.01f
                    model.rightArm.zScale = 1.01f
                    model.leftArm.xScale = 1.01f
                    model.leftArm.yScale = 1.01f
                    model.leftArm.zScale = 1.01f
                }
                EquipmentSlot.LEGS, EquipmentSlot.FEET -> {
                    // Single central stand post
                    model.rightLeg.visible = true
                    model.leftLeg.visible = false
                }
                else -> {}
            }
        }
    }

    private inner class DummyItemInHandLayer(
        parent: RenderLayerParent<TrainingDummyEntity, TrainingDummyModel>,
        itemInHandRenderer: ItemInHandRenderer
    ) : ItemInHandLayer<TrainingDummyEntity, TrainingDummyModel>(parent, itemInHandRenderer), DummyManagedLayer {

        override fun render(
            poseStack: PoseStack,
            buffer: MultiBufferSource,
            packedLight: Int,
            entity: TrainingDummyEntity,
            limbSwing: Float,
            limbSwingAmount: Float,
            partialTick: Float,
            ageInTicks: Float,
            netHeadYaw: Float,
            headPitch: Float
        ) {
            if (shouldSkipWobbleLayers(entity)) return
            poseStack.pushPose()
            this@TrainingDummyRenderer.model.applyRootTransform(poseStack)
            super.render(poseStack, buffer, packedLight, entity, limbSwing, limbSwingAmount, partialTick, ageInTicks, netHeadYaw, headPitch)
            poseStack.popPose()
        }
    }

    private inner class DummyCustomHeadLayer(
        parent: RenderLayerParent<TrainingDummyEntity, TrainingDummyModel>,
        modelSet: EntityModelSet,
        itemInHandRenderer: ItemInHandRenderer
    ) : CustomHeadLayer<TrainingDummyEntity, TrainingDummyModel>(parent, modelSet, itemInHandRenderer), DummyManagedLayer {

        override fun render(
            poseStack: PoseStack,
            buffer: MultiBufferSource,
            packedLight: Int,
            entity: TrainingDummyEntity,
            limbSwing: Float,
            limbSwingAmount: Float,
            partialTick: Float,
            ageInTicks: Float,
            netHeadYaw: Float,
            headPitch: Float
        ) {
            if (shouldSkipWobbleLayers(entity)) return
            poseStack.pushPose()
            this@TrainingDummyRenderer.model.applyRootTransform(poseStack)
            super.render(poseStack, buffer, packedLight, entity, limbSwing, limbSwingAmount, partialTick, ageInTicks, netHeadYaw, headPitch)
            poseStack.popPose()
        }
    }

    private inner class DummyElytraLayer(
        parent: RenderLayerParent<TrainingDummyEntity, TrainingDummyModel>,
        modelSet: EntityModelSet
    ) : ElytraLayer<TrainingDummyEntity, TrainingDummyModel>(parent, modelSet), DummyManagedLayer {

        override fun render(
            poseStack: PoseStack,
            buffer: MultiBufferSource,
            packedLight: Int,
            entity: TrainingDummyEntity,
            limbSwing: Float,
            limbSwingAmount: Float,
            partialTick: Float,
            ageInTicks: Float,
            netHeadYaw: Float,
            headPitch: Float
        ) {
            if (shouldSkipWobbleLayers(entity)) return
            poseStack.pushPose()
            this@TrainingDummyRenderer.model.applyRootTransform(poseStack)
            super.render(poseStack, buffer, packedLight, entity, limbSwing, limbSwingAmount, partialTick, ageInTicks, netHeadYaw, headPitch)
            poseStack.popPose()
        }
    }

    private inner class JebColorLayer : RenderLayer<TrainingDummyEntity, TrainingDummyModel>(this@TrainingDummyRenderer), DummyManagedLayer {
        override fun render(
            poseStack: PoseStack,
            buffer: MultiBufferSource,
            packedLight: Int,
            entity: TrainingDummyEntity,
            limbSwing: Float,
            limbSwingAmount: Float,
            partialTick: Float,
            ageInTicks: Float,
            netHeadYaw: Float,
            headPitch: Float
        ) {
            if (entity.getSecretAnimMode() == 2) return
            if (!entity.customName?.string.equals("jeb_", ignoreCase = true)) return

            val cycleProgress = (entity.tickCount + partialTick) / 150.0f
            val hue = cycleProgress - floor(cycleProgress)
            val rgb = Mth.hsvToRgb(hue, 0.9f, 1.0f)
            val color = (0xFF shl 24) or (rgb and 0x00FFFFFF)
            val vertexConsumer = ItemRenderer.getFoilBuffer(
                buffer,
                RenderType.entityTranslucentEmissive(getTextureLocation(entity)),
                false,
                true
            )
            parentModel.renderToBuffer(
                poseStack,
                vertexConsumer,
                packedLight,
                getOverlayCoords(entity, 0f),
                color
            )
        }
    }

    private inner class NamedRenderEffectLayer : RenderLayer<TrainingDummyEntity, TrainingDummyModel>(this@TrainingDummyRenderer), DummyManagedLayer {
        override fun render(
            poseStack: PoseStack,
            buffer: MultiBufferSource,
            packedLight: Int,
            entity: TrainingDummyEntity,
            limbSwing: Float,
            limbSwingAmount: Float,
            partialTick: Float,
            ageInTicks: Float,
            netHeadYaw: Float,
            headPitch: Float
        ) {
            if (entity.getSecretAnimMode() == 2) return
            val effect = entity.customName?.string ?: return
            val renderType = when {
                effect.equals("-endGateway-", ignoreCase = true) -> RenderType.endGateway()
                effect.equals("-entityGlint-", ignoreCase = true) -> RenderType.entityGlint()
                effect.equals("-translucent-", ignoreCase = true) -> RenderType.entityTranslucent(getTextureLocation(entity))
                effect.equals("-lightning-", ignoreCase = true) -> RenderType.lightning()
                else -> return
            }
            parentModel.renderToBuffer(
                poseStack,
                buffer.getBuffer(renderType),
                packedLight,
                getOverlayCoords(entity, 0f),
                -1
            )
        }
    }

    companion object {
        private val loggedFailedExternalLayers = ConcurrentHashMap.newKeySet<String>()

        val DUMMY_TEXTURE: ResourceLocation = ResourceLocation.fromNamespaceAndPath(
            TrainingDummyMod.ID,
            "textures/entity/training_dummy.png"
        )
    }
}
