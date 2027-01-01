package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import com.doublemoon1119.mahjongcraft.flow.common.concurrency.CoroutineDispatchers
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryRecordingPolicy
import com.doublemoon1119.mahjongcraft.flow.server.history.storage.HistoryRetentionCoordinator
import com.doublemoon1119.mahjongcraft.flow.server.state.AuthoritativeStateStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.DisconnectedPlayerPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftHistoryConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfig
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigState
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigTomlCodec
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.MinecraftServerConfigUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.history.retentionPolicy
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldOpenCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import net.minecraft.server.MinecraftServer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFileAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** [ServerConfigManager] 的預設建立與交易式熱重載測試。 */
class ServerConfigManagerTest {
    /** 缺少設定檔時應建立帶完整註解的 template 並套用預設值。 */
    @Test
    fun `test initialize creates annotated default config`() = withFixture { fixture ->
        val result = assertIs<MinecraftServerConfigUpdateResult.Success>(fixture.manager.attach(fixture.location))
        val content = Files.readString(fixture.path)

        assertTrue(result.createdDefaultFile)
        assertTrue(content.contains("Controls what happens to a player's seat"))
        assertTrue(content.contains("<world save>/serverconfig/mahjongcraft.toml"))
        assertTrue(content.contains("<server directory>/config/mahjongcraft/server.toml"))
        assertTrue(content.contains("see [offline-players] for when everyone is offline"))
        assertTrue(content.contains("[inactive-players]"))
        assertTrue(content.contains("rounds = 2"))
        assertTrue(content.contains("[offline-players]"))
        assertTrue(content.contains("pause-timeout-seconds = 0"))
        assertTrue(content.contains("allow_and_terminate"))
        assertTrue(content.contains("remove_waiting_room"))
        assertTrue(content.contains("[mahjong-tile]"))
        assertTrue(content.contains("physical-collision-enabled = true"))
        assertTrue(content.contains("Raycasting, right-click interaction, rendering, saving, and HUD targeting"))
        assertEquals(MinecraftServerConfig(), fixture.state.current)
    }

    /** 有效 reload 應完整替換記憶體設定並反映於標準 TOML。 */
    @Test
    fun `test reload replaces effective config`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        Files.writeString(
            fixture.path,
            """
            [player-disconnection]
            policy = "leave_immediately"
            timeout-seconds = 10

            [table]
            break-policy = "allow_waiting_room_only"
            orphaned-policy = "keep_and_warn"

            [mahjong-tile]
            physical-collision-enabled = false

            [history]
            enabled = false
            include-ai-matches = false
            """.trimIndent(),
        )

        val result = assertIs<MinecraftServerConfigUpdateResult.Success>(fixture.manager.reload())

