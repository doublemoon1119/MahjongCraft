package com.doublemoon1119.mahjongcraft.format.protocol.message

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 自己的對局數據目前的公開與分享狀態。
 *
 * @property isPublic 是否所有玩家都能查看。
 * @property sharingEnabled 伺服器是否允許分享。
 * @property shareRemainingMillis 分享還有多久失效。沒有正在分享，或已經公開而不會失效時為 null。
 * @property shareDurationMillis 沒有公開時，一次分享的有效時間。
 * @property shareCooldownMillis 還要多久才能再分享。可以分享時為 0。
 */
@Serializable
@SerialName("statistics_sharing")
data class StatisticsSharingDto(
    val isPublic: Boolean,
    val sharingEnabled: Boolean,
    val shareRemainingMillis: Long?,
    val shareDurationMillis: Long,
    val shareCooldownMillis: Long,
)
