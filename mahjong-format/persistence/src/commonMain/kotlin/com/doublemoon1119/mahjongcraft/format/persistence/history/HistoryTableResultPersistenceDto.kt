package com.doublemoon1119.mahjongcraft.format.persistence.history

import com.doublemoon1119.mahjongcraft.format.persistence.game.TableStatePersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 同一筆權威交易唯一的桌況結果。 */
@Serializable
@SerialName("history_table_result")
sealed interface HistoryTableResultPersistenceDto {
    /**
     * 可從前一桌況還原的局部變化。
     *
     * @property change 本次交易的結構差異。
     */
    @Serializable
    @SerialName("change")
    data class Change(val change: HistoryTableChangePersistenceDto) : HistoryTableResultPersistenceDto

    /**
     * 無法安全表示差異時保存的完整桌況。
     *
     * @property reasonId 採用完整檢查點的穩定原因 ID。
     * @property state 交易提交後的完整桌況。
     */
    @Serializable
    @SerialName("checkpoint")
    data class Checkpoint(val reasonId: String, val state: TableStatePersistenceDto) : HistoryTableResultPersistenceDto
}
