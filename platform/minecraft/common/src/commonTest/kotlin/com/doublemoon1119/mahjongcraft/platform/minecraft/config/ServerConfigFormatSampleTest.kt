package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import com.doublemoon1119.mahjongcraft.flow.common.game.statistics.platform.PlayerStatisticsVisibility
import com.doublemoon1119.mahjongcraft.format.testing.FormatContractFiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * 伺服器設定檔與已提交的標準範例一致，範例也能讀回原本的設定。
 *
 * - 預設設定的範例列出伺服器第一次啟動時寫出的每個欄位與預設值。
 * - 自訂設定的範例每個欄位都不是預設值，確認讀寫的是各自的欄位。
 * - 省略欄位的設定檔讀出預設設定。
 */
class ServerConfigFormatSampleTest {
    /** 待測的設定檔存取程式。 */
    private val codec = MinecraftServerConfigTomlCodec()

    /** 預設設定寫出的設定檔與範例一致，讀回預設設定。 */
    @Test
    fun `the default server config matches its sample`() {
        assertSample("samples/server-config-defaults.toml", MinecraftServerConfig())
    }

    /** 每個欄位都自訂的設定寫出的設定檔與範例一致，讀回相同的設定。 */
    @Test
    fun `a customized server config matches its sample`() {
        assertSample(
            path = "samples/server-config.toml",
            config = MinecraftServerConfig(
                disconnectedPlayerPolicy = DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT,
                tableBreakPolicy = TableBreakPolicy.ALLOW_WAITING_ROOM_ONLY,
                orphanedTablePolicy = OrphanedTablePolicy.KEEP_AND_WARN,
                disconnectedPlayerTimeout = 45.seconds,
                inactiveRoundLimit = 5,
                offlinePauseTimeout = 10.minutes,
                mahjongTilePhysicalCollisionEnabled = false,
                history = MinecraftHistoryConfig(
                    enabled = false,
                    includeAiMatches = false,
                    includeInterruptedMatches = true,
                    queryEnabled = false,
                    allowAdminQuery = false,
                    queryMinimumInterval = 500.milliseconds,
                    queryMaxOutstanding = 12,
                    queryRejectionReplyInterval = 2000.milliseconds,
                    maxMatches = 250,
                    retention = 120.days,
                    sqlite = MinecraftSqliteHistoryConfig(maxDiskMiB = 512),
                ),
                statistics = MinecraftStatisticsConfig(
                    enabled = false,
                    queryEnabled = false,
                    allowAdminQuery = false,
                    queryMinimumInterval = 400.milliseconds,
                    queryMaxOutstanding = 8,
                    queryRejectionReplyInterval = 3000.milliseconds,
                    defaultVisibility = PlayerStatisticsVisibility.PUBLIC,
                    sharingEnabled = false,
                    shareInterval = 30.seconds,
                    shareDuration = 60.minutes,
                ),
                missingAiPlayerPolicy = MissingAiPlayerPolicy.CONTINUE_MATCH,
                selectableRuleModuleIds = listOf("mahjongcraft:taiwan", "mahjongcraft:riichi"),
                roomInvitationTeleportEnabled = true,
            ),
        )
    }

    /** 只寫一個欄位的設定檔讀出預設設定：其他區段與欄位都可以省略。 */
    @Test
    fun `a server config with omitted fields reads as the defaults`() {
        assertEquals(MinecraftServerConfig(), codec.decode("[player-disconnection]\npolicy = \"leave_immediately\"\n"))
    }

    /**
     * 比對設定檔範例，並確認範例讀回相同的設定。
     *
     * @param path 範例位置。
     * @param config 要寫出的設定。
     */
    private fun assertSample(path: String, config: MinecraftServerConfig) {
        FormatContractFiles.assertText(path, codec.encode(config))

        assertEquals(config, codec.decode(FormatContractFiles.read(path).decodeToString()))
    }
}
