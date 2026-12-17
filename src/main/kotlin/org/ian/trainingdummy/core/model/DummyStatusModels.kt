package org.ian.trainingdummy.core.model

/**
 * Pure status effect summary for UI inspection & tooltips.
 */
data class DummyEffectInfo(
    val effectId: String,
    val displayName: String,
    val modName: String,
    val amplifier: Int,
    val durationTicks: Int,
    val isBeneficial: Boolean = true
) {
    fun romanLevel(): String {
        val lvl = amplifier + 1
        return when (lvl) {
            1 -> "I"
            2 -> "II"
            3 -> "III"
            4 -> "IV"
            5 -> "V"
            6 -> "VI"
            7 -> "VII"
            8 -> "VIII"
            9 -> "IX"
            10 -> "X"
            else -> lvl.toString()
        }
    }

    fun formattedDuration(): String {
        if (durationTicks < 0) return "∞"
        val totalSec = durationTicks / 20
        val min = totalSec / 60
        val sec = totalSec % 60
        return "%d:%02d".format(min, sec)
    }
}

/**
 * Pure non-default entity attribute entry comparing Dummy current value against baseline default
 * (or mimicked entity baseline default when Mimicry is active).
 */
data class DummyAttributeDelta(
    val attributeId: String,
    val displayName: String,
    val modName: String,
    val defaultValue: Double,
    val currentValue: Double
) {
    val delta: Double get() = currentValue - defaultValue
}
