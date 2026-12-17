package org.ian.trainingdummy.core.engine

import org.ian.trainingdummy.core.model.ComparisonSnapshot
import org.ian.trainingdummy.core.model.ComparisonSortMetric
import org.ian.trainingdummy.core.model.DamageCategory
import org.ian.trainingdummy.core.model.DamageStep
import org.ian.trainingdummy.core.model.DamageStepType
import org.ian.trainingdummy.core.model.DamageTypeDescriptor
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.WeaponComparisonEntry
import org.ian.trainingdummy.core.model.WeaponDescriptor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Side-by-side comparison engine for melee and ranged/projectile weapons.
 */
class ComparisonEngine(
    private val maxTrackedWeapons: Int = 10,
    private val sessionGapResetMs: Long = 15_000L
) {
    private class WeaponAccumulator(
        val weaponKey: String,
        var weapon: WeaponDescriptor
    ) {
        val damages = mutableListOf<Double>()
        var firstHitMs: Long = 0L
        var lastHitMs: Long = 0L
        var totalDamage: Double = 0.0
        var minHit: Double = Double.POSITIVE_INFINITY
        var maxHit: Double = 0.0
        var critCount: Int = 0
        var projectileCount: Int = 0
        var totalProjectileDistance: Double = 0.0
        var totalProjectileSpeedBps: Double = 0.0

        fun addHit(hit: HitRecord, gapResetMs: Long) {
            if (damages.isNotEmpty() && (hit.timestampMs - lastHitMs) >= gapResetMs) {
                resetForNewBurst(hit)
            }
            if (damages.isEmpty()) {
                firstHitMs = hit.timestampMs
            }
            lastHitMs = hit.timestampMs
            weapon = hit.weapon
            val dmg = hit.finalDamage
            damages.add(dmg)
            totalDamage += dmg
            if (dmg < minHit) minHit = dmg
            if (dmg > maxHit) maxHit = dmg
            if (hit.breakdown.isCritical) critCount += 1

            hit.projectileMetrics?.let { pm ->
                projectileCount += 1
                totalProjectileDistance += pm.distanceBlocks
                totalProjectileSpeedBps += pm.impactSpeedBlocksPerSecond
            }
        }

        private fun resetForNewBurst(seed: HitRecord) {
            damages.clear()
            firstHitMs = seed.timestampMs
            lastHitMs = seed.timestampMs
            totalDamage = 0.0
            minHit = Double.POSITIVE_INFINITY
            maxHit = 0.0
            critCount = 0
            projectileCount = 0
            totalProjectileDistance = 0.0
            totalProjectileSpeedBps = 0.0
        }

        fun toEntry(): WeaponComparisonEntry {
            val count = damages.size
            val mean = if (count > 0) totalDamage / count else 0.0
            val variance = if (count > 1) {
                damages.sumOf { d ->
                    val diff = d - mean
                    diff * diff
                } / count
            } else {
                0.0
            }
            val stdDev = sqrt(variance)
            val consistency = if (count <= 1 || mean <= 0.0) {
                100.0
            } else {
                (100.0 * (1.0 - (stdDev / mean))).coerceIn(0.0, 100.0)
            }
            val spanSeconds = max(1.0, (lastHitMs - firstHitMs) / 1000.0)
            val dps = totalDamage / spanSeconds

            return WeaponComparisonEntry(
                weaponKey = weaponKey,
                weapon = weapon,
                hitCount = count,
                totalDamage = totalDamage,
                averageDamagePerHit = mean,
                minHit = if (count > 0) minHit else 0.0,
                maxHit = maxHit,
                standardDeviation = stdDev,
                consistencyScore = consistency,
                dps = dps,
                critRate = if (count > 0) critCount.toDouble() / count else 0.0,
                averageProjectileDistance = if (projectileCount > 0) totalProjectileDistance / projectileCount else null,
                averageProjectileSpeedBps = if (projectileCount > 0) totalProjectileSpeedBps / projectileCount else null,
                lastUsedTimestampMs = lastHitMs
            )
        }
    }

    private val accumulators = linkedMapOf<String, WeaponAccumulator>()
    var sortMetric: ComparisonSortMetric = ComparisonSortMetric.DPS

    fun weaponKeyFor(weapon: WeaponDescriptor): String =
        "${weapon.itemId}|${weapon.displayName}"

    fun recordHit(hit: HitRecord): ComparisonSnapshot {
        val key = weaponKeyFor(hit.weapon)
        val existing = accumulators[key]
        if (existing == null && accumulators.size >= maxTrackedWeapons) {
            val oldestKey = accumulators.values.minByOrNull { it.lastHitMs }?.weaponKey
            if (oldestKey != null) {
                accumulators.remove(oldestKey)
            }
        }
        val acc = accumulators.getOrPut(key) { WeaponAccumulator(key, hit.weapon) }
        acc.addHit(hit, sessionGapResetMs)
        return snapshot()
    }

    fun removeWeapon(weaponKey: String): ComparisonSnapshot {
        accumulators.remove(weaponKey)
        return snapshot()
    }

    fun clear(): ComparisonSnapshot {
        accumulators.clear()
        return ComparisonSnapshot.EMPTY
    }

    fun snapshot(sortBy: ComparisonSortMetric = sortMetric): ComparisonSnapshot {
        if (accumulators.isEmpty()) return ComparisonSnapshot.EMPTY
        val rawEntries = accumulators.values.map { it.toEntry() }
        val sorted = when (sortBy) {
            ComparisonSortMetric.DPS -> rawEntries.sortedByDescending { it.dps }
            ComparisonSortMetric.AVERAGE_HIT -> rawEntries.sortedByDescending { it.averageDamagePerHit }
            ComparisonSortMetric.MAX_HIT -> rawEntries.sortedByDescending { it.maxHit }
            ComparisonSortMetric.CONSISTENCY -> rawEntries.sortedByDescending { it.consistencyScore }
        }
        return ComparisonSnapshot(
            entries = sorted,
            sortMetric = sortBy,
            bestByDpsKey = rawEntries.maxByOrNull { it.dps }?.weaponKey,
            bestByAvgHitKey = rawEntries.maxByOrNull { it.averageDamagePerHit }?.weaponKey,
            bestByMaxHitKey = rawEntries.maxByOrNull { it.maxHit }?.weaponKey,
            bestByConsistencyKey = rawEntries.maxByOrNull { it.consistencyScore }?.weaponKey
        )
    }

    companion object {
        val DEFAULT_UNARMED_BASELINE_HIT: HitRecord by lazy {
            HitRecord(
                hitId = -1L,
                timestampMs = 0L,
                attackerId = "baseline",
                attackerName = "Baseline",
                weapon = WeaponDescriptor(
                    itemId = "minecraft:air",
                    displayName = "Unarmed (Baseline)",
                    categories = setOf("unarmed"),
                    isRanged = false
                ),
                breakdown = DamageBreakdownValidator.build(
                    rawDamage = 1.0,
                    steps = listOf(DamageStep(DamageStepType.RAW_BASE, "Base", 1.0)),
                    damageType = DamageTypeDescriptor("minecraft:player_attack", "Player Attack", DamageCategory.PHYSICAL),
                    explicitPreMitigationDamage = 1.0,
                    explicitFinalDamage = 1.0
                )
            )
        }

        /**
         * Sequential sliding window of the last 2 hits `[currentHit, previousHit]`:
         * - 1st hit: `[hit]`
         * - Nth hit (N >= 2): `[hitN, hitN_minus_1]`
         */
        fun updateSlidingComparisonPair(existing: List<HitRecord>, incoming: HitRecord): List<HitRecord> {
            return if (existing.isEmpty()) {
                listOf(incoming)
            } else {
                listOf(incoming, existing[0])
            }
        }

        /**
         * Resolves `[left = currentHit, right = previousHit ?: Unarmed 1.0 Baseline]`.
         */
        fun resolveSlidingPairWithBaseline(pair: List<HitRecord>): Pair<HitRecord, HitRecord>? {
            if (pair.isEmpty()) return null
            val current = pair[0]
            val previous = pair.getOrNull(1) ?: DEFAULT_UNARMED_BASELINE_HIT
            return current to previous
        }
    }
}
