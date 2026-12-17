package org.ian.trainingdummy.platform.registry

import net.minecraft.core.registries.Registries
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MobCategory
import net.neoforged.neoforge.registries.DeferredRegister
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import thedarkcolour.kotlinforforge.neoforge.forge.getValue

object ModEntities {
    val REGISTRY: DeferredRegister<EntityType<*>> =
        DeferredRegister.create(Registries.ENTITY_TYPE, TrainingDummyMod.ID)

    val TRAINING_DUMMY: EntityType<TrainingDummyEntity> by REGISTRY.register("training_dummy") { ->
        EntityType.Builder.of(::TrainingDummyEntity, MobCategory.MISC)
            .sized(0.65f, 2.125f)
            .clientTrackingRange(10)
            .updateInterval(2)
            .build("training_dummy")
    }
}
