package org.ian.trainingdummy.platform.registry

import net.minecraft.core.registries.Registries
import net.minecraft.world.level.block.entity.BlockEntityType
import net.neoforged.neoforge.registries.DeferredRegister
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.block.DisplayBlockEntity
import org.ian.trainingdummy.platform.block.DummyManagementBlockEntity
import thedarkcolour.kotlinforforge.neoforge.forge.getValue

object ModBlockEntities {
    val REGISTRY: DeferredRegister<BlockEntityType<*>> =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, TrainingDummyMod.ID)

    @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
    val DISPLAY_BLOCK_ENTITY: BlockEntityType<DisplayBlockEntity> by REGISTRY.register("display_block") { ->
        BlockEntityType.Builder.of(::DisplayBlockEntity, ModBlocks.DISPLAY_BLOCK).build(null)
    }

    @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS")
    val DUMMY_MANAGEMENT_BLOCK_ENTITY: BlockEntityType<DummyManagementBlockEntity> by REGISTRY.register("dummy_management_block") { ->
        BlockEntityType.Builder.of(::DummyManagementBlockEntity, ModBlocks.DUMMY_MANAGEMENT_BLOCK).build(null)
    }
}
