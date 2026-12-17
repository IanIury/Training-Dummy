package org.ian.trainingdummy.platform.block

import net.minecraft.core.BlockPos
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.nbt.Tag
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientGamePacketListener
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import org.ian.trainingdummy.core.config.DisplayBlockConfig
import org.ian.trainingdummy.core.config.DisplayContentMode
import org.ian.trainingdummy.core.config.RankingCategory
import org.ian.trainingdummy.core.config.RankingFilter
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.ui.DummyTelemetrySnapshot
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.data.RankingSavedData
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.network.PayloadCodecs
import org.ian.trainingdummy.platform.registry.ModBlockEntities
import java.util.Locale
import java.util.UUID

/**
 * BlockEntity for DisplayBlock. Tracks a linked TrainingDummyEntity and syncs formatted display lines cleanly.
 */
class DisplayBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(ModBlockEntities.DISPLAY_BLOCK_ENTITY, pos, state) {

    var linkedDummyUuid: UUID? = null
        private set
    var displayConfig: DisplayBlockConfig = DisplayBlockConfig()
        private set
    var cachedTitle: String = "display.trainingdummy.title.board"
        private set
    var cachedLines: List<Pair<String, String>> = listOf("ui.trainingdummy.hud.status" to "display.trainingdummy.action.use_linker")
        private set
    var syncedDummyTheme: UiThemeProfile? = null
        private set
    var syncedSnapshot: DummyTelemetrySnapshot? = null
        private set
    var syncedCombatMode: CombatMode? = null
        private set

    private var tickCounter: Int = 0
    private var lastSyncedHash: Int = 0

    fun resolveEffectiveTheme(clientFallback: UiThemeProfile): UiThemeProfile {
        val base = when {
            displayConfig.useLinkedDummyTheme && syncedDummyTheme != null -> syncedDummyTheme!!
            displayConfig.customTheme != null -> displayConfig.customTheme!!
            else -> clientFallback
        }
        return base
    }

    fun bindDummy(uuid: UUID) {
        linkedDummyUuid = uuid
        lastSyncedHash = 0
        setChanged()
        refreshFromWorld()
        val srvLevel = level as? ServerLevel ?: return
        srvLevel.sendBlockUpdated(worldPosition, blockState, blockState, 3)
    }

    fun updateConfig(newConfig: DisplayBlockConfig) {
        displayConfig = newConfig.coerced()
        setChanged()
        refreshFromWorld()
    }

