package org.ian.trainingdummy.core.engine

import org.ian.trainingdummy.core.config.RankingFilter
import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.WeaponDescriptor

data class SingleHitRankingEntry(
    val entryKey: String,
    val playerId: String,
    val playerName: String,
    val weapon: WeaponDescriptor,
    val finalDamage: Double,
    val rawDamage: Double,
    val isCritical: Boolean,
    val timestampMs: Long,
    val mimickedEntityId: String,
    val attackerEntityTypeId: String = "minecraft:player",
    val attackerIsPlayer: Boolean = true,
    val ownerName: String? = null
)

data class DpsRankingEntry(
    val entryKey: String,
    val playerId: String,
    val playerName: String,
    val weapon: WeaponDescriptor,
    val peakDps: Double,
    val averageDps: Double,
    val hitCount: Int,
    val timestampMs: Long,
    val mimickedEntityId: String,
    val attackerEntityTypeId: String = "minecraft:player",
    val attackerIsPlayer: Boolean = true,
    val ownerName: String? = null
)

data class TankRankingEntry(
    val entryKey: String,
    val playerId: String,
    val playerName: String,
    val armorProfileSignature: String,
    val armorSummary: String,
    val armorProtectionPoints: Double,
    val armorToughnessPoints: Double,
    val armorProtectionEpf: Double,
    val maxSingleHitTanked: Double,
    val weaponUsed: WeaponDescriptor,
    val preMitigationDamage: Double,
    val finalDamageTaken: Double,
    val mitigatedDamage: Double,
    val dummyMaxHp: Double,
    val timestampMs: Long,
    val attackerEntityTypeId: String = "minecraft:player",
    val attackerIsPlayer: Boolean = true,
    val ownerName: String? = null
)

/**
 * Pure ranking engine supporting Global + filtered leaderboards across 3 categories:
 * 1) Highest Single Hit
 * 2) Highest DPS
 * 3) Pure-Armor Tank Survival (evaluates strictly the 4 equipped armor slots, calculating the max
 *    single-hit raw damage absorbed while leaving a 20 HP player alive with 1 HP remaining).
 */
class RankingEngine {
    private val singleHitBest = linkedMapOf<String, SingleHitRankingEntry>()
    private val dpsBest = linkedMapOf<String, DpsRankingEntry>()
    private val tankBest = linkedMapOf<String, TankRankingEntry>()

    fun isBaseDamageEligible(hit: HitRecord, minBaseDamage: Double): Boolean {
        if (minBaseDamage <= 0.0) return true
        return hit.breakdown.rawDamage > minBaseDamage
    }

    fun isSingleHitEligible(hit: HitRecord): Boolean {
        val targetId = hit.mimickedEntity.entityTypeId.ifBlank { org.ian.trainingdummy.core.model.EntityMimicryProfile.DEFAULT_ID }
        val isDefaultTarget = hit.mimickedEntity.isDefaultDummy || targetId == org.ian.trainingdummy.core.model.EntityMimicryProfile.DEFAULT_ID
        return isDefaultTarget && !hit.dummyHasAnyEquipment && !hit.pureArmorSet.hasArmor
    }

