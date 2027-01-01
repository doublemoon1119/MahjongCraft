package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.platform.minecraft.statistics.MinecraftStatisticsScreenKeys

/**
 * 可以用指令與設定畫面修改的伺服器設定，依設定檔的順序排列。設定檔的每個欄位都有一項。
 *
 * 值以文字表示，形式見 [input]。
 *
 * @property section 設定檔中的表格名稱。
 * @property key 表格中的欄位名稱。
 * @property nameKey 名稱的翻譯鍵。
 * @property descriptionKey 說明的翻譯鍵。
 * @property category 在設定畫面中的分類。
 * @property input 可以填入的值。
 * @property read 讀取設定中這一項的值。
 * @property isAdvanced 是否為一般不需要調整的設定，在設定畫面中排在分類的最後。
 */
enum class ServerConfigSetting(
    val section: String,
    val key: String,
    val nameKey: String,
    val descriptionKey: String,
    val category: ServerConfigSettingCategory,
    val input: ServerConfigSettingInput,
    val read: (MinecraftServerConfig) -> String,
    val isAdvanced: Boolean = false,
) {
    /** 可以開新房間與開局的規則。 */
    RULES_SELECTABLE(
        section = "rules",
        key = "selectable",
        nameKey = MinecraftConfigCommandKeys.RULES_SELECTABLE,
        descriptionKey = MinecraftServerConfigScreenKeys.RULES_SELECTABLE_DESCRIPTION,
        category = ServerConfigSettingCategory.ROOM,
        input = ServerConfigSettingInput.Rules,
        read = { ServerConfigSettingInput.Rules.of(it.selectableRuleModuleIds) },
    ),

    /** 接受邀請時是否傳送到牌桌旁。 */
    ROOM_INVITATION_TELEPORT(
        section = "room-invitation",
        key = "teleport-to-table",
        nameKey = MinecraftConfigCommandKeys.ROOM_INVITATION_TELEPORT,
        descriptionKey = MinecraftServerConfigScreenKeys.ROOM_INVITATION_TELEPORT_DESCRIPTION,
        category = ServerConfigSettingCategory.ROOM,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.roomInvitationTeleportEnabled) },
    ),

    /** 等待開局時斷線的玩家怎麼處理。 */
    DISCONNECTED_PLAYER_POLICY(
        section = "player-disconnection",
        key = "policy",
        nameKey = MinecraftConfigCommandKeys.DISCONNECTED_PLAYER_POLICY,
        descriptionKey = MinecraftServerConfigScreenKeys.DISCONNECTED_PLAYER_POLICY_DESCRIPTION,
        category = ServerConfigSettingCategory.ROOM,
        input = disconnectedPlayerPolicies,
        read = { it.disconnectedPlayerPolicy.configValue },
    ),

    /** 斷線逾時的秒數。只在 [DISCONNECTED_PLAYER_POLICY] 為逾時後離開時使用。 */
    DISCONNECTED_PLAYER_TIMEOUT(
        section = "player-disconnection",
        key = "timeout-seconds",
        nameKey = MinecraftConfigCommandKeys.DISCONNECTED_PLAYER_TIMEOUT,
        descriptionKey = MinecraftServerConfigScreenKeys.DISCONNECTED_PLAYER_TIMEOUT_DESCRIPTION,
        category = ServerConfigSettingCategory.ROOM,
        input = ServerConfigSettingInput.Number(range = MinecraftServerConfig.MIN_DISCONNECTED_PLAYER_TIMEOUT.inWholeSeconds..MinecraftServerConfig.MAX_DISCONNECTED_PLAYER_TIMEOUT.inWholeSeconds, step = 10),
        read = { it.disconnectedPlayerTimeout.inWholeSeconds.toString() },
    ),

    /** 連續幾局無人主動操作就結束對局。 */
    INACTIVE_ROUND_LIMIT(
        section = "inactive-players",
        key = "rounds",
        nameKey = MinecraftConfigCommandKeys.INACTIVE_ROUND_LIMIT,
        descriptionKey = MinecraftServerConfigScreenKeys.INACTIVE_ROUND_LIMIT_DESCRIPTION,
        category = ServerConfigSettingCategory.MATCH,
        input = ServerConfigSettingInput.Number(range = 0L..MinecraftServerConfig.MAX_INACTIVE_ROUND_LIMIT, step = 1),
        read = { it.inactiveRoundLimit.toString() },
    ),

    /** 全員離線時最多暫停幾秒。 */
    OFFLINE_PAUSE_TIMEOUT(
        section = "offline-players",
        key = "pause-timeout-seconds",
        nameKey = MinecraftConfigCommandKeys.OFFLINE_PAUSE_TIMEOUT,
        descriptionKey = MinecraftServerConfigScreenKeys.OFFLINE_PAUSE_TIMEOUT_DESCRIPTION,
        category = ServerConfigSettingCategory.MATCH,
        input = ServerConfigSettingInput.Number(range = 0L..MinecraftServerConfig.MAX_OFFLINE_PAUSE_TIMEOUT.inWholeSeconds, step = 60),
        read = { it.offlinePauseTimeout.inWholeSeconds.toString() },
    ),

    /** 找不到 AI 玩家時怎麼處理對局。 */
    MISSING_AI_PLAYER_POLICY(
        section = "ai-player",
        key = "missing-policy",
        nameKey = MinecraftConfigCommandKeys.MISSING_AI_PLAYER_POLICY,
        descriptionKey = MinecraftServerConfigScreenKeys.MISSING_AI_PLAYER_POLICY_DESCRIPTION,
        category = ServerConfigSettingCategory.MATCH,
        input = missingAiPlayerPolicies,
        read = { it.missingAiPlayerPolicy.configValue },
    ),

    /** 使用中的麻將桌能不能破壞。 */
    TABLE_BREAK_POLICY(
        section = "table",
        key = "break-policy",
        nameKey = MinecraftConfigCommandKeys.TABLE_BREAK_POLICY,
        descriptionKey = MinecraftServerConfigScreenKeys.TABLE_BREAK_POLICY_DESCRIPTION,
        category = ServerConfigSettingCategory.TABLE,
        input = tableBreakPolicies,
        read = { it.tableBreakPolicy.configValue },
    ),

    /** 麻將桌不見時怎麼處理它的資料。 */
    ORPHANED_TABLE_POLICY(
        section = "table",
        key = "orphaned-policy",
        nameKey = MinecraftConfigCommandKeys.ORPHANED_TABLE_POLICY,
        descriptionKey = MinecraftServerConfigScreenKeys.ORPHANED_TABLE_POLICY_DESCRIPTION,
        category = ServerConfigSettingCategory.TABLE,
        input = orphanedTablePolicies,
        read = { it.orphanedTablePolicy.configValue },
    ),

    /** 麻將牌是否阻擋玩家。 */
    TILE_COLLISION(
        section = "mahjong-tile",
        key = "physical-collision-enabled",
        nameKey = MinecraftConfigCommandKeys.TILE_COLLISION,
        descriptionKey = MinecraftServerConfigScreenKeys.TILE_COLLISION_DESCRIPTION,
        category = ServerConfigSettingCategory.TABLE,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.mahjongTilePhysicalCollisionEnabled) },
    ),

    /** 是否記錄牌譜。 */
    HISTORY_ENABLED(
        section = "history",
        key = "enabled",
        nameKey = MinecraftConfigCommandKeys.HISTORY_ENABLED,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_ENABLED_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.history.enabled) },
    ),

    /** 是否記錄有 AI 的對局。 */
    HISTORY_INCLUDE_AI_MATCHES(
        section = "history",
        key = "include-ai-matches",
        nameKey = MinecraftConfigCommandKeys.HISTORY_INCLUDE_AI_MATCHES,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_INCLUDE_AI_MATCHES_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.history.includeAiMatches) },
    ),

    /** 是否保留中止的對局。 */
    HISTORY_INCLUDE_INTERRUPTED_MATCHES(
        section = "history",
        key = "include-interrupted-matches",
        nameKey = MinecraftConfigCommandKeys.HISTORY_INCLUDE_INTERRUPTED_MATCHES,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_INCLUDE_INTERRUPTED_MATCHES_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.history.includeInterruptedMatches) },
    ),

    /** 是否允許查詢牌譜。 */
    HISTORY_QUERY_ENABLED(
        section = "history",
        key = "query-enabled",
        nameKey = MinecraftConfigCommandKeys.HISTORY_QUERY_ENABLED,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_QUERY_ENABLED_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.history.queryEnabled) },
    ),

    /** 管理員是否可以查詢全部牌譜。 */
    HISTORY_ALLOW_ADMIN_QUERY(
        section = "history",
        key = "allow-admin-query",
        nameKey = MinecraftConfigCommandKeys.HISTORY_ALLOW_ADMIN_QUERY,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_ALLOW_ADMIN_QUERY_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.history.allowAdminQuery) },
    ),

    /** 同一位玩家兩次牌譜查詢的最短間隔。 */
    HISTORY_QUERY_MINIMUM_INTERVAL(
        section = "history",
        key = "query-minimum-interval-ms",
        nameKey = MinecraftConfigCommandKeys.HISTORY_QUERY_MINIMUM_INTERVAL,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_QUERY_MINIMUM_INTERVAL_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Number(range = MinecraftHistoryConfig.MIN_QUERY_MINIMUM_INTERVAL.inWholeMilliseconds..MinecraftHistoryConfig.MAX_QUERY_MINIMUM_INTERVAL.inWholeMilliseconds, step = 50),
        read = { it.history.queryMinimumInterval.inWholeMilliseconds.toString() },
        isAdvanced = true,
    ),

    /** 全伺服器同時處理的牌譜查詢上限。 */
    HISTORY_QUERY_MAX_OUTSTANDING(
        section = "history",
        key = "query-max-outstanding",
        nameKey = MinecraftConfigCommandKeys.HISTORY_QUERY_MAX_OUTSTANDING,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_QUERY_MAX_OUTSTANDING_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Number(range = MinecraftHistoryConfig.MIN_QUERY_MAX_OUTSTANDING.toLong()..MinecraftHistoryConfig.MAX_QUERY_MAX_OUTSTANDING, step = 1),
        read = { it.history.queryMaxOutstanding.toString() },
        isAdvanced = true,
    ),

    /** 同一位玩家收到牌譜查詢拒絕回覆的最短間隔。 */
    HISTORY_QUERY_REJECTION_REPLY_INTERVAL(
        section = "history",
        key = "query-rejection-reply-interval-ms",
        nameKey = MinecraftConfigCommandKeys.HISTORY_QUERY_REJECTION_REPLY_INTERVAL,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_QUERY_REJECTION_REPLY_INTERVAL_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Number(range = MinecraftHistoryConfig.MIN_QUERY_REJECTION_REPLY_INTERVAL.inWholeMilliseconds..MinecraftHistoryConfig.MAX_QUERY_REJECTION_REPLY_INTERVAL.inWholeMilliseconds, step = 50),
        read = { it.history.queryRejectionReplyInterval.inWholeMilliseconds.toString() },
        isAdvanced = true,
    ),

    /** 最多保留幾場牌譜。 */
    HISTORY_MAX_MATCHES(
        section = "history",
        key = "max-matches",
        nameKey = MinecraftConfigCommandKeys.HISTORY_MAX_MATCHES,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_MAX_MATCHES_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Number(range = MinecraftHistoryConfig.MIN_MAX_MATCHES.toLong()..MinecraftHistoryConfig.MAX_MAX_MATCHES, step = 100),
        read = { it.history.maxMatches.toString() },
    ),

    /** 牌譜保留幾天。 */
    HISTORY_RETENTION_DAYS(
        section = "history",
        key = "retention-days",
        nameKey = MinecraftConfigCommandKeys.HISTORY_RETENTION_DAYS,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_RETENTION_DAYS_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Number(range = MinecraftHistoryConfig.MIN_RETENTION.inWholeDays..MinecraftHistoryConfig.MAX_RETENTION.inWholeDays, step = 1),
        read = { it.history.retention.inWholeDays.toString() },
    ),

    /** 牌譜資料庫的磁碟空間上限。 */
    HISTORY_SQLITE_MAX_DISK_MIB(
        section = "history.sqlite",
        key = "max-disk-mib",
        nameKey = MinecraftConfigCommandKeys.HISTORY_SQLITE_MAX_DISK_MIB,
        descriptionKey = MinecraftServerConfigScreenKeys.HISTORY_SQLITE_MAX_DISK_MIB_DESCRIPTION,
        category = ServerConfigSettingCategory.HISTORY,
        input = ServerConfigSettingInput.Number(range = MinecraftSqliteHistoryConfig.MIN_MAX_DISK_MIB..MinecraftSqliteHistoryConfig.MAX_MAX_DISK_MIB, step = 64),
        read = { it.history.sqlite.maxDiskMiB.toString() },
    ),

    /** 是否記錄對局數據。 */
    STATISTICS_ENABLED(
        section = "statistics",
        key = "enabled",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_ENABLED,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_ENABLED_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.statistics.enabled) },
    ),

    /** 是否允許查看對局數據。 */
    STATISTICS_QUERY_ENABLED(
        section = "statistics",
        key = "query-enabled",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_QUERY_ENABLED,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_QUERY_ENABLED_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.statistics.queryEnabled) },
    ),

    /** 管理員是否可以查看沒有公開的玩家。 */
    STATISTICS_ALLOW_ADMIN_QUERY(
        section = "statistics",
        key = "allow-admin-query",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_ALLOW_ADMIN_QUERY,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_ALLOW_ADMIN_QUERY_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.statistics.allowAdminQuery) },
    ),

    /** 同一位玩家兩次對局數據查詢的最短間隔。 */
    STATISTICS_QUERY_MINIMUM_INTERVAL(
        section = "statistics",
        key = "query-minimum-interval-ms",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_QUERY_MINIMUM_INTERVAL,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_QUERY_MINIMUM_INTERVAL_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = ServerConfigSettingInput.Number(range = MinecraftHistoryConfig.MIN_QUERY_MINIMUM_INTERVAL.inWholeMilliseconds..MinecraftHistoryConfig.MAX_QUERY_MINIMUM_INTERVAL.inWholeMilliseconds, step = 50),
        read = { it.statistics.queryMinimumInterval.inWholeMilliseconds.toString() },
        isAdvanced = true,
    ),

    /** 全伺服器同時處理的對局數據查詢上限。 */
    STATISTICS_QUERY_MAX_OUTSTANDING(
        section = "statistics",
        key = "query-max-outstanding",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_QUERY_MAX_OUTSTANDING,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_QUERY_MAX_OUTSTANDING_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = ServerConfigSettingInput.Number(range = MinecraftHistoryConfig.MIN_QUERY_MAX_OUTSTANDING.toLong()..MinecraftHistoryConfig.MAX_QUERY_MAX_OUTSTANDING, step = 1),
        read = { it.statistics.queryMaxOutstanding.toString() },
        isAdvanced = true,
    ),

    /** 同一位玩家收到對局數據查詢拒絕回覆的最短間隔。 */
    STATISTICS_QUERY_REJECTION_REPLY_INTERVAL(
        section = "statistics",
        key = "query-rejection-reply-interval-ms",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_QUERY_REJECTION_REPLY_INTERVAL,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_QUERY_REJECTION_REPLY_INTERVAL_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = ServerConfigSettingInput.Number(range = MinecraftHistoryConfig.MIN_QUERY_REJECTION_REPLY_INTERVAL.inWholeMilliseconds..MinecraftHistoryConfig.MAX_QUERY_REJECTION_REPLY_INTERVAL.inWholeMilliseconds, step = 50),
        read = { it.statistics.queryRejectionReplyInterval.inWholeMilliseconds.toString() },
        isAdvanced = true,
    ),

    /** 還沒選擇過的玩家使用的公開範圍。 */
    STATISTICS_DEFAULT_VISIBILITY(
        section = "statistics",
        key = "default-visibility",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_DEFAULT_VISIBILITY,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_DEFAULT_VISIBILITY_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = statisticsVisibilities,
        read = { it.statistics.defaultVisibility.configValue },
    ),

    /** 是否允許在聊天室分享對局數據。 */
    STATISTICS_SHARING_ENABLED(
        section = "statistics",
        key = "sharing-enabled",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_SHARING_ENABLED,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_SHARING_ENABLED_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = ServerConfigSettingInput.Toggle,
        read = { ServerConfigSettingInput.Toggle.of(it.statistics.sharingEnabled) },
    ),

    /** 同一位玩家兩次分享的最短間隔。 */
    STATISTICS_SHARE_INTERVAL(
        section = "statistics",
        key = "share-interval-seconds",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_SHARE_INTERVAL,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_SHARE_INTERVAL_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = ServerConfigSettingInput.Number(range = MinecraftStatisticsConfig.MIN_SHARE_INTERVAL.inWholeSeconds..MinecraftStatisticsConfig.MAX_SHARE_INTERVAL.inWholeSeconds, step = 5),
        read = { it.statistics.shareInterval.inWholeSeconds.toString() },
    ),

    /** 分享後其他玩家可以查看多久。 */
    STATISTICS_SHARE_DURATION(
        section = "statistics",
        key = "share-duration-minutes",
        nameKey = MinecraftConfigCommandKeys.STATISTICS_SHARE_DURATION,
        descriptionKey = MinecraftServerConfigScreenKeys.STATISTICS_SHARE_DURATION_DESCRIPTION,
        category = ServerConfigSettingCategory.STATISTICS,
        input = ServerConfigSettingInput.Number(range = MinecraftStatisticsConfig.MIN_SHARE_DURATION.inWholeMinutes..MinecraftStatisticsConfig.MAX_SHARE_DURATION.inWholeMinutes, step = 5),
        read = { it.statistics.shareDuration.inWholeMinutes.toString() },
    ),
    ;

    /** 在指令與網路訊息中指定這一項的文字，由表格與欄位名稱組成。 */
    val id: String = "$section.$key"

    /**
     * 判斷改成另一個值是否需要先確認。
     *
     * @param before 目前的值。
     * @param after 要改成的值。
     * @return 說明後果的翻譯鍵。不需要確認時為 null。
     */
    fun warningKey(before: String, after: String): String? = when (this) {
        HISTORY_ENABLED -> MinecraftServerConfigScreenKeys.WARNING_STOPS_RECORDING.takeIf {
            before == ServerConfigSettingInput.Toggle.ON && after == ServerConfigSettingInput.Toggle.OFF
        }

        HISTORY_INCLUDE_INTERRUPTED_MATCHES -> MinecraftServerConfigScreenKeys.WARNING_DELETES_INTERRUPTED.takeIf {
            before == ServerConfigSettingInput.Toggle.ON && after == ServerConfigSettingInput.Toggle.OFF
        }

        HISTORY_MAX_MATCHES, HISTORY_RETENTION_DAYS, HISTORY_SQLITE_MAX_DISK_MIB ->
            MinecraftServerConfigScreenKeys.WARNING_DELETES_HISTORY.takeIf { isLowerLimit(before.toLong(), after.toLong()) }

        else -> null
    }

    /** 依文字尋找設定。 */
    companion object {
        /**
         * 尋找一項設定。
         *
         * @param id 指令或網路訊息中的文字，不分大小寫。
         * @return 設定。沒有時為 null。
         */
        fun find(id: String): ServerConfigSetting? = entries.firstOrNull { it.id.equals(id, ignoreCase = true) }

        /**
         * 讀取設定的全部值。
         *
         * @param config 伺服器設定。
         * @return 每一項的值。
         */
        fun valuesOf(config: MinecraftServerConfig): Map<ServerConfigSetting, String> = entries.associateWith { it.read(config) }
    }
}

