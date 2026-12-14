package com.doublemoon1119.mahjongcraft.flow.server.game.orchestration

/**
 * 現在是否准許遊戲推進，例如平台的世界停住時不准許。
 *
 * - 准許時對局照常推進；不准許時自動推進、逾時認領與因離線中止都等到再次准許。
 * - [isOpen] 在權威寫入的交易內讀取，與准許狀態的改變在同一個執行緒上依序發生。
 * - [awaitOpen] 恢復之後狀態可能又已改變；呼叫端寫入時仍以 [isOpen] 確認，見 [guarding]。
 */
interface GameplayAdmission {
    /** @return 現在准許遊戲推進時為 true。 */
    fun isOpen(): Boolean

    /** 等到准許遊戲推進。已准許時立即返回。可取消。 */
    suspend fun awaitOpen()

    /** [ALWAYS] 所在的伴生物件。 */
    companion object {
        /** 一律准許，例如沒有世界的環境。 */
        val ALWAYS: GameplayAdmission = object : GameplayAdmission {
            override fun isOpen(): Boolean = true

            override suspend fun awaitOpen() = Unit
        }
    }
}
