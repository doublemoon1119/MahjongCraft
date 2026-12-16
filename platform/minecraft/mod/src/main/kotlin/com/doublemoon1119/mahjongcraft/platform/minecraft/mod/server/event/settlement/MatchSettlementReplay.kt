package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.event.settlement

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game

/** 讀檔後重新排出已結束對局的整場結算面板。 */
fun interface MatchSettlementReplay {
    /**
     * 以 [game] 的終局結果排出整場結算面板，與終局當下的呈現工作相同，但不再通知桌子的對局結束。
     * 只在伺服器執行緒、持有場地寫入時呼叫，讓呈現工作加入當下取得的忙碌標記早於任何回房。
     *
     * @param game 已結束、有終局結果的對局。
     */
    fun replay(game: Game)
}
