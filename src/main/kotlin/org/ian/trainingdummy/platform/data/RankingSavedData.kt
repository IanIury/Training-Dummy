package org.ian.trainingdummy.platform.data

import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.saveddata.SavedData
import org.ian.trainingdummy.core.engine.DpsRankingEntry
import org.ian.trainingdummy.core.engine.RankingEngine
import org.ian.trainingdummy.core.engine.SingleHitRankingEntry
import org.ian.trainingdummy.core.engine.TankRankingEntry
import org.ian.trainingdummy.core.model.DpsSession
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.model.WeaponDescriptor
import org.ian.trainingdummy.platform.combat.WeaponStackCodec

class RankingSavedData : SavedData() {

    val engine: RankingEngine = RankingEngine()
    var isLocked: Boolean = false
        private set
    var minBaseDamageForRank: Double = 0.0
        private set
    var allowNonPlayerEntities: Boolean = true
        private set

    fun recordHitAndDps(hit: HitRecord, session: DpsSession) {
        if (isLocked) return
        if (!allowNonPlayerEntities && !hit.attackerIsPlayer) return
        if (!engine.isBaseDamageEligible(hit, minBaseDamageForRank)) return
        val hitRes = engine.recordHit(hit, minBaseDamageForRank)
        val dpsUpdated = engine.recordDps(hit, session, minBaseDamageForRank)
        if (hitRes.singleHitUpdated || hitRes.tankUpdated || dpsUpdated) {
            setDirty()
        }
    }

    fun clearAll() {
        engine.clear()
        setDirty()
    }

    fun removePlayer(playerQuery: String): Int {
        val removed = engine.removePlayer(playerQuery)
        if (removed > 0) {
            setDirty()
        }
        return removed
    }

    fun setLocked(locked: Boolean): Boolean {
        if (isLocked != locked) {
            isLocked = locked
            setDirty()
        }
        return isLocked
    }

    fun setMinBaseDamage(minDamage: Double): Double {
        val sanitized = if (minDamage.isFinite()) minDamage.coerceAtLeast(0.0) else 0.0
        if (kotlin.math.abs(minBaseDamageForRank - sanitized) > 1e-9) {
            minBaseDamageForRank = sanitized
            setDirty()
        }
        return minBaseDamageForRank
    }

    fun setAllowNonPlayerEntities(allow: Boolean): Boolean {
        if (allowNonPlayerEntities != allow) {
            allowNonPlayerEntities = allow
            setDirty()
        }
        return allowNonPlayerEntities
    }

    override fun save(tag: CompoundTag, registries: HolderLookup.Provider): CompoundTag {
        tag.putBoolean("RankingsLocked", isLocked)
        tag.putDouble("MinBaseDamageForRank", minBaseDamageForRank)
        tag.putBoolean("AllowNonPlayerEntities", allowNonPlayerEntities)
        val snapshot = engine.exportAll()

        val singleList = ListTag()
        for (entry in snapshot.singleHits) {
            singleList.add(CompoundTag().apply {
                putString("Key", entry.entryKey)
                putString("PlayerId", entry.playerId)
                putString("PlayerName", entry.playerName)
                put("Weapon", writeWeapon(entry.weapon, registries))
                putDouble("FinalDamage", entry.finalDamage)
                putDouble("RawDamage", entry.rawDamage)
                putBoolean("Crit", entry.isCritical)
                putLong("Ts", entry.timestampMs)
                putString("Mimic", entry.mimickedEntityId)
                putString("AttackerEntityType", entry.attackerEntityTypeId)
                putBoolean("AttackerIsPlayer", entry.attackerIsPlayer)
                entry.ownerName?.takeIf { it.isNotBlank() }?.let { putString("OwnerName", it) }
            })
        }
        tag.put("SingleHit", singleList)

        val dpsList = ListTag()
        for (entry in snapshot.dpsEntries) {
            dpsList.add(CompoundTag().apply {
                putString("Key", entry.entryKey)
                putString("PlayerId", entry.playerId)
                putString("PlayerName", entry.playerName)
                put("Weapon", writeWeapon(entry.weapon, registries))
                putDouble("PeakDps", entry.peakDps)
                putDouble("AvgDps", entry.averageDps)
                putInt("HitCount", entry.hitCount)
                putLong("Ts", entry.timestampMs)
                putString("Mimic", entry.mimickedEntityId)
                putString("AttackerEntityType", entry.attackerEntityTypeId)
                putBoolean("AttackerIsPlayer", entry.attackerIsPlayer)
                entry.ownerName?.takeIf { it.isNotBlank() }?.let { putString("OwnerName", it) }
            })
        }
        tag.put("Dps", dpsList)

        val tankList = ListTag()
        for (entry in snapshot.tankEntries) {
            tankList.add(CompoundTag().apply {
                putString("Key", entry.entryKey)
                putString("PlayerId", entry.playerId)
                putString("PlayerName", entry.playerName)
                putString("ArmorSig", entry.armorProfileSignature)
                putString("ArmorSummary", entry.armorSummary)
                putDouble("ArmorPoints", entry.armorProtectionPoints)
                putDouble("ArmorToughness", entry.armorToughnessPoints)
                putDouble("ProtEpf", entry.armorProtectionEpf)
                putDouble("MaxTanked", entry.maxSingleHitTanked)
                put("Weapon", writeWeapon(entry.weaponUsed, registries))
                putDouble("PreMit", entry.preMitigationDamage)
                putDouble("FinalTaken", entry.finalDamageTaken)
                putDouble("Mitigated", entry.mitigatedDamage)
                putDouble("MaxHp", entry.dummyMaxHp)
                putLong("Ts", entry.timestampMs)
                putString("AttackerEntityType", entry.attackerEntityTypeId)
                putBoolean("AttackerIsPlayer", entry.attackerIsPlayer)
                entry.ownerName?.takeIf { it.isNotBlank() }?.let { putString("OwnerName", it) }
            })
        }
        tag.put("Tank", tankList)

        return tag
    }

