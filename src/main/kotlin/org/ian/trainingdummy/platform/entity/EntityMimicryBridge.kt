package org.ian.trainingdummy.platform.entity

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.EntityTypeTags
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import org.ian.trainingdummy.core.model.EntityMimicryProfile

/**
 * Bridges pure EntityMimicryProfile definitions with Minecraft 1.21.1 EntityType and EntityTypeTags.
 * Used safely by EntityPredicateMixin and TrainingDummyEntity without altering rendering or serialization.
 */
object EntityMimicryBridge {

    @JvmStatic
    fun resolveEffectiveEntityType(entity: Entity): EntityType<*> {
        if (entity is TrainingDummyEntity) {
            val mimicked = entity.resolveMimickedEntityType()
            if (mimicked != null) {
                return mimicked
            }
        }
        return entity.type
    }

    fun resolveEntityType(entityTypeId: String): EntityType<*>? {
        if (entityTypeId.isBlank() || entityTypeId == EntityMimicryProfile.DEFAULT_ID) {
            return null
        }
        val rl = ResourceLocation.tryParse(entityTypeId) ?: return null
        if (!BuiltInRegistries.ENTITY_TYPE.containsKey(rl)) {
            return null
        }
        return BuiltInRegistries.ENTITY_TYPE.get(rl)
    }

    fun buildProfile(entityTypeId: String): EntityMimicryProfile {
        val type = resolveEntityType(entityTypeId) ?: return EntityMimicryProfile.NONE
        val id = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString()
        val displayName = type.description.string
        val tags = BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).tags()
            .map { it.location().toString() }
            .toList()
            .toSet()
        val category = inferCategory(type)
        return EntityMimicryProfile(
            entityTypeId = id,
            displayName = displayName,
            creatureCategory = category,
            tags = tags
        )
    }

    fun inferCategory(type: EntityType<*>): String = when {
        type.`is`(EntityTypeTags.UNDEAD) || type.`is`(EntityTypeTags.SENSITIVE_TO_SMITE) -> "undead"
        type.`is`(EntityTypeTags.ARTHROPOD) || type.`is`(EntityTypeTags.SENSITIVE_TO_BANE_OF_ARTHROPODS) -> "arthropod"
        type.`is`(EntityTypeTags.ILLAGER) -> "illager"
        type.`is`(EntityTypeTags.AQUATIC) || type.`is`(EntityTypeTags.SENSITIVE_TO_IMPALING) -> "aquatic"
        else -> "custom"
    }

    fun commonPresets(): List<EntityMimicryProfile> {
        val ids = listOf(
            EntityMimicryProfile.DEFAULT_ID,
            "minecraft:zombie",
            "minecraft:skeleton",
            "minecraft:wither_skeleton",
            "minecraft:spider",
            "minecraft:cave_spider",
            "minecraft:pillager",
            "minecraft:guardian",
            "minecraft:creeper",
            "minecraft:enderman",
            "minecraft:iron_golem",
            "minecraft:warden"
        )
        return ids.map { buildProfile(it) }
    }
}
