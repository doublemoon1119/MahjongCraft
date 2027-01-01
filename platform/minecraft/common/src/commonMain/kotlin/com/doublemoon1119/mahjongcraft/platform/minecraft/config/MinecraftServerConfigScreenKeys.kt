package com.doublemoon1119.mahjongcraft.platform.minecraft.config

/** 伺服器設定畫面與修改伺服器設定的指令使用的翻譯鍵。 */
object MinecraftServerConfigScreenKeys {
    /** 畫面標題。 */
    const val TITLE: String = "mahjongcraft.server_config_screen.title"

    /** 麻將手冊中伺服器設定入口的名稱。 */
    const val OPEN: String = "mahjongcraft.server_config_screen.open"

    /** 開啟伺服器設定需要的權限。 */
    const val REQUIREMENT: String = "mahjongcraft.server_config_screen.requirement"

    /** 伺服器設定入口的說明。 */
    const val OPEN_DESCRIPTION: String = "mahjongcraft.server_config_screen.open.description"

    /** 沒有權限的玩家要求開啟或套用時的說明。 */
    const val NO_PERMISSION: String = "mahjongcraft.server_config_screen.no_permission"

    /** 等待伺服器送來設定時的文字。 */
    const val LOADING: String = "mahjongcraft.server_config_screen.loading"

    /** 等待伺服器套用時的文字。 */
    const val APPLYING: String = "mahjongcraft.server_config_screen.applying"

    /** 等不到伺服器回覆時的文字。 */
    const val NO_REPLY: String = "mahjongcraft.server_config_screen.no_reply"

    /** 伺服器無法套用時的文字，參數為原因。 */
    const val FAILED: String = "mahjongcraft.server_config_screen.failed"

    /** 設定檔在遊戲外改過、還沒重新載入時的說明。 */
    const val FILE_CHANGED: String = "mahjongcraft.server_config_screen.file_changed"

    /** 有數值超出範圍而不能套用時的文字，參數為設定名稱。 */
    const val INVALID_NUMBER: String = "mahjongcraft.server_config_screen.invalid_number"

    /** 斷線逾時目前沒有作用的原因。 */
    const val TIMEOUT_UNUSED: String = "mahjongcraft.server_config_screen.timeout_unused"

    /** 套用前確認後果的標題。 */
    const val CONFIRM_TITLE: String = "mahjongcraft.server_config_screen.confirm.title"

    /** 確認套用的按鈕。 */
    const val CONFIRM_APPLY: String = "mahjongcraft.server_config_screen.confirm.apply"

    /** 關閉牌譜記錄的後果。 */
    const val WARNING_STOPS_RECORDING: String = "mahjongcraft.server_config_screen.warning.stops_recording"

    /** 降低牌譜保留上限的後果。 */
    const val WARNING_DELETES_HISTORY: String = "mahjongcraft.server_config_screen.warning.deletes_history"

    /** 不再保留中止對局的後果。 */
    const val WARNING_DELETES_INTERRUPTED: String = "mahjongcraft.server_config_screen.warning.deletes_interrupted"

    /** 指令指定了不存在的設定，參數為輸入的文字。 */
    const val SETTING_UNKNOWN: String = "mahjongcraft.server_config_screen.command.setting_unknown"

    /** 指令修改前需要確認，參數為設定名稱、後果與確認指令的標籤。 */
    const val COMMAND_CONFIRM: String = "mahjongcraft.server_config_screen.command.confirm"

    /** 填入確認指令的標籤。 */
    const val COMMAND_CONFIRM_LABEL: String = "mahjongcraft.server_config_screen.command.confirm_label"

    /** 房間分類。 */
    const val CATEGORY_ROOM: String = "mahjongcraft.server_config_screen.category.room"

    /** 對局分類。 */
    const val CATEGORY_MATCH: String = "mahjongcraft.server_config_screen.category.match"

    /** 牌桌分類。 */
    const val CATEGORY_TABLE: String = "mahjongcraft.server_config_screen.category.table"

    /** 牌譜分類。 */
    const val CATEGORY_HISTORY: String = "mahjongcraft.server_config_screen.category.history"

    /** 對局數據分類。 */
    const val CATEGORY_STATISTICS: String = "mahjongcraft.server_config_screen.category.statistics"

    /** 分類中一般不需要調整的設定的標題。 */
    const val HEADING_ADVANCED: String = "mahjongcraft.server_config_screen.heading.advanced"

    /** [MinecraftConfigCommandKeys.RULES_SELECTABLE] 的說明。 */
    const val RULES_SELECTABLE_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.rules_selectable"

    /** [MinecraftConfigCommandKeys.ROOM_INVITATION_TELEPORT] 的說明。 */
    const val ROOM_INVITATION_TELEPORT_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.room_invitation_teleport"

    /** [MinecraftConfigCommandKeys.DISCONNECTED_PLAYER_POLICY] 的說明。 */
    const val DISCONNECTED_PLAYER_POLICY_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.disconnected_player_policy"

    /** [MinecraftConfigCommandKeys.DISCONNECTED_PLAYER_TIMEOUT] 的說明。 */
    const val DISCONNECTED_PLAYER_TIMEOUT_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.disconnected_player_timeout"

    /** [MinecraftConfigCommandKeys.INACTIVE_ROUND_LIMIT] 的說明。 */
    const val INACTIVE_ROUND_LIMIT_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.inactive_round_limit"