    fun recordHit(hit: HitRecord, minBaseDamage: Double = 0.0): RankingUpdateResult {
        if (!isBaseDamageEligible(hit, minBaseDamage)) {
            return RankingUpdateResult(singleHitUpdated = false, dpsUpdated = false, tankUpdated = false)
        }
        val targetId = hit.mimickedEntity.entityTypeId.ifBlank { org.ian.trainingdummy.core.model.EntityMimicryProfile.DEFAULT_ID }
        val weaponKey = "${hit.attackerId}|${hit.weapon.itemId}|$targetId"
        var singleHitUpdated = false
        var tankUpdated = false

        if (isSingleHitEligible(hit)) {
            val existingSingle = singleHitBest[weaponKey]
            if (existingSingle == null || hit.preMitigationDamage > existingSingle.rawDamage) {
                singleHitBest[weaponKey] = SingleHitRankingEntry(
                    entryKey = weaponKey,
                    playerId = hit.attackerId,
                    playerName = hit.attackerName,
                    weapon = hit.weapon,
                    finalDamage = hit.finalDamage,
                    rawDamage = hit.preMitigationDamage,
                    isCritical = hit.breakdown.isCritical,
                    timestampMs = hit.timestampMs,
                    mimickedEntityId = targetId,
                    attackerEntityTypeId = hit.attackerEntityTypeId,
                    attackerIsPlayer = hit.attackerIsPlayer,
                    ownerName = hit.ownerName
                )
                singleHitUpdated = true
            }
        }

        val armor = hit.pureArmorSet
        if (armor.hasArmor) {
            val maxTanked = TankArmorCalculator.maxTankableRawDamage(
                armorPoints = armor.armorPoints,
                armorToughness = armor.armorToughness,
                protectionEpf = armor.protectionEpf,
                targetFinalDamage = TankArmorCalculator.TARGET_MAX_SURVIVAL_DAMAGE
            )
            val tankKey = "${hit.attackerId}|${armor.signature}"
            val existingTank = tankBest[tankKey]
            val absorbed = (maxTanked - TankArmorCalculator.TARGET_MAX_SURVIVAL_DAMAGE).coerceAtLeast(0.0)
            if (existingTank == null || maxTanked > existingTank.maxSingleHitTanked + 0.0001) {
                tankBest[tankKey] = TankRankingEntry(
                    entryKey = tankKey,
                    playerId = hit.attackerId,
                    playerName = hit.attackerName,
                    armorProfileSignature = armor.signature,
                    armorSummary = armor.summaryLabel,
                    armorProtectionPoints = armor.armorPoints,
                    armorToughnessPoints = armor.armorToughness,
                    armorProtectionEpf = armor.protectionEpf,
                    maxSingleHitTanked = maxTanked,
                    weaponUsed = hit.weapon,
                    preMitigationDamage = maxTanked,
                    finalDamageTaken = TankArmorCalculator.TARGET_MAX_SURVIVAL_DAMAGE,
                    mitigatedDamage = absorbed,
                    dummyMaxHp = TankArmorCalculator.STANDARD_PLAYER_MAX_HP,
                    timestampMs = hit.timestampMs,
                    attackerEntityTypeId = hit.attackerEntityTypeId,
                    attackerIsPlayer = hit.attackerIsPlayer,
                    ownerName = hit.ownerName
                )
                tankUpdated = true
            }
        }

        return RankingUpdateResult(singleHitUpdated = singleHitUpdated, dpsUpdated = false, tankUpdated = tankUpdated)
    }

    /**
     * Updates the DPS leaderboard for a given attacker/weapon using an active DPS session.
     */
    fun recordDps(hit: HitRecord, session: DpsSession, minBaseDamage: Double = 0.0): Boolean {
        if (!isBaseDamageEligible(hit, minBaseDamage)) return false
        if (!session.isActive || session.peakDps <= 0.0) return false
        val key = "${hit.attackerId}|${hit.weapon.itemId}"
        val existing = dpsBest[key]
        if (existing == null || session.peakDps > existing.peakDps) {
            dpsBest[key] = DpsRankingEntry(
                entryKey = key,
                playerId = hit.attackerId,
                playerName = hit.attackerName,
                weapon = hit.weapon,
                peakDps = session.peakDps,
                averageDps = session.averageDps,
                hitCount = session.hitCount,
                timestampMs = hit.timestampMs,
                mimickedEntityId = hit.mimickedEntity.entityTypeId,
                attackerEntityTypeId = hit.attackerEntityTypeId,
                attackerIsPlayer = hit.attackerIsPlayer,
                ownerName = hit.ownerName
            )
            return true
        }
        return false
    }

    fun isTankSurvivalEligible(hit: HitRecord): Boolean = hit.pureArmorSet.hasArmor

    fun querySingleHit(filter: RankingFilter = RankingFilter()): List<SingleHitRankingEntry> =
        singleHitBest.values
            .asSequence()
            .filter {
                filter.includeMimicryTargets ||
                    it.mimickedEntityId.isBlank() ||
                    it.mimickedEntityId == org.ian.trainingdummy.core.model.EntityMimicryProfile.DEFAULT_ID
            }
            .filter { it.weapon.matchesCategory(filter.weaponCategoryTag) }
            .filter { matchesPlayer(it.playerId, it.playerName, filter) }
            .sortedByDescending { it.rawDamage }
            .take(filter.limit.coerceAtLeast(1))
            .toList()

