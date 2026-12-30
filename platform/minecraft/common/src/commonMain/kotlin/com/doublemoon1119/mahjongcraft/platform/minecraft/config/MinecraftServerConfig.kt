package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/** 將斷線政策轉成 server config 使用的穩定值。 */
val DisconnectedPlayerPolicy.configValue: String
    get() = name.lowercase()

/** 將桌子破壞政策轉成 server config 使用的穩定值。 */
val TableBreakPolicy.configValue: String
    get() = name.lowercase()

/**
 * 依目前是否存在 Room／Game 判斷此政策是否允許玩家破壞桌子。
 *
 * @param hasRoom 目前是否有等待中的房間使用此桌。
 * @param hasGame 目前是否有進行中的對局使用此桌。
 * @return 依破壞政策允許玩家執行破壞時為 true。
 */
fun TableBreakPolicy.allowsTableBreak(hasRoom: Boolean, hasGame: Boolean): Boolean = when (this) {
    TableBreakPolicy.DENY_WHILE_OCCUPIED -> !hasRoom && !hasGame
    TableBreakPolicy.ALLOW_WAITING_ROOM_ONLY -> !hasGame
    TableBreakPolicy.ALLOW_AND_TERMINATE -> true
}

/** 將缺失桌子政策轉成 server config 使用的穩定值。 */
val OrphanedTablePolicy.configValue: String
    get() = name.lowercase()

/**
 * MahjongCraft Minecraft 平台的伺服器生命週期設定。
 *
 * @property disconnectedPlayerPolicy 玩家斷線時採用的座位保留政策。
 * @property tableBreakPolicy 麻將桌被破壞時採用的政策。
 * @property orphanedTablePolicy 已確認桌子缺失時採用的資料清理政策。
 * @property disconnectedPlayerTimeout `LEAVE_AFTER_TIMEOUT` 使用的離線寬限時間。以伺服器刻計（每秒 20 刻）：伺服器刻停止時不前進，伺服器刻速低於每秒 20 刻時，
 *   實際等待會拉長。
 * @property inactiveRoundLimit 連續幾局所有真人都只有逾時代打時正常結束這場。0 代表不因此結束。
 * @property offlinePauseTimeout 所有真人都離線而暫停的累計時間上限，到達時中止對局。[Duration.ZERO] 代表一直等待。
 * @property mahjongTilePhysicalCollisionEnabled 麻將牌是否阻擋玩家及其他非麻將牌 entity。
 * @property history 歷史資料記錄與封存設定。
 * @property statistics 對局數據的記錄、查詢與分享設定。
 * @property missingAiPlayerPolicy 找不到參與遊戲的 AI 玩家時，中止或繼續對局。
 * @property selectableRuleModuleIds 可以開新房間、選用與開局的規則模組 ID。空清單代表全部開放；不認識的 ID 只記警告。
 *   進行中的對局不受影響。
 * @property roomInvitationTeleportEnabled 離牌桌太遠的玩家接受房間邀請時，是否傳送到牌桌旁。
 */
data class MinecraftServerConfig(
    val disconnectedPlayerPolicy: DisconnectedPlayerPolicy = DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY,
    val tableBreakPolicy: TableBreakPolicy = TableBreakPolicy.DENY_WHILE_OCCUPIED,
    val orphanedTablePolicy: OrphanedTablePolicy = OrphanedTablePolicy.REMOVE_ALL,
    val disconnectedPlayerTimeout: Duration = DEFAULT_DISCONNECTED_PLAYER_TIMEOUT,
    val inactiveRoundLimit: Int = DEFAULT_INACTIVE_ROUND_LIMIT,
    val offlinePauseTimeout: Duration = Duration.ZERO,
    val mahjongTilePhysicalCollisionEnabled: Boolean = true,
    val history: MinecraftHistoryConfig = MinecraftHistoryConfig(),
    val statistics: MinecraftStatisticsConfig = MinecraftStatisticsConfig(),
    val missingAiPlayerPolicy: MissingAiPlayerPolicy = MissingAiPlayerPolicy.ABORT_MATCH,
    val selectableRuleModuleIds: List<String> = emptyList(),
    val roomInvitationTeleportEnabled: Boolean = false,
) {
    /** Server config 數值邊界與預設值。 */
    companion object {
        /** 斷線逾時允許的最小值。 */
        val MIN_DISCONNECTED_PLAYER_TIMEOUT: Duration = 1.seconds

        /** 斷線逾時允許的最大值。 */
        val MAX_DISCONNECTED_PLAYER_TIMEOUT: Duration = 1.hours

        /** 預設斷線逾時。 */
        val DEFAULT_DISCONNECTED_PLAYER_TIMEOUT: Duration = 30.seconds

        /** 無人主動操作局數上限允許的最大值。 */
        const val MAX_INACTIVE_ROUND_LIMIT: Int = 10

        /** 預設的無人主動操作局數上限。 */
        const val DEFAULT_INACTIVE_ROUND_LIMIT: Int = 2

        /** 全員離線暫停時限允許的最大值。 */
        val MAX_OFFLINE_PAUSE_TIMEOUT: Duration = 7.days
    }
}
