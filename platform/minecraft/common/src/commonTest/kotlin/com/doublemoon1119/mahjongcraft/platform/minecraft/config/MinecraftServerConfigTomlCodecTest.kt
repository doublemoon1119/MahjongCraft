package com.doublemoon1119.mahjongcraft.platform.minecraft.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** [MinecraftServerConfigTomlCodec] 的嚴格解碼、驗證與標準輸出測試。 */
class MinecraftServerConfigTomlCodecTest {
    /** 測試使用的 codec。 */
    private val codec = MinecraftServerConfigTomlCodec()

    /** 完整 TOML 應映射所有 server policy。 */
    @Test
    fun `test complete toml decodes all policies`() {
        val config = codec.decode(
            content = """
            [player-disconnection]
            policy = "leave_after_timeout"
            timeout-seconds = 45

            [table]
            break-policy = "allow_waiting_room_only"
            orphaned-policy = "keep_and_warn"

            [mahjong-tile]
            physical-collision-enabled = false

            [history]
            enabled = false
            include-ai-matches = false
            include-interrupted-matches = true
            query-enabled = false
            allow-admin-query = false
            query-minimum-interval-ms = 500
            query-max-outstanding = 12
            query-rejection-reply-interval-ms = 2000
            max-matches = 250
            retention-days = 120

            [history.sqlite]
            max-disk-mib = 512
            """.trimIndent(),
        )

        assertEquals(DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT, config.disconnectedPlayerPolicy)
        assertEquals(45.seconds, config.disconnectedPlayerTimeout)
        assertEquals(TableBreakPolicy.ALLOW_WAITING_ROOM_ONLY, config.tableBreakPolicy)
        assertEquals(OrphanedTablePolicy.KEEP_AND_WARN, config.orphanedTablePolicy)
        assertEquals(false, config.mahjongTilePhysicalCollisionEnabled)
        assertEquals(false, config.history.enabled)
        assertEquals(false, config.history.includeAiMatches)
        assertEquals(true, config.history.includeInterruptedMatches)
        assertEquals(false, config.history.queryEnabled)
        assertEquals(false, config.history.allowAdminQuery)
        assertEquals(500.milliseconds, config.history.queryMinimumInterval)
        assertEquals(12, config.history.queryMaxOutstanding)
        assertEquals(2000.milliseconds, config.history.queryRejectionReplyInterval)
        assertEquals(250, config.history.maxMatches)
        assertEquals(120.days, config.history.retention)
        assertEquals(512, config.history.sqlite.maxDiskMiB)
    }

    /** 對局數據設定超出範圍或公開範圍不認識時，錯誤訊息指出欄位。 */
    @Test
    fun `invalid statistics settings name their field`() {
        mapOf(
            "query-minimum-interval-ms" to "49",
            "query-max-outstanding" to "65",
            "query-rejection-reply-interval-ms" to "249",
            "default-visibility" to "\"friends\"",
            "share-interval-seconds" to "4",
            "share-duration-minutes" to "1441",
        ).forEach { (field, value) ->
            val failure = assertFailsWith<InvalidMinecraftServerConfigException>(field) { codec.decode("[statistics]\n$field = $value") }
            assertTrue(failure.message.orEmpty().contains("statistics.$field"), failure.message)
        }
    }

    /** 缺少可選 section 或欄位時應使用程式預設值。 */
    @Test
    fun `test missing optional fields use defaults`() {
        val config = codec.decode(
            content = """
            [player-disconnection]
            policy = "leave_immediately"
            """.trimIndent(),
        )

        assertEquals(DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY, config.disconnectedPlayerPolicy)
        assertEquals(MinecraftServerConfig.DEFAULT_DISCONNECTED_PLAYER_TIMEOUT, config.disconnectedPlayerTimeout)
        assertEquals(TableBreakPolicy.DENY_WHILE_OCCUPIED, config.tableBreakPolicy)
        assertEquals(OrphanedTablePolicy.REMOVE_ALL, config.orphanedTablePolicy)
        assertEquals(true, config.mahjongTilePhysicalCollisionEnabled)
        assertEquals(MinecraftHistoryConfig(), config.history)
        assertEquals(MinecraftStatisticsConfig(), config.statistics)
    }

    /** 未知欄位不得被忽略。 */
    @Test
    fun `test unknown field fails decoding`() {
        val exception = assertFailsWith<InvalidMinecraftServerConfigException> {
            codec.decode(
                content = """
                [table]
                break-policy = "deny_while_occupied"
                misspelled-policy = "remove_all"
                """.trimIndent(),
            )
        }

        assertTrue(exception.message.orEmpty().contains("misspelled-policy"))
    }

