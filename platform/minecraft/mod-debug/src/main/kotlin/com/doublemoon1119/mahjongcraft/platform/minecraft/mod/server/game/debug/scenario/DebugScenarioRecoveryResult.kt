package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import kotlin.uuid.Uuid

/** [DebugScenarioRecovery.load] 的結果。 */
internal sealed interface DebugScenarioRecoveryResult {
    /**
     * 情境已換上。
     *
     * @property scenarioId 情境識別碼。
     * @property restartedMatchId 為了換上而重開的場次；沒有重開時為 null。
     */
    data class Loaded(val scenarioId: String, val restartedMatchId: Uuid?) : DebugScenarioRecoveryResult

    /**
     * 沒有換上。
     *
     * @property reason 原因，已重開時註明開出的場次。
     */
    data class Rejected(val reason: String) : DebugScenarioRecoveryResult
}
