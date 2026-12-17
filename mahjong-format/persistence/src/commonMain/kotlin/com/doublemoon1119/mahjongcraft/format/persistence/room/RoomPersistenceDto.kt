package com.doublemoon1119.mahjongcraft.format.persistence.room

import com.doublemoon1119.mahjongcraft.format.persistence.api.extension.v0.TypedPersistenceDto
import com.doublemoon1119.mahjongcraft.format.persistence.config.GameFlowConfigPersistenceDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 等待階段 `Room` 的完整權威 persistence DTO。
 *
 * @property id Room 與場地共用的穩定 UUID。
 * @property hostId 房主玩家 UUID。
 * @property config 完整且帶穩定 type key 的規則配置。
 * @property flowConfig 不影響麻將規則的流程與觀看設定。
 * @property playerIds Room 內所有人類與 AI 玩家 UUID，依加入順序排列。
 * @property readyPlayerIds 已準備玩家 UUID。
 * @property aiPlayerStrategyKeys AI 玩家 UUID 與策略登記 key。
 * @property admission 房間加入限制及生命週期。
 * @property lastMatchId 這個場地最近一場對局的 UUID 字串，見 `Room.lastMatchId`。新建房間為 null。
 */
@Serializable
@SerialName("room")
data class RoomPersistenceDto(
    val id: String,
    val hostId: String,
    val config: TypedPersistenceDto,
    val flowConfig: GameFlowConfigPersistenceDto,
    val playerIds: List<String>,
    val readyPlayerIds: List<String>,
    val aiPlayerStrategyKeys: Map<String, String>,
    val admission: RoomAdmissionPersistenceDto,
    val lastMatchId: String?,
)