/**
 * 判斷保留上限是否變得更嚴。
 *
 * @param before 目前的上限。0 代表不限制。
 * @param after 新的上限。0 代表不限制。
 * @return 新的上限保留得比較少時為 true。
 */
private fun isLowerLimit(before: Long, after: Long): Boolean = after != 0L && (before == 0L || after < before)

/** 斷線玩家政策的選項。 */
private val disconnectedPlayerPolicies = ServerConfigSettingInput.Choice(
    options = DisconnectedPlayerPolicy.entries.associate { policy ->
        policy.configValue to when (policy) {
            DisconnectedPlayerPolicy.KEEP_SEAT -> MinecraftConfigCommandKeys.KEEP_SEAT
            DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY -> MinecraftConfigCommandKeys.LEAVE_IMMEDIATELY
            DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT -> MinecraftConfigCommandKeys.LEAVE_AFTER_TIMEOUT
        }
    },
)

/** 找不到 AI 玩家時的選項。 */
private val missingAiPlayerPolicies = ServerConfigSettingInput.Choice(
    options = MissingAiPlayerPolicy.entries.associate { policy ->
        policy.configValue to when (policy) {
            MissingAiPlayerPolicy.ABORT_MATCH -> MinecraftConfigCommandKeys.ABORT_MATCH
            MissingAiPlayerPolicy.CONTINUE_MATCH -> MinecraftConfigCommandKeys.CONTINUE_MATCH
        }
    },
)

