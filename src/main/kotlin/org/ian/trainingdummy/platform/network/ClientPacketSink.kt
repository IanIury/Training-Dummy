package org.ian.trainingdummy.platform.network

import org.ian.trainingdummy.platform.network.payloads.HitFeedbackPayload
import org.ian.trainingdummy.platform.network.payloads.OpenDisplayBlockScreenPayload
import org.ian.trainingdummy.platform.network.payloads.OpenDummyScreenPayload
import org.ian.trainingdummy.platform.network.payloads.OpenManagementBlockScreenPayload
import org.ian.trainingdummy.platform.network.payloads.SyncDummyDetailsPayload
import org.ian.trainingdummy.platform.network.payloads.SyncDummyStatePayload
import org.ian.trainingdummy.platform.network.payloads.SyncRankingsPayload

/**
 * Decoupled client-side packet handler bridge so platform networking does not import client-only classes.
 */
interface ClientPacketSink {
    fun onHitFeedback(payload: HitFeedbackPayload)
    fun onSyncDummyState(payload: SyncDummyStatePayload)
    fun onSyncDummyDetails(payload: SyncDummyDetailsPayload)
    fun onOpenDummyScreen(payload: OpenDummyScreenPayload)
    fun onSyncRankings(payload: SyncRankingsPayload)
    fun onOpenDisplayBlockScreen(payload: OpenDisplayBlockScreenPayload)
    fun onOpenManagementBlockScreen(payload: OpenManagementBlockScreenPayload)
}

object NoOpClientPacketSink : ClientPacketSink {
    override fun onHitFeedback(payload: HitFeedbackPayload) {}
    override fun onSyncDummyState(payload: SyncDummyStatePayload) {}
    override fun onSyncDummyDetails(payload: SyncDummyDetailsPayload) {}
    override fun onOpenDummyScreen(payload: OpenDummyScreenPayload) {}
    override fun onSyncRankings(payload: SyncRankingsPayload) {}
    override fun onOpenDisplayBlockScreen(payload: OpenDisplayBlockScreenPayload) {}
    override fun onOpenManagementBlockScreen(payload: OpenManagementBlockScreenPayload) {}
}