    fun refreshFromWorld() {
        val srvLevel = level as? ServerLevel ?: return
        val dummy = linkedDummyUuid?.let { srvLevel.getEntity(it) as? TrainingDummyEntity }

        syncedDummyTheme = dummy?.dummyConfig?.themeProfile

        val effectiveContent = displayConfig.contentMode
        val newTitle: String
        val newLines = mutableListOf<Pair<String, String>>()

        if (effectiveContent == DisplayContentMode.RANKING_LEADERBOARD) {
            syncedSnapshot = null
            syncedCombatMode = null
            newTitle = "display.trainingdummy.title.ranking|${displayConfig.rankingCategory.name}"
            val rankings = RankingSavedData.get(srvLevel).engine
            val filter = RankingFilter(
                category = displayConfig.rankingCategory,
                weaponCategoryTag = displayConfig.rankingWeaponFilter,
                limit = displayConfig.maxEntriesShown
            )
            when (displayConfig.rankingCategory) {
                RankingCategory.SINGLE_HIT -> {
                    rankings.querySingleHit(filter).forEachIndexed { idx, e ->
                        newLines.add("#${idx + 1} ${e.playerName}" to "${fmt(e.rawDamage)} (${e.weapon.displayName.take(12)})")
                    }
                }
                RankingCategory.DPS -> {
                    rankings.queryDps(filter).forEachIndexed { idx, e ->
                        newLines.add("#${idx + 1} ${e.playerName}" to "${fmt(e.peakDps)} DPS")
                    }
                }
                RankingCategory.TANK_SURVIVAL -> {
                    rankings.queryTank(filter).forEachIndexed { idx, e ->
                        newLines.add("#${idx + 1} ${e.playerName}" to "${fmt(e.mitigatedDamage)} MIT")
                    }
                }
            }
            if (newLines.isEmpty()) {
                newLines.add("display.trainingdummy.label.leaderboard" to "display.trainingdummy.leaderboard.empty")
            }
        } else if (dummy == null) {
            syncedSnapshot = null
            syncedCombatMode = null
            newTitle = "display.trainingdummy.title.unlinked"
            newLines.add("display.trainingdummy.label.action" to "display.trainingdummy.action.use_linker")
        } else {
            val snap = dummy.buildTelemetrySnapshot()
            val modeToRender = when (effectiveContent) {
                DisplayContentMode.FOLLOW_DUMMY_MODE -> snap.config.effectiveMode()
                DisplayContentMode.DAMAGE_BREAKDOWN -> CombatMode.ADVANCED
                DisplayContentMode.DPS_SUMMARY -> CombatMode.DPS
                DisplayContentMode.ACCUMULATOR_SUMMARY -> CombatMode.ACCUMULATOR
                DisplayContentMode.COMPARISON_TOP -> CombatMode.COMPARISON
                DisplayContentMode.TANK_SURVIVAL -> CombatMode.TANK
                DisplayContentMode.RANKING_LEADERBOARD -> CombatMode.SIMPLE
            }
            syncedCombatMode = modeToRender
            syncedSnapshot = snap.copy(config = snap.config.copy(activeMode = modeToRender))
            newTitle = "Dummy • ${modeToRender.name}"
            val hit = snap.lastHit
            val dps = snap.dpsSession

            when (modeToRender) {
                CombatMode.SIMPLE, CombatMode.ADVANCED -> {
                    if (hit == null) {
                        newLines.add("Status" to "Waiting for hit...")
                    } else {
                        val bd = hit.breakdown
                        newLines.add("Final Damage" to "${fmt(bd.finalDamage)}${if (bd.isCritical) " CRIT" else ""}")
                        newLines.add("Pre-Mitigation" to fmt(bd.preMitigationDamage))
                        newLines.add("Mitigated" to "-${fmt(bd.mitigatedDamage)} (${fmt(bd.mitigationPercent, 0)}%)")
                        newLines.add("Damage Type" to bd.damageType.displayName)
                        val remaining = (displayConfig.maxEntriesShown - newLines.size).coerceAtLeast(0)
                        bd.steps.filter { it.type != org.ian.trainingdummy.core.model.DamageStepType.RAW_BASE }
                            .take(remaining)
                            .forEach { step ->
                                val sign = if (step.delta >= 0) "+" else ""
                                newLines.add(step.label.take(18) to "$sign${fmt(step.delta)}")
                            }
                    }
                }

                CombatMode.DPS -> {
                    newLines.add("Window DPS" to fmt(dps.currentWindowDps))
                    newLines.add("Average DPS" to fmt(dps.averageDps))
                    newLines.add("Peak DPS" to fmt(dps.peakDps))
                    newLines.add("Total / Hits" to "${fmt(dps.totalDamage)} (${dps.hitCount})")
                }

                CombatMode.COMPARISON -> {
                    if (snap.comparison.entries.isEmpty()) {
                        newLines.add("Comparison" to "Hit with weapons")
                    } else {
                        snap.comparison.entries.take(displayConfig.maxEntriesShown).forEachIndexed { idx, e ->
                            newLines.add("${idx + 1}. ${e.weapon.displayName.take(15)}" to "${fmt(e.averageDamagePerHit)}/hit | ${fmt(e.dps)} DPS")
                        }
                    }
                }

                CombatMode.TANK -> {
                    if (hit == null) {
                        newLines.add("Max HP" to fmt(snap.config.tankMaxHp))
                        newLines.add("Status" to "Waiting for hit...")
                    } else {
                        newLines.add("Survival" to if (hit.survivedTankCheck) "SURVIVED" else "LETHAL")
                        newLines.add("Incoming Raw" to fmt(hit.preMitigationDamage))
                        newLines.add("Mitigated" to fmt(hit.mitigatedDamage))
                        newLines.add("Taken / Max" to "${fmt(hit.finalDamage)} / ${fmt(hit.dummyMaxHp)}")
                    }
                }

                CombatMode.PROJECTILE -> {
                    val pm = hit?.projectileMetrics
                    if (pm == null) {
                        newLines.add("Projectile" to "Shoot with bow/trident")
                    } else {
                        newLines.add("Projectile" to pm.projectileDisplayName)
                        newLines.add("Damage" to fmt(hit.finalDamage))
                        newLines.add("Distance" to "${fmt(pm.distanceBlocks, 2)} m")
                        newLines.add("Impact Speed" to "${fmt(pm.impactSpeedBlocksPerSecond)} b/s")
                    }
                }

                CombatMode.ACCUMULATOR -> {
                    val acc = snap.accumulatorSession
                    newLines.add("Total Damage" to fmt(acc.totalDamage))
                    newLines.add("Total Hits" to "${acc.hitCount}")
                    newLines.add("Avg DPS" to fmt(acc.averageDps))
                    newLines.add("Highest Hit" to fmt(acc.highestHit))
                }
            }
        }

        cachedTitle = newTitle
        cachedLines = newLines
        val newHash = newTitle.hashCode() * 31 +
            newLines.hashCode() +
            displayConfig.hashCode() +
            (syncedDummyTheme?.hashCode() ?: 0) +
            (syncedSnapshot?.hashCode() ?: 0) +
            (syncedCombatMode?.hashCode() ?: 0)
        if (newHash != lastSyncedHash) {
            lastSyncedHash = newHash
            setChanged()
            srvLevel.sendBlockUpdated(worldPosition, blockState, blockState, 3)
        }
    }

