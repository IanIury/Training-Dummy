package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.model.NumberFormatter
import kotlin.test.Test
import kotlin.test.assertEquals

class NumberFormatterTest {

    @Test
    fun `formatCompact preserves normal combat numbers and compacts large suffixes`() {
        assertEquals("0.0", NumberFormatter.formatCompact(0.0))
        assertEquals("999.9", NumberFormatter.formatCompact(999.9))
        assertEquals("9999.0", NumberFormatter.formatCompact(9999.0))
        assertEquals("12.5K", NumberFormatter.formatCompact(12_500.0))
        assertEquals("1.5M", NumberFormatter.formatCompact(1_500_000.0))
        assertEquals("2.75B", NumberFormatter.formatCompact(2_750_000_000.0))
        assertEquals("4.2T", NumberFormatter.formatCompact(4_200_000_000_000.0))
        assertEquals("3.40e38", NumberFormatter.formatCompact(3.4028235e38))
        assertEquals("-12.5K", NumberFormatter.formatCompact(-12_500.0))
    }

    @Test
    fun `formatCompact handles NaN and Infinity cleanly`() {
        assertEquals("NaN", NumberFormatter.formatCompact(Double.NaN))
        assertEquals("∞", NumberFormatter.formatCompact(Double.POSITIVE_INFINITY))
        assertEquals("-∞", NumberFormatter.formatCompact(Double.NEGATIVE_INFINITY))
    }

    @Test
    fun `formatExact and formatSigned preserve precision and signs`() {
        assertEquals("340282346638528860000000000000000000000.0", NumberFormatter.formatExact(Float.MAX_VALUE.toDouble()))
        assertEquals("+12.5K", NumberFormatter.formatSigned(12_500.0))
        assertEquals("-6.5", NumberFormatter.formatSigned(-6.5))
        assertEquals("+∞", NumberFormatter.formatSigned(Double.POSITIVE_INFINITY))
    }
}
