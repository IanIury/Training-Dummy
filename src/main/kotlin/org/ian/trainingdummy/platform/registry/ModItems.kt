package org.ian.trainingdummy.platform.registry

import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.Item
import net.neoforged.neoforge.registries.DeferredRegister
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.item.DummyLinkerItem
import org.ian.trainingdummy.platform.item.DummyUpgradeItem
import org.ian.trainingdummy.platform.item.TrainingDummyItem
import thedarkcolour.kotlinforforge.neoforge.forge.getValue

object ModItems {
    val REGISTRY: DeferredRegister.Items = DeferredRegister.createItems(TrainingDummyMod.ID)

    val TRAINING_DUMMY: TrainingDummyItem by REGISTRY.register("training_dummy") { ->
        TrainingDummyItem(Item.Properties().stacksTo(16), DummyTier.BASE)
    }

    val UPGRADED_TRAINING_DUMMY: TrainingDummyItem by REGISTRY.register("upgraded_training_dummy") { ->
        TrainingDummyItem(Item.Properties().stacksTo(16), DummyTier.UPGRADED)
    }

    val DUMMY_UPGRADE: DummyUpgradeItem by REGISTRY.register("dummy_upgrade") { ->
        DummyUpgradeItem(Item.Properties().stacksTo(16))
    }

    val DUMMY_LINKER: DummyLinkerItem by REGISTRY.register("dummy_linker") { ->
        DummyLinkerItem(Item.Properties().stacksTo(1))
    }

    val DISPLAY_BLOCK: BlockItem by REGISTRY.register("display_block") { ->
        BlockItem(ModBlocks.DISPLAY_BLOCK, Item.Properties())
    }

    val DUMMY_MANAGEMENT_BLOCK: BlockItem by REGISTRY.register("dummy_management_block") { ->
        BlockItem(ModBlocks.DUMMY_MANAGEMENT_BLOCK, Item.Properties())
    }
}
