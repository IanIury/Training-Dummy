package org.ian.trainingdummy.core.engine

import kotlin.math.min

/**
 * Pure armor-set survivability calculator matching Minecraft 1.21.1 CombatRules
 * for the 4 equipped armor slots ONLY (ignoring potions, extra attributes, offhand shield, and relics).
 */
object TankArmorCalculator {
    const val STANDARD_PLAYER_MAX_HP: Double = 20.0
    const val TARGET_MAX_SURVIVAL_DAMAGE: Double = 19.0 // Leaves 1 HP remaining on 20 HP player

    fun computeFinalDamage(
        rawDamage: Double,
        armorPoints: Double,
        armorToughness: Double,
        protectionEpf: Double
    ): Double {
        if (rawDamage <= 0.0) return 0.0
        val armor = armorPoints.coerceAtLeast(0.0)
        val toughness = armorToughness.coerceAtLeast(0.0)
        val epf = protectionEpf.coerceIn(0.0, 20.0)

        val f = 2.0 + toughness / 4.0
        val effArmor = (armor - rawDamage / f).coerceIn(min(armor * 0.2, 20.0), 20.0)
        val afterArmor = rawDamage * (1.0 - effArmor / 25.0)
        return afterArmor * (1.0 - epf / 25.0)
    }

    /**
     * Binary-searches the maximum single-hit raw damage that an armor set absorbs
     * while keeping a standard 20 HP player alive with 1 HP (finalDamage <= 19.0).
     */
    fun maxTankableRawDamage(
        armorPoints: Double,
        armorToughness: Double,
        protectionEpf: Double,
        targetFinalDamage: Double = TARGET_MAX_SURVIVAL_DAMAGE
    ): Double {
        if (targetFinalDamage <= 0.0) return 0.0
        var low = 0.0
        var high = targetFinalDamage
        while (
            computeFinalDamage(high, armorPoints, armorToughness, protectionEpf) < targetFinalDamage &&
            high < 10_000_000.0
        ) {
            high *= 2.0
        }
        repeat(64) {
            val mid = (low + high) * 0.5
            val dmg = computeFinalDamage(mid, armorPoints, armorToughness, protectionEpf)
            if (dmg <= targetFinalDamage) {
                low = mid
            } else {
                high = mid
            }
        }
        return low
    }
}
