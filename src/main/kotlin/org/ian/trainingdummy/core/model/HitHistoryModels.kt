package org.ian.trainingdummy.core.model

/**
 * Compact volatile RAM entry representing a hit (or grouped identical hits xN) received by a Dummy.
 */
data class HitHistoryEntry(
    val finalDamage: Double,
    val rawDamage: Double,
    val weapon: WeaponDescriptor,
    val damageTypeId: String,
    val damageTypeName: String,
    val damageCategory: DamageCategory,
    val isCritical: Boolean = false,
    val wasBlockedByShield: Boolean = false,
    val count: Int = 1,
    val lastTimestampMs: Long = 0L
) {
    val groupKey: String
        get() = computeGroupKey(finalDamage, weapon, damageTypeId)

    companion object {
        fun computeGroupKey(
            finalDamage: Double,
            weapon: WeaponDescriptor,
            damageTypeId: String
        ): String {
            val scaled = kotlin.math.round(finalDamage * 1000.0).toLong()
            return "$scaled|${weapon.itemId}|${weapon.displayName}|$damageTypeId"
        }

        fun fromHit(hit: HitRecord): HitHistoryEntry = HitHistoryEntry(
            finalDamage = hit.finalDamage,
            rawDamage = hit.preMitigationDamage,
            weapon = hit.weapon,
            damageTypeId = hit.breakdown.damageType.id,
            damageTypeName = hit.breakdown.damageType.displayName,
            damageCategory = hit.breakdown.damageType.category,
            isCritical = hit.breakdown.isCritical,
            wasBlockedByShield = hit.breakdown.wasBlockedByShield,
            count = 1,
            lastTimestampMs = hit.timestampMs
        )
    }
}
