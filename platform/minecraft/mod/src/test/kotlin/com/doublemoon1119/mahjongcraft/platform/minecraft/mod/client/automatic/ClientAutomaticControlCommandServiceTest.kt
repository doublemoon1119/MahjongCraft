package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.automatic

import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlRequestSender
import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlResultKind
import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlStateStore
import com.doublemoon1119.mahjongcraft.flow.client.automatic.ClientAutomaticControlUpdateCoordinator
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlResyncRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateRequest
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateResult
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.AutomaticControlUpdateResultKind
import com.doublemoon1119.mahjongcraft.flow.common.game.model.platform.PlayerAutomaticControlSnapshot
import com.doublemoon1119.mahjongcraft.flow.common.time.MonotonicClock
import com.doublemoon1119.mahjongcraft.platform.minecraft.automatic.BuiltInMinecraftAutomaticControlIds
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigStore
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.MahjongClientConfigUpdateResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceSender
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.handorder.ClientAutoSortHandPreferenceService
import java.nio.file.Files
import java.nio.file.Path
import java.util.Comparator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.uuid.Uuid

/** [ClientAutomaticControlCommandService] 的控制路由、集合替換與 ACK 配對測試。 */
class ClientAutomaticControlCommandServiceTest {
    /** 可用控制項合併永久偏好與伺服器支援的本局控制項。 */
    @Test
    fun `available controls combine permanent preference and authoritative round controls`() = withFixture { fixture ->
        fixture.coordinator.applyViewSnapshot(snapshot(supported = setOf("test:auto_win", "test:no_calls")))

        assertEquals(
            expected = setOf(BuiltInMinecraftAutomaticControlIds.AUTO_SORT_HAND, "test:auto_win", "test:no_calls"),
            actual = fixture.service.availableControlIds(),
        )
    }

    /** 更新單一本局控制項時保留其他已確認的啟用項目。 */
    @Test
    fun `round control update preserves every other confirmed control`() = withFixture { fixture ->
        fixture.coordinator.applyViewSnapshot(
            snapshot = snapshot(
                revision = 4L,
                supported = setOf("test:auto_win", "test:no_calls", "test:auto_discard"),
                enabled = setOf("test:auto_win", "test:auto_discard"),
            ),
        )

        val submitted = assertIs<ClientAutomaticControlCommandResult.Submitted>(
            value = fixture.service.execute("test:no_calls", AutomaticControlCommandMode.ON),
        )

        assertTrue(submitted.enabled)
        assertFalse(submitted.previousEnabled)
        assertEquals(
            expected = setOf("test:auto_win", "test:no_calls", "test:auto_discard"),
            actual = fixture.roundSender.requests.single().enabledControlIds,
        )
    }

    /** OFF 與切換依已確認狀態計算，送出期間不樂觀修改快照。 */
    @Test
    fun `off and toggle use confirmed state without optimistic mutation`() = withFixture { fixture ->
        fixture.coordinator.applyViewSnapshot(
            snapshot = snapshot(
                supported = setOf("test:auto_win", "test:no_calls"),
                enabled = setOf("test:auto_win", "test:no_calls"),
            ),
        )

        assertIs<ClientAutomaticControlCommandResult.Unchanged>(
            value = fixture.service.execute("test:auto_win", AutomaticControlCommandMode.ON),
        )
        val submitted = assertIs<ClientAutomaticControlCommandResult.Submitted>(
            value = fixture.service.execute("test:no_calls", AutomaticControlCommandMode.TOGGLE),
        )

        assertFalse(submitted.enabled)
        assertTrue(submitted.previousEnabled)
        assertEquals(setOf("test:auto_win"), fixture.roundSender.requests.single().enabledControlIds)
        assertTrue("test:no_calls" in fixture.coordinator.snapshot()!!.enabledControlIds)
    }

    /** 本局控制項更新回報不可用、不支援、待處理與傳送失敗狀態。 */
    @Test
    fun `round control reports unavailable unsupported pending and send failure`() = withFixture { fixture ->
        assertIs<ClientAutomaticControlCommandResult.Unavailable>(
            value = fixture.service.execute("test:auto_win", AutomaticControlCommandMode.ON),
        )
        fixture.coordinator.applyViewSnapshot(snapshot(supported = setOf("test:auto_win")))
        assertIs<ClientAutomaticControlCommandResult.Unsupported>(
            value = fixture.service.execute("test:unknown", AutomaticControlCommandMode.ON),
        )
        assertIs<ClientAutomaticControlCommandResult.Submitted>(
            value = fixture.service.execute("test:auto_win", AutomaticControlCommandMode.ON),
        )
        assertIs<ClientAutomaticControlCommandResult.Pending>(
            value = fixture.service.execute("test:auto_win", AutomaticControlCommandMode.ON),
        )
    }

    /** 本局控制項傳送失敗後清除 pending request。 */
    @Test
    fun `round control send failure clears pending request`() = withFixture(
        roundFailure = IllegalStateException("offline"),
    ) { fixture ->
        fixture.coordinator.applyViewSnapshot(snapshot(supported = setOf("test:auto_win")))

        assertIs<ClientAutomaticControlCommandResult.RoundControlSendFailed>(
            value = fixture.service.execute("test:auto_win", AutomaticControlCommandMode.ON),
        )

        assertNull(fixture.coordinator.pendingRequest())
    }

