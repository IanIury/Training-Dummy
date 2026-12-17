package org.ian.trainingdummy.core.engine

import org.ian.trainingdummy.core.model.HitHistoryEntry
import org.ian.trainingdummy.core.model.HitRecord
import kotlin.math.abs

/**
 * Fixed-capacity volatile RAM ring buffer for recent Training Dummy hits.
 * Keeps entries ordered from most-recent (index 0) to oldest, automatically evicting
 * the oldest entry when full, and deduplicating identical `(finalDamage, cause)` hits
 * by moving them to the top and incrementing their `xN` counter.
 */
class HitHistoryRingBuffer(capacity: Int = DEFAULT_CAPACITY) {

    val capacity: Int = capacity.coerceIn(MIN_CAPACITY, MAX_CAPACITY)
    private val buffer = Array<HitHistoryEntry?>(this.capacity) { null }
    private var size: Int = 0

    val currentSize: Int get() = size

    fun record(hit: HitRecord): List<HitHistoryEntry> {
        val incoming = HitHistoryEntry.fromHit(hit)
        val key = incoming.groupKey

        val existingIdx = findIndexByKey(key)
        if (existingIdx >= 0) {
            val existing = buffer[existingIdx]!!
            val updated = existing.copy(
                weapon = incoming.weapon,
                count = (existing.count + 1).coerceAtMost(999_999),
                lastTimestampMs = maxOf(existing.lastTimestampMs, incoming.lastTimestampMs),
                isCritical = incoming.isCritical || existing.isCritical,
                wasBlockedByShield = incoming.wasBlockedByShield
            )
            // Shift preceding items right by 1 so the grouped entry moves cleanly to index 0
            for (i in existingIdx downTo 1) {
                buffer[i] = buffer[i - 1]
            }
            buffer[0] = updated
        } else {
            val shiftMax = minOf(size, capacity - 1)
            for (i in shiftMax downTo 1) {
                buffer[i] = buffer[i - 1]
            }
            buffer[0] = incoming
            if (size < capacity) {
                size++
            }
        }
        return snapshot()
    }

    fun replaceAll(entries: List<HitHistoryEntry>) {
        clear()
        val takeCount = minOf(entries.size, capacity)
        for (i in 0 until takeCount) {
            buffer[i] = entries[i]
        }
        size = takeCount
    }

    fun clear() {
        for (i in 0 until capacity) {
            buffer[i] = null
        }
        size = 0
    }

    fun snapshot(): List<HitHistoryEntry> {
        if (size == 0) return emptyList()
        val out = ArrayList<HitHistoryEntry>(size)
        for (i in 0 until size) {
            buffer[i]?.let { out.add(it) }
        }
        return out
    }

    private fun findIndexByKey(key: String): Int {
        for (i in 0 until size) {
            if (buffer[i]?.groupKey == key) return i
        }
        return -1
    }

    companion object {
        const val MIN_CAPACITY = 5
        const val MAX_CAPACITY = 10
        const val DEFAULT_CAPACITY = 10

        /**
         * Maintains the strict sequential sliding pair `[currentHit, previousHit]`
         * for Comparison Mode's `[Hit Atual vs Hit Anterior]` card.
         */
        fun updateDistinctComparisonPair(existing: List<HitRecord>, incoming: HitRecord): List<HitRecord> =
            ComparisonEngine.updateSlidingComparisonPair(existing, incoming)
    }
}
