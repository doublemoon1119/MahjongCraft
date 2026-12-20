package com.doublemoon1119.mahjongcraft.format.protocol.message

import com.doublemoon1119.mahjongcraft.format.protocol.model.TileFaceViewDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.TilePoseDto
import com.doublemoon1119.mahjongcraft.format.protocol.snapshot.TileWallPlacementDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 一筆交易中依序呈現的一段桌面，只帶回放擺牌需要的內容。身分、分數與結果沿用所屬的位置；牌目錄也沿用，
 * 只有這一段牌面或外觀不同的牌另外帶。
 *
 * @property players 玩家桌況。
 * @property wallTiles 活牌牆牌索引。
 * @property reservedTiles 保留牌索引。
 * @property currentPlayerSeat 行動玩家座位。
 * @property wallPlacements 依牌索引的實體牌牆格位。規則沒有實體牌牆時為 null。
 * @property discardOrder 全桌依打出先後排列的捨牌索引。
 * @property tilePoses 依牌索引保存的共同姿態。
 * @property presentationNotes 這一段的呈現附註原文。沒有附註時為 null。
 * @property sortedSeats 這一段整理手牌的玩家初始座位。
 * @property tileFaces 這一段與所屬位置的牌目錄不同的牌，依牌索引，例如只在這一段換了外觀的牌。
 */
@Serializable
@SerialName("history_replay_step_frame")
data class HistoryReplayStepFrameDto(
    val players: List<HistoryReplayPlayerStateDto>,
    val wallTiles: List<Int>,
    val reservedTiles: List<Int>,
    val currentPlayerSeat: Int,
    val wallPlacements: Map<Int, TileWallPlacementDto>?,
    val discardOrder: List<Int>,
    val tilePoses: Map<Int, TilePoseDto>,
    val presentationNotes: String?,
    val sortedSeats: Set<Int>,
    val tileFaces: Map<Int, TileFaceViewDto> = emptyMap(),
)

/**
 * 把這個位置那筆交易的中間段落展開成完整桌況：段落中的擺牌內容與牌面取代原本的內容，其餘沿用這個位置。
 *
 * @receiver 帶中間段落的交易後位置。
 * @return 依序的段落桌況，本身不再帶段落。沒有段落時為空清單。
 */
fun HistoryRoundStateDto.stepFrameStates(): List<HistoryRoundStateDto> = stepFrames.map { frame ->
    copy(
        tileCatalog = if (frame.tileFaces.isEmpty()) tileCatalog else tileCatalog.mapIndexed { index, face -> frame.tileFaces[index] ?: face },
        players = frame.players,
        wallTiles = frame.wallTiles,
        reservedTiles = frame.reservedTiles,
        currentPlayerSeat = frame.currentPlayerSeat,
        wallPlacements = frame.wallPlacements,
        discardOrder = frame.discardOrder,
        tilePoses = frame.tilePoses,
        presentationNotes = frame.presentationNotes,
        stepFrames = emptyList(),
    )
}
