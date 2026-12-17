package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.engine.HudTargetingEvaluator
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HudTargetingEvaluatorTest {

    @Test
    fun `observer looking directly at nearby unobstructed dummy passes`() {
        assertTrue(
            HudTargetingEvaluator.isObserverLookingAtDummy(
                eyeX = 0.0, eyeY = 1.6, eyeZ = 0.0,
                lookX = 0.0, lookY = 0.0, lookZ = 1.0,
                targetX = 0.0, targetY = 1.6, targetZ = 8.0,
                wallOccluded = false
            )
        )
    }

    @Test
    fun `observer beyond 16 blocks or occluded by wall fails`() {
        assertFalse(
            HudTargetingEvaluator.isObserverLookingAtDummy(
                eyeX = 0.0, eyeY = 1.6, eyeZ = 0.0,
                lookX = 0.0, lookY = 0.0, lookZ = 1.0,
                targetX = 0.0, targetY = 1.6, targetZ = 16.5,
                wallOccluded = false
            )
        )
        assertFalse(
            HudTargetingEvaluator.isObserverLookingAtDummy(
                eyeX = 0.0, eyeY = 1.6, eyeZ = 0.0,
                lookX = 0.0, lookY = 0.0, lookZ = 1.0,
                targetX = 0.0, targetY = 1.6, targetZ = 6.0,
                wallOccluded = true,
                directRayHit = true
            )
        )
    }

    @Test
    fun `observer looking at adjacent different dummy fails dot check unless direct ray hits`() {
        // Looking straight +Z, another dummy sits laterally at X=4, Z=6 -> dot < 0.94
        assertFalse(
            HudTargetingEvaluator.isObserverLookingAtDummy(
                eyeX = 0.0, eyeY = 1.6, eyeZ = 0.0,
                lookX = 0.0, lookY = 0.0, lookZ = 1.0,
                targetX = 4.0, targetY = 1.6, targetZ = 6.0,
                wallOccluded = false
            )
        )
        assertTrue(
            HudTargetingEvaluator.isObserverLookingAtDummy(
                eyeX = 0.0, eyeY = 1.6, eyeZ = 0.0,
                lookX = 0.0, lookY = 0.0, lookZ = 1.0,
                targetX = 4.0, targetY = 1.6, targetZ = 6.0,
                wallOccluded = false,
                directRayHit = true
            )
        )
    }

    @Test
    fun `hasMovedBeyondHudRange triggers strictly past 5 blocks`() {
        assertFalse(HudTargetingEvaluator.hasMovedBeyondHudRange(10.0, 64.0, 10.0, 13.0, 64.0, 14.0)) // exactly 5.0
        assertTrue(HudTargetingEvaluator.hasMovedBeyondHudRange(10.0, 64.0, 10.0, 15.1, 64.0, 10.0)) // 5.1 > 5.0
    }
}
