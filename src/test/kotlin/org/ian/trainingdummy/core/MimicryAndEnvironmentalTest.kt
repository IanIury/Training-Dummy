package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.engine.EnvironmentalDamageCooldown
import org.ian.trainingdummy.core.engine.MimicrySearchEngine
import org.ian.trainingdummy.core.engine.MimicrySearchEntry
import org.ian.trainingdummy.core.model.EntityMimicryProfile
import org.ian.trainingdummy.core.ui.TextInputModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MimicryAndEnvironmentalTest {

    @Test
    fun `environmental damage cooldown throttles each source type to 10 ticks independently`() {
        val cooldown = EnvironmentalDamageCooldown(cooldownTicks = 10L)

        // First cactus tick at tick 100 is allowed
        assertTrue(cooldown.shouldAllow("minecraft:cactus", 100L))
        // Ticks 101..109 are throttled (20Hz flood blocked)
        for (tick in 101L..109L) {
            assertFalse(cooldown.shouldAllow("minecraft:cactus", tick), "Expected tick $tick to be suppressed")
        }
        // Different environmental source (fire) has an independent cooldown
        assertTrue(cooldown.shouldAllow("minecraft:in_fire", 102L))
        assertFalse(cooldown.shouldAllow("minecraft:in_fire", 105L))

        // At tick 110 (10 ticks = 0.5s later), cactus is allowed again
        assertTrue(cooldown.shouldAllow("minecraft:cactus", 110L))
        // At tick 112, in_fire is allowed again
        assertTrue(cooldown.shouldAllow("minecraft:in_fire", 112L))

        cooldown.clear()
        assertTrue(cooldown.shouldAllow("minecraft:cactus", 113L))
    }

    @Test
    fun `mimicry search supports bilingual names, accent folding, @mod filters, and living filter`() {
        val entries = listOf(
            MimicrySearchEntry(EntityMimicryProfile.DEFAULT_ID, "trainingdummy", "Dummy Padrão", "Training Dummy", "none", isLiving = true),
            MimicrySearchEntry("minecraft:zombie", "minecraft", "Zumbi", "Zombie", "undead", isLiving = true),
            MimicrySearchEntry("minecraft:ender_dragon", "minecraft", "Dragão do End", "Ender Dragon", "custom", isLiving = true),
            MimicrySearchEntry("minecraft:arrow", "minecraft", "Flecha", "Arrow", "custom", isLiving = false),
            MimicrySearchEntry("iceandfire:fire_dragon", "iceandfire", "Dragão de Fogo", "Fire Dragon", "custom", isLiving = true)
        )

        // Bilingual lookup: English "Zombie" finds localized "Zumbi"
        val enZombie = MimicrySearchEngine.filter(entries, "zombie", onlyLiving = true)
        assertEquals(listOf("minecraft:zombie"), enZombie.map { it.entityId })

        // Accent-folded Portuguese lookup: "dragao" matches both "Dragão do End" and "Dragão de Fogo"
        val ptDragon = MimicrySearchEngine.filter(entries, "dragao", onlyLiving = true)
        assertEquals(setOf("minecraft:ender_dragon", "iceandfire:fire_dragon"), ptDragon.map { it.entityId }.toSet())

        // @mod combined with entity query
        val modDragon = MimicrySearchEngine.filter(entries, "@ice drag", onlyLiving = true)
        assertEquals(listOf("iceandfire:fire_dragon"), modDragon.map { it.entityId })

        // Non-living entities hidden when onlyLiving = true, shown when false
        assertTrue(MimicrySearchEngine.filter(entries, "arrow", onlyLiving = true).isEmpty())
        assertEquals(listOf("minecraft:arrow"), MimicrySearchEngine.filter(entries, "arrow", onlyLiving = false).map { it.entityId })

        // Autocomplete prefix extraction and application
        assertEquals("", MimicrySearchEngine.extractActiveModPrefix("@", 1))
        assertEquals("ice", MimicrySearchEngine.extractActiveModPrefix("@ice", 4))
        assertNull(MimicrySearchEngine.extractActiveModPrefix("@minecraft zom", 14))

        val modSuggestions = MimicrySearchEngine.suggestMods(entries, "ice", onlyLiving = true)
        assertEquals(listOf("iceandfire"), modSuggestions.map { it.modId })
        assertEquals(1, modSuggestions.first().entityCount)

        val applied = MimicrySearchEngine.applyModAutocomplete("@ice", 4, "iceandfire")
        assertEquals("@iceandfire ", applied.newQuery)
        assertEquals(12, applied.newCursorPos)
    }

    @Test
    fun `text input model handles selection, clipboard replacement, home, end, and word deletion`() {
        val input = TextInputModel("")
        assertTrue(input.insertText("@minecraft zombie"))
        assertEquals(17, input.cursor)

        // Ctrl+Backspace removes "zombie"
        assertTrue(input.backspace(wholeWord = true))
        assertEquals("@minecraft ", input.text)

        // Select all + replace
        input.selectAll()
        assertEquals("@minecraft ", input.selectedText())
        assertTrue(input.insertText("dragon"))
        assertEquals("dragon", input.text)

        // Home + Shift+Right selection + delete
        input.moveHome(extendSelection = false)
        assertEquals(0, input.cursor)
        input.moveRight(wholeWord = false, extendSelection = true)
        input.moveRight(wholeWord = false, extendSelection = true)
        assertEquals("dr", input.selectedText())
        assertTrue(input.deleteSelected())
        assertEquals("agon", input.text)

        input.moveEnd(extendSelection = false)
        assertEquals(4, input.cursor)
    }
}