    fun queryDps(filter: RankingFilter = RankingFilter()): List<DpsRankingEntry> =
        dpsBest.values
            .asSequence()
            .filter { it.weapon.matchesCategory(filter.weaponCategoryTag) }
            .filter { matchesPlayer(it.playerId, it.playerName, filter) }
            .sortedByDescending { it.peakDps }
            .take(filter.limit.coerceAtLeast(1))
            .toList()

    fun queryTank(filter: RankingFilter = RankingFilter()): List<TankRankingEntry> =
        tankBest.values
            .asSequence()
            .filter { it.armorProtectionPoints > 0.0 || it.armorToughnessPoints > 0.0 || it.armorProtectionEpf > 0.0 }
            .filter { matchesPlayer(it.playerId, it.playerName, filter) }
            .sortedByDescending { it.maxSingleHitTanked }
            .take(filter.limit.coerceAtLeast(1))
            .toList()

    fun availableWeaponTags(): List<String> {
        val discovered = linkedSetOf("all", "swords", "axes", "mace", "bows", "crossbows", "tridents", "hoes", "unarmed")
        singleHitBest.values.forEach { entry ->
            entry.weapon.categories.mapNotNull { cleanWeaponTag(it) }.forEach { discovered.add(it) }
        }
        dpsBest.values.forEach { entry ->
            entry.weapon.categories.mapNotNull { cleanWeaponTag(it) }.forEach { discovered.add(it) }
        }
        return discovered.toList()
    }

    fun loadSnapshot(
        singleHits: List<SingleHitRankingEntry>,
        dpsEntries: List<DpsRankingEntry>,
        tankEntries: List<TankRankingEntry>
    ) {
        singleHitBest.clear()
        dpsBest.clear()
        tankBest.clear()
        singleHits.forEach { singleHitBest[it.entryKey] = it }
        dpsEntries.forEach { dpsBest[it.entryKey] = it }
        tankEntries
            .filter { it.armorProtectionPoints > 0.0 || it.armorToughnessPoints > 0.0 || it.armorProtectionEpf > 0.0 }
            .forEach { entry ->
                val computedMax = if (entry.maxSingleHitTanked > 0.0) {
                    entry.maxSingleHitTanked
                } else {
                    TankArmorCalculator.maxTankableRawDamage(
                        entry.armorProtectionPoints,
                        entry.armorToughnessPoints,
                        entry.armorProtectionEpf
                    )
                }
                tankBest[entry.entryKey] = entry.copy(maxSingleHitTanked = computedMax)
            }
    }

    fun exportAll(): RankingSnapshotData = RankingSnapshotData(
        singleHits = singleHitBest.values.sortedByDescending { it.finalDamage },
        dpsEntries = dpsBest.values.sortedByDescending { it.peakDps },
        tankEntries = tankBest.values.sortedByDescending { it.maxSingleHitTanked }
    )

    fun clear() {
        singleHitBest.clear()
        dpsBest.clear()
        tankBest.clear()
    }

    fun removePlayer(playerQuery: String): Int {
        val q = playerQuery.trim()
        if (q.isEmpty()) return 0
        var removed = 0
        val singleIter = singleHitBest.entries.iterator()
        while (singleIter.hasNext()) {
            val e = singleIter.next().value
            if (e.playerName.equals(q, ignoreCase = true) || e.playerId.equals(q, ignoreCase = true)) {
                singleIter.remove()
                removed++
            }
        }
        val dpsIter = dpsBest.entries.iterator()
        while (dpsIter.hasNext()) {
            val e = dpsIter.next().value
            if (e.playerName.equals(q, ignoreCase = true) || e.playerId.equals(q, ignoreCase = true)) {
                dpsIter.remove()
                removed++
            }
        }
        val tankIter = tankBest.entries.iterator()
        while (tankIter.hasNext()) {
            val e = tankIter.next().value
            if (e.playerName.equals(q, ignoreCase = true) || e.playerId.equals(q, ignoreCase = true)) {
                tankIter.remove()
                removed++
            }
        }
        return removed
    }

    private fun matchesPlayer(playerId: String, playerName: String, filter: RankingFilter): Boolean {
        if (!filter.playerId.isNullOrBlank() && !playerId.equals(filter.playerId, ignoreCase = true)) {
            return false
        }
        if (!filter.playerNameQuery.isNullOrBlank() &&
            !playerName.contains(filter.playerNameQuery.trim(), ignoreCase = true)
        ) {
            return false
        }
        return true
    }

