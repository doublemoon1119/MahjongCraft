package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** 將對局數據的公開範圍轉成 server config 使用的穩定值。 */
val PlayerStatisticsVisibility.configValue: String
    get() = name.lowercase()

/**
 * 對局數據的記錄、查詢與分享設定。查詢間隔與工作上限的意義、預設值與範圍與牌譜查詢相同，名額分開計算。
 *
 * @property enabled 是否記錄對局數據。停用時仍可查看先前的對局數據，重新啟用後由牌譜補上停用期間的對局。
 * @property queryEnabled 是否允許查看對局數據。停用時也不能分享。
 * @property allowAdminQuery 管理員是否可以查看沒有公開的玩家。
 * @property queryMinimumInterval 同一玩家接受兩次查詢之間的最短間隔。
 * @property queryMaxOutstanding 全伺服器已接受但尚未完成回覆的查詢工作上限。
 * @property queryRejectionReplyInterval 同一玩家收到拒絕回覆之間的最短間隔。
 * @property defaultVisibility 還沒選擇過公開範圍的玩家使用的公開範圍。
 * @property sharingEnabled 是否允許在聊天室分享。停用時先前的分享也不能開啟。
 * @property shareInterval 同一玩家兩次分享之間的最短間隔。
 * @property shareDuration 沒有公開的玩家分享後，其他玩家可以查看的時間。
 */
data class MinecraftStatisticsConfig(
    val enabled: Boolean = DEFAULT_ENABLED,
    val queryEnabled: Boolean = DEFAULT_QUERY_ENABLED,
    val allowAdminQuery: Boolean = DEFAULT_ALLOW_ADMIN_QUERY,
    val queryMinimumInterval: Duration = MinecraftHistoryConfig.DEFAULT_QUERY_MINIMUM_INTERVAL,
    val queryMaxOutstanding: Int = MinecraftHistoryConfig.DEFAULT_QUERY_MAX_OUTSTANDING,
    val queryRejectionReplyInterval: Duration = MinecraftHistoryConfig.DEFAULT_QUERY_REJECTION_REPLY_INTERVAL,
    val defaultVisibility: PlayerStatisticsVisibility = DEFAULT_VISIBILITY,
    val sharingEnabled: Boolean = DEFAULT_SHARING_ENABLED,
    val shareInterval: Duration = DEFAULT_SHARE_INTERVAL,
    val shareDuration: Duration = DEFAULT_SHARE_DURATION,
) {
    init {
        require(queryMinimumInterval in MinecraftHistoryConfig.MIN_QUERY_MINIMUM_INTERVAL..MinecraftHistoryConfig.MAX_QUERY_MINIMUM_INTERVAL) {
            "statistics.query-minimum-interval-ms must be between ${MinecraftHistoryConfig.MIN_QUERY_MINIMUM_INTERVAL.inWholeMilliseconds} and " +
                "${MinecraftHistoryConfig.MAX_QUERY_MINIMUM_INTERVAL.inWholeMilliseconds}, but was ${queryMinimumInterval.inWholeMilliseconds}"
        }
        require(queryMaxOutstanding in MinecraftHistoryConfig.MIN_QUERY_MAX_OUTSTANDING..MinecraftHistoryConfig.MAX_QUERY_MAX_OUTSTANDING) {
            "statistics.query-max-outstanding must be between ${MinecraftHistoryConfig.MIN_QUERY_MAX_OUTSTANDING} and " +
                "${MinecraftHistoryConfig.MAX_QUERY_MAX_OUTSTANDING}, but was $queryMaxOutstanding"
        }
        require(queryRejectionReplyInterval in MinecraftHistoryConfig.MIN_QUERY_REJECTION_REPLY_INTERVAL..MinecraftHistoryConfig.MAX_QUERY_REJECTION_REPLY_INTERVAL) {
            "statistics.query-rejection-reply-interval-ms must be between ${MinecraftHistoryConfig.MIN_QUERY_REJECTION_REPLY_INTERVAL.inWholeMilliseconds} and " +
                "${MinecraftHistoryConfig.MAX_QUERY_REJECTION_REPLY_INTERVAL.inWholeMilliseconds}, but was ${queryRejectionReplyInterval.inWholeMilliseconds}"
        }
        require(shareInterval in MIN_SHARE_INTERVAL..MAX_SHARE_INTERVAL) {
            "statistics.share-interval-seconds must be between ${MIN_SHARE_INTERVAL.inWholeSeconds} and ${MAX_SHARE_INTERVAL.inWholeSeconds}, " +
                "but was ${shareInterval.inWholeSeconds}"
        }
        require(shareDuration in MIN_SHARE_DURATION..MAX_SHARE_DURATION) {
            "statistics.share-duration-minutes must be between ${MIN_SHARE_DURATION.inWholeMinutes} and ${MAX_SHARE_DURATION.inWholeMinutes}, " +
                "but was ${shareDuration.inWholeMinutes}"
        }
    }

    /** 對局數據設定的預設值與合法範圍。 */
    companion object {
        /** 是否記錄對局數據的預設值。 */
        const val DEFAULT_ENABLED: Boolean = true

        /** 是否允許查看對局數據的預設值。 */
        const val DEFAULT_QUERY_ENABLED: Boolean = true

        /** 管理員是否可以查看沒有公開的玩家的預設值。 */
        const val DEFAULT_ALLOW_ADMIN_QUERY: Boolean = true

        /** 還沒選擇過公開範圍的玩家的預設值。 */
        val DEFAULT_VISIBILITY: PlayerStatisticsVisibility = PlayerStatisticsVisibility.ONLY_SELF

        /** 是否允許分享的預設值。 */
        const val DEFAULT_SHARING_ENABLED: Boolean = true

        /** 分享最短間隔的預設值。 */
        val DEFAULT_SHARE_INTERVAL: Duration = 10.seconds

        /** 分享最短間隔允許的最小值。 */
        val MIN_SHARE_INTERVAL: Duration = 5.seconds

        /** 分享最短間隔允許的最大值。 */
        val MAX_SHARE_INTERVAL: Duration = 10.minutes

        /** 分享有效時間的預設值。 */
        val DEFAULT_SHARE_DURATION: Duration = 10.minutes

        /** 分享有效時間允許的最小值。 */
        val MIN_SHARE_DURATION: Duration = 1.minutes

        /** 分享有效時間允許的最大值。 */
        val MAX_SHARE_DURATION: Duration = 24.hours
    }
}
