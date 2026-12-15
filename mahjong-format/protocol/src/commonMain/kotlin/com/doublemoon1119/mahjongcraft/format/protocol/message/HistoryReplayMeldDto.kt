package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.format.protocol.model.MeldTypeDto
import com.doublemoon1119.mahjongcraft.format.protocol.model.RelativeDirectionDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Replay 副露 DTO。
 *
 * @property type 副露種類。
 * @property tiles 副露牌索引。
 * @property sourceTile 來源牌索引。
 * @property sourceDirection 來源方向。
 * @property faceDownTileIds 需要以牌背呈現的副露牌索引。
 * @property publiclyRevealedTileIds 這次副露明確公開給其他玩家的牌索引。
 */
@Serializable
@SerialName("history_replay_meld")
data class HistoryReplayMeldDto(
    val type: MeldTypeDto,
    val tiles: List<Int>,
    val sourceTile: Int?,
    val sourceDirection: RelativeDirectionDto?,
    val faceDownTileIds: Set<Int>,
    val publiclyRevealedTileIds: Set<Int>,
)
