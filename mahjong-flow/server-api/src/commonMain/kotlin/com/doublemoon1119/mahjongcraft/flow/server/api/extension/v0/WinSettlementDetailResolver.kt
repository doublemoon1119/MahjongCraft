package com.doublemoon1119.mahjongcraft.flow.server.api.extension.v0

import com.doublemoon1119.mahjongcraft.flow.common.game.model.ResolvedRoundOutcome
import com.doublemoon1119.mahjongcraft.flow.common.game.model.WinSettlementDetailField
import com.doublemoon1119.mahjongcraft.logic.base.TileFaceView
import com.doublemoon1119.mahjongcraft.logic.base.TileValue
import com.doublemoon1119.mahjongcraft.logic.judgment.HandValueResult
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlin.uuid.Uuid

/**
 * 將權威胡牌結果轉換為規則專屬的語意詳情欄位，不指定其呈現方式。
 *
 * - 詳情寫進牌譜，也用於結算畫面與公開事件，內建成就會讀取它。
 * - 解析在權威交易內進行，每個結果只解析一次，牌譜、事件與畫面共用同一份結果。
 * - 實作必須是純讀取：不修改傳入的資料、不做 I/O，相同輸入回傳相同結果。
 * - 沒有對應解析器或解析器不支援該結果時，詳情為空清單。
 * - 解析器丟出可隔離的失敗，或回傳重複的欄位 ID 時，對局照常結算，詳情改用空清單並記錄診斷；
 *   這筆交易不發出內建成就，避免依據缺少的資料判定。分數、贏家與名次不受影響。
 */
interface WinSettlementDetailResolver {
    /**
     * 解析一般胡牌（自摸／榮和）的詳情。[handValue] 一律是實際成立的胡牌結果。
     *
     * 牌面欄位一律以 [publicFace] 轉換，只帶公共讀取者可知的外觀與特徵，不引用局內牌張。
     *
     * @param state 胡牌成立時的權威桌況。
     * @param winnerId 這筆詳情所屬的贏家。
     * @param responsiblePlayerId 單獨付款的玩家，例如放銃者。由其他玩家一起付款（例如自摸）時為 null。
     * @param handValue 已完成計算的胡牌結果。
     * @param publicFace 將牌值轉成公開牌面的投影。
     * @return 規則專屬的胡牌詳情欄位。沒有要提供附加資料時回傳空清單。
     */
    fun resolve(
        state: TableState,
        winnerId: Uuid,
        responsiblePlayerId: Uuid?,
        handValue: HandValueResult,
        publicFace: (TileValue) -> TileFaceView,
    ): List<WinSettlementDetailField>

    /**
     * 解析不含 [HandValueResult] 的特殊胡牌等價結果，例如流局滿貫。
     *
     * @param state 特殊結果成立時的權威桌況。
     * @param outcome 欲解析的特殊回合結果。
     * @param publicFace 將牌值轉成公開牌面的投影。
     * @return 規則專屬詳情欄位。不認得或不支援結果時為 `null`，由 registry 轉為空清單。
     */
    fun resolveSpecialOutcome(
        state: TableState,
        outcome: ResolvedRoundOutcome,
        publicFace: (TileValue) -> TileFaceView,
    ): List<WinSettlementDetailField>? = null
}
