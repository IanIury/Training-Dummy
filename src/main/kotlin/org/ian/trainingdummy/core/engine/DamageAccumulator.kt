package org.ian.trainingdummy.core.engine

import org.ian.trainingdummy.core.model.AccumulatorSession
import org.ian.trainingdummy.core.model.HitRecord
import kotlin.math.max

/**
 * Pure cumulative damage accumulator for continuous testing sessions.
 * Sums all received hits without inactivity timeout until explicitly cleared.
 */
class DamageAccumulator {

    var currentSession: AccumulatorSession = AccumulatorSession.EMPTY
        private set

    fun recordHit(hit: HitRecord): AccumulatorSession {
        val prev = currentSession
        val firstTs = if (prev.hitCount == 0) hit.timestampMs else prev.firstHitTimeMs
        val lastTs = max(firstTs, hit.timestampMs)
        currentSession = AccumulatorSession(
            totalDamage = prev.totalDamage + hit.finalDamage,
            totalRawDamage = prev.totalRawDamage + hit.preMitigationDamage,
            totalMitigatedDamage = prev.totalMitigatedDamage + hit.mitigatedDamage,
            hitCount = prev.hitCount + 1,
            highestHit = max(prev.highestHit, hit.finalDamage),
            lastHitDamage = hit.finalDamage,
            firstHitTimeMs = firstTs,
            lastHitTimeMs = lastTs
        )
        return currentSession
    }

    fun reset(): AccumulatorSession {
        currentSession = AccumulatorSession.EMPTY
        return currentSession
    }
}
