package org.ian.trainingdummy.core

import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.config.RankingCategory
import org.ian.trainingdummy.core.config.RankingFilter
import org.ian.trainingdummy.core.engine.DamageBreakdownValidator
import org.ian.trainingdummy.core.engine.RankingEngine
import org.ian.trainingdummy.core.engine.TankArmorCalculator
import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.EntityMimicryProfile
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.PureArmorSetStats
import org.ian.trainingdummy.core.model.WeaponDescriptor
import org.ian.trainingdummy.core.ui.FloatingDamageStyle
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.core.ui.WorldPanelPlacement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RankingEngineTest {

    private fun makeHit(
        id: Long,
        playerId: String = "p1",
        playerName: String = "Ian",
        weapon: WeaponDescriptor = WeaponDescriptor("minecraft:netherite_sword", "Netherite Sword", setOf("minecraft:swords")),
        preMitigation: Double,
        finalDamage: Double,
        maxHp: Double = 20.0,
        armorSig: String = "unarmored",
        pureArmorSet: PureArmorSetStats = PureArmorSetStats(),
        mimic: EntityMimicryProfile = EntityMimicryProfile.NONE,
        dummyHasAnyEquipment: Boolean = false
    ): HitRecord {
        return HitRecord(
            hitId = id,
            timestampMs = 1000L + id,
            attackerId = playerId,
            attackerName = playerName,
            weapon = weapon,
            breakdown = DamageBreakdownValidator.build(
                rawDamage = preMitigation,
                steps = emptyList(),
                explicitPreMitigationDamage = preMitigation,
                explicitFinalDamage = finalDamage
            ),
            dummyMaxHp = maxHp,
            armorProfileSignature = armorSig,
            pureArmorSet = pureArmorSet,
            mimickedEntity = mimic,
            dummyHasAnyEquipment = dummyHasAnyEquipment
        )
    }

    @Test
    fun `pure armor tank calculator and ranking ignore potions or hit damage and rank by max single hit tanked`() {
        val ranking = RankingEngine()

        // Unarmored hit must NOT enter the Pure-Armor Tank rank even if raw/final damage was low
        val unarmoredHit = makeHit(id = 1, preMitigation = 10.0, finalDamage = 2.0, pureArmorSet = PureArmorSetStats())
        assertFalse(ranking.isTankSurvivalEligible(unarmoredHit))
        assertFalse(ranking.recordHit(unarmoredHit).tankUpdated)

        // Full Iron (15 armor, 0 toughness, 0 EPF) hit with weak 5 DMG
        val ironArmor = PureArmorSetStats("iron_full", "Full Iron", armorPoints = 15.0, armorToughness = 0.0, protectionEpf = 0.0)
        val ironHit = makeHit(id = 2, playerName = "IronTester", preMitigation = 5.0, finalDamage = 2.5, pureArmorSet = ironArmor)
        assertTrue(ranking.isTankSurvivalEligible(ironHit))
        assertTrue(ranking.recordHit(ironHit).tankUpdated)

        // Full Diamond (20 armor, 8 toughness, 0 EPF)
        val diamondArmor = PureArmorSetStats("diamond_full", "Full Diamond", armorPoints = 20.0, armorToughness = 8.0, protectionEpf = 0.0)
        val diamondHit = makeHit(id = 3, playerName = "DiamondTester", preMitigation = 5.0, finalDamage = 1.2, pureArmorSet = diamondArmor)
        assertTrue(ranking.recordHit(diamondHit).tankUpdated)

        // Full Netherite + Prot IV (20 armor, 12 toughness, 16 EPF)
        val netheriteProt4 = PureArmorSetStats("netherite_p4", "Full Netherite (Prot IV)", armorPoints = 20.0, armorToughness = 12.0, protectionEpf = 16.0)
        val netheriteHit = makeHit(id = 4, playerName = "TankKing", preMitigation = 5.0, finalDamage = 0.3, pureArmorSet = netheriteProt4)
        assertTrue(ranking.recordHit(netheriteHit).tankUpdated)

        val tankEntries = ranking.queryTank(RankingFilter(category = RankingCategory.TANK_SURVIVAL))
        assertEquals(3, tankEntries.size)
        assertEquals("netherite_p4", tankEntries[0].armorProfileSignature)
        assertEquals("diamond_full", tankEntries[1].armorProfileSignature)
        assertEquals("iron_full", tankEntries[2].armorProfileSignature)

        // Verify exact 19.0 final damage threshold (leaving 1 HP on a 20 HP player)
        for (entry in tankEntries) {
            val resultingFinal = TankArmorCalculator.computeFinalDamage(
                rawDamage = entry.maxSingleHitTanked,
                armorPoints = entry.armorProtectionPoints,
                armorToughness = entry.armorToughnessPoints,
                protectionEpf = entry.armorProtectionEpf
            )
            assertEquals(TankArmorCalculator.TARGET_MAX_SURVIVAL_DAMAGE, resultingFinal, 0.01)
            assertTrue(entry.maxSingleHitTanked > entry.armorProtectionPoints)
        }
        assertTrue(tankEntries[0].maxSingleHitTanked > tankEntries[1].maxSingleHitTanked)
        assertTrue(tankEntries[1].maxSingleHitTanked > tankEntries[2].maxSingleHitTanked)
    }

    @Test
    fun `cleanWeaponTag filters noise item tags and preserves real weapon categories`() {
        assertNull(RankingEngine.cleanWeaponTag("minecraft:breaks_decorated_pots"))
        assertNull(RankingEngine.cleanWeaponTag("minecraft:vanishing"))
        assertNull(RankingEngine.cleanWeaponTag("minecraft:durability"))
        assertNull(RankingEngine.cleanWeaponTag("minecraft:trimmable_armor"))
        assertNull(RankingEngine.cleanWeaponTag("minecraft:enchantable/sword"))
        assertNull(RankingEngine.cleanWeaponTag("c:enchantables"))

        assertEquals("swords", RankingEngine.cleanWeaponTag("minecraft:swords"))
        assertEquals("axes", RankingEngine.cleanWeaponTag("minecraft:axes"))
        assertEquals("mace", RankingEngine.cleanWeaponTag("minecraft:mace"))
        assertEquals("bows", RankingEngine.cleanWeaponTag("c:bows"))
        assertEquals("unarmed", RankingEngine.cleanWeaponTag("unarmed"))
    }

    @Test
    fun `default theme and DummyConfig interaction defaults match expected values`() {
        val defaultTheme = UiThemeProfile.DEFAULT
        assertTrue(defaultTheme.fontShadow)
        assertEquals("minecraft:default", defaultTheme.fontId)
        assertEquals(FloatingDamageStyle.SOLID_OUTLINE, defaultTheme.floatingStyle)
        assertEquals(WorldPanelPlacement.BILLBOARD, defaultTheme.worldPanelPlacement)

        val defaultConfig = DummyConfig()
        assertNull(defaultConfig.themeProfile)
        assertTrue(defaultConfig.allowWorldRightClickEquip)
        assertFalse(defaultConfig.openMenuOnlyFromBase)
    }

    @Test
    fun `UiThemeProfile hex and HSV roundtrip helpers preserve colors`() {
        val sample = 0xFF38BDF8.toInt()
        assertEquals("#38BDF8", UiThemeProfile.toHexRgb(sample))
        val parsed = UiThemeProfile.parseHexRgb("#38BDF8", alpha = 255)
        assertNotNull(parsed)
        assertEquals(sample, parsed)

        val (h, s, v) = UiThemeProfile.argbToHsv(sample)
        val reconstructed = UiThemeProfile.hsvToArgb(h, s, v, alpha = 255)
        assertEquals(sample, reconstructed)
    }

    @Test
    fun `single hit ranking only accepts unequipped default dummy and ranks by raw pre-mitigation damage`() {
        val ranking = RankingEngine()
        val sword = WeaponDescriptor("minecraft:netherite_sword", "Netherite Sword", setOf("minecraft:swords"))
        val axe = WeaponDescriptor("minecraft:netherite_axe", "Netherite Axe", setOf("minecraft:axes"))
        val zombieMimic = EntityMimicryProfile("minecraft:zombie", "Zombie", creatureCategory = "undead")
        val ironArmor = PureArmorSetStats("iron_full", "Full Iron", armorPoints = 15.0, armorToughness = 0.0, protectionEpf = 0.0)

        // Mimicry hit must NOT be recorded in Maior Hit
        assertFalse(ranking.isSingleHitEligible(makeHit(1, "p1", "Alice", sword, 90.0, 90.0, mimic = zombieMimic)))
        assertFalse(ranking.recordHit(makeHit(1, "p1", "Alice", sword, 90.0, 90.0, mimic = zombieMimic)).singleHitUpdated)

        // Dummy with armor or any equipment (shield/sword/curio) must NOT be recorded in Maior Hit
        assertFalse(ranking.isSingleHitEligible(makeHit(2, "p1", "Alice", sword, 60.0, 20.0, pureArmorSet = ironArmor)))
        assertFalse(ranking.recordHit(makeHit(2, "p1", "Alice", sword, 60.0, 20.0, pureArmorSet = ironArmor)).singleHitUpdated)
        assertFalse(ranking.isSingleHitEligible(makeHit(3, "p1", "Alice", sword, 70.0, 70.0, dummyHasAnyEquipment = true)))
        assertFalse(ranking.recordHit(makeHit(3, "p1", "Alice", sword, 70.0, 70.0, dummyHasAnyEquipment = true)).singleHitUpdated)

        // Clean default Dummy hits ARE recorded and ranked by pre-mitigation (rawDamage), even if finalDamage is lower
        val highRawLowFinal = makeHit(4, "p1", "Alice", axe, preMitigation = 45.0, finalDamage = 15.0)
        val lowRawHighFinal = makeHit(5, "p2", "Bob", sword, preMitigation = 25.0, finalDamage = 25.0)
        assertTrue(ranking.recordHit(highRawLowFinal).singleHitUpdated)
        assertTrue(ranking.recordHit(lowRawHighFinal).singleHitUpdated)

        val entries = ranking.querySingleHit(RankingFilter())
        assertEquals(2, entries.size)
        assertEquals("Alice", entries[0].playerName)
        assertEquals(45.0, entries[0].rawDamage, 0.001)
        assertEquals(15.0, entries[0].finalDamage, 0.001)
        assertEquals("Bob", entries[1].playerName)
        assertEquals(25.0, entries[1].rawDamage, 0.001)
    }

    @Test
    fun `filters single hit and dps rankings by weapon tag and player`() {
        val ranking = RankingEngine()
        val mace = WeaponDescriptor("minecraft:mace", "Mace", setOf("minecraft:mace", "heavy_weapons"))
        val sword = WeaponDescriptor("minecraft:diamond_sword", "Diamond Sword", setOf("minecraft:swords"))
        val axe = WeaponDescriptor("minecraft:netherite_axe", "Netherite Axe", setOf("minecraft:axes"))

        val maceHit = makeHit(1, "p1", "Alice", mace, 450.0, 450.0)
        val swordHit = makeHit(2, "p2", "Bob", sword, 34.0, 34.0)
        val axeHit = makeHit(3, "p1", "Alice", axe, 42.0, 42.0)

        ranking.recordHit(maceHit)
        ranking.recordHit(swordHit)
        ranking.recordHit(axeHit)

        ranking.recordDps(maceHit, DpsSession(isActive = true, peakDps = 450.0, averageDps = 200.0, hitCount = 2))
        ranking.recordDps(swordHit, DpsSession(isActive = true, peakDps = 85.0, averageDps = 72.0, hitCount = 6))

        // Global shows mace on top
        val global = ranking.querySingleHit(RankingFilter())
        assertEquals(3, global.size)
        assertEquals("minecraft:mace", global[0].weapon.itemId)

        // Filtering by swords prevents mace from overshadowing swords
        val swordsOnly = ranking.querySingleHit(RankingFilter(weaponCategoryTag = "swords"))
        assertEquals(1, swordsOnly.size)
        assertEquals("minecraft:diamond_sword", swordsOnly[0].weapon.itemId)

        // Filtering by player Alice
        val aliceOnly = ranking.querySingleHit(RankingFilter(playerNameQuery = "ali"))
        assertEquals(2, aliceOnly.size)
        assertTrue(aliceOnly.all { it.playerName == "Alice" })

        // DPS filter by swords
        val swordDps = ranking.queryDps(RankingFilter(category = RankingCategory.DPS, weaponCategoryTag = "swords"))
        assertEquals(1, swordDps.size)
        assertEquals(85.0, swordDps[0].peakDps, 0.0001)
    }

    @Test
    fun `removePlayer deletes matching player records across single hit, dps, and tank rankings`() {
        val ranking = RankingEngine()
        val sword = WeaponDescriptor("minecraft:diamond_sword", "Diamond Sword", setOf("minecraft:swords"))
        val ironArmor = PureArmorSetStats("iron_full", "Full Iron", armorPoints = 15.0, armorToughness = 0.0, protectionEpf = 0.0)

        val aliceCleanHit = makeHit(1, "p1", "Alice", sword, 40.0, 40.0)
        val bobCleanHit = makeHit(2, "p2", "Bob", sword, 30.0, 30.0)
        val aliceTankHit = makeHit(3, "p1", "Alice", sword, 40.0, 40.0, pureArmorSet = ironArmor, dummyHasAnyEquipment = true)
        val bobTankHit = makeHit(4, "p2", "Bob", sword, 30.0, 30.0, pureArmorSet = ironArmor, dummyHasAnyEquipment = true)

        ranking.recordHit(aliceCleanHit)
        ranking.recordHit(bobCleanHit)
        ranking.recordHit(aliceTankHit)
        ranking.recordHit(bobTankHit)
        ranking.recordDps(aliceCleanHit, DpsSession(isActive = true, peakDps = 120.0, averageDps = 90.0, hitCount = 3))
        ranking.recordDps(bobCleanHit, DpsSession(isActive = true, peakDps = 80.0, averageDps = 60.0, hitCount = 2))

        val removedCount = ranking.removePlayer("alice")
        assertEquals(3, removedCount)

        val singleLeft = ranking.querySingleHit(RankingFilter())
        val dpsLeft = ranking.queryDps(RankingFilter(category = RankingCategory.DPS))
        val tankLeft = ranking.queryTank(RankingFilter(category = RankingCategory.TANK_SURVIVAL))

        assertEquals(1, singleLeft.size)
        assertEquals("Bob", singleLeft[0].playerName)
        assertEquals(1, dpsLeft.size)
        assertEquals("Bob", dpsLeft[0].playerName)
        assertEquals(1, tankLeft.size)
        assertEquals("Bob", tankLeft[0].playerName)
    }

    @Test
    fun `minBaseDamage blocks hits with base damage less than or equal to threshold while allowing 0`() {
        val ranking = RankingEngine()
        val torch = WeaponDescriptor("minecraft:torch", "Torch", emptySet())
        val woodSword = WeaponDescriptor("minecraft:wooden_sword", "Wooden Sword", setOf("minecraft:swords"))
        val armor = PureArmorSetStats("iron_full", "Full Iron", armorPoints = 15.0, armorToughness = 0.0, protectionEpf = 0.0)

        val torchHit = makeHit(1, "p1", "Alice", torch, preMitigation = 1.0, finalDamage = 1.0)
        val swordHit = makeHit(2, "p1", "Alice", woodSword, preMitigation = 4.0, finalDamage = 4.0)
        val torchTankHit = makeHit(3, "p1", "Alice", torch, preMitigation = 1.0, finalDamage = 1.0, pureArmorSet = armor, dummyHasAnyEquipment = true)
        val swordTankHit = makeHit(4, "p1", "Alice", woodSword, preMitigation = 4.0, finalDamage = 4.0, pureArmorSet = armor, dummyHasAnyEquipment = true)
        val dps = DpsSession(isActive = true, peakDps = 12.0, averageDps = 10.0, hitCount = 3)

        // When minBaseDamage = 1.0, hits with baseDamage <= 1.0 (e.g. Torch 1.0) are excluded across all categories
        assertFalse(ranking.isBaseDamageEligible(torchHit, minBaseDamage = 1.0))
        val torchRes = ranking.recordHit(torchHit, minBaseDamage = 1.0)
        assertFalse(torchRes.singleHitUpdated)
        assertFalse(ranking.recordHit(torchTankHit, minBaseDamage = 1.0).tankUpdated)
        assertFalse(ranking.recordDps(torchHit, dps, minBaseDamage = 1.0))
        assertTrue(ranking.querySingleHit(RankingFilter()).isEmpty())
        assertTrue(ranking.queryDps(RankingFilter(category = RankingCategory.DPS)).isEmpty())
        assertTrue(ranking.queryTank(RankingFilter(category = RankingCategory.TANK_SURVIVAL)).isEmpty())

        // Hits strictly above minBaseDamage (Wooden Sword 4.0 > 1.0) are accepted
        assertTrue(ranking.isBaseDamageEligible(swordHit, minBaseDamage = 1.0))
        val swordRes = ranking.recordHit(swordHit, minBaseDamage = 1.0)
        assertTrue(swordRes.singleHitUpdated)
        assertTrue(ranking.recordHit(swordTankHit, minBaseDamage = 1.0).tankUpdated)
        assertTrue(ranking.recordDps(swordHit, dps, minBaseDamage = 1.0))
        assertEquals(1, ranking.querySingleHit(RankingFilter()).size)
        assertEquals("minecraft:wooden_sword", ranking.querySingleHit(RankingFilter())[0].weapon.itemId)

        // Setting minBaseDamage = 0.0 disables the filter and allows everything
        assertTrue(ranking.isBaseDamageEligible(torchHit, minBaseDamage = 0.0))
        assertTrue(ranking.recordHit(torchHit, minBaseDamage = 0.0).singleHitUpdated)
    }
}
