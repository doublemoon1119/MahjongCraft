package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.client.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.builder.LiteralArgumentBuilder.literal
import kotlin.test.Test
import kotlin.test.assertEquals

/** 驗證本機開關指令的三個子節點。 */
class OnOffToggleNodesTest {
    /** `on` 與 `off` 設成指定狀態，`toggle` 設成執行當下的相反狀態。與目前相同時也會呼叫，由呼叫端說明沒有改變。 */
    @Test
    fun `on off and toggle set the requested state`() {
        var enabled = false
        val requests = mutableListOf<Boolean>()
        val dispatcher = CommandDispatcher<Unit>()
        dispatcher.register(
            literal<Unit>("label").thenOnOffToggle(
                current = { enabled },
                set = {
                    requests += it
                    enabled = it
                    1
                },
            ),
        )

        listOf("on", "on", "toggle", "toggle", "off", "off").forEach { assertEquals(1, dispatcher.execute("label $it", Unit)) }

        assertEquals(listOf(true, true, false, true, false, false), requests)
    }
}
