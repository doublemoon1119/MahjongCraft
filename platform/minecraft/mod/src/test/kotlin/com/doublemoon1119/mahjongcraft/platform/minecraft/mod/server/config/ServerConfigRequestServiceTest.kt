package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.config

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponseResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.runtime.WorldRuntimeTestSupport
import com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.world.WorldReplyGate
import com.doublemoon1119.mahjongcraft.rules.testing.bundledNetworkJson
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.TestCoroutineDispatchers
import com.doublemoon1119.mahjongcraft.testing.flow.common.concurrency.createTestAppCoroutineScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** 驗證設定要求在修改之前的檢查。被拒絕的要求只回覆，不會進入修改設定的流程。 */
class ServerConfigRequestServiceTest {
    /** 受測的服務。檢查要求時不使用其他元件。 */
    private val service = ServerConfigRequestService(
        changes = WorldRuntimeTestSupport.allocate(ServerConfigChangeService::class.java),
        scope = createTestAppCoroutineScope(TestCoroutineDispatchers()),
        json = bundledNetworkJson(),
        replyGate = WorldRuntimeTestSupport.allocate(WorldReplyGate::class.java),
    )

    /** 沒有權限的玩家不論要求什麼都被拒絕。 */
    @Test
    fun `players without permission are refused`() {
        listOf(request(), request(changes = mapOf("history.enabled" to "off"))).forEach { request ->
            assertEquals(ServerConfigRequestAdmission.Replied(ServerConfigResponseResult.NO_PERMISSION), service.admit(request, isPermitted = false))
        }
    }

    /** 不認識的設定、不接受的值，以及沒有附上根據的值時都不修改。 */
    @Test
    fun `invalid changes are refused`() {
        listOf(
            request(changes = mapOf("history.unknown" to "on")),
            request(changes = mapOf("history.enabled" to "maybe")),
            request(changes = mapOf("inactive-players.rounds" to "99999999999999999999")),
            request(baseline = emptyMap(), changes = mapOf("history.enabled" to "off")),
        ).forEach { request ->
            val reply = assertIs<ServerConfigRequestAdmission.Replied>(service.admit(request, isPermitted = true), request.toString())
            assertEquals(ServerConfigResponseResult.FAILED, reply.result)
        }
    }

    /** 設定檔列著寫錯的規則時，仍能以讀到的值為根據修改其他設定。 */
    @Test
    fun `a malformed rule in the file does not block other changes`() {
        val baseline = mapOf("history.enabled" to "on", "rules.selectable" to "old rule")

        val change = assertIs<ServerConfigRequestAdmission.Change>(
            value = service.admit(request(baseline = baseline, changes = mapOf("history.enabled" to "off")), isPermitted = true),
        )

        assertEquals("old rule", change.baseline[ServerConfigSetting.RULES_SELECTABLE])
    }

    /** 沒有變更時只讀取；有效的變更帶著標準的值進入修改。 */
    @Test
    fun `valid requests are read or changed`() {
        assertEquals(ServerConfigRequestAdmission.Replied(ServerConfigResponseResult.ACCEPTED), service.admit(request(), isPermitted = true))
        assertEquals(
            expected = ServerConfigRequestAdmission.Change(
                baseline = mapOf(ServerConfigSetting.HISTORY_ENABLED to "on"),
                changes = mapOf(ServerConfigSetting.HISTORY_ENABLED to "off"),
            ),
            actual = service.admit(request(changes = mapOf("history.enabled" to "FALSE")), isPermitted = true),
        )
    }

    /**
     * 建立要求。
     *
     * @param baseline 修改時根據的值。
     * @param changes 要改的設定。
     * @return 要求。
     */
    private fun request(
        baseline: Map<String, String> = mapOf("history.enabled" to "on"),
        changes: Map<String, String> = emptyMap(),
    ) = ServerConfigRequest(requestId = "request", baseline = baseline, changes = changes, confirmed = false)
}