/** 麻將桌破壞政策的選項。 */
private val tableBreakPolicies = ServerConfigSettingInput.Choice(
    options = TableBreakPolicy.entries.associate { policy ->
        policy.configValue to when (policy) {
            TableBreakPolicy.DENY_WHILE_OCCUPIED -> MinecraftConfigCommandKeys.DENY_WHILE_OCCUPIED
            TableBreakPolicy.ALLOW_WAITING_ROOM_ONLY -> MinecraftConfigCommandKeys.ALLOW_WAITING_ROOM_ONLY
            TableBreakPolicy.ALLOW_AND_TERMINATE -> MinecraftConfigCommandKeys.ALLOW_AND_TERMINATE
        }
    },
)

/** 缺失麻將桌政策的選項。 */
private val orphanedTablePolicies = ServerConfigSettingInput.Choice(
    options = OrphanedTablePolicy.entries.associate { policy ->
        policy.configValue to when (policy) {
            OrphanedTablePolicy.KEEP_AND_WARN -> MinecraftConfigCommandKeys.KEEP_AND_WARN
            OrphanedTablePolicy.REMOVE_WAITING_ROOM -> MinecraftConfigCommandKeys.REMOVE_WAITING_ROOM
            OrphanedTablePolicy.REMOVE_ALL -> MinecraftConfigCommandKeys.REMOVE_ALL
        }
    },
)

/** 對局數據公開範圍的選項。 */
private val statisticsVisibilities = ServerConfigSettingInput.Choice(
    options = PlayerStatisticsVisibility.entries.associate { visibility ->
        visibility.configValue to when (visibility) {
            PlayerStatisticsVisibility.ONLY_SELF -> MinecraftStatisticsScreenKeys.VISIBILITY_ONLY_SELF
            PlayerStatisticsVisibility.PUBLIC -> MinecraftStatisticsScreenKeys.VISIBILITY_PUBLIC
        }
    },
)
