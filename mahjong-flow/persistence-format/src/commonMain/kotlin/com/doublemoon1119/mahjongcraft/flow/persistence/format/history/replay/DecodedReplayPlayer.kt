package com.doublemoon1119.mahjongcraft.flow.persistence.format.history.replay

import kotlin.uuid.Uuid

/**
 * 精簡 Replay header 中的一位玩家。
 *
 * @property id 玩家識別碼。
 * @property aiStrategyKey AI 玩家使用的策略識別碼。不是 AI 玩家時為 null。
 */
data class DecodedReplayPlayer(val id: Uuid, val aiStrategyKey: String?)
