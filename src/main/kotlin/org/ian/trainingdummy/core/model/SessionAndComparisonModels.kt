package org.ian.trainingdummy.core.model

/**
 * Snapshot of real-time DPS tracking for a Training Dummy.
 */
data class DpsSession(
    val isActive: Boolean = false,
    val startTimeMs: Long = 0L,
    val lastHitTimeMs: Long = 0L,
    val totalDamage: Double = 0.0,
    val totalRawDamage: Double = 0.0,
    val totalMitigatedDamage: Double = 0.0,
    val hitCount: Int = 0,
    val currentWindowDps: Double = 0.0,
    val averageDps: Double = 0.0,
    val peakDps: Double = 0.0,
    val highestHit: Double = 0.0,
    val lastHitDamage: Double = 0.0,
    val combatDurationSeconds: Double = 0.0,
    val idleRemainingSeconds: Double = 0.0
) {
    companion object {
        val EMPTY = DpsSession()
    }
}

/**
 * Snapshot of continuous cumulative damage tracking for Accumulator mode.
 * Never auto-resets on inactivity — only resets via explicit Clean / Reset Stats.
 */
data class AccumulatorSession(
    val totalDamage: Double = 0.0,
    val totalRawDamage: Double = 0.0,
    val totalMitigatedDamage: Double = 0.0,
    val hitCount: Int = 0,
    val highestHit: Double = 0.0,
    val lastHitDamage: Double = 0.0,
    val firstHitTimeMs: Long = 0L,
    val lastHitTimeMs: Long = 0L
) {
    val hasData: Boolean
        get() = hitCount > 0 || totalDamage > 0.0

    val durationSeconds: Double
        get() = if (hitCount <= 1 || lastHitTimeMs <= firstHitTimeMs) 0.0
        else (lastHitTimeMs - firstHitTimeMs) / 1000.0

    val averageDps: Double
        get() = if (hitCount == 0) 0.0
        else totalDamage / kotlin.math.max(1.0, durationSeconds)

    val averageHit: Double
        get() = if (hitCount == 0) 0.0 else totalDamage / hitCount

    companion object {
        val EMPTY = AccumulatorSession()
    }
}

enum class ComparisonSortMetric {
    DPS,
    AVERAGE_HIT,
    MAX_HIT,
    CONSISTENCY
}

/**
 * Aggregated performance metrics for a single weapon (melee or ranged/projectile) in Comparison mode.
 */
data class WeaponComparisonEntry(
    val weaponKey: String,
    val weapon: WeaponDescriptor,
    val hitCount: Int,
    val totalDamage: Double,
    val averageDamagePerHit: Double,
    val minHit: Double,
    val maxHit: Double,
    val standardDeviation: Double,
    val consistencyScore: Double,
    val dps: Double,
    val critRate: Double,
    val averageProjectileDistance: Double? = null,
    val averageProjectileSpeedBps: Double? = null,
    val lastUsedTimestampMs: Long = 0L
)

/**
 * Side-by-side comparison state across tested weapons.
 */
data class ComparisonSnapshot(
    val entries: List<WeaponComparisonEntry> = emptyList(),
    val sortMetric: ComparisonSortMetric = ComparisonSortMetric.DPS,
    val bestByDpsKey: String? = null,
    val bestByAvgHitKey: String? = null,
    val bestByMaxHitKey: String? = null,
    val bestByConsistencyKey: String? = null
) {
    fun dpsDeltaPercentFromBest(weaponKey: String): Double {
        val bestDps = entries.firstOrNull { it.weaponKey == bestByDpsKey }?.dps ?: return 0.0
        val current = entries.firstOrNull { it.weaponKey == weaponKey }?.dps ?: return 0.0
        if (bestDps <= 0.0) return 0.0
        return ((current - bestDps) / bestDps) * 100.0
    }

    fun avgHitDeltaPercentFromBest(weaponKey: String): Double {
        val bestAvg = entries.firstOrNull { it.weaponKey == bestByAvgHitKey }?.averageDamagePerHit ?: return 0.0
        val current = entries.firstOrNull { it.weaponKey == weaponKey }?.averageDamagePerHit ?: return 0.0
        if (bestAvg <= 0.0) return 0.0
        return ((current - bestAvg) / bestAvg) * 100.0
    }

    companion object {
        val EMPTY = ComparisonSnapshot()
    }
}
