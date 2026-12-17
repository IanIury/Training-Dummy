package org.ian.trainingdummy.core.engine

import kotlin.math.sqrt

/**
 * Pure geometry and range checks for event-driven Multiplayer HUD targeting
 * and fast HUD auto-hide when moving away from the attack spot.
 */
object HudTargetingEvaluator {

    const val MAX_OBSERVER_DISTANCE_BLOCKS = 16.0
    const val MAX_HUD_MOVE_DISTANCE_BLOCKS = 5.0
    const val MIN_LOOK_DOT_PRODUCT = 0.94

    fun isObserverLookingAtDummy(
        eyeX: Double,
        eyeY: Double,
        eyeZ: Double,
        lookX: Double,
        lookY: Double,
        lookZ: Double,
        targetX: Double,
        targetY: Double,
        targetZ: Double,
        wallOccluded: Boolean,
        directRayHit: Boolean = false,
        maxDistance: Double = MAX_OBSERVER_DISTANCE_BLOCKS,
        minDot: Double = MIN_LOOK_DOT_PRODUCT
    ): Boolean {
        if (wallOccluded) return false
        val dx = targetX - eyeX
        val dy = targetY - eyeY
        val dz = targetZ - eyeZ
        val distSq = dx * dx + dy * dy + dz * dz
        if (distSq > maxDistance * maxDistance) return false
        if (directRayHit) return true
        if (distSq < 1e-6) return true
        val invDist = 1.0 / sqrt(distSq)
        val lookLen = sqrt(lookX * lookX + lookY * lookY + lookZ * lookZ)
        if (lookLen < 1e-6) return false
        val invLook = 1.0 / lookLen
        val dot = (dx * invDist) * (lookX * invLook) +
            (dy * invDist) * (lookY * invLook) +
            (dz * invDist) * (lookZ * invLook)
        return dot >= minDot
    }

    fun hasMovedBeyondHudRange(
        anchorX: Double,
        anchorY: Double,
        anchorZ: Double,
        currentX: Double,
        currentY: Double,
        currentZ: Double,
        maxDistance: Double = MAX_HUD_MOVE_DISTANCE_BLOCKS
    ): Boolean {
        val dx = currentX - anchorX
        val dy = currentY - anchorY
        val dz = currentZ - anchorZ
        return (dx * dx + dy * dy + dz * dz) > (maxDistance * maxDistance)
    }
}
