package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.scenario

import kotlin.uuid.Uuid

/** [DebugGameScenarioLoader.loadHeld] 的結果。 */
internal sealed interface DebugHeldScenarioOutcome {
    /**
     * 情境已換上、整批呈現已完成，牌桌由載入時的 [DebugScenarioFixtureHold] 保持忙碌。
     *
     * @property tableId 牌桌。
     * @property loadGeneration 換上時權威狀態的載入代數。
     * @property matchId 換上的場次。
     * @property openingGeneration 換上的開局世代。
     * @property roundSerial 換上的局序。
     * @property wait 換上的局面在等發起的玩家做什麼。
     * @property handTileIds 發起的玩家的立牌與摸牌的邏輯牌識別碼，不為空也不重複。
     */
    data class Held(
        val tableId: Uuid,
        val loadGeneration: Long,
        val matchId: Uuid,
        val openingGeneration: Long,
        val roundSerial: Int,
        val wait: DebugHeldScenarioWait,
        val handTileIds: List<Uuid>,
    ) : DebugHeldScenarioOutcome

    /**
     * 載入失敗。忙碌標記已放開或從未取得。
     *
     * @property reason 原因。
     * @property committed 情境是否可能已經換上。為 true 時牌桌可能是換上的局面卻沒有完成呈現，與一般載入失敗相同，再載入一次即可恢復。
     */
    data class Rejected(val reason: String, val committed: Boolean) : DebugHeldScenarioOutcome
}
