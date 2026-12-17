package org.ian.trainingdummy.platform.registry

import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.neoforged.neoforge.registries.DeferredRegister
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.block.DisplayBlock
import org.ian.trainingdummy.platform.block.DummyManagementBlock
import thedarkcolour.kotlinforforge.neoforge.forge.getValue

object ModBlocks {
    val REGISTRY: DeferredRegister.Blocks = DeferredRegister.createBlocks(TrainingDummyMod.ID)

    val DISPLAY_BLOCK: DisplayBlock by REGISTRY.register("display_block") { ->
        DisplayBlock(
            BlockBehaviour.Properties.of()
                .strength(2.5f)
                .sound(SoundType.METAL)
                .noOcclusion()
        )
    }

    val DUMMY_MANAGEMENT_BLOCK: DummyManagementBlock by REGISTRY.register("dummy_management_block") { ->
        DummyManagementBlock(
            BlockBehaviour.Properties.of()
                .strength(2.5f)
                .sound(SoundType.METAL)
        )
    }
}