    /** [MinecraftConfigCommandKeys.OFFLINE_PAUSE_TIMEOUT] 的說明。 */
    const val OFFLINE_PAUSE_TIMEOUT_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.offline_pause_timeout"

    /** [MinecraftConfigCommandKeys.MISSING_AI_PLAYER_POLICY] 的說明。 */
    const val MISSING_AI_PLAYER_POLICY_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.missing_ai_player_policy"

    /** [MinecraftConfigCommandKeys.TABLE_BREAK_POLICY] 的說明。 */
    const val TABLE_BREAK_POLICY_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.table_break_policy"

    /** [MinecraftConfigCommandKeys.ORPHANED_TABLE_POLICY] 的說明。 */
    const val ORPHANED_TABLE_POLICY_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.orphaned_table_policy"

    /** [MinecraftConfigCommandKeys.TILE_COLLISION] 的說明。 */
    const val TILE_COLLISION_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.tile_collision"

    /** [MinecraftConfigCommandKeys.HISTORY_ENABLED] 的說明。 */
    const val HISTORY_ENABLED_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_enabled"

    /** [MinecraftConfigCommandKeys.HISTORY_INCLUDE_AI_MATCHES] 的說明。 */
    const val HISTORY_INCLUDE_AI_MATCHES_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_include_ai_matches"

    /** [MinecraftConfigCommandKeys.HISTORY_INCLUDE_INTERRUPTED_MATCHES] 的說明。 */
    const val HISTORY_INCLUDE_INTERRUPTED_MATCHES_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_include_interrupted_matches"

    /** [MinecraftConfigCommandKeys.HISTORY_QUERY_ENABLED] 的說明。 */
    const val HISTORY_QUERY_ENABLED_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_query_enabled"

    /** [MinecraftConfigCommandKeys.HISTORY_ALLOW_ADMIN_QUERY] 的說明。 */
    const val HISTORY_ALLOW_ADMIN_QUERY_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_allow_admin_query"

    /** [MinecraftConfigCommandKeys.HISTORY_QUERY_MINIMUM_INTERVAL] 的說明。 */
    const val HISTORY_QUERY_MINIMUM_INTERVAL_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_query_minimum_interval"

    /** [MinecraftConfigCommandKeys.HISTORY_QUERY_MAX_OUTSTANDING] 的說明。 */
    const val HISTORY_QUERY_MAX_OUTSTANDING_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_query_max_outstanding"

    /** [MinecraftConfigCommandKeys.HISTORY_QUERY_REJECTION_REPLY_INTERVAL] 的說明。 */
    const val HISTORY_QUERY_REJECTION_REPLY_INTERVAL_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_query_rejection_reply_interval"

    /** [MinecraftConfigCommandKeys.HISTORY_MAX_MATCHES] 的說明。 */
    const val HISTORY_MAX_MATCHES_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_max_matches"

    /** [MinecraftConfigCommandKeys.HISTORY_RETENTION_DAYS] 的說明。 */
    const val HISTORY_RETENTION_DAYS_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_retention_days"

    /** [MinecraftConfigCommandKeys.HISTORY_SQLITE_MAX_DISK_MIB] 的說明。 */
    const val HISTORY_SQLITE_MAX_DISK_MIB_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.history_sqlite_max_disk_mib"

    /** [MinecraftConfigCommandKeys.STATISTICS_ENABLED] 的說明。 */
    const val STATISTICS_ENABLED_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_enabled"

    /** [MinecraftConfigCommandKeys.STATISTICS_QUERY_ENABLED] 的說明。 */
    const val STATISTICS_QUERY_ENABLED_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_query_enabled"

    /** [MinecraftConfigCommandKeys.STATISTICS_ALLOW_ADMIN_QUERY] 的說明。 */
    const val STATISTICS_ALLOW_ADMIN_QUERY_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_allow_admin_query"

    /** [MinecraftConfigCommandKeys.STATISTICS_QUERY_MINIMUM_INTERVAL] 的說明。 */
    const val STATISTICS_QUERY_MINIMUM_INTERVAL_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_query_minimum_interval"

    /** [MinecraftConfigCommandKeys.STATISTICS_QUERY_MAX_OUTSTANDING] 的說明。 */
    const val STATISTICS_QUERY_MAX_OUTSTANDING_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_query_max_outstanding"

    /** [MinecraftConfigCommandKeys.STATISTICS_QUERY_REJECTION_REPLY_INTERVAL] 的說明。 */
    const val STATISTICS_QUERY_REJECTION_REPLY_INTERVAL_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_query_rejection_reply_interval"

    /** [MinecraftConfigCommandKeys.STATISTICS_DEFAULT_VISIBILITY] 的說明。 */
    const val STATISTICS_DEFAULT_VISIBILITY_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_default_visibility"

    /** [MinecraftConfigCommandKeys.STATISTICS_SHARING_ENABLED] 的說明。 */
    const val STATISTICS_SHARING_ENABLED_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_sharing_enabled"

    /** [MinecraftConfigCommandKeys.STATISTICS_SHARE_INTERVAL] 的說明。 */
    const val STATISTICS_SHARE_INTERVAL_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_share_interval"

    /** [MinecraftConfigCommandKeys.STATISTICS_SHARE_DURATION] 的說明。 */
    const val STATISTICS_SHARE_DURATION_DESCRIPTION: String = "mahjongcraft.server_config_screen.description.statistics_share_duration"
}
