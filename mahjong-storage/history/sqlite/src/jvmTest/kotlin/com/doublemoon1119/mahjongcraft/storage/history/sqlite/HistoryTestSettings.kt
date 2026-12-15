package com.doublemoon1119.mahjongcraft.storage.history.sqlite

import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingPolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.query.HistoryQueryPolicy
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionPolicy
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryStorageSettings
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/** 預設最多保留的對局數，與伺服器設定檔的預設值相同。 */
internal const val DEFAULT_MAX_MATCHES: Int = 100

/** 預設磁碟空間上限（MiB），與伺服器設定檔的預設值相同。 */
internal const val DEFAULT_MAX_DISK_MIB: Long = 256

/** 一 MiB 包含的位元組數量。 */
private const val BYTES_PER_MIB: Long = 1_048_576

/**
 * 建立測試用的牌譜儲存設定。預設值與伺服器設定檔的預設值相同。
 *
 * @param enabled 是否記錄牌譜。
 * @param includeAiMatches 是否記錄有電腦玩家的對局。
 * @param includeInterruptedMatches 是否保留中途結束的對局。
 * @param queryEnabled 是否開放查詢。
 * @param allowAdminQuery 管理員是否可以查詢所有對局。
 * @param maxMatches 最多保留的對局數。
 * @param retention 保留期間。
 * @param maxDiskMiB 磁碟空間上限，以 MiB 計。
 * @return 對應的設定快照。
 */
internal fun historySettings(
    enabled: Boolean = true,
    includeAiMatches: Boolean = true,
    includeInterruptedMatches: Boolean = false,
    queryEnabled: Boolean = true,
    allowAdminQuery: Boolean = true,
    maxMatches: Int = DEFAULT_MAX_MATCHES,
    retention: Duration = 90.days,
    maxDiskMiB: Long = DEFAULT_MAX_DISK_MIB,
): HistoryStorageSettings = HistoryStorageSettings(
    recording = HistoryRecordingPolicy(enabled, includeAiMatches),
    query = HistoryQueryPolicy(queryEnabled, allowAdminQuery),
    retention = HistoryRetentionPolicy(
        includeInterruptedMatches = includeInterruptedMatches,
        maxMatches = maxMatches,
        retentionDuration = retention,
        maxDiskBytes = maxDiskMiB * BYTES_PER_MIB,
    ),
)
