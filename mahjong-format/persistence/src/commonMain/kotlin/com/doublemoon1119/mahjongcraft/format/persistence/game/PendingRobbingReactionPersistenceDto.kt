package com.doublemoon1119.mahjongcraft.format.persistence.game

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.IdentifiedTilePersistenceDto
import com.doublemoon1119.mahjongcraft.logic.table.PendingRobbingReaction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
/**
 * [PendingRobbingReaction] 的完整 persistence DTO。
 *
 * @property declarerId 宣告動作的玩家 UUID 字串。
 * @property declaredAction 已宣告、尚待反應裁定的槓或擴充移出手牌動作。
 * @property robbedTile 其他玩家可搶和的實體牌，尚未套用宣告動作。
 * @property eligiblePlayerIds 可提交搶和反應的玩家 UUID 字串集合。
 * @property id 視窗識別碼的 UUID 字串。
 * @property responses 各玩家已提交的反應動作。
 * @property pendingFollowUpDraws 摸牌後自動處理尚未詢問過規則的牌與它們各自的來源，依摸取順序排列。
 */
@Serializable
@SerialName("pending_robbing_reaction")
data class PendingRobbingReactionPersistenceDto(
    val declarerId: String,
    val declaredAction: GameActionPersistenceDto,
    val robbedTile: IdentifiedTilePersistenceDto,
    val eligiblePlayerIds: Set<String>,
    val id: String,
    val responses: Map<String, GameActionPersistenceDto>,
    val pendingFollowUpDraws: List<PendingFollowUpDrawPersistenceDto>,
)
