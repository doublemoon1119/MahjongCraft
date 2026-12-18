package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 單局桌況的 C2S 請求：從指定位置起連續幾個位置的桌況。
 *
 * @property requestId 配對非同步回覆的請求識別碼。
 * @property matchId 對局識別碼。
 * @property scope 查詢範圍。
 * @property roundNumber 局序號。
 * @property position 第一個局內位置。開局或指定交易後。
 * @property count 最多幾個連續位置。
 * @property includeStepFrames 是否一併取得每個交易後位置那筆交易的中間段落，供回放依序播放。
 */
@Serializable
@SerialName("history_round_state_request")
data class HistoryRoundStateRequestDto(
    val requestId: String,
    val matchId: String,
    val scope: HistoryQueryScopeDto,
    val roundNumber: Int,
    val position: HistoryRoundPositionDto,
    val count: Int,
    val includeStepFrames: Boolean = false,
)