    companion object {
        private val EXCLUDED_NOISE_TAGS = setOf(
            "breaks_decorated_pots", "vanishing", "durability", "trimmable_armor", "dyeable",
            "piglin_loved", "piglin_repellents", "mining", "mining_tool", "pickaxes", "shovels",
            "wooden_tools", "stone_tools", "iron_tools", "golden_tools", "diamond_tools",
            "netherite_tools", "tools", "armor", "armors", "equippable", "head_armor",
            "chest_armor", "leg_armor", "foot_armor", "enchantable", "enchantables", "bottle",
            "potions", "fire_aspect", "sharp_weapon", "foot_wear", "melee", "ranged",
            "piglin_safe_armor", "freeze_immune_wearables", "ignored_by_piglin_babies",
            "compasses", "shears", "brushes", "fishing_rods", "bundles", "arrows",
            "non_flammable_wood", "fox_food", "wolf_food", "villager_picks_up"
        )

        private val ALLOWED_WEAPON_TAGS = setOf(
            "swords", "axes", "mace", "maces", "bows", "crossbows", "tridents", "hoes",
            "unarmed", "projectiles", "heavy_weapons", "melee_weapon", "melee_weapons",
            "ranged_weapon", "ranged_weapons", "spears", "daggers", "knives", "hammers",
            "warhammers", "battleaxes", "greatswords", "katanas", "halberds", "glaives",
            "rapiers", "scythes", "sickles", "staffs", "staves", "wands", "clubs",
            "flails", "lances", "pikes", "sabers", "claymores", "longbows", "shortbows",
            "slingshots", "guns", "firearms", "chakrams", "boomerangs", "whips",
            "gauntlets", "claws", "weapons", "throwables", "throwing_weapons"
        )

        private val ALIAS_TO_CANONICAL = mapOf(
            "sword" to "swords",
            "axe" to "axes",
            "bow" to "bows",
            "crossbow" to "crossbows",
            "trident" to "tridents",
            "hoe" to "hoes",
            "maces" to "mace",
            "spear" to "spears",
            "dagger" to "daggers",
            "knife" to "knives",
            "hammer" to "hammers",
            "staff" to "staffs",
            "wand" to "wands",
            "scythe" to "scythes",
            "katana" to "katanas",
            "halberd" to "halberds",
            "glaive" to "glaives",
            "rapier" to "rapiers",
            "gun" to "guns"
        )

        fun cleanWeaponTag(raw: String): String? {
            val lower = raw.trim().lowercase()
            if (lower.isBlank()) return null
            if (lower.contains("enchantable") || lower.contains("armor") || lower.contains("repair")) return null
            if (lower.startsWith("minecraft:") && !lower.startsWith("minecraft:swords") &&
                !lower.startsWith("minecraft:axes") && !lower.startsWith("minecraft:hoes") &&
                !lower.startsWith("minecraft:bows") && !lower.startsWith("minecraft:crossbows") &&
                !lower.startsWith("minecraft:tridents") && !lower.startsWith("minecraft:mace")
            ) {
                val tailCheck = lower.substringAfterLast('/').substringAfter(':')
                if (tailCheck !in ALLOWED_WEAPON_TAGS) return null
            }
            val tail = lower.substringAfter(':').substringAfterLast('/')
            val canonical = ALIAS_TO_CANONICAL[tail] ?: tail
            if (canonical in EXCLUDED_NOISE_TAGS) return null
            if (canonical in ALLOWED_WEAPON_TAGS) return canonical

            // Support custom modpack weapon tags ending in weapon archetype suffixes
            val weaponSuffixes = listOf(
                "swords", "axes", "maces", "bows", "crossbows", "tridents", "spears",
                "daggers", "knives", "hammers", "scythes", "staffs", "wands", "weapons",
                "halberds", "glaives", "katanas", "rapiers", "guns"
            )
            return if (weaponSuffixes.any { canonical.endsWith(it) }) canonical else null
        }
    }
}

data class RankingUpdateResult(
    val singleHitUpdated: Boolean,
    val dpsUpdated: Boolean,
    val tankUpdated: Boolean
)

data class RankingSnapshotData(
    val singleHits: List<SingleHitRankingEntry> = emptyList(),
    val dpsEntries: List<DpsRankingEntry> = emptyList(),
    val tankEntries: List<TankRankingEntry> = emptyList()
)
