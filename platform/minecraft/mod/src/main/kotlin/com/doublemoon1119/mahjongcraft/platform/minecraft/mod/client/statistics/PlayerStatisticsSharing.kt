package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.statistics

import com.doublemoon1119.mahjongcraft.format.protocol.message.StatisticsSharingDto
import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.DurationUnit

/**
 * 自己的公開與分享狀態，期限換算成本機的時間以便倒數。
 *
 * @property isPublic 是否所有玩家都能查看。
 * @property sharingEnabled 伺服器是否允許分享。
 * @property shareDuration 沒有公開時，一次分享的有效時間。
 * @property expiresAt 分享失效的時間。沒有會失效的分享時為 null。
 * @property nextShareAt 可以再分享的時間。
 */
internal data class PlayerStatisticsSharing(
    val isPublic: Boolean,
    val sharingEnabled: Boolean,
    val shareDuration: Duration,
    private val expiresAt: Duration?,
    private val nextShareAt: Duration,
) {
    /**
     * 分享還有多久失效。
     *
     * @param now 目前時間。
     * @return 剩餘時間。沒有正在倒數的分享時為 null。
     */
    fun remaining(now: Duration): Duration? = expiresAt?.minus(now)?.takeIf { it > Duration.ZERO }

    /**
     * 還要幾秒才能再分享，不足一秒算一秒。
     *
     * @param now 目前時間。
     * @return 剩餘秒數。可以分享時為 0。
     */
    fun cooldownSeconds(now: Duration): Int = ceil((nextShareAt - now).coerceAtLeast(Duration.ZERO).toDouble(DurationUnit.SECONDS)).toInt()

    internal companion object {
        /**
         * 由伺服器的回覆建立。
         *
         * @param sharing 線路資料。
         * @param now 收到回覆的時間。
         * @return 公開與分享狀態。
         */
        fun of(sharing: StatisticsSharingDto, now: Duration): PlayerStatisticsSharing = PlayerStatisticsSharing(
            isPublic = sharing.isPublic,
            sharingEnabled = sharing.sharingEnabled,
            shareDuration = sharing.shareDurationMillis.milliseconds,
            expiresAt = sharing.shareRemainingMillis?.let { now + it.milliseconds },
            nextShareAt = now + sharing.shareCooldownMillis.milliseconds,
        )
    }
}