    override fun saveAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.saveAdditional(tag, registries)
        linkedDummyUuid?.let { tag.putUUID("LinkedDummy", it) }
        tag.putString("ContentMode", displayConfig.contentMode.name)
        tag.putString("RankingCat", displayConfig.rankingCategory.name)
        displayConfig.rankingWeaponFilter?.let { tag.putString("RankingTag", it) }
        tag.putInt("MaxEntries", displayConfig.maxEntriesShown)
        tag.putFloat("PanelW", displayConfig.panelWidthBlocks)
        tag.putFloat("PanelH", displayConfig.panelHeightBlocks)
        tag.putBoolean("ShowHeader", displayConfig.showHeader)
        tag.putFloat("BgOpacity", displayConfig.backgroundOpacity)
        tag.putFloat("PanelOffsetY", displayConfig.panelOffsetYBlocks)
        tag.putFloat("PanelScale", displayConfig.panelScale)
        tag.putFloat("PanelPitch", displayConfig.panelPitchDeg)
        tag.putBoolean("UseDummyTheme", displayConfig.useLinkedDummyTheme)
        displayConfig.customTheme?.let { tag.put("CustomTheme", PayloadCodecs.writeThemeTag(it)) }
        syncedDummyTheme?.let { tag.put("SyncedDummyTheme", PayloadCodecs.writeThemeTag(it)) }

