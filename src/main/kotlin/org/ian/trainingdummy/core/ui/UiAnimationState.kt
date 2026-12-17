package org.ian.trainingdummy.core.ui

/**
 * Pure O(1) animation helpers independent of Minecraft/LWJGL.
 */
object UiMath {
    fun lerp(start: Float, end: Float, delta: Float): Float =
        start + (end - start) * delta.coerceIn(0f, 1f)

    fun smoothFactor(speed: Float, deltaSeconds: Float): Float =
        (1f - kotlin.math.exp((-speed * deltaSeconds.coerceAtLeast(0f)).toDouble())).toFloat().coerceIn(0f, 1f)
}

/**
 * Interpolated scalar for hover, scale (1.0f -> 1.06f), and border pulse effects.
 */
class AnimatedFloat(initial: Float = 0f) {
    var current: Float = initial
        private set
    var target: Float = initial

    fun step(deltaSeconds: Float, speed: Float = 14f): Float {
        current = UiMath.lerp(current, target, UiMath.smoothFactor(speed, deltaSeconds))
        if (kotlin.math.abs(current - target) < 0.0005f) {
            current = target
        }
        return current
    }

    fun snap(value: Float) {
        current = value
        target = value
    }
}

/**
 * Pure smooth scroll controller with clamped targets and O(1) interpolation.
 */
class SmoothScrollState {
    var currentOffset: Float = 0f
        private set
    var targetOffset: Float = 0f
        private set
    var maxOffset: Float = 0f
        private set

    fun updateBounds(contentHeight: Float, viewportHeight: Float) {
        maxOffset = (contentHeight - viewportHeight).coerceAtLeast(0f)
        targetOffset = targetOffset.coerceIn(0f, maxOffset)
        currentOffset = currentOffset.coerceIn(0f, maxOffset)
    }

    fun scrollBy(deltaPx: Float) {
        targetOffset = (targetOffset + deltaPx).coerceIn(0f, maxOffset)
    }

    fun scrollTo(offsetPx: Float) {
        targetOffset = offsetPx.coerceIn(0f, maxOffset)
    }

    fun step(deltaSeconds: Float, speed: Float = 16f): Float {
        currentOffset = UiMath.lerp(currentOffset, targetOffset, UiMath.smoothFactor(speed, deltaSeconds))
        if (kotlin.math.abs(currentOffset - targetOffset) < 0.05f) {
            currentOffset = targetOffset
        }
        return currentOffset
    }
}

/**
 * Pure state for expandable Accordion cards.
 */
class AccordionState(initiallyExpanded: Boolean = false) {
    var expanded: Boolean = initiallyExpanded
        private set
    private val progress = AnimatedFloat(if (initiallyExpanded) 1f else 0f)

    val openProgress: Float get() = progress.current

    fun toggle() {
        setExpanded(!expanded)
    }

    fun setExpanded(value: Boolean) {
        expanded = value
        progress.target = if (value) 1f else 0f
    }

    fun step(deltaSeconds: Float, speed: Float = 14f): Float = progress.step(deltaSeconds, speed)
}

/**
 * Persistent keyed store of [AnimatedFloat] states so stateless/re-instantiated UI controls
 * smoothly interpolate across frames using real deltaTime without resetting on re-creation.
 */
class UiMotionBank {
    private data class Slot(
        val anim: AnimatedFloat,
        var lastTouchedFrame: Long
    )

    private val slots = HashMap<String, Slot>()
    private var frameCounter: Long = 0L

    val activeSlotCount: Int
        get() = slots.size

    fun beginFrame() {
        frameCounter++
        if (frameCounter % 300L == 0L && slots.isNotEmpty()) {
            val cutoff = frameCounter - 300L
            val iter = slots.entries.iterator()
            while (iter.hasNext()) {
                if (iter.next().value.lastTouchedFrame < cutoff) {
                    iter.remove()
                }
            }
        }
    }

    fun step(
        key: String,
        target: Float,
        deltaSeconds: Float,
        speed: Float = 14f,
        initial: Float = target
    ): Float {
        val slot = slots.getOrPut(key) {
            Slot(AnimatedFloat(initial), frameCounter)
        }
        slot.lastTouchedFrame = frameCounter
        slot.anim.target = target
        return slot.anim.step(deltaSeconds, speed)
    }

    fun snap(key: String, value: Float) {
        val slot = slots[key]
        if (slot != null) {
            slot.lastTouchedFrame = frameCounter
            slot.anim.snap(value)
        } else {
            slots[key] = Slot(AnimatedFloat(value), frameCounter)
        }
    }

    fun clear() {
        slots.clear()
        frameCounter = 0L
    }
}