    /** 未知 enum 值應列出欄位與允許值。 */
    @Test
    fun `test unsupported enum reports allowed values`() {
        val exception = assertFailsWith<InvalidMinecraftServerConfigException> {
            codec.decode(
                content = """
                [player-disconnection]
                policy = "eventually"
                """.trimIndent(),
            )
        }

        assertTrue(exception.message.orEmpty().contains("player-disconnection.policy"))
        assertTrue(exception.message.orEmpty().contains("keep_seat"))
        assertTrue(exception.message.orEmpty().contains("leave_after_timeout"))
    }

    /** 斷線逾時超出範圍時應回報合法邊界。 */
    @Test
    fun `test timeout outside range fails validation`() {
        val belowMinimum = assertFailsWith<InvalidMinecraftServerConfigException> {
            codec.decode(
                content = """
                [player-disconnection]
                timeout-seconds = 0
                """.trimIndent(),
            )
        }
        val aboveMaximum = assertFailsWith<InvalidMinecraftServerConfigException> {
            codec.decode(
                content = """
                [player-disconnection]
                timeout-seconds = 3601
                """.trimIndent(),
            )
        }

        assertTrue(belowMinimum.message.orEmpty().contains("1 and 3600"))
        assertTrue(aboveMaximum.message.orEmpty().contains("1 and 3600"))
    }

    /** 歷史資料整數欄位超出範圍時應拒絕設定。 */
    @Test
    fun `test history integer ranges fail validation`() {
        val invalidValues = listOf(
            "max-matches = -1",
            "retention-days = -1",
            "[history.sqlite]\nmax-disk-mib = 0",
            "[history.sqlite]\nmax-disk-mib = 9223372036854775807",
        )

        invalidValues.forEach { value ->
            val exception = assertFailsWith<InvalidMinecraftServerConfigException> {
                codec.decode("[history]\n$value")
            }
            assertTrue(exception.message.orEmpty().contains("history"))
        }
    }

    /** SQLite 才有意義的磁碟上限只放在 `[history.sqlite]`，留在 `[history]` 時視為未知欄位。 */
    @Test
    fun `test disk limit belongs to the sqlite history table`() {
        assertFailsWith<InvalidMinecraftServerConfigException> {
            codec.decode("[history]\nmax-disk-mib = 512")
        }
        assertTrue(codec.encode(MinecraftServerConfig()).contains("[history.sqlite]"))
    }

    /** `[rules]` 的開放規則清單照設定的順序讀出，沒寫時代表全部開放。 */
    @Test
    fun `test selectable rules keep their order`() {
        val config = codec.decode("[rules]\nselectable = [\"mahjongcraft:taiwan\", \"mahjongcraft:riichi\"]")

        assertEquals(listOf("mahjongcraft:taiwan", "mahjongcraft:riichi"), config.selectableRuleModuleIds)
        assertEquals(emptyList(), codec.decode("[rules]").selectableRuleModuleIds)
        assertEquals(config, codec.decode(codec.encode(config)))
    }

    /** 歷史資料設定的時間預設值與位元組換算。 */
    @Test
    fun `test history defaults use expected durations`() {
        val config = MinecraftHistoryConfig()

        assertEquals(Duration.ZERO, config.retention)
        assertEquals(250.milliseconds, config.queryMinimumInterval)
        assertEquals(1_000.milliseconds, config.queryRejectionReplyInterval)
        assertEquals(256L * MinecraftSqliteHistoryConfig.BYTES_PER_MIB, config.sqlite.maxDiskBytes)
    }

    /** 零值應代表牌局數量與保留天數不限制。 */
    @Test
    fun `test history zero limits are accepted`() {
        val config = MinecraftHistoryConfig(maxMatches = 0, retention = Duration.ZERO)

        assertEquals(0, config.maxMatches)
        assertEquals(Duration.ZERO, config.retention)
    }

    /** TOML 錯誤型別與未知歷史設定欄位均不得靜默忽略。 */
    @Test
    fun `test history types and unknown keys are rejected`() {
        listOf(
            "enabled = \"true\"",
            "include-ai-matches = 1",
            "query-enabled = 1",
            "allow-admin-query = 1",
            "query-minimum-interval-ms = 1.5",
            "query-max-outstanding = 1.5",
            "query-rejection-reply-interval-ms = 1.5",
            "max-matches = 1.5",
            "unknown = true",
            "max-matches = 2147483648",
            "retention-days = 2147483648",
        ).forEach { entry ->
            assertFailsWith<InvalidMinecraftServerConfigException>("Invalid history entry must be rejected: $entry") {
                codec.decode("[history]\n$entry")
            }
        }
    }

    /** 歷史查詢限制超出合法邊界時應拒絕設定。 */
    @Test
    fun `test history query limits fail validation outside bounds`() {
        listOf(
            "query-minimum-interval-ms = 49",
            "query-minimum-interval-ms = 10001",
            "query-max-outstanding = 0",
            "query-max-outstanding = 65",
            "query-rejection-reply-interval-ms = 249",
            "query-rejection-reply-interval-ms = 10001",
        ).forEach { entry ->
            assertFailsWith<InvalidMinecraftServerConfigException>("Invalid history query entry: $entry") {
                codec.decode("[history]\n$entry")
            }
        }
    }

