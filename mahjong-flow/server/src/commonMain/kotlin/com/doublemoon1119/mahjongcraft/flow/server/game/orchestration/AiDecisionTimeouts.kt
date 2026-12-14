package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

import kotlin.time.Duration
import kotlin.uuid.Uuid

/** 決定一局的 AI 決策等待上限，見 [AiDecisionExecutor]。 */
fun interface AiDecisionTimeouts {
    /**
     * 一次決策的等待上限。
     *
     * @param gameId 對局。
     * @param default 執行器的等待上限。
     * @return 這次使用的等待上限，必須為正值；[Duration.INFINITE] 表示不限。
     */
    fun timeout(gameId: Uuid, default: Duration): Duration

    /** [DEFAULT] 所在的伴生物件。 */
    companion object {
        /** 一律使用執行器的等待上限。 */
        val DEFAULT: AiDecisionTimeouts = AiDecisionTimeouts { _, default -> default }
    }
}
