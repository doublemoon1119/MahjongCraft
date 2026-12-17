package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.IdentifiedTilePersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.logic.table.TableState
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * [TableState] 的完整權威 persistence DTO。
 *
 * @property id Game 與場地共用的穩定 UUID。
 * @property components 規則組件的具型別保存資料。
 * @property players 所有玩家的完整權威狀態。
 * @property config 完整且帶穩定 type key 的規則配置。
 * @property tileWall 依原始順序保存的完整牌山。
 * @property dealerPlayerId 本局權威莊家 Uuid。
 * @property prevalentWind 當前場風。
 * @property roundNumber 當前局數。
 * @property roundPosition 當前權威局位。
 * @property comboCount 當前連莊次數。
 * @property currentPlayerIndex 目前行動玩家的索引。
 * @property turnPhase 一局目前所處的階段。
 * @property wallOpening 本局權威擲骰決定的牌牆開門位置。沒有時為 null。
 * @property openingDiceRolls 本局開局程序已完成的逐輪擲骰結果。
 * @property reservedWallTiles 目前規則保留的牌張。
 * @property finishedPlayerIds 本局已完成玩家的 UUID 集合。
 * @property physicalWallLayout 仍在牌牆中的牌張實體位置。沒有時為 null。
 * @property publicTileEvidenceIds 本局對所有合法觀察者公開過的牌張 UUID 集合。
 * @property revealedHandSettlements 本局流局 resolver 計算出的公開手牌與等待牌資料。
 * @property roundSerial 這一局是本場對局開始的第幾局，從 `0` 起算。
 * @property discardOrder 本局全桌打出的牌 UUID，依打出先後排列。
 */
@Serializable
@SerialName("table_state")
data class TableStatePersistenceDto(
    val id: String,
    val components: List<TypedPersistenceDto>,
    val players: List<MahjongPlayerPersistenceDto>,
    val config: TypedPersistenceDto,
    val tileWall: TileWallPersistenceDto,
    val dealerPlayerId: String,
    val prevalentWind: WindPersistenceDto,
    val roundNumber: Int,
    val roundPosition: MatchRoundPositionPersistenceDto,
    val comboCount: Int,
    val currentPlayerIndex: Int,
    val turnPhase: TurnPhasePersistenceDto,
    val wallOpening: WallOpeningPersistenceDto?,
    val openingDiceRolls: List<OpeningDiceRollPersistenceDto>,
    val reservedWallTiles: List<IdentifiedTilePersistenceDto>,
    val finishedPlayerIds: Set<String>,
    val physicalWallLayout: TileWallPhysicalLayoutPersistenceDto?,
    val publicTileEvidenceIds: Set<String>,
    val revealedHandSettlements: List<RevealedHandSettlementPersistenceDto>,
    val roundSerial: Int,
    val discardOrder: List<String>,
)