    /** 可安全換算的最大設定值不應被任意上限拒絕。 */
    @Test
    fun `test largest safe history limits remain finite`() {
        val config = MinecraftHistoryConfig(
            maxMatches = Int.MAX_VALUE,
            retention = MinecraftHistoryConfig.MAX_RETENTION,
            sqlite = MinecraftSqliteHistoryConfig(maxDiskMiB = MinecraftSqliteHistoryConfig.MAX_MAX_DISK_MIB),
        )
        assertTrue(config.retention.isFinite(), "Maximum retention must remain finite")
        assertTrue(config.sqlite.maxDiskBytes > 0L, "Maximum disk byte count must not overflow")
        assertEquals(config, codec.decode(codec.encode(MinecraftServerConfig(history = config))).history)
    }

    /** 標準化輸出應可完整 round-trip。 */
    @Test
    fun `test canonical toml round trips config`() {
        val expected = MinecraftServerConfig(
            disconnectedPlayerPolicy = DisconnectedPlayerPolicy.LEAVE_AFTER_TIMEOUT,
            disconnectedPlayerTimeout = 90.seconds,
            tableBreakPolicy = TableBreakPolicy.ALLOW_AND_TERMINATE,
            orphanedTablePolicy = OrphanedTablePolicy.REMOVE_WAITING_ROOM,
            mahjongTilePhysicalCollisionEnabled = false,
        )

        val encoded = codec.encode(expected)

        assertEquals(expected, codec.decode(encoded))
        assertTrue(encoded.startsWith("[rules]"))
        assertTrue("#" !in encoded)
    }

    /** 無人操作局數與全員離線暫停時限：預設值、邊界與 round-trip。 */
    @Test
    fun `test absent player settings use defaults, accept bounds and round trip`() {
        val defaults = codec.decode("[inactive-players]\n[offline-players]")
        assertEquals(2, defaults.inactiveRoundLimit)
        assertEquals(Duration.ZERO, defaults.offlinePauseTimeout)

        val bounds = codec.decode("[inactive-players]\nrounds = 10\n[offline-players]\npause-timeout-seconds = 604800")
        assertEquals(10, bounds.inactiveRoundLimit)
        assertEquals(7.days, bounds.offlinePauseTimeout)
        assertEquals(0, codec.decode("[inactive-players]\nrounds = 0").inactiveRoundLimit)

        val config = MinecraftServerConfig(inactiveRoundLimit = 3, offlinePauseTimeout = 600.seconds)
        assertEquals(config, codec.decode(codec.encode(config)))
    }

    /** 無人操作局數與全員離線暫停時限超出範圍時應回報合法邊界。 */
    @Test
    fun `test absent player settings outside range fail validation`() {
        listOf("rounds = -1", "rounds = 11").forEach { field ->
            val failure = assertFailsWith<InvalidMinecraftServerConfigException> { codec.decode("[inactive-players]\n$field") }
            assertTrue(failure.message.orEmpty().contains("inactive-players.rounds must be between 0 and 10"))
        }
        listOf("pause-timeout-seconds = -1", "pause-timeout-seconds = 604801").forEach { field ->
            val failure = assertFailsWith<InvalidMinecraftServerConfigException> { codec.decode("[offline-players]\n$field") }
            assertTrue(failure.message.orEmpty().contains("offline-players.pause-timeout-seconds must be between 0 and 604800"))
        }
    }

    /** 缺席政策只有繼續與中止，預設中止，不沿用真人斷線選項。 */
    @Test
    fun `world participant policy defaults to abort and round trips both choices`() {
        assertEquals(MissingAiPlayerPolicy.ABORT_MATCH, codec.decode("[ai-player]").missingAiPlayerPolicy)
        MissingAiPlayerPolicy.entries.forEach { policy ->
            val config = MinecraftServerConfig(missingAiPlayerPolicy = policy)
            assertEquals(config, codec.decode(codec.encode(config)))
        }
        val failure = assertFailsWith<InvalidMinecraftServerConfigException> {
            codec.decode("[ai-player]\nmissing-policy = \"keep_seat\"")
        }
        assertTrue(failure.message.orEmpty().contains("allowed values"))
    }

    /** 接受邀請時的傳送預設關閉，開啟後可以寫出並讀回。 */
    @Test
    fun `teleporting invited players is off by default and round trips`() {
        assertEquals(false, codec.decode("[room-invitation]").roomInvitationTeleportEnabled)
        val config = MinecraftServerConfig(roomInvitationTeleportEnabled = true)
        assertEquals(config, codec.decode(codec.encode(config)))
    }

    /** 伺服器設定檔不用日期時間型別，理由見 [tomlDateTimeTypes]。 */
    @Test
    fun `server config uses no date time types`() {
        assertEquals(emptySet(), codec.descriptor.tomlDateTimeTypes())
    }
}