        tag.putString("CachedTitle", cachedTitle)
        val linesList = ListTag()
        for ((k, v) in cachedLines) {
            linesList.add(CompoundTag().apply {
                putString("K", k)
                putString("V", v)
            })
        }
        tag.put("CachedLines", linesList)
        syncedCombatMode?.let { tag.putString("SyncedMode", it.id) }
        syncedSnapshot?.let { snap ->
            tag.put("SyncedSnap", CompoundTag().apply {
                putDouble("TankMaxHp", snap.config.tankMaxHp)
                putLong("DpsWinMs", snap.config.dpsWindowMs)
                putLong("DpsIdleMs", snap.config.dpsInactivityResetMs)
                putString("MimicName", snap.config.mimicryProfile.displayName)
                putString("MimicId", snap.config.mimicryProfile.entityTypeId)
                snap.lastHit?.let { put("LastHit", PayloadCodecs.writeHitRecordTag(it, registries)) }
                val dps = snap.dpsSession
                putBoolean("DpsActive", dps.isActive)
                putDouble("DpsTotal", dps.totalDamage)
                putInt("DpsHits", dps.hitCount)
                putDouble("DpsWin", dps.currentWindowDps)
                putDouble("DpsAvg", dps.averageDps)
                putDouble("DpsPeak", dps.peakDps)
                putDouble("DpsDur", dps.combatDurationSeconds)
                putDouble("DpsIdle", dps.idleRemainingSeconds)
                val acc = snap.accumulatorSession
                putDouble("AccTotal", acc.totalDamage)
                putDouble("AccRaw", acc.totalRawDamage)
                putDouble("AccMit", acc.totalMitigatedDamage)
                putInt("AccHits", acc.hitCount)
                putDouble("AccHigh", acc.highestHit)
                putDouble("AccLast", acc.lastHitDamage)
                putLong("AccFirstMs", acc.firstHitTimeMs)
                putLong("AccLastMs", acc.lastHitTimeMs)
                val cmpList = ListTag()
                snap.recentComparisonHits.take(2).forEach { cmpList.add(PayloadCodecs.writeHitRecordTag(it, registries)) }
                put("CmpHits", cmpList)
            })
        }
    }

    override fun loadAdditional(tag: CompoundTag, registries: HolderLookup.Provider) {
        super.loadAdditional(tag, registries)
        linkedDummyUuid = if (tag.hasUUID("LinkedDummy")) tag.getUUID("LinkedDummy") else null
        val contentMode = runCatching { DisplayContentMode.valueOf(tag.getString("ContentMode")) }
            .getOrDefault(DisplayContentMode.FOLLOW_DUMMY_MODE)
        val rankingCat = runCatching { RankingCategory.valueOf(tag.getString("RankingCat")) }
            .getOrDefault(RankingCategory.SINGLE_HIT)
        val rankingTag = if (tag.contains("RankingTag")) tag.getString("RankingTag") else null
        val customTheme = if (tag.contains("CustomTheme", Tag.TAG_COMPOUND.toInt())) {
            PayloadCodecs.readThemeTag(tag.getCompound("CustomTheme"))
        } else null
        syncedDummyTheme = if (tag.contains("SyncedDummyTheme", Tag.TAG_COMPOUND.toInt())) {
            PayloadCodecs.readThemeTag(tag.getCompound("SyncedDummyTheme"))
        } else null

        displayConfig = DisplayBlockConfig(
            contentMode = contentMode,
            rankingCategory = rankingCat,
            rankingWeaponFilter = rankingTag,
            maxEntriesShown = if (tag.contains("MaxEntries")) tag.getInt("MaxEntries") else 5,
            panelWidthBlocks = if (tag.contains("PanelW")) tag.getFloat("PanelW") else 2.0f,
            panelHeightBlocks = if (tag.contains("PanelH")) tag.getFloat("PanelH") else 1.25f,
            showHeader = if (tag.contains("ShowHeader")) tag.getBoolean("ShowHeader") else true,
            backgroundOpacity = if (tag.contains("BgOpacity")) tag.getFloat("BgOpacity") else 0.85f,
            panelOffsetYBlocks = if (tag.contains("PanelOffsetY")) tag.getFloat("PanelOffsetY") else 0.28f,
            panelScale = if (tag.contains("PanelScale")) tag.getFloat("PanelScale") else 1.0f,
            useLinkedDummyTheme = if (tag.contains("UseDummyTheme")) tag.getBoolean("UseDummyTheme") else true,
            customTheme = customTheme,
            panelPitchDeg = if (tag.contains("PanelPitch")) tag.getFloat("PanelPitch") else 0.0f
        ).coerced()

        if (tag.contains("CachedTitle")) {
            cachedTitle = tag.getString("CachedTitle")
        }
        if (tag.contains("CachedLines", Tag.TAG_LIST.toInt())) {
            val list = tag.getList("CachedLines", Tag.TAG_COMPOUND.toInt())
            val loaded = mutableListOf<Pair<String, String>>()
            for (i in 0 until list.size) {
                val c = list.getCompound(i)
                loaded.add(c.getString("K") to c.getString("V"))
            }
            if (loaded.isNotEmpty()) {
                cachedLines = loaded
            }
        }
        syncedCombatMode = if (tag.contains("SyncedMode")) CombatMode.fromId(tag.getString("SyncedMode")) else null
        syncedSnapshot = if (tag.contains("SyncedSnap", Tag.TAG_COMPOUND.toInt())) {
            val st = tag.getCompound("SyncedSnap")
            val mode = syncedCombatMode ?: CombatMode.SIMPLE
            val cfg = org.ian.trainingdummy.core.config.DummyConfig(
                tier = org.ian.trainingdummy.core.model.DummyTier.UPGRADED,
                activeMode = mode,
                tankMaxHp = if (st.contains("TankMaxHp")) st.getDouble("TankMaxHp") else 20.0,
                dpsWindowMs = if (st.contains("DpsWinMs")) st.getLong("DpsWinMs") else 5000L,
                dpsInactivityResetMs = if (st.contains("DpsIdleMs")) st.getLong("DpsIdleMs") else 5000L,
                mimicryProfile = org.ian.trainingdummy.core.model.EntityMimicryProfile(
                    entityTypeId = st.getString("MimicId").ifBlank { org.ian.trainingdummy.core.model.EntityMimicryProfile.DEFAULT_ID },
                    displayName = st.getString("MimicName").ifBlank { "Training Dummy" }
                )
            )
            val last = if (st.contains("LastHit", Tag.TAG_COMPOUND.toInt())) {
                PayloadCodecs.readHitRecordTag(st.getCompound("LastHit"), registries)
            } else null
            val dps = org.ian.trainingdummy.core.model.DpsSession(
                isActive = st.getBoolean("DpsActive"),
                totalDamage = st.getDouble("DpsTotal"),
                hitCount = st.getInt("DpsHits"),
                currentWindowDps = st.getDouble("DpsWin"),
                averageDps = st.getDouble("DpsAvg"),
                peakDps = st.getDouble("DpsPeak"),
                combatDurationSeconds = st.getDouble("DpsDur"),
                idleRemainingSeconds = st.getDouble("DpsIdle")
            )
            val acc = org.ian.trainingdummy.core.model.AccumulatorSession(
                totalDamage = st.getDouble("AccTotal"),
                totalRawDamage = st.getDouble("AccRaw"),
                totalMitigatedDamage = st.getDouble("AccMit"),
                hitCount = st.getInt("AccHits"),
                highestHit = st.getDouble("AccHigh"),
                lastHitDamage = st.getDouble("AccLast"),
                firstHitTimeMs = st.getLong("AccFirstMs"),
                lastHitTimeMs = st.getLong("AccLastMs")
            )
            val cmpList = st.getList("CmpHits", Tag.TAG_COMPOUND.toInt())
            val cmpHits = ArrayList<HitRecord>(cmpList.size)
            for (i in 0 until minOf(2, cmpList.size)) {
                cmpHits.add(PayloadCodecs.readHitRecordTag(cmpList.getCompound(i), registries))
            }
            DummyTelemetrySnapshot(
                config = cfg,
                lastHit = last,
                dpsSession = dps,
                accumulatorSession = acc,
                recentComparisonHits = cmpHits
            )
        } else null
    }

    override fun getUpdateTag(registries: HolderLookup.Provider): CompoundTag = saveWithoutMetadata(registries)

    override fun getUpdatePacket(): Packet<ClientGamePacketListener>? = ClientboundBlockEntityDataPacket.create(this)

    companion object {
        fun tickServer(level: Level, pos: BlockPos, state: BlockState, entity: DisplayBlockEntity) {
            if (level.isClientSide) return
            entity.tickCounter++
            if (entity.tickCounter % 5 == 0) {
                entity.refreshFromWorld()
            }
        }

        private fun fmt(v: Double, dec: Int = 1): String = String.format(Locale.US, "%.${dec}f", v)
    }
}
