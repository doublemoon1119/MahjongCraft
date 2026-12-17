package com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.Game
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 擴充命令可以對對局做的操作。
 *
 * - 每個執行環境（例如正式遊戲或隔離的無頭對局）各自提供一份，handler 只會改動自己環境的對局。
 * - 每個操作都在一次權威寫入中完成，並由 MahjongCraft 寫入牌譜與發布呈現。
 */
interface ExtensionGameCommandContext {
    /**
     * 宣告一個動作，並同時捨出一張手牌。例如日麻的立直、台麻的宣告聽牌。
     *
     * 宣告效果由規則模組提供；驗證、捨牌後的反應判定與途中流局檢查由 MahjongCraft 處理。
     *
     * @param gameId 對局識別碼。
     * @param playerId 宣告的玩家。
     * @param action 宣告的動作。
     * @param tileId 同時捨出的牌。
     * @return 成功時為 Unit，被拒絕時為原因。
     */
    suspend fun declareAndDiscard(gameId: Uuid, playerId: Uuid, action: GameAction.Extension, tileId: Uuid): Outcome<Unit, GameError>

    /**
     * 宣告把一張手牌移出手牌。例如三人日麻的拔北。
     *
     * 移出哪張牌、移到哪裡、是否補牌由規則模組決定；其他玩家能否用這張牌和牌由 MahjongCraft 判定。
     * 補牌時牌山已摸完，回傳 [GameError.WallExhausted]，並在同一筆交易記下牌山已摸完，由 MahjongCraft 接著處理流局；
     * 之後這個命令的寫入都被拒絕，見 [ExtensionGameCommandHandler]。
     *
     * @param gameId 對局識別碼。
     * @param playerId 宣告的玩家。
     * @param action 宣告的動作。
     * @return 成功時為 Unit，被拒絕時為原因。
     */
    suspend fun declareTileSetAside(gameId: Uuid, playerId: Uuid, action: GameAction.Extension): Outcome<Unit, GameError>

    /**
     * 套用一個由擴充自己定義效果的動作。
     *
     * - [transform] 檢查動作是否合法，並算出套用後的牌桌狀態；只能改變牌桌狀態，不能改變對局的其他資料。
     * - 成功時 MahjongCraft 在寫入之後排入這位玩家宣告這個動作的桌面呈現；牌桌狀態改變時另外把動作寫入牌譜。
     *   排入呈現失敗只回報，不改變成功的結果。
     * - 以下情況直接拒絕，不呼叫 [transform]：玩家不在對局中、對局已結束、正在等待流程轉換或規則決策。
     * - [transform] 回傳 [GameError.WallExhausted]、而且它的場地與局面依據（[GameError.WallExhausted.basis]）都等於這次讀到的對局時，
     *   同一筆交易記下牌山已摸完，由 MahjongCraft 接著處理流局；之後這個命令的寫入都被拒絕，見 [ExtensionGameCommandHandler]。
     *   不相符的回報照一般錯誤處理，不寫入。
     *
     * @param gameId 對局識別碼。
     * @param playerId 執行動作的玩家。
     * @param action 執行的動作，寫入牌譜並通知觀察者。
     * @param transform 依目前的對局回傳套用後的牌桌狀態，或拒絕的原因。
     * @return 成功時為 Unit，被拒絕時為原因。
     */
    suspend fun applyAction(
        gameId: Uuid,
        playerId: Uuid,
        action: GameAction.Extension,
        transform: (Game) -> Outcome<TableState, GameError>,
    ): Outcome<Unit, GameError>
}
