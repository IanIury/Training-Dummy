package org.ian.trainingdummy.core.model

/**
 * Behavioral state machine mode for TrainingDummyEntity.
 * Keeps BOSS_ENCOUNTER cleanly defined as a future hook point without coupling Boss AI yet.
 */
enum class DummyBehaviorMode(
    val id: String,
    val displayLabel: String,
    val isImplemented: Boolean = true
) {
    PASSIVE(id = "passive", displayLabel = "Passivo", isImplemented = true),
    SHIELD_GUARD(id = "shield_guard", displayLabel = "Postura de Escudo", isImplemented = true),
    BOSS_ENCOUNTER(id = "boss_encounter", displayLabel = "Boss (Em Breve)", isImplemented = false);

    companion object {
        fun fromId(id: String): DummyBehaviorMode =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: PASSIVE
    }
}

/**
 * Modular state-machine telemetry hook prepared for future Boss Dummy encounters.
 */
data class DummyBossHookState(
    val phaseIndex: Int = 0,
    val enraged: Boolean = false,
    val lastPhaseTransitionTick: Long = -1L,
    val shieldBlocksInWindow: Int = 0
)
