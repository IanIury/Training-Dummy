package org.ian.trainingdummy.client.state

import net.minecraft.client.Minecraft
import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.config.SidePanelConfig
import org.ian.trainingdummy.core.engine.HitHistoryRingBuffer
import org.ian.trainingdummy.core.model.AccumulatorSession
import org.ian.trainingdummy.core.model.DamageCategory
import org.ian.trainingdummy.core.model.HitHistoryEntry
import org.ian.trainingdummy.core.model.HitRecord
import org.ian.trainingdummy.core.ui.DummyTelemetrySnapshot
import org.ian.trainingdummy.core.ui.UiThemeProfile
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.network.ClientPacketSink
import org.ian.trainingdummy.platform.network.payloads.HitFeedbackPayload
import org.ian.trainingdummy.platform.network.payloads.OpenDisplayBlockScreenPayload
import org.ian.trainingdummy.platform.network.payloads.OpenDummyScreenPayload
import org.ian.trainingdummy.platform.network.payloads.OpenManagementBlockScreenPayload
import org.ian.trainingdummy.platform.network.payloads.SyncDummyDetailsPayload
import org.ian.trainingdummy.platform.network.payloads.SyncDummyStatePayload
import org.ian.trainingdummy.platform.network.payloads.SyncRankingsPayload
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random

data class FloatingDamageInstance(
    val dummyEntityId: Int,
    val x: Double,
    val y: Double,
    val z: Double,
    val vx: Double,
    val vy: Double,
    val vz: Double,
    val amount: Double,
    val isCritical: Boolean,
    val wasBlockedByShield: Boolean,
    val category: DamageCategory,
    val damageTypeName: String,
    val spawnTimeMs: Long,
    val lifetimeMs: Long = 1350L
)

/**
 * Client-side telemetry cache, floating damage pool, and packet sink.
 */
object ClientCombatCache : ClientPacketSink {

    var themeProfile: UiThemeProfile = UiThemeProfile.DEFAULT
        private set
    var sidePanelConfig: SidePanelConfig = SidePanelConfig()
        private set
    var overrideDummyThemes: Boolean = false
        private set
    var recentMimicryIds: List<String> = emptyList()
        private set

    private val telemetryByDummy = ConcurrentHashMap<Int, DummyTelemetrySnapshot>()
    private val detailsByDummy = ConcurrentHashMap<Int, SyncDummyDetailsPayload>()
    private val lastHitClientMsByDummy = ConcurrentHashMap<Int, Long>()
    private val hitHistoryByDummy = ConcurrentHashMap<Int, HitHistoryRingBuffer>()
    val floatingNumbers = CopyOnWriteArrayList<FloatingDamageInstance>()

    @Volatile
    var openDummyScreenId: Int = -1
        private set

    @Volatile
    var activeDummyId: Int = -1
        private set

    @Volatile
    var lastHitReceivedMs: Long = 0L
        private set

    @Volatile
    var hudForceHidden: Boolean = false
        private set

    @Volatile
    private var hudAnchorX: Double = Double.NaN

    @Volatile
    private var hudAnchorY: Double = Double.NaN

    @Volatile
    private var hudAnchorZ: Double = Double.NaN

    private var distanceCheckTickCounter: Int = 0

    @Volatile
    var lastStatusBanner: Pair<String, Long>? = null
        private set

    @Volatile
    var latestRankings: SyncRankingsPayload? = null
        private set

    var onOpenDummyScreenCallback: ((OpenDummyScreenPayload) -> Unit)? = null
    var onRankingsSyncedCallback: ((SyncRankingsPayload) -> Unit)? = null
    var onOpenDisplayBlockScreenCallback: ((OpenDisplayBlockScreenPayload) -> Unit)? = null
    var onOpenManagementBlockScreenCallback: ((OpenManagementBlockScreenPayload) -> Unit)? = null

    fun initPrefs() {
        ThemePackManager.ensureInitialized()
        val prefs = ClientThemeStorage.load()
        themeProfile = prefs.theme
        sidePanelConfig = prefs.sidePanel
        overrideDummyThemes = prefs.overrideDummyThemes
        recentMimicryIds = prefs.recentMimicryIds
    }

    fun updatePreferences(
        theme: UiThemeProfile,
        sidePanel: SidePanelConfig,
        overrideDummyThemes: Boolean = this.overrideDummyThemes
    ) {
        themeProfile = theme
        sidePanelConfig = sidePanel.coerced()
        this.overrideDummyThemes = overrideDummyThemes
        ClientThemeStorage.save(themeProfile, sidePanelConfig, this.overrideDummyThemes, recentMimicryIds)
    }

    fun recordRecentMimicry(entityId: String) {
        if (entityId.isBlank() || entityId == org.ian.trainingdummy.core.model.EntityMimicryProfile.DEFAULT_ID) return
        val next = listOf(entityId) + recentMimicryIds.filter { it != entityId }
        recentMimicryIds = next.take(5)
        ClientThemeStorage.save(themeProfile, sidePanelConfig, overrideDummyThemes, recentMimicryIds)
    }

