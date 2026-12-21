package com.doublemoon1119.mahjongcraft.flow.common.game.model

import com.doublemoon1119.mahjongcraft.flow.common.error.ApplicationError
import com.doublemoon1119.mahjongcraft.flow.common.result.Outcome
import com.doublemoon1119.mahjongcraft.logic.MahjongCraftPlatformApi
import com.doublemoon1119.mahjongcraft.logic.base.GameAction
import kotlin.uuid.Uuid

/**
 * 與對局（Game）進行中操作相關的應用層錯誤定義。
 *
 * 涵蓋所有 Game 相關 use case 中可能出現的業務邏輯錯誤情境，供 [Outcome] 的錯誤型別使用。
 *
 * 後續鳴牌/立直/胡牌/流局等 use case 視需要再擴充此 sealed interface，不需要一次列完。
 */
sealed interface GameError : ApplicationError {

    /**
     * 本場因無法安全繼續而中止，不代表正常完成或流局。
     *
     * @property gameId 已中止的對局識別碼。
     * @property reasonId 可公開的終止原因識別碼。
     */
    data class MatchAborted(val gameId: Uuid, val reasonId: String) : GameError

    /**
     * 找不到指定的對局。
     *
     * @property gameId 欲操作的對局 Uuid。
     */
    data class GameNotFound(val gameId: Uuid) : GameError

    /**
     * 命令送出時讀到的那一場，在命令寫入之前已被取代或移除，命令沒有生效。
     *
     * @property gameId 場地 Uuid。
     */
    data class Superseded(val gameId: Uuid) : GameError

    /**
     * 目標玩家不在指定的對局內。
     *
     * @property playerId 目標玩家 Uuid。
     * @property gameId 對局 Uuid。
     */
    data class PlayerNotInGame(val playerId: Uuid, val gameId: Uuid) : GameError

    /**
     * 玩家已耗盡思考時間，後續操作必須由伺服器自動執行。
     *
     * @property playerId 嘗試手動操作的玩家 Uuid。
     * @property gameId 對局 Uuid。
     */
    data class ForcedAutoPlayActive(val playerId: Uuid, val gameId: Uuid) : GameError

    /**
     * 尚未輪到該玩家的回合。
     *
     * @property playerId 發起操作的玩家 Uuid。
     * @property gameId 對局 Uuid。
     */
    data class NotPlayersTurn(val playerId: Uuid, val gameId: Uuid) : GameError

    /**
     * 該動作在目前的桌況下不合法。
     *
     * @property playerId 發起操作的玩家 Uuid。
     * @property gameId 對局 Uuid。
     * @property action 欲執行的動作。
     */
    data class IllegalAction(val playerId: Uuid, val gameId: Uuid, val action: GameAction) : GameError

    /**
     * 牌山已摸盡。實際的流局判定交由後續的流局 use case 處理，此處僅回報現況。
     *
     * - 回報的交易不改變桌況，只在場地與 [basis] 都等於交易讀到的局面時，同一筆交易記下牌山已摸完，交給後續處理。
     * - 後續的特殊結果與一般流局只在對局仍記著這次的牌山已摸完時進行。
     * - 只回傳、沒有在交易內回報的牌山摸盡沒有後續處理。
     *
     * 擴充只會收到並原樣回傳由 MahjongCraft 建立的錯誤，[basis] 與建立方式不屬於公開 API。
     *
     * @property gameId 對局 Uuid。
     * @property basis 發現牌山摸盡的交易讀到的局與決策修訂。
     */
    class WallExhausted @MahjongCraftPlatformApi constructor(
        val gameId: Uuid,
        @property:MahjongCraftPlatformApi val basis: RoundDecisionBasis,
    ) : GameError {
        override fun equals(other: Any?): Boolean = other is WallExhausted && other.gameId == gameId && other.basis == basis

        override fun hashCode(): Int = 31 * gameId.hashCode() + basis.hashCode()

        override fun toString(): String = "WallExhausted(gameId=$gameId, basis=$basis)"
    }

    /**
     * 對局尚未結束，不能把場地從 Game 轉回 Room。
     *
     * @property gameId 對局 Uuid。
     */
    data class MatchNotOver(val gameId: Uuid) : GameError

    /**
     * 該對局採用的規則模組不支援目前嘗試的動作、或此動作在目前桌況下不合法，且沒有可攜帶的具體
     * [GameAction] payload（例如流局相關動作，其 payload 需要規則特有的具體流局原因型別，而
     * `:mahjong-flow` 不應該、也不需要知道那個具體型別是什麼）。
     *
     * 刻意不像 [IllegalAction] 一樣要求攜帶具體的 [GameAction]——觸發此錯誤的時間點，呼叫端
     * 尚未能建構出一個有意義的 [GameAction] 具體實例（那正是問題所在），沒有 [GameAction]
     * payload 也不影響呼叫端判斷錯誤類型。
     *
     * @property gameId 對局 Uuid。
     * @property playerId 發起操作的玩家 Uuid。系統觸發（無玩家發起者，例如流局結算）的情境下為 null。
     * @property reasonId 規則或 policy 提供的完整 namespaced 原因 ID。沒有更具體原因時為 null。
     */
    data class UnsupportedAction(
        val gameId: Uuid,
        val playerId: Uuid? = null,
        val reasonId: String? = null,
    ) : GameError

    /**
     * 對局目前沒有可由指定玩家提交的規則選擇步驟。
     *
     * 這通常表示該規則在這個時間點不需要選擇、選擇尚未開始、已經完成，或目前正在等待其他玩家。它描述的
     * 是權威對局狀態，不代表提交內容本身格式錯誤。
     *
     * @property gameId 對局 Uuid。
     * @property playerId 嘗試提交規則選擇的玩家 Uuid。
     */
    data class RuleDecisionUnavailable(val gameId: Uuid, val playerId: Uuid) : GameError

    /**
     * 規則選擇提交不符合目前步驟要求的輸入結構或規則語意。
     *
     * 與 [RuleDecisionUnavailable] 不同，此錯誤表示玩家確實有可提交的選擇步驟，但所選牌張、數量
     * 或確認資料沒有通過權威規則驗證。
     *
     * @property gameId 對局 Uuid。
     * @property playerId 送出無效選擇資料的玩家 Uuid。
     */
    data class InvalidRuleDecisionSubmission(val gameId: Uuid, val playerId: Uuid) : GameError

    /**
     * 本局缺少權威完成摘要，或規則回傳互相矛盾的 progression decision。
     *
     * [reason] 是供伺服器記錄與開發診斷使用的文字，不是穩定 ID、translation key，也不應直接顯示給
     * 玩家。
     *
     * @property gameId 對局 Uuid。
     * @property reason 描述內部狀態矛盾或例外的診斷文字。
     */
    data class InvalidMatchProgression(val gameId: Uuid, val reason: String) : GameError
}
