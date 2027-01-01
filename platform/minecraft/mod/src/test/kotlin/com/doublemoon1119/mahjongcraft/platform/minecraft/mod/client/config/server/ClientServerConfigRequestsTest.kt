package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.config.server

import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigRequest
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponse
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigResponseResult
import com.doublemoon1119.mahjongcraft.platform.minecraft.config.ServerConfigSetting
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** 驗證伺服器設定要求的配對與逾時。 */
class ClientServerConfigRequestsTest {
    /** 送出的要求。 */
    private val sent = mutableListOf<ServerConfigRequest>()

    /** 測試控制的目前時間。 */
    private var now = Duration.ZERO

    /** 受測的要求。 */
    private val requests = ClientServerConfigRequests(send = { sent += it }, now = { now })

    /** 只接受目前要求的回覆，結果取走一次。 */
    @Test
    fun `only the reply of the current request is taken`() {
        requests.request()
        requests.request(changes = mapOf(ServerConfigSetting.HISTORY_ENABLED to "off"), confirmed = true)
        assertEquals(mapOf("history.enabled" to "off"), sent.last().changes)
        assertTrue(sent.last().confirmed)

        requests.receive(reply(sent.first()))
        assertNull(requests.takeReply())
        assertTrue(requests.isPending)

        val reply = reply(sent.last())
        requests.receive(reply)
        assertFalse(requests.isPending)
        assertEquals(ServerConfigReply.Received(reply), requests.takeReply())
        assertNull(requests.takeReply())
    }

    /** 等不到回覆時回報一次，之後才到的回覆不再使用。 */
    @Test
    fun `a missing reply is reported after the timeout`() {
        requests.request()
        now = 9.seconds
        assertNull(requests.takeReply())
        now = 10.seconds
        assertEquals(ServerConfigReply.Missing, requests.takeReply())
        requests.receive(reply(sent.last()))
        assertNull(requests.takeReply())
    }

    /** 送不出去時不必等到逾時。 */
    @Test
    fun `a request that cannot be sent is reported at once`() {
        val failing = ClientServerConfigRequests(send = { error("Not connected") }, now = { now })
        failing.request()
        assertEquals(ServerConfigReply.Missing, failing.takeReply())
    }

    /** 清除後不再等待。 */
    @Test
    fun `clearing drops the pending request`() {
        requests.request()
        requests.clear()
        now = 20.seconds
        assertNull(requests.takeReply())
    }

    /** 建立 [request] 成功的回覆。 */
    private fun reply(request: ServerConfigRequest) = ServerConfigResponse(
        requestId = request.requestId,
        result = ServerConfigResponseResult.ACCEPTED,
        values = emptyMap(),
        ruleModuleIds = emptyList(),
        detail = "",
    )
}