    companion object {
        private const val DATA_NAME = "trainingdummy_rankings"

        fun get(level: ServerLevel): RankingSavedData {
            val overworld = level.server.overworld()
            return overworld.dataStorage.computeIfAbsent(
                Factory(::RankingSavedData, ::load),
                DATA_NAME
            )
        }

        private fun load(tag: CompoundTag, registries: HolderLookup.Provider): RankingSavedData {
            val data = RankingSavedData()
            data.isLocked = tag.getBoolean("RankingsLocked")
            data.minBaseDamageForRank = if (tag.contains("MinBaseDamageForRank")) {
                tag.getDouble("MinBaseDamageForRank").takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
            } else {
                0.0
            }
            data.allowNonPlayerEntities = if (tag.contains("AllowNonPlayerEntities")) {
                tag.getBoolean("AllowNonPlayerEntities")
            } else {
                true
            }
            val singles = mutableListOf<SingleHitRankingEntry>()
            val dpsEntries = mutableListOf<DpsRankingEntry>()
            val tanks = mutableListOf<TankRankingEntry>()

            val singleList = tag.getList("SingleHit", Tag.TAG_COMPOUND.toInt())
            for (i in 0 until singleList.size) {
                val c = singleList.getCompound(i)
                val pId = c.getString("PlayerId")
                val isPlayer = if (c.contains("AttackerIsPlayer")) c.getBoolean("AttackerIsPlayer") else !pId.equals("environment", ignoreCase = true)
                val entityType = c.getString("AttackerEntityType").ifBlank { if (isPlayer) "minecraft:player" else "environment" }
                val owner = c.getString("OwnerName").takeIf { it.isNotBlank() }
                singles.add(
                    SingleHitRankingEntry(
                        entryKey = c.getString("Key"),
                        playerId = pId,
                        playerName = c.getString("PlayerName"),
                        weapon = readWeapon(c.getCompound("Weapon"), registries),
                        finalDamage = c.getDouble("FinalDamage"),
                        rawDamage = c.getDouble("RawDamage"),
                        isCritical = c.getBoolean("Crit"),
                        timestampMs = c.getLong("Ts"),
                        mimickedEntityId = c.getString("Mimic"),
                        attackerEntityTypeId = entityType,
                        attackerIsPlayer = isPlayer,
                        ownerName = owner
                    )
                )
            }

            val dpsList = tag.getList("Dps", Tag.TAG_COMPOUND.toInt())
            for (i in 0 until dpsList.size) {
                val c = dpsList.getCompound(i)
                val pId = c.getString("PlayerId")
                val isPlayer = if (c.contains("AttackerIsPlayer")) c.getBoolean("AttackerIsPlayer") else !pId.equals("environment", ignoreCase = true)
                val entityType = c.getString("AttackerEntityType").ifBlank { if (isPlayer) "minecraft:player" else "environment" }
                val owner = c.getString("OwnerName").takeIf { it.isNotBlank() }
                dpsEntries.add(
                    DpsRankingEntry(
                        entryKey = c.getString("Key"),
                        playerId = pId,
                        playerName = c.getString("PlayerName"),
                        weapon = readWeapon(c.getCompound("Weapon"), registries),
                        peakDps = c.getDouble("PeakDps"),
                        averageDps = c.getDouble("AvgDps"),
                        hitCount = c.getInt("HitCount"),
                        timestampMs = c.getLong("Ts"),
                        mimickedEntityId = c.getString("Mimic"),
                        attackerEntityTypeId = entityType,
                        attackerIsPlayer = isPlayer,
                        ownerName = owner
                    )
                )
            }

            val tankList = tag.getList("Tank", Tag.TAG_COMPOUND.toInt())
            for (i in 0 until tankList.size) {
                val c = tankList.getCompound(i)
                val pId = c.getString("PlayerId")
                val isPlayer = if (c.contains("AttackerIsPlayer")) c.getBoolean("AttackerIsPlayer") else !pId.equals("environment", ignoreCase = true)
                val entityType = c.getString("AttackerEntityType").ifBlank { if (isPlayer) "minecraft:player" else "environment" }
                val owner = c.getString("OwnerName").takeIf { it.isNotBlank() }
                tanks.add(
                    TankRankingEntry(
                        entryKey = c.getString("Key"),
                        playerId = pId,
                        playerName = c.getString("PlayerName"),
                        armorProfileSignature = c.getString("ArmorSig"),
                        armorSummary = c.getString("ArmorSummary").ifBlank { c.getString("ArmorSig") },
                        armorProtectionPoints = c.getDouble("ArmorPoints"),
                        armorToughnessPoints = c.getDouble("ArmorToughness"),
                        armorProtectionEpf = c.getDouble("ProtEpf"),
                        maxSingleHitTanked = c.getDouble("MaxTanked"),
                        weaponUsed = readWeapon(c.getCompound("Weapon"), registries),
                        preMitigationDamage = c.getDouble("PreMit"),
                        finalDamageTaken = c.getDouble("FinalTaken"),
                        mitigatedDamage = c.getDouble("Mitigated"),
                        dummyMaxHp = c.getDouble("MaxHp"),
                        timestampMs = c.getLong("Ts"),
                        attackerEntityTypeId = entityType,
                        attackerIsPlayer = isPlayer,
                        ownerName = owner
                    )
                )
            }

            data.engine.loadSnapshot(singles, dpsEntries, tanks)
            return data
        }

        private fun writeWeapon(weapon: WeaponDescriptor, registries: HolderLookup.Provider): CompoundTag = CompoundTag().apply {
            putString("ItemId", weapon.itemId)
            putString("Name", weapon.displayName)
            putBoolean("Ranged", weapon.isRanged)
            val cats = ListTag()
            weapon.categories.forEach { cats.add(StringTag.valueOf(it)) }
            put("Cats", cats)
            val exactStack = WeaponStackCodec.resolveExactItemStack(weapon, registries)
            val stackTag = WeaponStackCodec.encodeToTag(exactStack, registries)
            if (stackTag != null) {
                put("ItemStack", stackTag)
            }
        }

        private fun readWeapon(tag: CompoundTag, registries: HolderLookup.Provider): WeaponDescriptor {
            val cats = linkedSetOf<String>()
            val list = tag.getList("Cats", Tag.TAG_STRING.toInt())
            for (i in 0 until list.size) {
                cats.add(list.getString(i))
            }
            val base = WeaponDescriptor(
                itemId = tag.getString("ItemId"),
                displayName = tag.getString("Name"),
                categories = cats,
                isRanged = tag.getBoolean("Ranged")
            )
            val decodedStack = if (tag.contains("ItemStack")) {
                WeaponStackCodec.decodeFromTag(tag.get("ItemStack"), registries)
            } else {
                net.minecraft.world.item.ItemStack.EMPTY
            }
            return WeaponStackCodec.attachItemStack(base, decodedStack, registries)
        }
    }
}
