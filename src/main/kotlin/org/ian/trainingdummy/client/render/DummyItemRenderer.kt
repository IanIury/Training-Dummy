package org.ian.trainingdummy.client.render

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemDisplayContext
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.item.DummyItemData
import org.ian.trainingdummy.platform.item.TrainingDummyItem
import org.ian.trainingdummy.platform.registry.ModDataComponents
import org.ian.trainingdummy.platform.registry.ModEntities

/**
 * Custom 3D BlockEntityWithoutLevelRenderer for TrainingDummyItem (Base & Upgraded).
 * Renders the real 3D TrainingDummyModel in hand, on ground, and in GUI slots,
 * wearing any armor, weapons, shield, and custom name stored inside ModDataComponents.DUMMY_DATA.
 */
class DummyItemRenderer : BlockEntityWithoutLevelRenderer(
    Minecraft.getInstance().blockEntityRenderDispatcher,
    Minecraft.getInstance().entityModels
) {
    private var cachedDummy: TrainingDummyEntity? = null
    private var cachedLevel: Level? = null
    private var renderDepth: Int = 0

    override fun renderByItem(
        stack: ItemStack,
        displayContext: ItemDisplayContext,
        poseStack: PoseStack,
        bufferSource: MultiBufferSource,
        packedLight: Int,
        packedOverlay: Int
    ) {
        if (renderDepth >= 3) return
        val mc = Minecraft.getInstance()
        val level = mc.level ?: return

        val dummy = getOrCreateDummy(level) ?: return
        renderDepth++
        try {
            resetDummyState(dummy)

            val itemTier = (stack.item as? TrainingDummyItem)?.initialTier ?: DummyTier.BASE
            val data: DummyItemData? = stack.get(ModDataComponents.DUMMY_DATA)
            if (data != null) {
                val resolvedTier = if (data.tier == DummyTier.BASE && itemTier != DummyTier.BASE) itemTier else data.tier
                dummy.applyItemData(data.copy(tier = resolvedTier))
            } else {
                dummy.applyConfig(DummyConfig(tier = itemTier))
            }

            if (stack.has(DataComponents.CUSTOM_NAME)) {
                dummy.customName = stack.hoverName
            }

            dummy.yBodyRot = 0f
            dummy.yBodyRotO = 0f
            dummy.yRot = 0f
            dummy.yRotO = 0f
            dummy.yHeadRot = 0f
            dummy.yHeadRotO = 0f
            dummy.xRot = 0f
            dummy.xRotO = 0f
            dummy.hurtTime = 0

            poseStack.pushPose()
            poseStack.translate(0.5, 0.04, 0.5)
            poseStack.scale(0.47f, 0.47f, 0.47f)

            val dispatcher = mc.entityRenderDispatcher
            dispatcher.setRenderShadow(false)
            try {
                dispatcher.render(dummy, 0.0, 0.0, 0.0, 0f, 1.0f, poseStack, bufferSource, packedLight)
            } finally {
                dispatcher.setRenderShadow(true)
            }
            poseStack.popPose()
        } finally {
            renderDepth--
        }
    }

    private fun getOrCreateDummy(level: Level): TrainingDummyEntity? {
        val existing = cachedDummy
        if (existing != null && cachedLevel === level) {
            return existing
        }
        val created = ModEntities.TRAINING_DUMMY.create(level) ?: return null
        created.visualAnim.initialSpawnChecked = true
        cachedDummy = created
        cachedLevel = level
        return created
    }

    private fun resetDummyState(dummy: TrainingDummyEntity) {
        for (slot in EquipmentSlot.entries) {
            if (slot.type == EquipmentSlot.Type.HAND || slot.type == EquipmentSlot.Type.HUMANOID_ARMOR) {
                dummy.setItemSlot(slot, ItemStack.EMPTY)
            }
        }
        dummy.applyCurioRecords(emptyList())
        dummy.customName = null
        dummy.visualAnim.initialSpawnChecked = true
        dummy.visualAnim.spawnRequested = false
        dummy.visualAnim.spawnActive = false
        dummy.visualAnim.hitRequested = false
        dummy.visualAnim.hitActive = false
        dummy.visualAnim.maceRequested = false
        dummy.visualAnim.maceActive = false
    }
}
