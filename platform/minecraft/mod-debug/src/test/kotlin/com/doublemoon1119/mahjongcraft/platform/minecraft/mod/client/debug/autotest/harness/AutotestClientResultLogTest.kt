package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.harness

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** [AutotestClientResultLog] 在標記的接收器登記之前不開始記錄。測試環境沒有任何載入器進入點登記它。 */
class AutotestClientResultLogTest {
    /** 沒登記接收器時開始記錄就失敗並說明原因，之後也收不到任何標記。 */
    @Test
    fun `recording fails before the marker receiver is installed`() {
        val failure = assertFailsWith<IllegalStateException> { AutotestClientResultLog.startRecording() }
        assertEquals("The result marker receiver is not installed on this client", failure.message)
    }
}
