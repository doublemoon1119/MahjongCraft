package com.doublemoon1119.mahjongcraft.flow.server.room.usecase

import com.doublemoon1119.mahjongcraft.flow.common.game.model.GameConfig
import com.doublemoon1119.mahjongcraft.flow.common.room.model.platform.Room
import com.doublemoon1119.mahjongcraft.flow.server.room.AiStrategyReplacement

/**
 * [UpdateConfigUseCase] 的成功結果，內容都來自同一次寫入。
 *
 * @property room 寫入後的房間。
 * @property previousConfig 寫入前的設定。
 * @property strategyReplacements 因策略不適用新規則而改用規則的預設策略的 AI，依座位順序排列。
 */
data class UpdateConfigResult(
    val room: Room,
    val previousConfig: GameConfig,
    val strategyReplacements: List<AiStrategyReplacement>,
)
