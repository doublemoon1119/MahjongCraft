package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.context

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import kotlin.uuid.Uuid

/**
 * 呈現工作確認自己仍屬於場地目前狀態時的查詢。
 *
 * - 對局呈現屬於「場地 + 場次」，執行前以 [currentGame] 確認場地仍是這一場。
 * - 回房清桌不屬於任何一場，執行前以 [currentGame] 確認場地沒有對局。
 * - 讀取已發布的權威狀態，不等待權威狀態的鎖，可在伺服器主執行緒呼叫。
 */
interface PresentationMatchLookup {
    /**
     * 場地目前的對局。
     *
     * @param venueId 場地。
     * @return 場地目前的對局。場地沒有對局時為 null。
     */
    fun currentGame(venueId: Uuid): Game?
}
