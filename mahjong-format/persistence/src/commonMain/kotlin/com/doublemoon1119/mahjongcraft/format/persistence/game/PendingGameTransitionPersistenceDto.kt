package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.flow.common.game.model.PendingGameTransition
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * [PendingGameTransition] 的 persistence DTO。
 *
 * 每個欄位在保存的 JSON 中都必須出現，可空欄位以 null 表示沒有值；[wonTile] 例外，讀取時沒有這個欄位等同 null。哪些欄位必須有值由 [type] 決定：
 *
 * - [Type.CONCLUDE_ROUND]：[instance]、[previousTableState] 有值；以和牌結束本局時 [winBasis] 也有值，流局時為 null。
 * - [Type.BEGIN_ROUND_END_DECISION]：只有 [instance] 有值。
 * - [Type.AWAIT_CONTINUATION_PRESENTATION]：[instance] 有值；有要移動的和牌張時 [wonTile] 也有值。
 * - 其他種類：都是 null。
 *
 * @property type 可持久化的待完成流程類型。
 * @property instance 待完成流程的實例編號。
 * @property previousTableState 結束本局的那一筆寫入之前的桌況。
 * @property winBasis 本局以和牌結束時的和牌依據。
 * @property wonTile 和牌呈現結束後要移到贏家面前的牌。
 */
@Serializable
@SerialName("pending_game_transition")
data class PendingGameTransitionPersistenceDto(
    val type: Type,
    val instance: Long?,
    val previousTableState: TableStatePersistenceDto?,
    val winBasis: ConcludedWinBasisPersistenceDto?,
    val wonTile: WonTileMovePersistenceDto? = null,
) {
    /** 可持久化的待完成流程類型。 */
    @Serializable
    enum class Type {
        /** 牌山已摸完，待判定反應後的特殊結果或排定一般流局結算。 */
        RESOLVE_EXHAUSTED_WALL,

        /** 推進到下一局。 */
        ADVANCE_ROUND,

        /** 進行一般流局結算。 */
        SETTLE_EXHAUSTIVE_DRAW,

        /** 補上已結束本局的結算摘要，和牌時另判定本局要不要繼續。 */
        CONCLUDE_ROUND,

        /** 開啟本局結算後的規則選擇並排定換局。 */
        BEGIN_ROUND_END_DECISION,

        /** 等待和牌呈現後讓續打開始。 */
        AWAIT_CONTINUATION_PRESENTATION,

        /** 返回房間。 */
        RETURN_TO_ROOM,
    }
}
