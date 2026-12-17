package org.ian.trainingdummy.core.engine

/**
 * Per-source-type cooldown tracker for continuous passive/environmental damage
 * (e.g. cactus, fire, lava, magma hotFloor, suffocation, drowning, cramming).
 *
 * Player/entity/projectile/explosion attacks bypass i-frames completely, while
 * passive environmental sources without an attacker are throttled to a 10-tick (0.5s)
 * interval per damage source type so they do not flood DPS or hit history at 20 Hz.
 */
class EnvironmentalDamageCooldown(
    private val cooldownTicks: Long = DEFAULT_COOLDOWN_TICKS
) {
    private val lastAllowedTickBySource = HashMap<String, Long>()

    fun shouldAllow(sourceTypeId: String, currentTick: Long): Boolean {
        val key = sourceTypeId.ifBlank { "generic" }
        val prev = lastAllowedTickBySource[key]
        if (prev != null && (currentTick - prev) in 0 until cooldownTicks) {
            return false
        }
        lastAllowedTickBySource[key] = currentTick
        return true
    }

    fun clear() {
        lastAllowedTickBySource.clear()
    }

    companion object {
        const val DEFAULT_COOLDOWN_TICKS: Long = 10L
    }
}