    /** 完成結果依 request 配對，並提供權威最終狀態。 */
    @Test
    fun `completion is request scoped and exposes authoritative final state`() = withFixture { fixture ->
        fixture.coordinator.applyViewSnapshot(snapshot(supported = setOf("test:auto_win")))
        val submitted = assertIs<ClientAutomaticControlCommandResult.Submitted>(
            value = fixture.service.execute("test:auto_win", AutomaticControlCommandMode.ON),
        )
        val acceptedSnapshot = snapshot(
            gameId = fixture.coordinator.snapshot()!!.gameId,
            revision = 2L,
            supported = setOf("test:auto_win"),
            enabled = setOf("test:auto_win"),
        )
        fixture.coordinator.applyResult(
            result = AutomaticControlUpdateResult(
                requestId = submitted.requestId,
                gameId = acceptedSnapshot.gameId,
                result = AutomaticControlUpdateResultKind.ACCEPTED,
                snapshot = acceptedSnapshot,
            ),
        )

        assertNull(fixture.service.takeCompletion(Uuid.random(), "test:auto_win"))
        val completion = fixture.service.takeCompletion(submitted.requestId, "test:auto_win")!!
        assertEquals(ClientAutomaticControlResultKind.ACCEPTED, completion.result)
        assertEquals(true, completion.enabled)
        assertNull(fixture.service.takeCompletion(submitted.requestId, "test:auto_win"))
    }

    /** 自動理牌指令委派至永久偏好服務。 */
    @Test
    fun `auto sort command delegates to persistent preference service`() = withFixture { fixture ->
        val controlId = BuiltInMinecraftAutomaticControlIds.AUTO_SORT_HAND

        val updated = assertIs<ClientAutomaticControlCommandResult.Updated>(
            value = fixture.service.execute(controlId, AutomaticControlCommandMode.OFF),
        )

        assertFalse(updated.enabled)
        assertTrue(updated.previousEnabled)
        assertEquals(listOf(false), fixture.preferenceSender.userChanges)
        assertFalse(fixture.preferenceService.current())
    }

    /** 建立隔離的設定檔、權威 store 與記錄型 sender。 */
    private fun withFixture(
        roundFailure: RuntimeException? = null,
        block: (Fixture) -> Unit,
    ) {
        val directory = Files.createTempDirectory("mahjongcraft-automatic-command-test")
        try {
            val configStore = MahjongClientConfigStore.createForTesting(directory.resolve("client.toml"))
            assertIs<MahjongClientConfigUpdateResult.Success>(configStore.load())
            val preferenceSender = RecordingPreferenceSender()
            val preferenceService = ClientAutoSortHandPreferenceService(configStore, preferenceSender)
            val roundSender = RecordingRoundSender(roundFailure)
            val coordinator = ClientAutomaticControlUpdateCoordinator(
                stateStore = ClientAutomaticControlStateStore(),
                requestSender = roundSender,
                clock = object : MonotonicClock {
                    override fun now(): Duration = Duration.ZERO
                },
            )
            block(
                Fixture(
                    service = ClientAutomaticControlCommandService(preferenceService, coordinator),
                    preferenceService = preferenceService,
                    preferenceSender = preferenceSender,
                    coordinator = coordinator,
                    roundSender = roundSender,
                ),
            )
        } finally {
            deleteRecursively(directory)
        }
    }

    /** 建立權威本局快照。 */
    private fun snapshot(
        gameId: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000001"),
        revision: Long = 1L,
        supported: Set<String> = emptySet(),
        enabled: Set<String> = emptySet(),
    ): PlayerAutomaticControlSnapshot = PlayerAutomaticControlSnapshot(gameId, Uuid.parse("00000000-0000-0000-0000-00000000000a"), "mahjongcraft:riichi", revision, supported, enabled)

    /** 刪除測試暫存目錄。 */
    private fun deleteRecursively(path: Path) {
        Files.walk(path).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists)
        }
    }

    /**
     * 測試所需的指令服務與記錄器。
     *
     * @property service 受測的指令服務。
     * @property preferenceService 永久偏好服務。
     * @property preferenceSender 永久偏好要求記錄器。
     * @property coordinator 本局自動操作更新協調器。
     * @property roundSender 本局更新要求記錄器。
     */
    private data class Fixture(
        val service: ClientAutomaticControlCommandService,
        val preferenceService: ClientAutoSortHandPreferenceService,
        val preferenceSender: RecordingPreferenceSender,
        val coordinator: ClientAutomaticControlUpdateCoordinator,
        val roundSender: RecordingRoundSender,
    )

    /** 記錄永久偏好的 USER_CHANGE 與 RESTORE。 */
    private class RecordingPreferenceSender : ClientAutoSortHandPreferenceSender {
        /** USER_CHANGE 紀錄。 */
        val userChanges = mutableListOf<Boolean>()

        /** 記錄玩家主動變更。 */
        override fun sendUserChange(enabled: Boolean) {
            userChanges += enabled
        }

        /** 本測試不需保存 RESTORE 紀錄。 */
        override fun sendRestore(enabled: Boolean) = Unit
    }

    /**
     * 記錄本局完整替換要求，並可模擬傳送失敗。
     *
     * @property failure 模擬的同步傳送錯誤。未指定時傳送成功。
     */
    private class RecordingRoundSender(private val failure: RuntimeException?) : ClientAutomaticControlRequestSender {
        /** 成功交給 sender 的 requests。 */
        val requests = mutableListOf<AutomaticControlUpdateRequest>()

        /** 記錄 [request] 或拋出指定錯誤。 */
        override fun send(request: AutomaticControlUpdateRequest) {
            failure?.let { throw it }
            requests += request
        }

        override fun requestResync(request: AutomaticControlResyncRequest) = Unit
    }
}
