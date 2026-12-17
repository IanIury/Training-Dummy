package org.ian.trainingdummy.platform.registry

import net.minecraft.core.UUIDUtil
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.registries.Registries
import net.neoforged.neoforge.registries.DeferredRegister
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.item.DummyItemData
import thedarkcolour.kotlinforforge.neoforge.forge.getValue
import java.util.UUID

object ModDataComponents {
    val REGISTRY: DeferredRegister.DataComponents =
        DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TrainingDummyMod.ID)

    val LINKED_DUMMY_UUID: DataComponentType<UUID> by REGISTRY.registerComponentType("linked_dummy_uuid") { builder ->
        builder.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC)
    }

    val DUMMY_DATA: DataComponentType<DummyItemData> by REGISTRY.registerComponentType("dummy_data") { builder ->
        builder.persistent(DummyItemData.CODEC).networkSynchronized(DummyItemData.STREAM_CODEC)
    }
}
