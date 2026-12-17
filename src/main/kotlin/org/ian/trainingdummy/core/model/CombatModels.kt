package org.ian.trainingdummy.core.model

/**
 * Exact distance and impact velocity metrics for projectile hits (arrows, tridents, modded projectiles).
 */
data class ProjectileMetrics(
    val projectileTypeId: String,
    val projectileDisplayName: String,
    val distanceBlocks: Double,
    val impactSpeedBlocksPerTick: Double,
    val flightDurationMs: Long = 0L,
    val isHeadshot: Boolean = false
) {
    val impactSpeedBlocksPerSecond: Double
        get() = impactSpeedBlocksPerTick * 20.0
}

/**
 * Pure descriptor for the weapon or item used to deal damage, including vanilla and modded tags
 * plus an optional serialized ItemStack payload (DataComponents/NBT) for exact icon rendering.
 */
data class WeaponDescriptor(
    val itemId: String,
    val displayName: String,
    val categories: Set<String> = emptySet(),
    val isRanged: Boolean = false,
    val serializedStackSnbt: String? = null
) {
    /**
     * Optional platform-layer cached ItemStack instance (kept out of primary constructor
     * so pure value equality/hashCode stay deterministic and core/ has zero Minecraft imports).
     */
    @Transient
    var platformItemStack: Any? = null

    fun withPlatformStack(stack: Any?): WeaponDescriptor = apply {
        platformItemStack = stack
    }

    fun matchesCategory(categoryFilter: String?): Boolean {
        if (categoryFilter.isNullOrBlank() || categoryFilter.equals("all", ignoreCase = true)) {
            return true
        }
        val normalized = categoryFilter.trim().lowercase()
        return categories.any { tag ->
            val t = tag.lowercase()
            t == normalized || t.endsWith(":$normalized") || t.endsWith("/$normalized")
        }
    }

    companion object {
        val UNARMED = WeaponDescriptor(
            itemId = "minecraft:air",
            displayName = "Unarmed",
            categories = setOf("unarmed"),
            isRanged = false
        )
    }
}

/**
 * Simulated entity identity and tags for Entity Mimicry (Smite, Bane of Arthropods, modded creature checks).
 */
data class EntityMimicryProfile(
    val entityTypeId: String,
    val displayName: String,
    val creatureCategory: String = "none",
    val tags: Set<String> = emptySet()
) {
    val isDefaultDummy: Boolean
        get() = entityTypeId == DEFAULT_ID

    companion object {
        const val DEFAULT_ID = "trainingdummy:default"

        val NONE = EntityMimicryProfile(
            entityTypeId = DEFAULT_ID,
            displayName = "Training Dummy",
            creatureCategory = "none",
            tags = emptySet()
        )
    }
}

/**
 * Strictly summarizes ONLY the 4 equipped armor slots (HEAD, CHEST, LEGS, FEET),
 * intentionally excluding potion effects, extra attributes, shields, and Curios/relics.
 */
data class PureArmorSetStats(
    val signature: String = "unarmored",
    val summaryLabel: String = "Sem Armadura",
    val armorPoints: Double = 0.0,
    val armorToughness: Double = 0.0,
    val protectionEpf: Double = 0.0
) {
    val hasArmor: Boolean
        get() = signature != "unarmored" && (armorPoints > 0.0 || armorToughness > 0.0 || protectionEpf > 0.0)
}

/**
 * Single captured combat event recorded by a Training Dummy.
 */
data class HitRecord(
    val hitId: Long,
    val timestampMs: Long,
    val attackerId: String,
    val attackerName: String,
    val weapon: WeaponDescriptor,
    val breakdown: DamageBreakdown,
    val dummyMaxHp: Double = 20.0,
    val projectileMetrics: ProjectileMetrics? = null,
    val mimickedEntity: EntityMimicryProfile = EntityMimicryProfile.NONE,
    val armorProfileSignature: String = "none",
    val pureArmorSet: PureArmorSetStats = PureArmorSetStats(),
    val dummyHasAnyEquipment: Boolean = false,
    val attackerEntityTypeId: String = "minecraft:player",
    val attackerIsPlayer: Boolean = true,
    val ownerName: String? = null
) {
    val finalDamage: Double get() = breakdown.finalDamage
    val preMitigationDamage: Double get() = breakdown.preMitigationDamage
    val mitigatedDamage: Double get() = breakdown.mitigatedDamage
    val survivedTankCheck: Boolean get() = finalDamage < dummyMaxHp
}
