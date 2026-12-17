package org.ian.trainingdummy.core.model

import java.util.Locale
import kotlin.math.abs

/**
 * Pure number formatter for telemetry, floating damage numbers, and rankings.
 * Compacts huge numbers (K, M, B, T, or compact scientific notation like 3.40e38)
 * to prevent text overflow while preserving exact formatting for inspectors and tooltips.
 */
object NumberFormatter {

    fun formatCompact(value: Double, decimals: Int = 1, compactThreshold: Double = 10_000.0): String {
        if (value.isNaN()) return "NaN"
        if (value.isInfinite()) return if (value > 0.0) "∞" else "-∞"

        val absVal = abs(value)
        if (absVal < compactThreshold) {
            return String.format(Locale.US, "%.${decimals}f", value)
        }

        val sign = if (value < 0.0) "-" else ""
        return when {
            absVal >= 1e15 -> {
                val sci = String.format(Locale.US, "%.2e", absVal)
                    .replace("e+", "e")
                "$sign$sci"
            }
            absVal >= 1e12 -> "$sign${trimCompact(absVal / 1e12)}T"
            absVal >= 1e9 -> "$sign${trimCompact(absVal / 1e9)}B"
            absVal >= 1e6 -> "$sign${trimCompact(absVal / 1e6)}M"
            else -> "$sign${trimCompact(absVal / 1e3)}K"
        }
    }

    fun formatExact(value: Double, decimals: Int = 1): String {
        if (value.isNaN()) return "NaN"
        if (value.isInfinite()) return if (value > 0.0) "∞" else "-∞"
        return String.format(Locale.US, "%.${decimals}f", value)
    }

    fun formatSigned(value: Double, decimals: Int = 1): String {
        if (value.isNaN()) return "NaN"
        if (value.isInfinite()) return if (value > 0.0) "+∞" else "-∞"
        val formatted = formatCompact(value, decimals)
        return if (value >= 0.0) "+$formatted" else formatted
    }

    private fun trimCompact(scaled: Double): String {
        val raw = when {
            scaled >= 100.0 -> String.format(Locale.US, "%.0f", scaled)
            scaled >= 10.0 -> String.format(Locale.US, "%.1f", scaled)
            else -> String.format(Locale.US, "%.2f", scaled)
        }
        return if ('.' in raw) raw.trimEnd('0').trimEnd('.') else raw
    }
}
