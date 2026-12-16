package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.debug.autotest.match

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** 驗證 `play` 步驟情境的讀取：沒有指定時用預設情境，只接受可用的值。 */
class AutotestPlayScenarioTest {
    /** 沒有指定時從進行中的一場進入，不注入失敗。 */
    @Test
    fun `missing properties use the default scenario`() {
        assertEquals(AutotestPlayScenario(idleEntry = false, failAfterStart = false), AutotestPlayScenario.read { null })
    }

    /** 指定的值選擇對應的情境。 */
    @Test
    fun `values select the scenario`() {
        val values = mapOf(AutotestPlayScenario.ENTRY_PROPERTY to "idle", AutotestPlayScenario.FAULT_PROPERTY to "afterStart")

        assertEquals(AutotestPlayScenario(idleEntry = true, failAfterStart = true), AutotestPlayScenario.read(values::get))
    }

    /** 其他值被拒絕，不會當成預設情境執行。 */
    @Test
    fun `unknown values are rejected`() {
        assertFailsWith<IllegalArgumentException> { AutotestPlayScenario.read(mapOf(AutotestPlayScenario.ENTRY_PROPERTY to "Idle")::get) }
        assertFailsWith<IllegalArgumentException> { AutotestPlayScenario.read(mapOf(AutotestPlayScenario.FAULT_PROPERTY to "restoreRejected")::get) }
    }
}
