package com.doublemoon1119.mahjongcraft.flow.server.api.extension

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ExtensionGameCommand
import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.flow.server.game.repository.GameRepository
import kotlin.uuid.Uuid

/**
 * 執行一種規則擴充命令。
 *
 * AI 送出的命令只在權威遊戲仍處於該 AI 決策所依據的狀態時才套用（見 [GameRepository.withExpectedGame]），因此 AI 可能送出的命令
 * 必須遵守：對該局最多做一次權威寫入，且呈現等副作用都在這次寫入成功之後才發布。寫入前發現局面已改變時，
 * 寫入會以例外中止，此時命令不得已經發布任何副作用。同一個命令寫入該局兩次會被視為違反契約並停止這次推進。
 *
 * 牌山已摸完（[GameError.WallExhausted]）的回報：
 *
 * - 要讓 MahjongCraft 接著處理流局，回報必須經由 [ExtensionGameCommandContext] 的寫入產生，例如
 *   [ExtensionGameCommandContext.applyAction] 的 `transform` 回傳它。牌山已摸完與回報在同一筆交易記下。
 * - 只由 [execute] 回傳、沒有經過 context 寫入的回報不會觸發流局。
 * - 記下牌山已摸完之後，同一個命令的其他寫入一律以例外拒絕；攔下例外也不會讓寫入生效。
 * - 記下之後 [execute] 回傳什麼（成功、其他錯誤或契約矛盾）都不採用，命令的結果固定是記下時的 [GameError.WallExhausted]。
 *
 * 同一個 handler 實例由所有對局共用，不同對局的命令可能同時執行。每次命令的暫存資料（例如正在處理的玩家或選定的牌）
 * 放在區域變數或每次新建的物件裡，不放在 handler 的可變欄位。
 *
 * @param C 此 handler 接受的擴充命令型別。
 */
interface ExtensionGameCommandHandler<C : ExtensionGameCommand> {
    /**
     * 執行指定玩家送出的強型別命令。
     *
     * @param gameId 欲執行命令的對局識別碼。
     * @param playerId 送出命令的玩家識別碼。
     * @param command 要執行的強型別擴充命令。
     * @return 命令執行的結果：
     *   - 成功代表已替這位玩家完成了這次決策。
     *   - 只做了附帶寫入（例如計時或設定）而沒有完成決策時，必須回傳錯誤；已生效的寫入仍保留，對局視為已接受這個命令。
     */
    suspend fun execute(gameId: Uuid, playerId: Uuid, command: C): Outcome<Unit, GameError>
}