    fun resolveThemeFor(dummyConfig: DummyConfig?): UiThemeProfile =
        if (overrideDummyThemes) themeProfile else (dummyConfig?.themeProfile ?: UiThemeProfile.DEFAULT)

    fun resolveUiTheme(): UiThemeProfile =
        getActiveTelemetry()?.let { resolveThemeFor(it.config) } ?: themeProfile

    fun getTelemetry(dummyEntityId: Int): DummyTelemetrySnapshot? = telemetryByDummy[dummyEntityId]

    fun getLastHitClientMs(dummyEntityId: Int): Long = lastHitClientMsByDummy[dummyEntityId] ?: 0L

    fun getHitHistory(dummyEntityId: Int): List<HitHistoryEntry> =
        hitHistoryByDummy[dummyEntityId]?.snapshot() ?: emptyList()

    fun clearHitHistory(dummyEntityId: Int) {
        hitHistoryByDummy[dummyEntityId]?.clear()
        telemetryByDummy.computeIfPresent(dummyEntityId) { _, prev ->
            prev.copy(accumulatorSession = AccumulatorSession.EMPTY)
        }
    }

    fun setOpenDummyScreenId(dummyEntityId: Int) {
        openDummyScreenId = dummyEntityId
    }

    fun getDetails(dummyEntityId: Int): SyncDummyDetailsPayload? = detailsByDummy[dummyEntityId]

    fun getActiveStatusBanner(nowMs: Long = System.currentTimeMillis()): String? {
        val banner = lastStatusBanner ?: return null
        return if (nowMs - banner.second <= 5_000L) banner.first else null
    }

    fun getActiveTelemetry(): DummyTelemetrySnapshot? {
        if (activeDummyId < 0) return null
        return telemetryByDummy[activeDummyId]
    }

    fun pruneFloatingNumbers(nowMs: Long) {
        floatingNumbers.removeIf { nowMs - it.spawnTimeMs >= it.lifetimeMs }
    }

    override fun onHitFeedback(payload: HitFeedbackPayload) {
        val prev = telemetryByDummy[payload.dummyEntityId]
        val compHits = if (payload.recentComparisonHits.isNotEmpty()) {
            payload.recentComparisonHits
        } else {
            HitHistoryRingBuffer.updateDistinctComparisonPair(prev?.recentComparisonHits.orEmpty(), payload.hit)
        }
        val snap = DummyTelemetrySnapshot(
            config = payload.config,
            lastHit = payload.hit,
            dpsSession = payload.dpsSession,
            accumulatorSession = payload.accumulatorSession,
            comparison = payload.comparison,
            recentComparisonHits = compHits
        )
        telemetryByDummy[payload.dummyEntityId] = snap
        val nowMs = System.currentTimeMillis()
        lastHitClientMsByDummy[payload.dummyEntityId] = nowMs

        if (payload.triggerHudOverlay) {
            activeDummyId = payload.dummyEntityId
            lastHitReceivedMs = nowMs
            hudForceHidden = false
            val p = Minecraft.getInstance().player
            if (p != null) {
                hudAnchorX = p.x
                hudAnchorY = p.y
                hudAnchorZ = p.z
            } else {
                hudAnchorX = Double.NaN
            }
        }

        if (openDummyScreenId == payload.dummyEntityId || activeDummyId == payload.dummyEntityId || payload.triggerHudOverlay) {
            val ring = hitHistoryByDummy.computeIfAbsent(payload.dummyEntityId) {
                if (hitHistoryByDummy.size > 16) hitHistoryByDummy.clear()
                HitHistoryRingBuffer(HitHistoryRingBuffer.DEFAULT_CAPACITY)
            }
            ring.record(payload.hit)
        }

        val level = Minecraft.getInstance().level
        val dummy = level?.getEntity(payload.dummyEntityId) as? TrainingDummyEntity
        dummy?.visualAnim?.requestHit(
            pitch = payload.hitPitch,
            roll = payload.hitRoll,
            strength = payload.hitStrength,
            isMace = payload.isMaceHit,
            finalDamage = payload.hit.finalDamage.toFloat(),
            blocked = payload.hit.breakdown.wasBlockedByShield
        )

        if (payload.config.effectiveFloatingDamageEnabled()) {
            spawnFloatingNumber(payload.dummyEntityId, payload.hit)
        }
    }

    override fun onSyncDummyState(payload: SyncDummyStatePayload) {
        telemetryByDummy[payload.dummyEntityId] = DummyTelemetrySnapshot(
            config = payload.config,
            lastHit = payload.lastHit,
            dpsSession = payload.dpsSession,
            accumulatorSession = payload.accumulatorSession,
            comparison = payload.comparison,
            recentComparisonHits = payload.recentComparisonHits
        )
        if (payload.lastHit == null && !payload.dpsSession.isActive && !payload.accumulatorSession.hasData) {
            hitHistoryByDummy[payload.dummyEntityId]?.clear()
            lastHitClientMsByDummy.remove(payload.dummyEntityId)
            if (payload.dummyEntityId == activeDummyId) {
                lastHitReceivedMs = 0L
                hudForceHidden = true
            }
        }
    }