        assertEquals(DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY, result.config.disconnectedPlayerPolicy)
        assertEquals(false, result.config.mahjongTilePhysicalCollisionEnabled)
        assertEquals(false, result.config.history.enabled)
        assertEquals(false, result.config.history.includeAiMatches)
        assertEquals(result.config, fixture.state.current)
        assertFalse(fixture.store.isHistoryRecordingEnabled)
        assertTrue(fixture.manager.formattedCurrentToml().contains("policy = \"leave_immediately\""))
        assertTrue(fixture.manager.formattedCurrentToml().contains("physical-collision-enabled = false"))
        assertFalse(fixture.manager.formattedCurrentToml().contains("#"))
    }

    /** 修改只換掉設定檔中的值，註解保留，立即生效並更新錄製政策，也不留下暫存檔。 */
    @Test
    fun `a change is written in place and applied`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        val content = Files.readString(fixture.path)
        val baseline = ServerConfigSetting.valuesOf(fixture.manager.current)

        val changes = mapOf(ServerConfigSetting.HISTORY_ENABLED to "off", ServerConfigSetting.TILE_COLLISION to "off")
        val result = assertIs<ServerConfigChangeResult.Applied>(fixture.manager.update(baseline, changes, confirmed = true))

        assertEquals(result.after, fixture.state.current)
        assertEquals(baseline + changes, ServerConfigSetting.valuesOf(fixture.state.current))
        assertFalse(fixture.store.isHistoryRecordingEnabled)
        val updated = Files.readString(fixture.path)
        assertEquals(content.lines().size, updated.lines().size)
        assertEquals(changes.size, content.lines().zip(updated.lines()).count { (before, after) -> before != after })
        assertEquals(listOf(fixture.path.fileName.toString()), Files.list(fixture.path.parent).use { files -> files.map { it.fileName.toString() }.toList() })
        assertIs<MinecraftServerConfigUpdateResult.Success>(fixture.manager.reload())
        assertEquals(result.after, fixture.state.current)
    }

    /** 讀取之後、替換之前才存檔的修改不會被蓋掉，也不留下暫存檔。 */
    @Test
    fun `a file saved during the change is kept`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        val edited = Files.readString(fixture.path) + "# edited\n"
        fixture.checkHook.set { Files.writeString(fixture.path, edited) }

        val result = fixture.manager.update(baseline = emptyMap(), changes = mapOf(ServerConfigSetting.TILE_COLLISION to "off"), confirmed = false)

        assertEquals(ServerConfigChangeResult.FileChanged, result)
        assertEquals(edited, Files.readString(fixture.path))
        assertTrue(fixture.state.current.mahjongTilePhysicalCollisionEnabled)
        assertEquals(1, Files.list(fixture.path.parent).use { it.count() })
    }

    /** 設定檔是唯讀時不修改，檔案仍是唯讀。 */
    @Test
    fun `a read only file is not replaced`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        val content = Files.readString(fixture.path)
        assertTrue(fixture.path.toFile().setWritable(false))
        try {
            // 以管理者身分執行時，唯讀檔案仍可寫入，無法測試。
            if (Files.isWritable(fixture.path)) return@withFixture
            val result = fixture.manager.update(baseline = emptyMap(), changes = mapOf(ServerConfigSetting.TILE_COLLISION to "off"), confirmed = false)

            assertIs<ServerConfigChangeResult.Failed>(result)
            assertEquals(content, Files.readString(fixture.path))
            assertFalse(Files.isWritable(fixture.path))
            assertTrue(fixture.state.current.mahjongTilePhysicalCollisionEnabled)
        } finally {
            fixture.path.toFile().setWritable(true)
        }
    }

    /** 修改後保留設定檔原本的存取權限。只在支援 POSIX 權限的檔案系統上測試。 */
    @Test
    fun `a change keeps the file permissions`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        if (Files.getFileAttributeView(fixture.path, PosixFileAttributeView::class.java) == null) return@withFixture
        val permissions = PosixFilePermissions.fromString("rw-rw----")
        Files.setPosixFilePermissions(fixture.path, permissions)

        assertIs<ServerConfigChangeResult.Applied>(
            value = fixture.manager.update(baseline = emptyMap(), changes = mapOf(ServerConfigSetting.TILE_COLLISION to "off"), confirmed = false),
        )
        assertEquals(permissions, Files.getPosixFilePermissions(fixture.path))
    }

    /** 值相同時不寫入，結果前後相同。 */
    @Test
    fun `setting the current value changes nothing`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)

        val result = assertIs<ServerConfigChangeResult.Applied>(
            value = fixture.manager.update(baseline = emptyMap(), changes = mapOf(ServerConfigSetting.HISTORY_ENABLED to "on"), confirmed = false),
        )

        assertEquals(result.before, result.after)
    }

    /** 沒有確認、根據的值過期、檔案在外面改過、檔案損壞與存檔已停止時，檔案與生效的設定都不變。 */
    @Test
    fun `refused changes leave the file and config alone`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        val content = Files.readString(fixture.path)
        val before = fixture.state.current
        val changes = mapOf(ServerConfigSetting.HISTORY_ENABLED to "off")
        val harmless = mapOf(ServerConfigSetting.TILE_COLLISION to "off")

        assertIs<ServerConfigChangeResult.ConfirmationRequired>(fixture.manager.update(baseline = emptyMap(), changes = changes, confirmed = false))
        assertEquals(
            expected = ServerConfigChangeResult.Stale,
            actual = fixture.manager.update(baseline = mapOf(ServerConfigSetting.TILE_COLLISION to "off"), changes = changes, confirmed = true),
        )
        fixture.worldOpen.set(false)
        assertIs<ServerConfigChangeResult.Failed>(fixture.manager.update(baseline = emptyMap(), changes = harmless, confirmed = false))
        fixture.worldOpen.set(true)
        assertEquals(content, Files.readString(fixture.path))

        val edited = content.replace("rounds = 2", "rounds = 3")
        Files.writeString(fixture.path, edited)
        assertEquals(ServerConfigChangeResult.FileChanged, fixture.manager.update(baseline = emptyMap(), changes = harmless, confirmed = false))
        assertEquals(edited, Files.readString(fixture.path))

        Files.writeString(fixture.path, "broken")
        assertIs<ServerConfigChangeResult.Failed>(fixture.manager.update(baseline = emptyMap(), changes = harmless, confirmed = false))
        assertEquals("broken", Files.readString(fixture.path))
        assertEquals(before, fixture.state.current)
        assertTrue(fixture.store.isHistoryRecordingEnabled)
    }

    /** 存檔停止後才提交的重載不改變任何值：記憶體設定、錄製政策與牌譜保留政策都維持原值，結果不是成功。 */
    @Test
    fun `a reload after the world stopped changes nothing`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        val before = fixture.state.current
        val retentionBefore = fixture.retention.withPolicy { it }
        Files.writeString(
            fixture.path,
            """
            [mahjong-tile]
            physical-collision-enabled = false

            [history]
            enabled = false
            max-matches = 1
            """.trimIndent(),
        )
        fixture.worldOpen.set(false)

        assertIs<MinecraftServerConfigUpdateResult.Failure>(fixture.manager.reload())

        assertEquals(before, fixture.state.current)
        assertTrue(fixture.store.isHistoryRecordingEnabled)
        assertEquals(retentionBefore, fixture.retention.withPolicy { it })
        // 同一份檔案在存檔仍就緒時可以套用，確認上面的失敗來自存檔已停止，而不是檔案內容。
        fixture.worldOpen.set(true)
        assertIs<MinecraftServerConfigUpdateResult.Success>(fixture.manager.reload())
        assertFalse(fixture.store.isHistoryRecordingEnabled)
    }

    /**
     * 重載通過進入主執行緒時的檢查、正在等權威 store 的鎖時存檔開始停止：取得鎖之後的檢查擋下套用，記憶體設定、錄製政策與
     * 牌譜保留政策都維持原值，結果不是成功。
     *
     * 以另一個在鎖內停住的套用占住 store 的鎖；重載的第一次檢查通過後才停止存檔、放開鎖。
     */
    @Test
    fun `a reload whose world stops while waiting for the store changes nothing`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        val before = fixture.state.current
        val retentionBefore = fixture.retention.withPolicy { it }
        Files.writeString(fixture.path, DISTINCT_CONFIG)
        val holding = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val blocker = launch(Dispatchers.IO) {
            fixture.store.applyHistoryRecordingPolicy(HistoryRecordingPolicy(enabled = true)) {
                holding.complete(Unit)
                release.await()
                false
            }
        }
        holding.await()

        val reload = async(Dispatchers.Default) { fixture.manager.reload() }
        fixture.firstOpenCheck.await()
        fixture.worldOpen.set(false)
        release.countDown()

        assertIs<MinecraftServerConfigUpdateResult.Failure>(reload.await())
        blocker.join()
        assertEquals(2, fixture.openChecks.get(), "the store did not recheck the world after taking its lock")
        assertEquals(before, fixture.state.current)
        assertTrue(fixture.store.isHistoryRecordingEnabled)
        assertEquals(retentionBefore, fixture.retention.withPolicy { it })
    }

    /**
     * 重載已在 store 鎖內通過檢查（提交）之後存檔才開始停止：提交的重載照常完成，錄製政策、牌譜保留政策與記憶體設定都換成新值，
     * 結果是成功。
     */
    @Test
    fun `a reload committed before the world stops still finishes`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        val retentionBefore = fixture.retention.withPolicy { it }
        Files.writeString(fixture.path, DISTINCT_CONFIG)
        fixture.stopAfterCheck.set(2)

        val result = assertIs<MinecraftServerConfigUpdateResult.Success>(fixture.manager.reload())

        assertFalse(fixture.worldOpen.get(), "the world did not stop after the commit check")
        assertEquals(result.config, fixture.state.current)
        assertEquals(false, fixture.state.current.mahjongTilePhysicalCollisionEnabled)
        assertFalse(fixture.store.isHistoryRecordingEnabled)
        assertNotEquals(retentionBefore, fixture.retention.withPolicy { it })
    }

    /**
     * 提交之後才被取消：權威 store 在鎖內提交的同一段主執行緒工作裡，牌譜保留政策與記憶體設定也已發布，三處都是新值，
     * 取消照常往外傳。在 store 鎖內的檢查（提交點）取消這次重載。
     */
    @Test
    fun `a reload cancelled right after its commit still publishes everything`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        val retentionBefore = fixture.retention.withPolicy { it }
        Files.writeString(fixture.path, DISTINCT_CONFIG)
        val reload = async(Dispatchers.Default, start = CoroutineStart.LAZY) { fixture.manager.reload() }
        fixture.checkHook.set { count -> if (count == 2) reload.cancel() }

        reload.start()
        assertFailsWith<CancellationException> { reload.await() }

        assertEquals(2, fixture.openChecks.get())
        assertEquals(false, fixture.state.current.mahjongTilePhysicalCollisionEnabled)
        assertFalse(fixture.store.isHistoryRecordingEnabled)
        assertNotEquals(retentionBefore, fixture.retention.withPolicy { it })
    }

    /**
     * 提交之前（等待 store 的鎖時）被取消：三處都維持原值。
     *
     * 重載在測試執行緒上不經調度直接執行，返回時它已通過第一次存檔就緒檢查，停在被佔住的 store 鎖前。取消在同一執行緒上讓重載結束，這時鎖仍被佔住；確認之後持鎖的協程才放開鎖（確認失敗時也放開，測試不會停住）。
     */
    @Test
    fun `a reload cancelled while waiting for the store changes nothing`() = withFixture(dispatchers = InlineDispatchers) { fixture ->
        fixture.manager.attach(fixture.location)
        val before = fixture.state.current
        val retentionBefore = fixture.retention.withPolicy { it }
        Files.writeString(fixture.path, DISTINCT_CONFIG)
        val holding = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        var reload: Deferred<MinecraftServerConfigUpdateResult>? = null
        try {
            val blocker = launch(Dispatchers.IO) {
                fixture.store.applyHistoryRecordingPolicy(HistoryRecordingPolicy(enabled = true)) {
                    holding.complete(Unit)
                    release.await()
                    false
                }
            }
            holding.await()

            val waiting = async(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) { fixture.manager.reload() }
            reload = waiting
            assertEquals(1, fixture.openChecks.get(), "the reload did not stop at the store lock after its first check")
            assertTrue(waiting.isActive, "the reload finished without waiting for the held store lock")

            waiting.cancel()
            assertTrue(waiting.isCancelled && waiting.isCompleted, "the cancelled reload did not finish while the store lock was held")

            release.countDown()
            blocker.join()
        } finally {
            reload?.cancel()
            release.countDown()
        }
        assertEquals(1, fixture.openChecks.get(), "the cancelled reload still reached its commit check")
        assertEquals(before, fixture.state.current)
        assertTrue(fixture.store.isHistoryRecordingEnabled)
        assertEquals(retentionBefore, fixture.retention.withPolicy { it })
    }

    /** 已存在的設定檔不被覆寫，資料夾裡也不留下暫存檔。 */
    @Test
    fun `an existing config file is never overwritten and no temporary file is left`() = withFixture { fixture ->
        Files.createDirectories(fixture.path.parent)
        val existing = "[mahjong-tile]\nphysical-collision-enabled = false\n"
        Files.writeString(fixture.path, existing)

        assertIs<MinecraftServerConfigUpdateResult.Success>(fixture.manager.attach(fixture.location))

        assertEquals(existing, Files.readString(fixture.path))
        assertEquals(listOf(fixture.path.fileName.toString()), Files.list(fixture.path.parent).use { files -> files.map { it.fileName.toString() }.toList() })
    }

    /** 建立預設設定檔後不留下暫存檔。 */
    @Test
    fun `creating the default config leaves no temporary file`() = withFixture { fixture ->
        assertIs<MinecraftServerConfigUpdateResult.Success>(fixture.manager.attach(fixture.location))

        assertEquals(listOf(fixture.path.fileName.toString()), Files.list(fixture.path.parent).use { files -> files.map { it.fileName.toString() }.toList() })
    }

    /** 損壞 TOML reload 應保留最後一份有效設定且不得覆寫檔案。 */
    @Test
    fun `test failed reload preserves config and file`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        val previous = MinecraftServerConfig(disconnectedPlayerPolicy = DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY)
        fixture.state.replace(previous)
        val invalidContent = "[table]\nbreak-policy = \"not-a-policy\""
        Files.writeString(fixture.path, invalidContent)

        val result = assertIs<MinecraftServerConfigUpdateResult.Failure>(fixture.manager.reload())

        assertTrue(result.message.contains("table.break-policy"))
        assertEquals(previous, fixture.state.current)
        assertEquals(previous.history.enabled, fixture.store.isHistoryRecordingEnabled)
        assertEquals(invalidContent, Files.readString(fixture.path))
    }

    /** 啟動時既有檔案損壞應使用程式預設值且不得覆寫檔案。 */
    @Test
    fun `test initialize keeps defaults when existing file is invalid`() = withFixture { fixture ->
        Files.createDirectories(fixture.path.parent)
        val invalidContent = "[player-disconnection]\npolicy = \"unknown\""
        Files.writeString(fixture.path, invalidContent)

        assertIs<MinecraftServerConfigUpdateResult.Failure>(fixture.manager.attach(fixture.location))

        assertEquals(MinecraftServerConfig(), fixture.state.current)
        assertEquals(invalidContent, Files.readString(fixture.path))
    }

    /** 切換 server session 時應先清除上一個世界的有效設定。 */
    @Test
    fun `test attaching another session does not retain previous config`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        fixture.state.replace(MinecraftServerConfig(disconnectedPlayerPolicy = DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY))
        val otherPath = fixture.path.parent.resolve("other.toml")
        Files.writeString(otherPath, "[player-disconnection]\npolicy = \"unknown\"")

        assertIs<MinecraftServerConfigUpdateResult.Failure>(
            value = fixture.manager.attach(ServerConfigLocation(otherPath, "<world save>/serverconfig/other.toml")),
        )

        assertEquals(MinecraftServerConfig(), fixture.state.current)
    }

    /** detach 後應清除位置與有效設定，避免切換世界時沿用 session 資料。 */
    @Test
    fun `test detach clears location and effective config`() = withFixture { fixture ->
        fixture.manager.attach(fixture.location)
        fixture.state.replace(MinecraftServerConfig(disconnectedPlayerPolicy = DisconnectedPlayerPolicy.LEAVE_IMMEDIATELY))

        fixture.manager.detach()

        assertEquals(MinecraftServerConfig(), fixture.state.current)
        assertFailsWith<IllegalStateException> { fixture.manager.path }
    }

    /**
     * 建立使用獨立暫存路徑的設定管理器，並於測試後移除暫存目錄。
     *
     * @param dispatchers 設定管理器使用的協程調度器。
     * @param block 使用測試設定檔及服務的測試內容。
     */
    private fun withFixture(
        dispatchers: CoroutineDispatchers = SharedDispatchers,
        block: suspend CoroutineScope.(Fixture) -> Unit,
    ) = runBlocking {
        val directory = createTempDirectory("mahjongcraft-server-config-test")
        try {
            val path = directory.resolve("mahjongcraft/server.toml")
            val location = ServerConfigLocation(path, "<test>/server.toml")
            val state = MinecraftServerConfigState()
            val store = AuthoritativeStateStore(historyRecordingEnabled = true)
            val worldOpen = AtomicBoolean(true)
            val openChecks = AtomicInteger()
            val firstOpenCheck = CompletableDeferred<Unit>()
            val stopAfterCheck = AtomicInteger(0)
            val checkHook = AtomicReference<(Int) -> Unit> {}
            val retention = HistoryRetentionCoordinator(MinecraftHistoryConfig().retentionPolicy())
            // 測試啟動的子協程都結束之後才刪除暫存目錄。
            coroutineScope {
                block(
                    Fixture(
                        path = path,
                        location = location,
                        state = state,
                        store = store,
                        worldOpen = worldOpen,
                        openChecks = openChecks,
                        firstOpenCheck = firstOpenCheck,
                        stopAfterCheck = stopAfterCheck,
                        checkHook = checkHook,
                        retention = retention,
                        manager = ServerConfigManager(
                            state = state,
                            codec = MinecraftServerConfigTomlCodec(),
                            pathProvider = UnusedPathProvider,
                            store = store,
                            dispatchers = dispatchers,
                            retentionCoordinator = retention,
                            worldOpen = WorldOpenCheck {
                                val count = openChecks.incrementAndGet()
                                val open = worldOpen.get()
                                firstOpenCheck.complete(Unit)
                                checkHook.get()(count)
                                if (count == stopAfterCheck.get()) worldOpen.set(false)
                                open
                            },
                        ),
                    ),
                )
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    /**
     * 測試使用的檔案、state 與 manager。
     *
     * @property path 測試設定檔路徑。
     * @property location 測試設定檔位置。
     * @property state 目前有效設定。
     * @property store 歷史記錄政策的權威狀態儲存。
     * @property worldOpen 所屬存檔是否仍就緒；預設開啟。
     * @property openChecks 管理器檢查存檔是否就緒的次數。
     * @property firstOpenCheck 第一次檢查時完成。
     * @property stopAfterCheck 第幾次檢查回傳之後讓存檔停止；0 表示不自動停止。
     * @property checkHook 每次檢查時以第幾次呼叫，例如在指定的檢查取消重載。
     * @property retention 牌譜保留政策的發布協調器。
     * @property manager 受測檔案 manager。
     */
    private data class Fixture(
        val path: Path,
        val location: ServerConfigLocation,
        val state: MinecraftServerConfigState,
        val store: AuthoritativeStateStore,
        val worldOpen: AtomicBoolean,
        val openChecks: AtomicInteger,
        val firstOpenCheck: CompletableDeferred<Unit>,
        val stopAfterCheck: AtomicInteger,
        val checkHook: AtomicReference<(Int) -> Unit>,
        val retention: HistoryRetentionCoordinator,
        val manager: ServerConfigManager,
    )

    /** 測試用的設定內容。 */
    private companion object {
        /** 與預設值可區分的碰撞、錄製與保留設定。 */
        val DISTINCT_CONFIG = """
            [mahjong-tile]
            physical-collision-enabled = false

            [history]
            enabled = false
            max-matches = 1
        """.trimIndent()
    }

    /** manager 檔案測試不經由 Minecraft server 解析路徑。 */
    private object UnusedPathProvider : ServerConfigPathProvider {
        /** 若測試誤用 server attach，立即回報測試設定錯誤。 */
        override fun get(server: MinecraftServer): ServerConfigLocation = error("Unexpected server path lookup")
    }

    /** 使用 kotlinx 共用執行緒池的協程調度器，不經過平台執行緒。 */
    private object SharedDispatchers : CoroutineDispatchers {
        /** CPU 工作使用預設調度器。 */
        override val default: CoroutineDispatcher = Dispatchers.Default

        /** 檔案工作使用 I/O 調度器。 */
        override val io: CoroutineDispatcher = Dispatchers.IO

        /** 設定發布使用預設調度器。 */
        override val main: CoroutineDispatcher = Dispatchers.Default

        /** 此測試未執行 AI 決策，使用預設調度器滿足介面。 */
        override val aiDecision: CoroutineDispatcher = Dispatchers.Default

        /** 測試宣告的 AI 平行工作數。 */
        override val aiDecisionParallelism = 1
    }

    /** 不調度的協程調度器：工作在呼叫或恢復它的執行緒上執行，巢狀的恢復可能先排進該執行緒的事件迴圈。 */
    private object InlineDispatchers : CoroutineDispatchers {
        /** CPU 工作直接執行。 */
        override val default: CoroutineDispatcher = Dispatchers.Unconfined

        /** 檔案工作直接執行。 */
        override val io: CoroutineDispatcher = Dispatchers.Unconfined

        /** 設定發布直接執行。 */
        override val main: CoroutineDispatcher = Dispatchers.Unconfined

        /** 此測試未執行 AI 決策，直接執行即可滿足介面。 */
        override val aiDecision: CoroutineDispatcher = Dispatchers.Unconfined

        /** 測試宣告的 AI 平行工作數。 */
        override val aiDecisionParallelism = 1
    }
}
