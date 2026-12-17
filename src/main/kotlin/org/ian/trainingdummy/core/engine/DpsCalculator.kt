package org.ian.trainingdummy.core.engine

import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.HitRecord
import kotlin.math.max
import kotlin.math.min

/**
 * Pure real-time DPS engine with configurable rolling window and automatic inactivity reset.
 */
class DpsCalculator(
    windowMs: Long = 5000L,
    inactivityResetMs: Long = 5000L
) {
    var windowMs: Long = windowMs.coerceIn(1000L, 60_000L)
        private set
    var inactivityResetMs: Long = inactivityResetMs.coerceIn(1000L, 120_000L)
        private set

    private val windowHits = ArrayDeque<HitRecord>()
    private var startTimeMs: Long = 0L
    private var lastHitTimeMs: Long = 0L
    private var totalDamage: Double = 0.0
    private var totalRawDamage: Double = 0.0
    private var totalMitigatedDamage: Double = 0.0
    private var hitCount: Int = 0
    private var peakDps: Double = 0.0
    private var highestHit: Double = 0.0
    private var lastHitDamage: Double = 0.0

    var currentSession: DpsSession = DpsSession.EMPTY
        private set

    fun updateSettings(windowMs: Long, inactivityResetMs: Long) {
        this.windowMs = windowMs.coerceIn(1000L, 60_000L)
        this.inactivityResetMs = inactivityResetMs.coerceIn(1000L, 120_000L)
    }

    fun recordHit(hit: HitRecord): DpsSession {
        if (hitCount > 0 && (hit.timestampMs - lastHitTimeMs) >= inactivityResetMs) {
            reset()
        }

        if (hitCount == 0) {
            startTimeMs = hit.timestampMs
        }

        lastHitTimeMs = hit.timestampMs
        hitCount += 1
        totalDamage += hit.finalDamage
        totalRawDamage += hit.preMitigationDamage
        totalMitigatedDamage += hit.mitigatedDamage
        lastHitDamage = hit.finalDamage
        if (hit.finalDamage > highestHit) {
            highestHit = hit.finalDamage
        }

        windowHits.addLast(hit)
        pruneWindow(hit.timestampMs)

        val combatDurationSec = ((lastHitTimeMs - startTimeMs) / 1000.0).coerceAtLeast(0.0)
        val effectiveAvgDurationSec = max(1.0, combatDurationSec)
        val averageDps = totalDamage / effectiveAvgDurationSec

        val windowSeconds = windowMs / 1000.0
        val effectiveWindowSec = if (combatDurationSec < 1.0) 1.0 else min(windowSeconds, combatDurationSec)
        val windowDamage = windowHits.sumOf { it.finalDamage }
        val currentWindowDps = windowDamage / effectiveWindowSec

        peakDps = max(peakDps, max(currentWindowDps, averageDps))

        currentSession = DpsSession(
            isActive = true,
            startTimeMs = startTimeMs,
            lastHitTimeMs = lastHitTimeMs,
            totalDamage = totalDamage,
            totalRawDamage = totalRawDamage,
            totalMitigatedDamage = totalMitigatedDamage,
            hitCount = hitCount,
            currentWindowDps = currentWindowDps,
            averageDps = averageDps,
            peakDps = peakDps,
            highestHit = highestHit,
            lastHitDamage = lastHitDamage,
            combatDurationSeconds = combatDurationSec,
            idleRemainingSeconds = inactivityResetMs / 1000.0
        )
        return currentSession
    }

    /**
     * Advances idle timer; resets session automatically if inactivity threshold is reached.
     * @return true if the session was reset due to inactivity.
     */
    fun tick(nowMs: Long): Boolean {
        if (hitCount == 0) return false
        val elapsedIdleMs = (nowMs - lastHitTimeMs).coerceAtLeast(0L)
        if (elapsedIdleMs >= inactivityResetMs) {
            reset()
            return true
        }

        pruneWindow(nowMs)
        val combatDurationSec = ((nowMs - startTimeMs) / 1000.0).coerceAtLeast(0.0)
        val windowSeconds = windowMs / 1000.0
        val effectiveWindowSec = if (combatDurationSec < 1.0) 1.0 else min(windowSeconds, combatDurationSec)
        val windowDamage = windowHits.sumOf { it.finalDamage }
        val currentWindowDps = windowDamage / effectiveWindowSec
        val remainingSec = ((inactivityResetMs - elapsedIdleMs) / 1000.0).coerceAtLeast(0.0)

        currentSession = currentSession.copy(
            currentWindowDps = currentWindowDps,
            combatDurationSeconds = combatDurationSec,
            idleRemainingSeconds = remainingSec
        )
        return false
    }

    fun reset() {
        windowHits.clear()
        startTimeMs = 0L
        lastHitTimeMs = 0L
        totalDamage = 0.0
        totalRawDamage = 0.0
        totalMitigatedDamage = 0.0
        hitCount = 0
        peakDps = 0.0
        highestHit = 0.0
        lastHitDamage = 0.0
        currentSession = DpsSession.EMPTY
    }

    private fun pruneWindow(referenceMs: Long) {
        val cutoff = referenceMs - windowMs
        while (windowHits.isNotEmpty() && windowHits.first().timestampMs < cutoff) {
            windowHits.removeFirst()
        }
    }
}
