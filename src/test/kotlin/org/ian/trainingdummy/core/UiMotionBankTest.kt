package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.ui.UiMotionBank
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UiMotionBankTest {

    @Test
    fun `step interpolates smoothly over deltaTime without snapping`() {
        val bank = UiMotionBank()
        bank.beginFrame()
        val first = bank.step("btn_hover", target = 1f, deltaSeconds = 0.016f, speed = 15f, initial = 0f)
        assertTrue(first > 0f && first < 1f, "Expected smooth intermediate value on first frame, got $first")

        bank.beginFrame()
        val second = bank.step("btn_hover", target = 1f, deltaSeconds = 0.016f, speed = 15f, initial = 0f)
        assertTrue(second > first && second < 1f, "Expected monotonic advance ($first -> $second)")

        var latest = second
        repeat(60) {
            bank.beginFrame()
            latest = bank.step("btn_hover", target = 1f, deltaSeconds = 0.016f, speed = 15f)
        }
        assertEquals(1f, latest, 0.001f)
    }

    @Test
    fun `untouched slots are pruned cleanly after cutoff interval`() {
        val bank = UiMotionBank()
        bank.beginFrame()
        bank.step("ephemeral", target = 1f, deltaSeconds = 0.016f, initial = 0f)
        assertEquals(1, bank.activeSlotCount)

        // Advance > 600 frames touching only "persistent" so "ephemeral" expires beyond 300-frame cutoff
        repeat(605) {
            bank.beginFrame()
            bank.step("persistent", target = 1f, deltaSeconds = 0.016f, initial = 1f)
        }
        assertEquals(1, bank.activeSlotCount)
    }

    @Test
    fun `snap initializes or updates slot value immediately`() {
        val bank = UiMotionBank()
        bank.beginFrame()
        bank.snap("pill_on", 1f)
        val valAfterSnap = bank.step("pill_on", target = 1f, deltaSeconds = 0.016f)
        assertEquals(1f, valAfterSnap)
    }
}