    /**
     * Runs once per client tick, performing the 5.0-block distance check only once every 20 ticks (1s)
     * AND only while the on-screen HUD timer is actively counting down.
     */
    fun tickHudDistanceCheck() {
        if (hudForceHidden || activeDummyId < 0 || lastHitReceivedMs <= 0L) return
        val panelCfg = sidePanelConfig
        if (!panelCfg.enabled) return
        val snap = telemetryByDummy[activeDummyId] ?: return
        val theme = resolveThemeFor(snap.config)
        if (!theme.outputDisplayMode.showsHud) return

        val timeoutMs = (panelCfg.displayTimeoutSeconds.coerceIn(2.0f, 30.0f) * 1000.0f).toLong()
        val now = System.currentTimeMillis()
        if ((now - lastHitReceivedMs) > timeoutMs) {
            hudForceHidden = true
            return
        }

        distanceCheckTickCounter++
        if (distanceCheckTickCounter % 20 != 0) return

        val player = Minecraft.getInstance().player ?: return
        if (!hudAnchorX.isNaN() && org.ian.trainingdummy.core.engine.HudTargetingEvaluator.hasMovedBeyondHudRange(
                hudAnchorX, hudAnchorY, hudAnchorZ,
                player.x, player.y, player.z
            )
        ) {
            hudForceHidden = true
            lastHitReceivedMs = 0L
        }
    }

    override fun onSyncDummyDetails(payload: SyncDummyDetailsPayload) {
        detailsByDummy[payload.dummyEntityId] = payload
        val level = Minecraft.getInstance().level
        val dummy = level?.getEntity(payload.dummyEntityId) as? TrainingDummyEntity
        dummy?.applyCurioRecords(payload.curioSlots)
        if (!payload.statusMessage.isNullOrBlank()) {
            val localized = org.ian.trainingdummy.client.ui.ClientI18n.resolveEncodedMessage(payload.statusMessage)
            lastStatusBanner = localized to System.currentTimeMillis()
        }
    }

    override fun onOpenDummyScreen(payload: OpenDummyScreenPayload) {
        activeDummyId = payload.dummyEntityId
        openDummyScreenId = payload.dummyEntityId
        telemetryByDummy[payload.dummyEntityId] = DummyTelemetrySnapshot(
            config = payload.config,
            lastHit = payload.lastHit,
            dpsSession = payload.dpsSession,
            accumulatorSession = payload.accumulatorSession,
            comparison = payload.comparison,
            recentComparisonHits = payload.recentComparisonHits
        )
        val ring = hitHistoryByDummy.computeIfAbsent(payload.dummyEntityId) {
            HitHistoryRingBuffer(HitHistoryRingBuffer.DEFAULT_CAPACITY)
        }
        ring.replaceAll(payload.recentHits)
        onOpenDummyScreenCallback?.invoke(payload)
    }

    override fun onSyncRankings(payload: SyncRankingsPayload) {
        latestRankings = payload
        onRankingsSyncedCallback?.invoke(payload)
    }

    override fun onOpenDisplayBlockScreen(payload: OpenDisplayBlockScreenPayload) {
        onOpenDisplayBlockScreenCallback?.invoke(payload)
    }

    override fun onOpenManagementBlockScreen(payload: OpenManagementBlockScreenPayload) {
        onOpenManagementBlockScreenCallback?.invoke(payload)
    }

    private fun spawnFloatingNumber(dummyEntityId: Int, hit: HitRecord) {
        val level = Minecraft.getInstance().level ?: return
        val entity = level.getEntity(dummyEntityId) as? TrainingDummyEntity ?: return

        val spreadX = (Random.nextDouble() - 0.5) * 0.45
        val spreadZ = (Random.nextDouble() - 0.5) * 0.45
        val vx = (Random.nextDouble() - 0.5) * 0.025
        val vy = if (hit.breakdown.isCritical) 0.048 else 0.036
        val vz = (Random.nextDouble() - 0.5) * 0.025

        floatingNumbers.add(
            FloatingDamageInstance(
                dummyEntityId = dummyEntityId,
                x = entity.x + spreadX,
                y = entity.y + entity.bbHeight + 0.15,
                z = entity.z + spreadZ,
                vx = vx,
                vy = vy,
                vz = vz,
                amount = hit.finalDamage,
                isCritical = hit.breakdown.isCritical,
                wasBlockedByShield = hit.breakdown.wasBlockedByShield,
                category = hit.breakdown.damageType.category,
                damageTypeName = hit.breakdown.damageType.displayName,
                spawnTimeMs = System.currentTimeMillis(),
                lifetimeMs = if (hit.breakdown.isCritical) 1550L else 1250L
            )
        )

        if (floatingNumbers.size > 64) {
            floatingNumbers.removeAt(0)
        }
    }

    fun updateLocalConfigPreview(dummyEntityId: Int, newConfig: DummyConfig) {
        val prev = telemetryByDummy[dummyEntityId] ?: DummyTelemetrySnapshot()
        telemetryByDummy[dummyEntityId] = prev.copy(config = newConfig)
    }
}
