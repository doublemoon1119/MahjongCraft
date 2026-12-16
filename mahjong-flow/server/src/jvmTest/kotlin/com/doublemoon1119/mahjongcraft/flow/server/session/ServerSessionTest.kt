package com.doublemoon1119.mahjongcraft.flow.server.session

import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

/** [ServerSession] 延後建立服務，且每個服務只建立一次。 */
class ServerSessionTest {
    /** 建立 session 本身不讀取任何平台介面。 */
    @Test
    fun `constructing the session reads no port`() {
        val reads = mutableListOf<String>()

        ServerSession(recordingPorts(reads))

        assertEquals(emptyList(), reads)
    }

    /** 不需要平台介面的服務在第一次取用時建立，之後都是同一個實例。 */
    @Test
    fun `a service is created once on first use`() {
        val reads = mutableListOf<String>()
        val session = ServerSession(recordingPorts(reads))

        val first = session.playerMembershipRepository

        assertSame(first, session.playerMembershipRepository)
        assertEquals(emptyList(), reads)
    }

    /**
     * 建立記錄讀取、讀取時一律失敗的平台介面。
     *
     * @param reads 收集被讀取的屬性名稱。
     * @return 任何讀取都丟出例外的介面。
     */
    private fun recordingPorts(reads: MutableList<String>): ServerSessionPorts = Proxy.newProxyInstance(
        ServerSessionPorts::class.java.classLoader,
        arrayOf(ServerSessionPorts::class.java),
    ) { _, method, _ ->
        reads += method.name
        error("Port ${method.name} must not be read")
    } as ServerSessionPorts
}
